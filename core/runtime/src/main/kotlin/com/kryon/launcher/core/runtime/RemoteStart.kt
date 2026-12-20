package com.kryon.launcher.core.runtime

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.MqttCallback
import org.eclipse.paho.client.mqttv3.MqttClient
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocketFactory

/**
 * S3 remote start — control plane (SERVER_ARCHITECTURE §4).
 *
 * Invited friends (who hold the invite token from the share line / backup
 * sync) publish `start`/`stop`/`status` to `<token>/cmd` on a public MQTT
 * broker; the owner's gate — hosted in a user-opt-in foreground service —
 * answers on `<token>/status`. The game data plane stays LAN: the status
 * reply carries `ip:25565` for Direct Connection.
 *
 * Threat model (documented, accepted): the broker operator sees the token
 * and the command stream —128-bit token = the authorization, rotate to
 * revoke. TLS to the broker protects against passive LAN observers.
 */
@Serializable
data class RemoteCommand(
    val op: String = "",
    val reqId: String = "",
    /**
     * Stable per-device friend id (blank = pre-restriction friend; the token
     * remains the authorization for those). The owner keeps an optional
     * deny-list of these — per-friend start restriction, SERVER_ARCHITECTURE §4.
     */
    val fid: String = "",
    /** Friend's display name (device model) shown in the owner's allow list. */
    val name: String = ""
)

@Serializable
data class RemoteStatus(
    val reqId: String = "",
    val state: String = "",
    val addr: String = "",
    val msg: String = ""
)

/** Owner-side view of one friend device seen on the gate (allow/deny list row). */
data class RemoteFriend(
    val fid: String,
    val name: String,
    val allowed: Boolean
)

data class BrokerAddress(val host: String, val port: Int, val tls: Boolean) {
    val uri: String get() = (if (tls) "ssl" else "tcp") + "://$host:$port"
}

object RemoteStartProtocol {
    const val OP_START = "start"
    const val OP_STOP = "stop"
    const val OP_STATUS = "status"

    /** Public brokers with TLS — no backend we must operate (§4). */
    val brokers: List<BrokerAddress> = listOf(
        BrokerAddress("broker.emqx.io", 8883, tls = true),
        BrokerAddress("broker.hivemq.com", 8883, tls = true),
        BrokerAddress("test.mosquitto.org", 8883, tls = true)
    )

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun cmdTopic(token: String): String = "$token/cmd"
    fun statusTopic(token: String): String = "$token/status"

    /** Strict: unknown ops and blank reqIds are rejected, never dispatched. */
    fun decodeCommand(raw: String): RemoteCommand? =
        runCatching { json.decodeFromString<RemoteCommand>(raw) }.getOrNull()
            ?.takeIf { it.reqId.isNotBlank() && it.op in setOf(OP_START, OP_STOP, OP_STATUS) }

    fun decodeStatus(raw: String): RemoteStatus? =
        runCatching { json.decodeFromString<RemoteStatus>(raw) }.getOrNull()

    fun encodeCommand(command: RemoteCommand): String = json.encodeToString(command)
    fun encodeStatus(status: RemoteStatus): String = json.encodeToString(status)
}

/**
 * Owner-side gate: one long-lived subscription on `<token>/cmd`, answers on
 * `<token>/status` through the injected [responder]. Survives broker blips
 * with exponential backoff (2 s → 30 s) and rotates through
 * [RemoteStartProtocol.brokers] on failover. All client access is funneled
 * through a single daemon thread — Paho clients are not thread-safe.
 */
