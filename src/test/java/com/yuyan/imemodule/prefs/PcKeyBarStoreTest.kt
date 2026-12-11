package com.yuyan.imemodule.prefs

import android.view.KeyEvent
import com.yuyan.imemodule.prefs.PcKeyBarStore.Item
import com.yuyan.imemodule.prefs.PcKeyBarStore.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PcKeyBarStoreTest {

    @Test
    fun `defaults round trip through encode and decode`() {
        val defaults = PcKeyBarStore.defaults()

        assertEquals(defaults, PcKeyBarStore.decode(PcKeyBarStore.encode(defaults)))
    }

    @Test
    fun `decoded default presets keep their order and codes`() {
        val items = PcKeyBarStore.decode(PcKeyBarStore.encode(PcKeyBarStore.defaults()))

        assertEquals(9, items.size)
        assertEquals(Item(Kind.PRESET, "Ctrl", "-25"), items[0])
        assertEquals(Item(Kind.PRESET, "Shift", "-29"), items[2])
        assertEquals(Item(Kind.PRESET, "▼", "20"), items[8])
        assertTrue(items.all { it.kind == Kind.PRESET })
    }

    @Test
    fun `phrase with tab newline backslash and cr survives round trip`() {
        val phrase = Item(Kind.PHRASE, "a\tb\nc\\d\re", "x\ty\nz\\w\rv")

        val decoded = PcKeyBarStore.decode(PcKeyBarStore.encode(listOf(phrase)))

        assertEquals(listOf(phrase), decoded)
    }

    @Test
    fun `malformed lines are skipped`() {
        val raw = listOf(
            "PRESET\tCtrl\t-25",
            "broken line",
            "UNKNOWN\tX\t1",
            "PHRASE\tonly-two",
            "PHRASE\tHi\tHello",
            "PRESET\tAlt\t-26\textra"
        ).joinToString("\n")

        assertEquals(
            listOf(Item(Kind.PRESET, "Ctrl", "-25"), Item(Kind.PHRASE, "Hi", "Hello")),
            PcKeyBarStore.decode(raw)
        )
    }

    @Test
    fun `move down swaps neighbors`() {
        val items = listOf(
            Item(Kind.PRESET, "a", "1"),
            Item(Kind.PRESET, "b", "2"),
            Item(Kind.PRESET, "c", "3")
        )

        assertEquals(
            listOf(items[1], items[0], items[2]),
            PcKeyBarStore.move(items, 0, 1)
        )
        assertEquals(
            listOf(items[0], items[2], items[1]),
            PcKeyBarStore.move(items, 1, 1)
        )
    }

    @Test
    fun `move up swaps neighbors`() {
        val items = listOf(
            Item(Kind.PHRASE, "a", "1"),
            Item(Kind.PHRASE, "b", "2")
        )

        assertEquals(listOf(items[1], items[0]), PcKeyBarStore.move(items, 1, -1))
    }

    @Test
    fun `move out of bounds leaves the list untouched`() {
        val items = listOf(Item(Kind.PRESET, "a", "1"), Item(Kind.PRESET, "b", "2"))

        assertEquals(items, PcKeyBarStore.move(items, 0, -1))
        assertEquals(items, PcKeyBarStore.move(items, 1, 1))
        assertEquals(items, PcKeyBarStore.move(items, -1, 1))
        assertEquals(items, PcKeyBarStore.move(items, 2, -1))
        assertEquals(items, PcKeyBarStore.move(items, 0, 0))
    }

    @Test
    fun `empty raw decodes to empty list`() {
        assertTrue(PcKeyBarStore.decode("").isEmpty())
    }

    @Test
    fun `combo item round trips with auto label`() {
        val item = PcKeyBarStore.comboItem(
            ctrl = true, alt = true, shift = false, keyCode = KeyEvent.KEYCODE_O
        )

        assertEquals(Item(Kind.COMBO, "Ctrl+Alt+O", "ca|${KeyEvent.KEYCODE_O}"), item)
        assertEquals(item, PcKeyBarStore.decode(PcKeyBarStore.encode(listOf(item))).single())
    }

    @Test
    fun `combo labels cover letters and function keys`() {
        assertEquals("Alt+F5", PcKeyBarStore.comboLabel(false, true, false, KeyEvent.KEYCODE_F5))
        assertEquals("Ctrl+↑", PcKeyBarStore.comboLabel(true, false, false, KeyEvent.KEYCODE_DPAD_UP))
        assertEquals("Shift+Space", PcKeyBarStore.comboLabel(false, false, true, KeyEvent.KEYCODE_SPACE))
    }

    @Test
    fun `invalid combo values are dropped on decode`() {
        val raw = listOf(
            "COMBO\tAlt+O\ta|${KeyEvent.KEYCODE_O}",
            "COMBO\tBad flags\tx|${KeyEvent.KEYCODE_O}",
            "COMBO\tBad code\ta|999999",
            "COMBO\tToo many\taa|${KeyEvent.KEYCODE_O}",
            "COMBO\tExtra field\ta|${KeyEvent.KEYCODE_O}|x"
        ).joinToString("\n")

        assertEquals(
            listOf(Item(Kind.COMBO, "Alt+O", "a|${KeyEvent.KEYCODE_O}")),
            PcKeyBarStore.decode(raw)
        )
    }

    @Test
    fun `single characters map to keycodes`() {
        assertEquals(KeyEvent.KEYCODE_O, PcKeyBarStore.keyCodeFor('o'))
        assertEquals(KeyEvent.KEYCODE_O, PcKeyBarStore.keyCodeFor('O'))
        assertEquals(KeyEvent.KEYCODE_0, PcKeyBarStore.keyCodeFor('0'))
        assertEquals(KeyEvent.KEYCODE_COMMA, PcKeyBarStore.keyCodeFor(','))
        assertNull(PcKeyBarStore.keyCodeFor('中'))
    }

    @Test
    fun `every offered function key has a label`() {
        assertTrue(PcKeyBarStore.functionKeys().all { PcKeyBarStore.keyLabel(it) != null })
    }

    @Test
    fun `curated keys start with shift ctrl and alt`() {
        val curated = PcKeyBarStore.curatedKeys()

        assertEquals(listOf("Shift", "Ctrl", "Alt"), curated.take(3).map { it.first })
        assertEquals("-29", curated.first().second)
        assertTrue(curated.any { it.first == "Enter" })
    }

    @Test
    fun `all keys cover letters function keys and media keys`() {
        val keys = PcKeyBarStore.allKeys()
        val byCode = keys.toMap()

        assertTrue(keys.size > 100)
        assertEquals("A", byCode[KeyEvent.KEYCODE_A])
        assertEquals("F5", byCode[KeyEvent.KEYCODE_F5])
        assertEquals("MEDIA PLAY", byCode[KeyEvent.KEYCODE_MEDIA_PLAY])
        assertEquals(keys.map { it.first }, keys.map { it.first }.sorted())
        assertEquals(keys.size, keys.map { it.first }.toSet().size)
    }
}
