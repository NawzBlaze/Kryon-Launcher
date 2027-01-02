package com.kryon.launcher.core.runtime

import android.view.KeyEvent
import kotlin.math.abs

/**
 * Maps Android hardware keyboard and gamepad events to GLFW keycodes and gamepad buffer indices.
 */
object GlfwInputMapper {

    const val GLFW_GAMEPAD_BUTTON_A = 0
    const val GLFW_GAMEPAD_BUTTON_B = 1
    const val GLFW_GAMEPAD_BUTTON_X = 2
    const val GLFW_GAMEPAD_BUTTON_Y = 3
    const val GLFW_GAMEPAD_BUTTON_LEFT_BUMPER = 4
    const val GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER = 5
    const val GLFW_GAMEPAD_BUTTON_BACK = 6
    const val GLFW_GAMEPAD_BUTTON_START = 7
    const val GLFW_GAMEPAD_BUTTON_GUIDE = 8
    const val GLFW_GAMEPAD_BUTTON_LEFT_THUMB = 9
    const val GLFW_GAMEPAD_BUTTON_RIGHT_THUMB = 10
    const val GLFW_GAMEPAD_BUTTON_DPAD_UP = 11
    const val GLFW_GAMEPAD_BUTTON_DPAD_RIGHT = 12
    const val GLFW_GAMEPAD_BUTTON_DPAD_DOWN = 13
    const val GLFW_GAMEPAD_BUTTON_DPAD_LEFT = 14

    const val GLFW_GAMEPAD_AXIS_LEFT_X = 0
    const val GLFW_GAMEPAD_AXIS_LEFT_Y = 1
    const val GLFW_GAMEPAD_AXIS_RIGHT_X = 2
    const val GLFW_GAMEPAD_AXIS_RIGHT_Y = 3
    const val GLFW_GAMEPAD_AXIS_LEFT_TRIGGER = 4
    const val GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER = 5

