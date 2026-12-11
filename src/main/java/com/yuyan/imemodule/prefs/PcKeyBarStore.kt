package com.yuyan.imemodule.prefs

import android.content.Context
import android.view.KeyEvent
import androidx.preference.PreferenceManager

/**
 * PC 键栏的数据存储：一组有序的预设按键与自定义短语。
 *
 * 编码为按行文本，方便直接放进 SharedPreferences，纯 Kotlin 实现便于单测。
 */
object PcKeyBarStore {
    enum class Kind { PRESET, PHRASE, COMBO }

    data class Item(val kind: Kind, val label: String, val value: String)

    private const val PREFS_KEY = "pc_key_bar_items"
    private const val SEPARATOR = '\t'

    // 预设键的键码：Ctrl/Alt/Esc/Tab 为 InputModeSwitcher 的用户键码，方向键为 KeyEvent 键码。
    private const val CODE_CTRL = -25
    private const val CODE_ALT = -26
    private const val CODE_ESC = -27
    private const val CODE_TAB = -28
    private const val CODE_SHIFT = -29
    private const val CODE_LEFT = 21
    private const val CODE_RIGHT = 22
    private const val CODE_UP = 19
    private const val CODE_DOWN = 20

    /** 默认的预设键列表，也是预设键的唯一来源。 */
    fun defaults(): List<Item> = listOf(
        Item(Kind.PRESET, "Ctrl", CODE_CTRL.toString()),
        Item(Kind.PRESET, "Alt", CODE_ALT.toString()),
        Item(Kind.PRESET, "Shift", CODE_SHIFT.toString()),
        Item(Kind.PRESET, "Esc", CODE_ESC.toString()),
        Item(Kind.PRESET, "Tab", CODE_TAB.toString()),
        Item(Kind.PRESET, "◀", CODE_LEFT.toString()),
        Item(Kind.PRESET, "▶", CODE_RIGHT.toString()),
        Item(Kind.PRESET, "▲", CODE_UP.toString()),
        Item(Kind.PRESET, "▼", CODE_DOWN.toString())
    )

    /**
     * 组合键：修饰键 + 一个主键。[value] 编码为 `修饰键标记|键码`，标记按 c、a、s 顺序拼接。
     */
    data class Combo(val ctrl: Boolean, val alt: Boolean, val shift: Boolean, val keyCode: Int)

    fun comboItem(ctrl: Boolean, alt: Boolean, shift: Boolean, keyCode: Int): Item =
        Item(Kind.COMBO, comboLabel(ctrl, alt, shift, keyCode), encodeCombo(Combo(ctrl, alt, shift, keyCode)))

    fun comboLabel(ctrl: Boolean, alt: Boolean, shift: Boolean, keyCode: Int): String = buildString {
        if (ctrl) append("Ctrl+")
        if (alt) append("Alt+")
        if (shift) append("Shift+")
        append(keyLabel(keyCode))
    }

    fun encodeCombo(combo: Combo): String = buildString {
        if (combo.ctrl) append('c')
        if (combo.alt) append('a')
        if (combo.shift) append('s')
        append('|')
        append(combo.keyCode)
    }

    fun decodeCombo(value: String): Combo? {
        val parts = value.split('|')
        if (parts.size != 2) return null
        val flags = parts[0]
        if (flags.any { it != 'c' && it != 'a' && it != 's' }) return null
        if (flags.toSet().size != flags.length) return null
        val keyCode = parts[1].toIntOrNull() ?: return null
        if (keyLabel(keyCode) == null) return null
        return Combo('c' in flags, 'a' in flags, 's' in flags, keyCode)
    }

    /** 添加按键弹窗里的常用键，值为键栏存储的 value。 */
    fun curatedKeys(): List<Pair<String, String>> = listOf(
        "Shift" to CODE_SHIFT.toString(),
        "Ctrl" to CODE_CTRL.toString(),
        "Alt" to CODE_ALT.toString(),
        "Esc" to CODE_ESC.toString(),
        "Tab" to CODE_TAB.toString(),
        "Enter" to KeyEvent.KEYCODE_ENTER.toString(),
        "Del" to KeyEvent.KEYCODE_DEL.toString(),
        "Space" to KeyEvent.KEYCODE_SPACE.toString(),
        "Home" to KeyEvent.KEYCODE_MOVE_HOME.toString(),
        "End" to KeyEvent.KEYCODE_MOVE_END.toString(),
        "PgUp" to KeyEvent.KEYCODE_PAGE_UP.toString(),
        "PgDn" to KeyEvent.KEYCODE_PAGE_DOWN.toString(),
        "←" to KeyEvent.KEYCODE_DPAD_LEFT.toString(),
        "→" to KeyEvent.KEYCODE_DPAD_RIGHT.toString(),
        "↑" to KeyEvent.KEYCODE_DPAD_UP.toString(),
        "↓" to KeyEvent.KEYCODE_DPAD_DOWN.toString()
    )

    /** 全部可添加的按键：键码与显示名，按键码排序。 */
    fun allKeys(): List<Pair<Int, String>> =
        KeyEvent::class.java.fields
            .filter { it.name.startsWith("KEYCODE_") }
            .mapNotNull { field ->
                runCatching { field.getInt(null) }.getOrNull()?.let { it to field.name }
            }
            .distinctBy { it.first }
            .map { (code, name) -> code to (keyLabel(code) ?: name.removePrefix("KEYCODE_").replace('_', ' ')) }
            .sortedBy { it.first }

    /** 组合键可选的功能键（单字符之外的键），与 [keyLabel] 支持的名称一致。 */
    fun functionKeys(): List<Int> = listOf(
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_SPACE,
        KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_FORWARD_DEL,
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
        KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.KEYCODE_MOVE_END, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN
    ) + (KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12).toList()

