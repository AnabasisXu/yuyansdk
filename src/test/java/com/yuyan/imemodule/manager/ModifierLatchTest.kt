package com.yuyan.imemodule.manager

import com.yuyan.imemodule.manager.ModifierLatch.Mode
import com.yuyan.imemodule.manager.ModifierLatch.Modifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModifierLatchTest {

    private val ctrl = Modifier.CTRL
    private val alt = Modifier.ALT

    @Test
    fun `starts with both modifiers off`() {
        val latch = ModifierLatch()

        assertEquals(Mode.OFF, latch.mode(ctrl))
        assertEquals(Mode.OFF, latch.mode(alt))
        assertFalse(latch.anyActive())
    }

    @Test
    fun `one tap arms and one letter consumes it`() {
        val latch = ModifierLatch()

        assertEquals(Mode.ARMED, latch.onTap(ctrl, 0))
        assertTrue(latch.ctrlActive())

        latch.consume()

        assertEquals(Mode.OFF, latch.mode(ctrl))
        assertFalse(latch.ctrlActive())
    }

    @Test
    fun `second tap within window locks until tapped again`() {
        val latch = ModifierLatch(lockWindowMs = 400)

        latch.onTap(ctrl, 1_000)
        assertEquals(Mode.LOCKED, latch.onTap(ctrl, 1_200))

        latch.consume()
        assertEquals(Mode.LOCKED, latch.mode(ctrl))
        assertTrue(latch.ctrlActive())

        assertEquals(Mode.OFF, latch.onTap(ctrl, 9_000))
    }

    @Test
    fun `second tap after the window turns it off`() {
        val latch = ModifierLatch(lockWindowMs = 400)

        latch.onTap(ctrl, 1_000)

        assertEquals(Mode.OFF, latch.onTap(ctrl, 1_401))
        assertFalse(latch.anyActive())
    }

    @Test
    fun `ctrl and alt are independent`() {
        val latch = ModifierLatch()

        latch.onTap(ctrl, 0)
        latch.onTap(alt, 10)

        latch.consume()

        assertEquals(Mode.OFF, latch.mode(ctrl))
        assertEquals(Mode.OFF, latch.mode(alt))

        latch.onTap(alt, 20)
        assertFalse(latch.ctrlActive())
        assertTrue(latch.altActive())
    }

    @Test
    fun `reset clears armed and locked`() {
        val latch = ModifierLatch()

        latch.onTap(ctrl, 0)
        latch.onTap(ctrl, 100)
        latch.onTap(alt, 200)

        latch.reset()

        assertFalse(latch.anyActive())
    }

    @Test
    fun `marker shows armed and locked states`() {
        val latch = ModifierLatch()

        assertEquals("", latch.marker(ctrl))

        latch.onTap(ctrl, 0)
        assertEquals("·", latch.marker(ctrl))

        latch.onTap(ctrl, 100)
        assertEquals("●", latch.marker(ctrl))
    }
}