class RemoteStartGate(
    private val token: String,
    private val brokers: List<BrokerAddress> = RemoteStartProtocol.brokers,
    private val onLinkState: (String) -> Unit = {},
    private val responder: (RemoteCommand) -> RemoteStatus
) {
    @Volatile
    private var running = false

    @Volatile
    private var client: MqttClient? = null

    private var brokerIndex = 0
    private var backoffMs = INITIAL_BACKOFF_MS

    private val executor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "kryon-remote-gate").apply { isDaemon = true }
    }

    fun start() {
        if (running) return
        running = true
        onLinkState("connecting")
        executor.execute { connectRound() }
    }

    fun stop() {
        if (!running) return
        running = false
        onLinkState("off")
        executor.execute { teardown() }
    }

    private fun connectRound() {
        if (!running) return
        teardown()
        repeat(brokers.size) { attempt ->
            val broker = brokers[(brokerIndex + attempt) % brokers.size]
            var mqtt: MqttClient? = null
            try {
                mqtt = MqttClient(
                    broker.uri,
                    "kryon-o-${token.take(8)}-${UUID.randomUUID().toString().take(6)}",
                    MemoryPersistence()
                )
                val options = MqttConnectOptions().apply {
                    isCleanSession = true
                    connectionTimeout = 8
                    keepAliveInterval = 30
                    isAutomaticReconnect = false
                    socketFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
                }
                mqtt.setCallback(object : MqttCallback {
                    override fun connectionLost(cause: Throwable?) {
                        if (running) {
                            onLinkState("reconnecting")
                            scheduleRetry()
                        }
                    }

                    override fun messageArrived(topic: String?, message: MqttMessage?) {
                        handlePayload(message)
                    }

                    override fun deliveryComplete(deliveryToken: IMqttDeliveryToken?) = Unit
                })
                mqtt.connect(options)
                mqtt.subscribe(RemoteStartProtocol.cmdTopic(token), 1)
                client = mqtt
                brokerIndex = (brokerIndex + attempt + 1) % brokers.size
                backoffMs = INITIAL_BACKOFF_MS
                onLinkState("connected")
                return
            } catch (t: Throwable) {
                runCatching { if (mqtt?.isConnected == true) mqtt.disconnect() }
                runCatching { mqtt?.close() }
            }
        }
        if (running) {
            onLinkState("reconnecting")
            scheduleRetry()
        }
    }

    /** Never throws: a malformed payload is dropped, a responder crash is mapped to `error`. */
    private fun handlePayload(message: MqttMessage?) {
        val payload = message?.payload ?: return
        val command = RemoteStartProtocol.decodeCommand(String(payload)) ?: return
        val status = runCatching { responder(command) }
            .getOrElse { RemoteStatus(command.reqId, state = "error", msg = "Launcher error.") }
        val bytes = RemoteStartProtocol.encodeStatus(status).toByteArray(Charsets.UTF_8)
        val current = client ?: return
        runCatching { current.publish(RemoteStartProtocol.statusTopic(token), bytes, 1, false) }
    }

    private fun scheduleRetry() {
        if (!running) return
        val delayMs = backoffMs
        backoffMs = (backoffMs * 2).coerceAtMost(MAX_BACKOFF_MS)
        // Explicit Runnable: the lambda would be ambiguous with Callable.
        executor.schedule(Runnable { connectRound() }, delayMs, TimeUnit.MILLISECONDS)
    }

    private fun teardown() {
        val current = client ?: return
        client = null
        runCatching { if (current.isConnected) current.disconnect() }
        runCatching { current.close() }
    }

    companion object {
        private const val INITIAL_BACKOFF_MS = 2_000L
        private const val MAX_BACKOFF_MS = 30_000L
    }
}

/**
 * Friend-side one-shot session: connect to the first reachable broker,
 * publish one command, wait for the matching `reqId` reply. The owner and
 * the friend must land on the same broker — callers retry per broker by
 * creating a new session (the launcher does that implicitly: [connect]
 * already walks the whole list).
 */
class RemoteStartSession(
    private val token: String,
    private val brokers: List<BrokerAddress> = RemoteStartProtocol.brokers,
    private val friendId: String = "",
    private val friendName: String = ""
) {
    private val pending = LinkedBlockingQueue<RemoteStatus>()

    @Volatile
    private var client: MqttClient? = null

    /** Try each broker until one accepts the connection. */
    fun connect(): Boolean {
        for (broker in brokers) {
            var mqtt: MqttClient? = null
            try {
                mqtt = MqttClient(
                    broker.uri,
                    "kryon-f-${UUID.randomUUID().toString().take(12)}",
                    MemoryPersistence()
                )
                val options = MqttConnectOptions().apply {
                    isCleanSession = true
                    connectionTimeout = 6
                    keepAliveInterval = 30
                    socketFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
                }
                mqtt.connect(options)
                mqtt.subscribe(RemoteStartProtocol.statusTopic(token), 1)
                mqtt.setCallback(object : MqttCallback {
                    override fun connectionLost(cause: Throwable?) = Unit
                    override fun messageArrived(topic: String?, message: MqttMessage?) {
                        val raw = message?.payload ?: return
                        RemoteStartProtocol.decodeStatus(String(raw))?.let { pending.offer(it) }
                    }
                    override fun deliveryComplete(deliveryToken: IMqttDeliveryToken?) = Unit
                })
                client = mqtt
                return true
            } catch (t: Throwable) {
                runCatching { if (mqtt?.isConnected == true) mqtt.disconnect() }
                runCatching { mqtt?.close() }
                // try the next broker
            }
        }
        return false
    }

    /** Publish one op and wait up to [timeoutMs] for the matching reply. */
    fun send(op: String, timeoutMs: Long = 6_000): RemoteStatus? {
        val mqtt = client ?: return null
        val reqId = UUID.randomUUID().toString()
        val payload = RemoteStartProtocol.encodeCommand(
            RemoteCommand(op, reqId, fid = friendId, name = friendName)
        )
        return try {
            mqtt.publish(RemoteStartProtocol.cmdTopic(token), payload.toByteArray(Charsets.UTF_8), 1, false)
            val deadline = System.currentTimeMillis() + timeoutMs
            while (System.currentTimeMillis() < deadline) {
                val status = pending.poll(500, TimeUnit.MILLISECONDS) ?: continue
                if (status.reqId == reqId || status.reqId.isBlank()) return status
            }
            null
        } catch (t: Throwable) {
            null
        }
    }

    fun close() {
        val current = client ?: return
        client = null
        runCatching { if (current.isConnected) current.disconnect() }
        runCatching { current.close() }
    }
}
