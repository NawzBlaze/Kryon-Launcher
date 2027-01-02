package com.kryon.launcher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.lang.reflect.Modifier

/** The native SDL library resolves this method on GameActivity's runtime class. */
class GameActivitySdlBridgeContractTest {

    @Test
    fun `GameActivity exposes the seven argument SDL message box instance method`() {
        val activityClass = Class.forName(
            "com.kryon.launcher.GameActivity",
            false,
            this::class.java.classLoader
        )
        val method = activityClass.getDeclaredMethod(
            "messageboxShowMessageBox",
            Int::class.javaPrimitiveType,
            String::class.java,
            String::class.java,
            IntArray::class.java,
            IntArray::class.java,
            Array<String>::class.java,
            IntArray::class.java
        )

        assertEquals(Int::class.javaPrimitiveType, method.returnType)
        assertFalse(Modifier.isStatic(method.modifiers))
    }
}