    /** 单字符 → Android 键码；不支持时返回 null。 */
    fun keyCodeFor(char: Char): Int? = when (char) {
        in 'a'..'z' -> KeyEvent.KEYCODE_A + (char - 'a')
        in 'A'..'Z' -> KeyEvent.KEYCODE_A + (char - 'A')
        in '0'..'9' -> KeyEvent.KEYCODE_0 + (char - '0')
        ' ' -> KeyEvent.KEYCODE_SPACE
        ',' -> KeyEvent.KEYCODE_COMMA
        '.' -> KeyEvent.KEYCODE_PERIOD
        '/' -> KeyEvent.KEYCODE_SLASH
        ';' -> KeyEvent.KEYCODE_SEMICOLON
        '\'' -> KeyEvent.KEYCODE_APOSTROPHE
        '-' -> KeyEvent.KEYCODE_MINUS
        '=' -> KeyEvent.KEYCODE_EQUALS
        '[' -> KeyEvent.KEYCODE_LEFT_BRACKET
        ']' -> KeyEvent.KEYCODE_RIGHT_BRACKET
        '\\' -> KeyEvent.KEYCODE_BACKSLASH
        '`' -> KeyEvent.KEYCODE_GRAVE
        else -> null
    }

    /** 组合键主键的可读名称；不在支持范围内返回 null。 */
    fun keyLabel(keyCode: Int): String? = when (keyCode) {
        in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> ('A' + (keyCode - KeyEvent.KEYCODE_A)).toString()
        in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> ('0' + (keyCode - KeyEvent.KEYCODE_0)).toString()
        KeyEvent.KEYCODE_SPACE -> "Space"
        KeyEvent.KEYCODE_COMMA -> ","
        KeyEvent.KEYCODE_PERIOD -> "."
        KeyEvent.KEYCODE_SLASH -> "/"
        KeyEvent.KEYCODE_SEMICOLON -> ";"
        KeyEvent.KEYCODE_APOSTROPHE -> "'"
        KeyEvent.KEYCODE_MINUS -> "-"
        KeyEvent.KEYCODE_EQUALS -> "="
        KeyEvent.KEYCODE_LEFT_BRACKET -> "["
        KeyEvent.KEYCODE_RIGHT_BRACKET -> "]"
        KeyEvent.KEYCODE_BACKSLASH -> "\\"
        KeyEvent.KEYCODE_GRAVE -> "`"
        KeyEvent.KEYCODE_ENTER -> "Enter"
        KeyEvent.KEYCODE_ESCAPE -> "Esc"
        KeyEvent.KEYCODE_TAB -> "Tab"
        KeyEvent.KEYCODE_DEL -> "Del"
        KeyEvent.KEYCODE_FORWARD_DEL -> "ForwardDel"
        KeyEvent.KEYCODE_DPAD_UP -> "↑"
        KeyEvent.KEYCODE_DPAD_DOWN -> "↓"
        KeyEvent.KEYCODE_DPAD_LEFT -> "←"
        KeyEvent.KEYCODE_DPAD_RIGHT -> "→"
        KeyEvent.KEYCODE_MOVE_HOME -> "Home"
        KeyEvent.KEYCODE_MOVE_END -> "End"
        KeyEvent.KEYCODE_PAGE_UP -> "PgUp"
        KeyEvent.KEYCODE_PAGE_DOWN -> "PgDn"
        in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12 -> "F" + (keyCode - KeyEvent.KEYCODE_F1 + 1)
        else -> null
    }

    fun encode(items: List<Item>): String = items.joinToString("\n") { item ->
        item.kind.name + SEPARATOR + escape(item.label) + SEPARATOR + escape(item.value)
    }

    fun decode(raw: String): List<Item> {
        if (raw.isEmpty()) return emptyList()
        return raw.split('\n').mapNotNull { line ->
            val parts = line.split(SEPARATOR)
            if (parts.size != 3) return@mapNotNull null
            val kind = runCatching { Kind.valueOf(parts[0]) }.getOrNull() ?: return@mapNotNull null
            val item = Item(kind, unescape(parts[1]), unescape(parts[2]))
            if (kind == Kind.COMBO && decodeCombo(item.value) == null) return@mapNotNull null
            item
        }
    }

    fun load(context: Context): List<Item> {
        val raw = PreferenceManager.getDefaultSharedPreferences(context).getString(PREFS_KEY, null)
            ?: return defaults()
        return decode(raw)
    }

    fun save(context: Context, items: List<Item>) {
        PreferenceManager.getDefaultSharedPreferences(context)
            .edit()
            .putString(PREFS_KEY, encode(items))
            .apply()
    }

    /** 把 [index] 处的项移动 [delta] 位，越界时原样返回。 */
    fun move(items: List<Item>, index: Int, delta: Int): List<Item> {
        val target = index + delta
        if (index !in items.indices || target !in items.indices) return items
        val result = items.toMutableList()
        val item = result.removeAt(index)
        result.add(target, item)
        return result
    }

    private fun escape(text: String): String = buildString(text.length) {
        for (c in text) {
            when (c) {
                '\\' -> append("\\\\")
                '\t' -> append("\\t")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> append(c)
            }
        }
    }

    private fun unescape(text: String): String = buildString(text.length) {
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\\' && i + 1 < text.length) {
                when (val next = text[i + 1]) {
                    '\\' -> append('\\')
                    't' -> append('\t')
                    'n' -> append('\n')
                    'r' -> append('\r')
                    else -> {
                        append('\\')
                        append(next)
                    }
                }
                i += 2
            } else {
                append(c)
                i++
            }
        }
    }
}
