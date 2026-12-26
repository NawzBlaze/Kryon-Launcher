package com.kryon.launcher.core.model

/**
 * The four tones every launcher message can take.
 *
 * Kept in `core/model` (not in the Compose layer) so the rule that decides a tone
 * is plain Kotlin and unit-tested, instead of living inside a composable where it
 * can only be checked by eye.
 */
enum class StatusTone { SUCCESS, INFO, WARNING, ERROR }

/**
 * Decides how a status sentence should be presented.
 *
 * The previous rule was a two-way guess on the word "fail", which painted working
 * installs red and real failures in the same neutral colour as "Ready". Order
 * matters here: an explicit failure beats everything ("mod installed, but the
 * shader pack failed" is a failure), a caveat beats a success word ("not
 * installed" is not a confirmation), and anything left is information.
 */
object StatusClassifier {

    private val ERROR_WORDS = listOf(
        "fail", "error", "reject", "cannot", "can't", "could not", "couldn't",
        "unable to", "unsupported", "invalid", "crash", "expired", "not enough",
        "no compatible", "refused", "blocked", "went wrong", "corrupt"
    )

    private val SUCCESS_WORDS = listOf(
        "installed", "created", "complete", "ready", "saved", "enabled",
        "updated", "applied", "deleted", "restored", "imported", "done"
    )

    /**
     * Checked *before* [SUCCESS_WORDS], because the caveats reuse the success
     * vocabulary: "needs LWJGL 2 natives that are **not installed**" is a caveat,
     * not a confirmation, and painting it green hides the one sentence the user
     * has to act on.
     */
    private val WARNING_WORDS = listOf(
        "wait", "heads-up", "needs ", "missing", "not installed", "already",
        "skipped", "slow", "heavy", "may ", "might ", "recommend",
        "1.7.10", "1.8.9", "1.12.2", "limited"
    )

    fun classify(message: String): StatusTone {
        val text = message.lowercase()
        if (text.isBlank()) return StatusTone.INFO
        if (ERROR_WORDS.any { it in text }) return StatusTone.ERROR
        if (WARNING_WORDS.any { it in text }) return StatusTone.WARNING
        if (SUCCESS_WORDS.any { it in text }) return StatusTone.SUCCESS
        return StatusTone.INFO
    }

    /**
     * How long a banner with this tone should stay on screen, in milliseconds.
     * Failures get reading time; confirmations get out of the way.
     */
    fun dwellMillis(message: String): Long = when (classify(message)) {
        StatusTone.ERROR -> 9_000L
        StatusTone.WARNING -> 7_000L
        StatusTone.SUCCESS -> 3_800L
        StatusTone.INFO -> 4_500L
    }
}
