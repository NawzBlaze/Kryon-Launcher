package com.kryon.launcher.game

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

// GLFW keycodes as plain ints — org.lwjgl.glfw.GLFW is not on the app
// compile classpath (the game package already does this; see
// BedrockControlsOverlay's private const GLFW_KEY_W = 87).
private const val KEY_W = 87
private const val KEY_A = 65
private const val KEY_S = 83
private const val KEY_D = 68
private const val KEY_SPACE = 32

/**
 * Kryon PVP HUD (ROADMAP Phase 3, item 1): a launcher-rendered overlay over
 * the game — keystrokes (WASD + space), LMB/RMB keycaps with a live CPS
 * counter, and an FPS slot. Drawn by us like the quick menu, so it needs
 * ZERO game mods and works on every profile.
 *
 * Deliberately absent: ping and reach display. Both need game-side data the
 * launcher does not have (server ping lives in the protocol, reach needs
 * entity positions) — showing a fabricated number would be worse than not
 * showing one.
 *
 * @param heldKeys snapshot of the activity's `heldGlfwKeys` (the caller
 *   polls it into snapshot state — a plain MutableSet does not recompose).
 */
@Composable
fun KryonPvpHud(
    heldKeys: Set<Int>,
    fps: Int,
    modifier: Modifier = Modifier
) {
    // CPS lives as timestamped state inside PvpHudState; poll it so the
    // digits move without a recomposition per click.
    var leftCps by remember { mutableStateOf(0) }
    var rightCps by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            leftCps = PvpHudState.leftCps()
            rightCps = PvpHudState.rightCps()
            delay(250)
        }
    }
    val leftDown = PvpHudState.leftDown.value
    val rightDown = PvpHudState.rightDown.value

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // Keystrokes: W over A/S/D, space bar underneath.
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Keycap(label = "W", active = KEY_W in heldKeys)
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Keycap(label = "A", active = KEY_A in heldKeys)
                Keycap(label = "S", active = KEY_S in heldKeys)
                Keycap(label = "D", active = KEY_D in heldKeys)
            }
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(20.dp)
                    .keycapStyle(active = KEY_SPACE in heldKeys),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "SPACE",
                    color = if (KEY_SPACE in heldKeys) Color.Black else Color(0xFFCBD5E1),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // Mouse caps with CPS.
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            MouseCap(label = "LMB", active = leftDown, cps = leftCps)
            MouseCap(label = "RMB", active = rightDown, cps = rightCps)
        }

        // FPS slot (independent of the plain FPS chip — PVP players keep
        // both the HUD and this slot when recording).
        Box(
            modifier = Modifier
                .width(96.dp)
                .height(20.dp)
                .keycapStyle(active = false),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (fps > 0) "$fps FPS" else "— FPS",
                color = if (fps >= 45) Color(0xFF4ADE80) else Color(0xFFFBBF24),
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun Keycap(label: String, active: Boolean) {
    Box(
        modifier = Modifier
            .size(28.dp)
            .keycapStyle(active = active),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (active) Color.Black else Color(0xFFCBD5E1),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun MouseCap(label: String, active: Boolean, cps: Int) {
    Box(
        modifier = Modifier
            .width(46.dp)
            .height(24.dp)
            .keycapStyle(active = active),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (cps > 0) "$cps" else label,
            color = if (active) Color.Black else Color(0xFFCBD5E1),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

private fun Modifier.keycapStyle(active: Boolean): Modifier = this
    .background(
        color = if (active) Color.White else Color(0x66000000),
        shape = RoundedCornerShape(6.dp)
    )
    .border(
        width = 1.dp,
        color = if (active) Color.White else Color(0x55FFFFFF),
        shape = RoundedCornerShape(6.dp)
    )
    .padding(horizontal = 4.dp, vertical = 2.dp)