    fun mapAndroidKeyToGlfw(keyCode: Int): Int? = when (keyCode) {
        KeyEvent.KEYCODE_SPACE -> 32
        KeyEvent.KEYCODE_APOSTROPHE -> 39
        KeyEvent.KEYCODE_COMMA -> 44
        KeyEvent.KEYCODE_MINUS -> 45
        KeyEvent.KEYCODE_PERIOD -> 46
        KeyEvent.KEYCODE_SLASH -> 47
        KeyEvent.KEYCODE_0 -> 48
        KeyEvent.KEYCODE_1 -> 49
        KeyEvent.KEYCODE_2 -> 50
        KeyEvent.KEYCODE_AT -> 50
        KeyEvent.KEYCODE_3 -> 51
        KeyEvent.KEYCODE_POUND -> 51
        KeyEvent.KEYCODE_4 -> 52
        KeyEvent.KEYCODE_5 -> 53
        KeyEvent.KEYCODE_6 -> 54
        KeyEvent.KEYCODE_7 -> 55
        KeyEvent.KEYCODE_8 -> 56
        KeyEvent.KEYCODE_9 -> 57
        KeyEvent.KEYCODE_SEMICOLON -> 59
        KeyEvent.KEYCODE_EQUALS -> 61
        KeyEvent.KEYCODE_A -> 65
        KeyEvent.KEYCODE_B -> 66
        KeyEvent.KEYCODE_C -> 67
        KeyEvent.KEYCODE_D -> 68
        KeyEvent.KEYCODE_E -> 69
        KeyEvent.KEYCODE_F -> 70
        KeyEvent.KEYCODE_G -> 71
        KeyEvent.KEYCODE_H -> 72
        KeyEvent.KEYCODE_I -> 73
        KeyEvent.KEYCODE_J -> 74
        KeyEvent.KEYCODE_K -> 75
        KeyEvent.KEYCODE_L -> 76
        KeyEvent.KEYCODE_M -> 77
        KeyEvent.KEYCODE_N -> 78
        KeyEvent.KEYCODE_O -> 79
        KeyEvent.KEYCODE_P -> 80
        KeyEvent.KEYCODE_Q -> 81
        KeyEvent.KEYCODE_R -> 82
        KeyEvent.KEYCODE_S -> 83
        KeyEvent.KEYCODE_T -> 84
        KeyEvent.KEYCODE_U -> 85
        KeyEvent.KEYCODE_V -> 86
        KeyEvent.KEYCODE_W -> 87
        KeyEvent.KEYCODE_X -> 88
        KeyEvent.KEYCODE_Y -> 89
        KeyEvent.KEYCODE_Z -> 90
        KeyEvent.KEYCODE_LEFT_BRACKET -> 91
        KeyEvent.KEYCODE_BACKSLASH -> 92
        KeyEvent.KEYCODE_RIGHT_BRACKET -> 93
        KeyEvent.KEYCODE_GRAVE -> 96
        KeyEvent.KEYCODE_ESCAPE -> 256
        KeyEvent.KEYCODE_BACK -> 256
        KeyEvent.KEYCODE_ENTER -> 257
        KeyEvent.KEYCODE_TAB -> 258
        KeyEvent.KEYCODE_DEL -> 259          // Backspace
        KeyEvent.KEYCODE_INSERT -> 260
        KeyEvent.KEYCODE_FORWARD_DEL -> 261  // Delete
        KeyEvent.KEYCODE_DPAD_RIGHT -> 262
        KeyEvent.KEYCODE_DPAD_LEFT -> 263
        KeyEvent.KEYCODE_DPAD_DOWN -> 264
        KeyEvent.KEYCODE_DPAD_UP -> 265
        KeyEvent.KEYCODE_PAGE_UP -> 266
        KeyEvent.KEYCODE_PAGE_DOWN -> 267
        KeyEvent.KEYCODE_MOVE_HOME -> 268
        KeyEvent.KEYCODE_HOME -> 268
        KeyEvent.KEYCODE_MOVE_END -> 269
        KeyEvent.KEYCODE_CAPS_LOCK -> 280
        KeyEvent.KEYCODE_SCROLL_LOCK -> 281
        KeyEvent.KEYCODE_NUM_LOCK -> 282
        KeyEvent.KEYCODE_SYSRQ -> 283
        KeyEvent.KEYCODE_BREAK -> 284
        KeyEvent.KEYCODE_F1 -> 290
        KeyEvent.KEYCODE_F2 -> 291
        KeyEvent.KEYCODE_F3 -> 292
        KeyEvent.KEYCODE_F4 -> 293
        KeyEvent.KEYCODE_F5 -> 294
        KeyEvent.KEYCODE_F6 -> 295
        KeyEvent.KEYCODE_F7 -> 296
        KeyEvent.KEYCODE_F8 -> 297
        KeyEvent.KEYCODE_F9 -> 298
        KeyEvent.KEYCODE_F10 -> 299
        KeyEvent.KEYCODE_F11 -> 300
        KeyEvent.KEYCODE_F12 -> 301
        KeyEvent.KEYCODE_NUMPAD_0 -> 320
        KeyEvent.KEYCODE_NUMPAD_1 -> 321
        KeyEvent.KEYCODE_NUMPAD_2 -> 322
        KeyEvent.KEYCODE_NUMPAD_3 -> 323
        KeyEvent.KEYCODE_NUMPAD_4 -> 324
        KeyEvent.KEYCODE_NUMPAD_5 -> 325
        KeyEvent.KEYCODE_NUMPAD_6 -> 326
        KeyEvent.KEYCODE_NUMPAD_7 -> 327
        KeyEvent.KEYCODE_NUMPAD_8 -> 328
        KeyEvent.KEYCODE_NUMPAD_9 -> 329
        KeyEvent.KEYCODE_NUMPAD_DOT -> 330
        KeyEvent.KEYCODE_NUMPAD_DIVIDE -> 331
        KeyEvent.KEYCODE_NUMPAD_MULTIPLY -> 332
        KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> 333
        KeyEvent.KEYCODE_PLUS -> 334
        KeyEvent.KEYCODE_NUMPAD_ADD -> 334
        KeyEvent.KEYCODE_NUMPAD_COMMA -> 44
        KeyEvent.KEYCODE_NUMPAD_ENTER -> 335
        KeyEvent.KEYCODE_NUMPAD_EQUALS -> 336
        KeyEvent.KEYCODE_SHIFT_LEFT -> 340
        KeyEvent.KEYCODE_CTRL_LEFT -> 341
        KeyEvent.KEYCODE_ALT_LEFT -> 342
        KeyEvent.KEYCODE_META_LEFT -> 343
        KeyEvent.KEYCODE_SHIFT_RIGHT -> 344
        KeyEvent.KEYCODE_CTRL_RIGHT -> 345
        KeyEvent.KEYCODE_ALT_RIGHT -> 346
        KeyEvent.KEYCODE_META_RIGHT -> 347
        KeyEvent.KEYCODE_MENU -> 348
        else -> null
    }

