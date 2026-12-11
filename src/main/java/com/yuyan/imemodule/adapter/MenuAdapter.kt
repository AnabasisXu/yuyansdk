package com.yuyan.imemodule.adapter

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.yuyan.imemodule.R
import com.yuyan.imemodule.callback.OnRecyclerItemClickListener
import com.yuyan.imemodule.application.CustomConstant
import com.yuyan.imemodule.data.flower.FlowerTypefaceMode
import com.yuyan.imemodule.data.theme.Theme
import com.yuyan.imemodule.data.theme.ThemeManager
import com.yuyan.imemodule.entity.SkbFunItem
import com.yuyan.imemodule.manager.InputModeSwitcher
import com.yuyan.imemodule.manager.SkbMenuOrderManager
import com.yuyan.imemodule.prefs.AppPrefs
import com.yuyan.imemodule.prefs.behavior.SkbMenuMode
import com.yuyan.imemodule.singleton.EnvironmentSingleton

class MenuAdapter (context: Context?, val data: MutableList<SkbFunItem>) : RecyclerView.Adapter<MenuAdapter.SymbolHolder>() {
    private val inflater: LayoutInflater
    private var mOnItemClickListener: OnRecyclerItemClickListener? = null
    private val textColor: Int
    private var mTheme: Theme
    private var background: GradientDrawable
    fun setOnItemClickLitener(mOnItemClickLitener: OnRecyclerItemClickListener?) {
        mOnItemClickListener = mOnItemClickLitener
    }

