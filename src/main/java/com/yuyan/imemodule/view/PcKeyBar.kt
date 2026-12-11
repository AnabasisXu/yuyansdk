package com.yuyan.imemodule.view

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.yuyan.imemodule.data.theme.Theme
import com.yuyan.imemodule.data.theme.ThemeManager
import com.yuyan.imemodule.manager.InputModeSwitcher
import com.yuyan.imemodule.manager.ModifierLatch
import com.yuyan.imemodule.prefs.PcKeyBarStore

/**
 * 键盘上方的 PC 键栏：一排可横向滚动的预设按键和自定义短语。
 * 只负责展示与回调，所有编辑都在设置页完成。
 */
class PcKeyBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : HorizontalScrollView(context, attrs, defStyleAttr) {

    var onItemClick: ((PcKeyBarStore.Item) -> Unit)? = null

    private val row = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    private val chips = mutableListOf<TextView>()
    private var items: List<PcKeyBarStore.Item> = emptyList()
    private var currentTheme: Theme? = null
    private var lastChineseMode: Boolean? = null

    /** 中文模式下 Ctrl、Alt 这两个独立修饰键发送不了，直接不显示。 */
    private fun visibleItems(): List<PcKeyBarStore.Item> = items.filterNot { item ->
        InputModeSwitcher.isChinese && item.kind == PcKeyBarStore.Kind.PRESET &&
            (item.value == InputModeSwitcher.USER_KEYCODE_CTRL.toString() ||
                item.value == InputModeSwitcher.USER_KEYCODE_ALT.toString() ||
                item.value == InputModeSwitcher.USER_KEYCODE_SHIFT.toString())
    }

    init {
        isHorizontalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        isFillViewport = false
        clipToPadding = false
        addView(row, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    /** 从存储重新读取列表并重建所有按键。 */
    fun reload() {
        items = PcKeyBarStore.load(context)
        rebuild()
    }

    /** 只刷新 Ctrl / Alt 的激活标记，不重建列表。 */
    fun refreshModifiers() {
        if (InputModeSwitcher.isChinese != lastChineseMode) {
            rebuild()
            return
        }
        visibleItems().forEachIndexed { index, item ->
            chips.getOrNull(index)?.text = displayText(item)
        }
    }

    fun updateTheme(theme: Theme) {
        currentTheme = theme
        background = ColorDrawable(theme.barColor)
        items.forEachIndexed { index, item ->
            chips.getOrNull(index)?.let { styleChip(it, item, theme) }
        }
    }

    private fun rebuild() {
        lastChineseMode = InputModeSwitcher.isChinese
        row.removeAllViews()
        chips.clear()
        visibleItems().forEach { item ->
            val chip = TextView(context).apply {
                setSingleLine(true)
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                setPadding(dp(10), 0, dp(10), 0)
                minWidth = dp(36)
                maxWidth = dp(140)
                maxLines = 1
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.DEFAULT
                isClickable = true
                text = displayText(item)
                setOnClickListener { onItemClick?.invoke(item) }
            }
            row.addView(chip, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.MATCH_PARENT
            ).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
            chips.add(chip)
            currentTheme?.let { styleChip(chip, item, it) }
        }
    }

    private fun styleChip(chip: TextView, item: PcKeyBarStore.Item, theme: Theme) {
        chip.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = ThemeManager.prefs.keyRadius.getValue().toFloat()
            setColor(
                if (item.kind == PcKeyBarStore.Kind.PRESET) theme.functionKeyBackgroundColor
                else theme.keyBackgroundColor
            )
        }
        chip.setTextColor(theme.keyTextColor)
    }

    private fun displayText(item: PcKeyBarStore.Item): String {
        if (item.kind != PcKeyBarStore.Kind.PRESET) return item.label
        return item.label + when (item.value) {
            InputModeSwitcher.USER_KEYCODE_CTRL.toString() -> ModifierLatch.shared.marker(ModifierLatch.Modifier.CTRL)
            InputModeSwitcher.USER_KEYCODE_ALT.toString() -> ModifierLatch.shared.marker(ModifierLatch.Modifier.ALT)
            InputModeSwitcher.USER_KEYCODE_SHIFT.toString() -> ModifierLatch.shared.marker(ModifierLatch.Modifier.SHIFT)
            else -> ""
        }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()
}