    private val ANDROID_KEY_CODES = listOf(
        KeyEvent.KEYCODE_SPACE,
        KeyEvent.KEYCODE_APOSTROPHE,
        KeyEvent.KEYCODE_COMMA,
        KeyEvent.KEYCODE_MINUS,
        KeyEvent.KEYCODE_PERIOD,
        KeyEvent.KEYCODE_SLASH,
        KeyEvent.KEYCODE_0,
        KeyEvent.KEYCODE_1,
        KeyEvent.KEYCODE_2,
        KeyEvent.KEYCODE_AT,
        KeyEvent.KEYCODE_3,
        KeyEvent.KEYCODE_POUND,
        KeyEvent.KEYCODE_4,
        KeyEvent.KEYCODE_5,
        KeyEvent.KEYCODE_6,
        KeyEvent.KEYCODE_7,
        KeyEvent.KEYCODE_8,
        KeyEvent.KEYCODE_9,
        KeyEvent.KEYCODE_SEMICOLON,
        KeyEvent.KEYCODE_EQUALS,
        KeyEvent.KEYCODE_A,
        KeyEvent.KEYCODE_B,
        KeyEvent.KEYCODE_C,
        KeyEvent.KEYCODE_D,
        KeyEvent.KEYCODE_E,
        KeyEvent.KEYCODE_F,
        KeyEvent.KEYCODE_G,
        KeyEvent.KEYCODE_H,
        KeyEvent.KEYCODE_I,
        KeyEvent.KEYCODE_J,
        KeyEvent.KEYCODE_K,
        KeyEvent.KEYCODE_L,
        KeyEvent.KEYCODE_M,
        KeyEvent.KEYCODE_N,
        KeyEvent.KEYCODE_O,
        KeyEvent.KEYCODE_P,
        KeyEvent.KEYCODE_Q,
        KeyEvent.KEYCODE_R,
        KeyEvent.KEYCODE_S,
        KeyEvent.KEYCODE_T,
        KeyEvent.KEYCODE_U,
        KeyEvent.KEYCODE_V,
        KeyEvent.KEYCODE_W,
        KeyEvent.KEYCODE_X,
        KeyEvent.KEYCODE_Y,
        KeyEvent.KEYCODE_Z,
        KeyEvent.KEYCODE_LEFT_BRACKET,
        KeyEvent.KEYCODE_BACKSLASH,
        KeyEvent.KEYCODE_RIGHT_BRACKET,
        KeyEvent.KEYCODE_GRAVE,
        KeyEvent.KEYCODE_ESCAPE,
        KeyEvent.KEYCODE_BACK,
        KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_TAB,
        KeyEvent.KEYCODE_DEL,
        KeyEvent.KEYCODE_INSERT,
        KeyEvent.KEYCODE_FORWARD_DEL,
        KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_UP,
        KeyEvent.KEYCODE_PAGE_UP,
        KeyEvent.KEYCODE_PAGE_DOWN,
        KeyEvent.KEYCODE_MOVE_HOME,
        KeyEvent.KEYCODE_HOME,
        KeyEvent.KEYCODE_MOVE_END,
        KeyEvent.KEYCODE_CAPS_LOCK,
        KeyEvent.KEYCODE_SCROLL_LOCK,
        KeyEvent.KEYCODE_NUM_LOCK,
        KeyEvent.KEYCODE_SYSRQ,
        KeyEvent.KEYCODE_BREAK,
        KeyEvent.KEYCODE_F1,
        KeyEvent.KEYCODE_F2,
        KeyEvent.KEYCODE_F3,
        KeyEvent.KEYCODE_F4,
        KeyEvent.KEYCODE_F5,
        KeyEvent.KEYCODE_F6,
        KeyEvent.KEYCODE_F7,
        KeyEvent.KEYCODE_F8,
        KeyEvent.KEYCODE_F9,
        KeyEvent.KEYCODE_F10,
        KeyEvent.KEYCODE_F11,
        KeyEvent.KEYCODE_F12,
        KeyEvent.KEYCODE_NUMPAD_0,
        KeyEvent.KEYCODE_NUMPAD_1,
        KeyEvent.KEYCODE_NUMPAD_2,
        KeyEvent.KEYCODE_NUMPAD_3,
        KeyEvent.KEYCODE_NUMPAD_4,
        KeyEvent.KEYCODE_NUMPAD_5,
        KeyEvent.KEYCODE_NUMPAD_6,
        KeyEvent.KEYCODE_NUMPAD_7,
        KeyEvent.KEYCODE_NUMPAD_8,
        KeyEvent.KEYCODE_NUMPAD_9,
        KeyEvent.KEYCODE_NUMPAD_DOT,
        KeyEvent.KEYCODE_NUMPAD_DIVIDE,
        KeyEvent.KEYCODE_NUMPAD_MULTIPLY,
        KeyEvent.KEYCODE_NUMPAD_SUBTRACT,
        KeyEvent.KEYCODE_PLUS,
        KeyEvent.KEYCODE_NUMPAD_ADD,
        KeyEvent.KEYCODE_NUMPAD_COMMA,
        KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_NUMPAD_EQUALS,
        KeyEvent.KEYCODE_SHIFT_LEFT,
        KeyEvent.KEYCODE_CTRL_LEFT,
        KeyEvent.KEYCODE_ALT_LEFT,
        KeyEvent.KEYCODE_META_LEFT,
        KeyEvent.KEYCODE_SHIFT_RIGHT,
        KeyEvent.KEYCODE_CTRL_RIGHT,
        KeyEvent.KEYCODE_ALT_RIGHT,
        KeyEvent.KEYCODE_META_RIGHT,
        KeyEvent.KEYCODE_MENU,
    )

