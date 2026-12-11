package com.yuyan.imemodule.ui.fragment

import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.fragment.app.Fragment
import com.yuyan.imemodule.data.menuSkbFunsPreset
import com.yuyan.imemodule.manager.SkbMenuOrderManager

/**
 * 工具启动栏的条目增删页。顺序在键盘工具启动栏里长按拖拽调整。
 */
class SkbMenuSettingFragment : Fragment() {

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        val root = ScrollView(ctx).apply { isFillViewport = true }
        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(16))
        }
        root.addView(column, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))
        menuSkbFunsPreset.values.forEach { item ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(TextView(ctx).apply {
                text = item.funName
                setPadding(0, dp(14), dp(8), dp(14))
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(SwitchCompat(ctx).apply {
                isChecked = SkbMenuOrderManager.isInSettingMenu(item.skbMenuMode)
                setOnCheckedChangeListener { _, checked ->
                    if (checked) SkbMenuOrderManager.addSettingMenu(item.skbMenuMode)
                    else SkbMenuOrderManager.removeSettingMenu(item.skbMenuMode)
                }
            })
            column.addView(row, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        }
        return root
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density + 0.5f).toInt()
}
