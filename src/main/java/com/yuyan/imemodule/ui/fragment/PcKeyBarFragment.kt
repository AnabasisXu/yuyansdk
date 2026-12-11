package com.yuyan.imemodule.ui.fragment

import android.os.Bundle
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import android.widget.ArrayAdapter
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import com.yuyan.imemodule.R
import com.yuyan.imemodule.prefs.PcKeyBarStore

/**
 * PC 键栏管理页：增删、排序预设按键与自定义短语。键栏本身只读，编辑都在这里。
 */
class PcKeyBarFragment : Fragment() {

    private lateinit var itemsContainer: LinearLayout
    private lateinit var phraseInput: EditText
    private val items = mutableListOf<PcKeyBarStore.Item>()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val ctx = requireContext()
        items.clear()
        items.addAll(PcKeyBarStore.load(ctx))

        val root = ScrollView(ctx).apply { isFillViewport = true }
        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        root.addView(column, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        val inputRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        phraseInput = EditText(ctx).apply {
            hint = getString(R.string.pc_key_bar_phrase_hint)
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
        }
        inputRow.addView(phraseInput, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        inputRow.addView(Button(ctx).apply {
            setText(R.string.pc_key_bar_add_phrase)
            setOnClickListener {
                val text = phraseInput.text.toString().trim()
                if (text.isEmpty()) return@setOnClickListener
                items.add(PcKeyBarStore.Item(PcKeyBarStore.Kind.PHRASE, text, text))
                phraseInput.setText("")
                persist()
            }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        column.addView(inputRow, matchWidth())

        column.addView(Button(ctx).apply {
            setText(R.string.pc_key_bar_add_key)
            setOnClickListener { showPresetPicker() }
        }, matchWidth())

        column.addView(Button(ctx).apply {
            setText(R.string.pc_key_bar_add_combo)
            setOnClickListener { showComboDialog() }
        }, matchWidth())

        itemsContainer = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        column.addView(itemsContainer, matchWidth())

        column.addView(Button(ctx).apply {
            setText(R.string.pc_key_bar_restore_defaults)
            setOnClickListener {
                items.clear()
                items.addAll(PcKeyBarStore.defaults())
                persist()
            }
        }, matchWidth().apply { topMargin = dp(24) })

        rebuildList()
        return root
    }

    private fun showPresetPicker() {
        val common = PcKeyBarStore.curatedKeys()
        val labels = common.map { it.first } + getString(R.string.pc_key_bar_more_keys)
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.pc_key_bar_add_key)
            .setItems(labels.toTypedArray()) { _, which ->
                if (which == common.size) {
                    showAllKeysPicker()
                    return@setItems
                }
                val (label, value) = common[which]
                items.add(PcKeyBarStore.Item(PcKeyBarStore.Kind.PRESET, label, value))
                persist()
            }
            .show()
    }

    private fun showAllKeysPicker() {
        val keys = PcKeyBarStore.allKeys()
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.pc_key_bar_add_key)
            .setItems(keys.map { it.second }.toTypedArray()) { _, which ->
                val (keyCode, label) = keys[which]
                items.add(PcKeyBarStore.Item(PcKeyBarStore.Kind.PRESET, label, keyCode.toString()))
                persist()
            }
            .show()
    }

    /** 添加组合键：勾选修饰键，再选功能键或填一个字符。 */
    private fun showComboDialog() {
        val ctx = requireContext()
        val ctrl = CheckBox(ctx).apply { text = "Ctrl" }
        val alt = CheckBox(ctx).apply { text = "Alt" }
        val shift = CheckBox(ctx).apply { text = "Shift" }
        val modifierRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(ctrl)
            addView(alt)
            addView(shift)
        }
        val functionKeys = PcKeyBarStore.functionKeys()
        val spinner = Spinner(ctx).apply {
            adapter = ArrayAdapter(
                ctx,
                android.R.layout.simple_spinner_item,
                listOf(getString(R.string.pc_key_bar_combo_no_function)) +
                    functionKeys.map { PcKeyBarStore.keyLabel(it) ?: it.toString() }
            ).apply { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
        }
        val keyInput = EditText(ctx).apply {
            hint = getString(R.string.pc_key_bar_combo_hint)
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
        }
        val column = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
            addView(modifierRow)
            addView(spinner)
            addView(keyInput)
        }
        val dialog = AlertDialog.Builder(ctx)
            .setTitle(R.string.pc_key_bar_add_combo)
            .setView(column)
            .setPositiveButton(android.R.string.ok, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).setOnClickListener {
                val position = spinner.selectedItemPosition
                val keyCode = if (position == 0) {
                    keyInput.text.toString().trim().firstOrNull()?.let { PcKeyBarStore.keyCodeFor(it) }
                } else {
                    functionKeys[position - 1]
                }
                if (keyCode == null) {
                    Toast.makeText(ctx, R.string.pc_key_bar_combo_invalid, Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                items.add(PcKeyBarStore.comboItem(ctrl.isChecked, alt.isChecked, shift.isChecked, keyCode))
                persist()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun rebuildList() {
        val ctx = requireContext()
        itemsContainer.removeAllViews()
        if (items.isEmpty()) {
            itemsContainer.addView(TextView(ctx).apply {
                setText(R.string.pc_key_bar_empty)
                setPadding(0, dp(16), 0, dp(16))
            }, matchWidth())
            return
        }
        items.forEachIndexed { index, item ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val label = TextView(ctx).apply {
                text = item.label
                setSingleLine(true)
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(12), dp(8), dp(12))
            }
            row.addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(actionButton("↑", R.string.pc_key_bar_move_up) { move(index, -1) })
            row.addView(actionButton("↓", R.string.pc_key_bar_move_down) { move(index, 1) })
            row.addView(actionButton("✕", R.string.pc_key_bar_delete) { remove(index) })
            itemsContainer.addView(row, matchWidth())
        }
    }

    private fun actionButton(text: String, description: Int, onClick: () -> Unit): Button =
        Button(requireContext()).apply {
            setText(text)
            contentDescription = getString(description)
            minWidth = dp(44)
            setPadding(0, 0, 0, 0)
            setOnClickListener { onClick() }
        }

    private fun move(index: Int, delta: Int) {
        val moved = PcKeyBarStore.move(items, index, delta)
        if (moved == items) return
        items.clear()
        items.addAll(moved)
        persist()
    }

    private fun remove(index: Int) {
        if (index !in items.indices) return
        items.removeAt(index)
        persist()
    }

    private fun persist() {
        PcKeyBarStore.save(requireContext(), items)
        rebuildList()
    }

    private fun matchWidth(): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()
}