    /**
     * Convert a GLFW keycode to the Android keycode expected by SDL's Android backend.
     * Preferred aliases match the reference SDL input bridge; all other keys reuse the
     * forward mapping above instead of maintaining a second numeric table.
     */
    @JvmStatic
    fun mapGlfwKeyToAndroid(glfwKeyCode: Int): Int {
        val preferred = when (glfwKeyCode) {
            256 -> KeyEvent.KEYCODE_ESCAPE
            268 -> KeyEvent.KEYCODE_MOVE_HOME
            269 -> KeyEvent.KEYCODE_MOVE_END
            261 -> KeyEvent.KEYCODE_FORWARD_DEL
            330 -> KeyEvent.KEYCODE_NUMPAD_DOT
            334 -> KeyEvent.KEYCODE_NUMPAD_ADD
            335 -> KeyEvent.KEYCODE_NUMPAD_ENTER
            336 -> KeyEvent.KEYCODE_NUMPAD_EQUALS
            343 -> KeyEvent.KEYCODE_META_LEFT
            347 -> KeyEvent.KEYCODE_META_RIGHT
            348 -> KeyEvent.KEYCODE_MENU
            else -> null
        }
        if (preferred != null) return preferred
        return ANDROID_KEY_CODES.firstOrNull { mapAndroidKeyToGlfw(it) == glfwKeyCode }
            ?: KeyEvent.KEYCODE_UNKNOWN
    }

    fun mapGamepadButtonIndex(keyCode: Int): Int? = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> GLFW_GAMEPAD_BUTTON_A
        KeyEvent.KEYCODE_BUTTON_B -> GLFW_GAMEPAD_BUTTON_B
        KeyEvent.KEYCODE_BUTTON_X -> GLFW_GAMEPAD_BUTTON_X
        KeyEvent.KEYCODE_BUTTON_Y -> GLFW_GAMEPAD_BUTTON_Y
        KeyEvent.KEYCODE_BUTTON_L1 -> GLFW_GAMEPAD_BUTTON_LEFT_BUMPER
        KeyEvent.KEYCODE_BUTTON_R1 -> GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER
        KeyEvent.KEYCODE_BUTTON_SELECT -> GLFW_GAMEPAD_BUTTON_BACK
        KeyEvent.KEYCODE_BUTTON_START -> GLFW_GAMEPAD_BUTTON_START
        KeyEvent.KEYCODE_BUTTON_MODE -> GLFW_GAMEPAD_BUTTON_GUIDE
        KeyEvent.KEYCODE_BUTTON_THUMBL -> GLFW_GAMEPAD_BUTTON_LEFT_THUMB
        KeyEvent.KEYCODE_BUTTON_THUMBR -> GLFW_GAMEPAD_BUTTON_RIGHT_THUMB
        KeyEvent.KEYCODE_DPAD_UP -> GLFW_GAMEPAD_BUTTON_DPAD_UP
        KeyEvent.KEYCODE_DPAD_RIGHT -> GLFW_GAMEPAD_BUTTON_DPAD_RIGHT
        KeyEvent.KEYCODE_DPAD_DOWN -> GLFW_GAMEPAD_BUTTON_DPAD_DOWN
        KeyEvent.KEYCODE_DPAD_LEFT -> GLFW_GAMEPAD_BUTTON_DPAD_LEFT
        else -> null
    }

    fun applyDeadzone(value: Float, deadzone: Float = 0.12f): Float =
        if (abs(value) < deadzone) 0f else value.coerceIn(-1f, 1f)
}
