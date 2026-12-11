package com.yuyan.inputmethod

import android.content.Context

/**
 * 常用语显示顺序。
 *
 * Rime 原生没有排序接口，常用语的真实顺序由引擎返回；这里在 Kotlin 层额外
 * 记录用户手动排序（置顶/上移/下移），只在展示层生效。以内容字符串为键，
 * 存 SharedPreferences。
 */
object PhraseOrder {
    private const val PREFS = "phrase_order"
    private const val KEY_ORDER = "order"
    private const val SEP = "\n"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun stored(ctx: Context): List<String> {
        val raw = prefs(ctx).getString(KEY_ORDER, "") ?: ""
        return if (raw.isBlank()) emptyList() else raw.split(SEP)
    }

    /** 按已存顺序排列 contents；记录过但已删除的跳过，新增的追加在尾部。 */
    fun displayedOrder(ctx: Context, contents: List<String>): List<String> {
        val order = stored(ctx)
        if (order.isEmpty()) return contents
        val rest = contents.toMutableList()
        val result = ArrayList<String>(contents.size)
        for (c in order) {
            if (rest.remove(c)) result.add(c)
        }
        result.addAll(rest)
        return result
    }

    private fun save(ctx: Context, order: List<String>) {
        prefs(ctx).edit().putString(KEY_ORDER, order.joinToString(SEP)).apply()
    }

    fun moveToTop(ctx: Context, displayed: List<String>, content: String) {
        val order = ArrayList(displayed)
        if (order.remove(content)) {
            order.add(0, content)
            save(ctx, order)
        }
    }

    fun moveUp(ctx: Context, displayed: List<String>, content: String) {
        val order = ArrayList(displayed)
        val i = order.indexOf(content)
        if (i > 0) {
            order.removeAt(i)
            order.add(i - 1, content)
            save(ctx, order)
        }
    }

    fun moveDown(ctx: Context, displayed: List<String>, content: String) {
        val order = ArrayList(displayed)
        val i = order.indexOf(content)
        if (i in 0 until order.size - 1) {
            order.removeAt(i)
            order.add(i + 1, content)
            save(ctx, order)
        }
    }

    /** 条目被删除时同步移除顺序记录。 */
    fun remove(ctx: Context, content: String) {
        val order = ArrayList(stored(ctx))
        if (order.remove(content)) save(ctx, order)
    }
}