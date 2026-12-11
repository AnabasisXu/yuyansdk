package com.yuyan.imemodule.utils

/**
 * 中文模式下硬件键盘标点映射：英文标点转对应中文标点。
 * 只收无歧义的常用标点；分号、撇号在双拼里是分隔符，走 Rime，不在此列。
 */
object CnPunctuation {
    private val map = mapOf(
        '.' to '。',
        ',' to '，',
        '?' to '？',
        '!' to '！',
        ':' to '：',
    )

    /** 命中则返回中文标点，否则 null。 */
    fun convert(ch: Char): Char? = map[ch]
}