    var dragOverListener: DragOverListener? = null
    /** 编辑态是否显示 +/−；工具启动栏编辑只排序，不显示。 */
    var showOptions: Boolean = true
    /** 非 0 时编辑态选项改用该图标（工具启动栏用 ✕）。 */
    var optionIconRes: Int = 0
    /** 编辑态末尾显示「添加」磁贴。 */
    var addTileVisible: Boolean = false
    var onAddTileClick: (() -> Unit)? = null
    /** 编辑态 +/− 的状态来源；为 null 时沿用候选栏成员判断。 */
    var optionChecked: ((SkbFunItem) -> Boolean)? = null
    /** 编辑态 +/− 的点击处理；为 null 时走候选栏增删。 */
    var onOptionToggle: ((SkbFunItem) -> Unit)? = null
    /** 编辑态下点击图标是否仍然回调（用于退出编辑并执行）。 */
    var itemClickEnabledWhileEditing: Boolean = false
    var onItemLongClick: (() -> Unit)? = null
    init {
        val theme = ThemeManager.activeTheme
        textColor = theme.keyTextColor
        mTheme = ThemeManager.activeTheme
        inflater = LayoutInflater.from(context)
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(ThemeManager.activeTheme.keyBackgroundColor)
        }
    }

    inner class SymbolHolder(view: View) : RecyclerView.ViewHolder(view) {
        var entranceNameTextView: TextView? = null
        var entranceIconImageView: ImageView? = null
        var entranceOption: ImageView? = null
        init {
            entranceIconImageView = itemView.findViewById(R.id.entrance_image)
            entranceNameTextView = itemView.findViewById(R.id.entrance_name)
            entranceOption = itemView.findViewById(R.id.entrance_option)
            entranceOption?.background = background
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SymbolHolder {
        val view = inflater.inflate(R.layout.sdk_item_skb_menu_entrance, parent, false)
        return SymbolHolder(view)
    }

    override fun getItemCount(): Int {
        return data.size + if (addTileVisible) 1 else 0
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onBindViewHolder(holder: SymbolHolder, position: Int) {
        if (addTileVisible && position == data.size) {
            val ctx = holder.itemView.context
            holder.entranceNameTextView?.text = ctx.getString(R.string.skb_menu_add_item)
            holder.entranceIconImageView?.setImageResource(R.drawable.ic_menu_plus)
            holder.entranceNameTextView?.setTextColor(mTheme.accentKeyBackgroundColor)
            holder.entranceIconImageView?.getDrawable()?.setTint(mTheme.accentKeyBackgroundColor)
            holder.entranceOption?.visibility = View.GONE
            holder.entranceOption?.setOnClickListener(null)
            holder.itemView.setOnLongClickListener(null)
            holder.itemView.setOnClickListener { onAddTileClick?.invoke() }
            return
        }
        val item = data[position]
        holder.entranceNameTextView?.text = item.funName
        holder.entranceIconImageView?.setImageResource(item.funImgResource)
        val color = if (isSettingsMenuSelect(item)) mTheme.accentKeyBackgroundColor else mTheme.keyTextColor
        holder.entranceNameTextView?.setTextColor(color)
        holder.entranceIconImageView?.getDrawable()?.setTint(color)
        if (dragOverListener != null) {
            holder.entranceOption?.visibility = if (showOptions) View.VISIBLE else View.GONE
            val checked = optionChecked?.invoke(item) ?: SkbMenuOrderManager.isInBarMenu(item.skbMenuMode)
            holder.entranceOption?.setImageResource(
                when {
                    optionIconRes != 0 -> optionIconRes
                    checked -> R.drawable.ic_menu_minus
                    else -> R.drawable.ic_menu_plus
                }
            )
            holder.entranceIconImageView?.setOnTouchListener(null)
            holder.entranceOption?.getDrawable()?.setTint(color)
            holder.entranceOption?.setOnTouchListener(null)
            holder.entranceOption?.setOnClickListener {
                val currentPosition = holder.bindingAdapterPosition
                if (currentPosition != RecyclerView.NO_POSITION) {
                    val clicked = data[currentPosition]
                    val toggle = onOptionToggle
                    if (toggle != null) toggle(clicked)
                    else dragOverListener?.onOptionClick(this, clicked, currentPosition)
                }
            }
            if (itemClickEnabledWhileEditing && mOnItemClickListener != null) {
                holder.itemView.setOnClickListener { v: View? ->
                    val currentPosition = holder.bindingAdapterPosition
                    if (currentPosition != RecyclerView.NO_POSITION) {
                        mOnItemClickListener!!.onItemClick(this, v, currentPosition)
                    }
                }
            } else {
                holder.itemView.setOnClickListener(null)
            }
            holder.itemView.setOnLongClickListener(null)
        } else {
            holder.entranceOption?.visibility = View.GONE
            holder.entranceIconImageView?.setOnTouchListener(null)
            holder.entranceOption?.setOnTouchListener(null)
            holder.entranceOption?.setOnClickListener(null)
            holder.itemView.setOnLongClickListener {
                val callback = onItemLongClick
                if (callback != null) {
                    callback()
                    true
                } else false
            }
            if (mOnItemClickListener != null) {
                holder.itemView.setOnClickListener { v: View? ->
                    val currentPosition = holder.bindingAdapterPosition
                    if (currentPosition != RecyclerView.NO_POSITION) {
                        mOnItemClickListener!!.onItemClick(this, v, currentPosition)
                    }
                }
            } else {
                holder.itemView.setOnClickListener(null)
            }
        }
    }

    private fun isSettingsMenuSelect(data: SkbFunItem): Boolean {
        val rimeValue = AppPrefs.getInstance().internal.pinyinModeRime.getValue()
        val result: Boolean = when (data.skbMenuMode) {
            // Setting Menu
            SkbMenuMode.DarkTheme -> ThemeManager.activeTheme.isDark
            SkbMenuMode.NumberRow -> AppPrefs.getInstance().keyboardSetting.abcNumberLine.getValue()
            SkbMenuMode.JianFan -> AppPrefs.getInstance().input.chineseFanTi.getValue()
            SkbMenuMode.LockEnglish -> AppPrefs.getInstance().keyboardSetting.keyboardLockEnglish.getValue()
            SkbMenuMode.SymbolShow -> ThemeManager.prefs.keyboardSymbol.getValue()
            SkbMenuMode.Mnemonic -> AppPrefs.getInstance().keyboardSetting.keyboardMnemonic.getValue()
            SkbMenuMode.EmojiInput -> AppPrefs.getInstance().input.emojiInput.getValue()
            SkbMenuMode.OneHanded -> AppPrefs.getInstance().keyboardSetting.oneHandedModSwitch.getValue()
            SkbMenuMode.FlowerTypeface -> CustomConstant.flowerTypeface != FlowerTypefaceMode.Disabled
            SkbMenuMode.FloatKeyboard -> EnvironmentSingleton.instance.keyboardModeFloat
            SkbMenuMode.PcKeyBar -> AppPrefs.getInstance().keyboardSetting.pcModifierRow.getValue()
            SkbMenuMode.ChinesePrediction -> AppPrefs.getInstance().input.chinesePrediction.getValue()
            SkbMenuMode.ChinesePredictionDate -> AppPrefs.getInstance().input.chinesePredictionDate.getValue()
            SkbMenuMode.CnEnInput -> AppPrefs.getInstance().input.cnEnInput.getValue()
            SkbMenuMode.EnglishCell -> AppPrefs.getInstance().input.abcSearchEnglishCell.getValue()
            SkbMenuMode.AutoSpace -> AppPrefs.getInstance().input.abcSpaceAuto.getValue()
            SkbMenuMode.SymbolPair -> AppPrefs.getInstance().input.symbolPairInput.getValue()
            SkbMenuMode.KeyBalloon -> AppPrefs.getInstance().keyboardSetting.keyboardBalloonShow.getValue()
            SkbMenuMode.Lx17Prefix -> AppPrefs.getInstance().keyboardSetting.lx17WithLeftPrefix.getValue()
            SkbMenuMode.DoublePinyinFull -> AppPrefs.getInstance().keyboardSetting.keyboardDoubleInputKey.getValue()
            SkbMenuMode.SpaceCursor -> AppPrefs.getInstance().keyboardSetting.spaceSwipeMoveCursor.getValue()
            SkbMenuMode.PhysicalKeyboard -> AppPrefs.getInstance().keyboardSetting.showVirtualKeyboardOnPhysicalKeyboard.getValue()
            SkbMenuMode.HideIcon -> AppPrefs.getInstance().other.imeHideIcon.getValue()
            SkbMenuMode.ClipboardRecord -> AppPrefs.getInstance().clipboard.clipboardListening.getValue()
            SkbMenuMode.ClipboardHint -> AppPrefs.getInstance().clipboard.clipboardSuggestion.getValue()
            // Keyboard Menu
            SkbMenuMode.PinyinT9 -> rimeValue == CustomConstant.SCHEMA_ZH_T9
            SkbMenuMode.Pinyin26Jian -> rimeValue == CustomConstant.SCHEMA_ZH_QWERTY
            SkbMenuMode.PinyinHandWriting -> rimeValue == CustomConstant.SCHEMA_ZH_HANDWRITING
            SkbMenuMode.PinyinLx17 -> rimeValue == CustomConstant.SCHEMA_ZH_DOUBLE_LX17
            SkbMenuMode.Pinyin26Double -> rimeValue.startsWith(CustomConstant.SCHEMA_ZH_DOUBLE_FLYPY) && rimeValue != CustomConstant.SCHEMA_ZH_DOUBLE_LX17
            SkbMenuMode.PinyinStroke -> rimeValue == CustomConstant.SCHEMA_ZH_STROKE
            SkbMenuMode.TextEdit -> InputModeSwitcher.isTextEditSkb
            else -> false
        }
        return result
    }

    interface DragOverListener {
        fun onOptionClick(parent: RecyclerView.Adapter<*>?, v: SkbFunItem, position: Int)
    }
}