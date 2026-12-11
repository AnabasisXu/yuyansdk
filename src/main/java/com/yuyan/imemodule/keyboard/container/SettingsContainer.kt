package com.yuyan.imemodule.keyboard.container

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.view.Gravity
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.yuyan.imemodule.R
import com.yuyan.imemodule.adapter.MenuAdapter
import com.yuyan.imemodule.application.CustomConstant
import com.yuyan.imemodule.data.menuSkbFunsPreset
import com.yuyan.imemodule.data.theme.Theme
import com.yuyan.imemodule.data.theme.ThemeManager.activeTheme
import com.yuyan.imemodule.database.DataBaseKT
import com.yuyan.imemodule.entity.SkbFunItem
import com.yuyan.imemodule.manager.InputModeSwitcher
import com.yuyan.imemodule.manager.SkbMenuOrderManager
import com.yuyan.imemodule.prefs.AppPrefs
import com.yuyan.imemodule.prefs.InputFeedbacks
import com.yuyan.imemodule.prefs.behavior.DoublePinyinSchemaMode
import com.yuyan.imemodule.prefs.behavior.SkbMenuMode
import com.yuyan.imemodule.singleton.EnvironmentSingleton
import com.yuyan.imemodule.manager.layout.CustomGridLayoutManager
import com.yuyan.imemodule.utils.toast
import splitties.dimensions.dp
import java.util.Collections
import java.util.LinkedList

/**
 * 设置键盘容器
 *
 * 设置键盘、切换键盘界面容器。使用RecyclerView + GridLayoutManager。
 */
@SuppressLint("ViewConstructor")
class SettingsContainer(context: Context) : BaseContainer(context) {
    private var mRVMenuLayout: RecyclerView? = null
    private var mTheme: Theme? = null
    private var settingsAdapter: MenuAdapter? = null //设置菜单网格适配器
    private var selectModeAdapter: MenuAdapter? = null //切换键盘列表适配器
    private var itemTouchHelper: ItemTouchHelper? = null
    private var dragEnabled: Boolean = false
    private var editingSettingMenu: Boolean = false
    private val settingMembers = mutableSetOf<SkbMenuMode>()
    private var dragPersist: (() -> Unit)? = null
    var currentMenuMode: SkbMenuMode = SkbMenuMode.SettingsMenu
        private set
    val funItems: MutableList<SkbFunItem> = LinkedList()   //键盘菜单对象
    private val selectModeItems: MutableList<SkbFunItem> = LinkedList()   //切换键盘列表数据
    init {
        initView(context)
    }

    private fun initView(context: Context) {
        mTheme = activeTheme
        mRVMenuLayout = RecyclerView(context).apply {
            setHasFixedSize(true)
            itemAnimator = DefaultItemAnimator().apply {
                supportsChangeAnimations = false
                addDuration = 120L
                removeDuration = 120L
                moveDuration = 120L
                changeDuration = 120L
            }
            layoutManager = CustomGridLayoutManager(context, EnvironmentSingleton.instance.skbWidth / dp(100))
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        }
        this.addView(mRVMenuLayout)
    }

    /**
     * 弹出键盘设置界面
     */
    fun showSettingsView(editMode: Boolean = false) {
        if (editingSettingMenu) confirmSettingMenuEdit()
        currentMenuMode = if (editMode) SkbMenuMode.Custom else SkbMenuMode.SettingsMenu
        funItems.clear()
        for(item in DataBaseKT.instance.skbFunDao().getAllMenu()){
            val skbMenuMode = menuSkbFunsPreset[SkbMenuMode.decode(item.name)]
            if(skbMenuMode != null)funItems.add(skbMenuMode)
        }
        val currentAdapter = settingsAdapter
        if (currentAdapter == null) {
            val menuAdapter = MenuAdapter(context, funItems)
            menuAdapter.setOnItemClickLitener { _: RecyclerView.Adapter<*>?, _: View?, position: Int ->
                onMenuItemClick(position)
            }
            settingsAdapter = menuAdapter
            showAdapter(menuAdapter)
        } else {
            showAdapter(currentAdapter)
            currentAdapter.notifyDataSetChanged()
        }
        settingsAdapter?.apply {
            showOptions = true
            optionIconRes = 0
            addTileVisible = true
            onAddTileClick = { showAddSettingMenuPicker() }
            itemClickEnabledWhileEditing = false
            optionChecked = null
            onOptionToggle = null
            onItemLongClick = { beginSettingMenuEdit() }
        }
        dragPersist = null
        enableDragItem(editMode)
    }

    fun isEditingSettingMenu(): Boolean = editingSettingMenu

    /**
     * 长按工具启动栏图标进入编辑态。拖拽排序，✕ 删除，末尾「添加」加入，候选栏右侧打钩退出。
     */
    private fun beginSettingMenuEdit() {
        if (editingSettingMenu) return
        val adapter = settingsAdapter ?: return
        editingSettingMenu = true
        settingMembers.clear()
        val ordered = DataBaseKT.instance.skbFunDao().getAllMenu()
            .mapNotNull { menuSkbFunsPreset[SkbMenuMode.decode(it.name)] }
        settingMembers.addAll(ordered.map { it.skbMenuMode })
        funItems.clear()
        funItems.addAll(ordered)
        adapter.showOptions = true
        adapter.optionIconRes = R.drawable.ic_menu_close
        adapter.optionChecked = { true }
        adapter.onOptionToggle = { removeSettingMember(it) }
        adapter.addTileVisible = true
        adapter.onAddTileClick = { showAddSettingMenuPicker() }
        adapter.itemClickEnabledWhileEditing = false
        adapter.onItemLongClick = null
        adapter.notifyDataSetChanged()
        dragPersist = { persistSettingOrder() }
        enableDragItem(true)
        inputView.setCandidatesBarEditMode(true)
        InputFeedbacks.hapticFeedback(mRVMenuLayout)
    }

    /** 候选栏打钩键或界面重建时调用，保存顺序并退出编辑。 */
    fun confirmSettingMenuEdit() {
        dismissAddPicker()
        if (!editingSettingMenu) return
        persistSettingOrder()
        editingSettingMenu = false
        settingMembers.clear()
        dragPersist = null
        enableDragItem(false)
    }

    private fun removeSettingMember(item: SkbFunItem) {
        if (!editingSettingMenu) return
        if (!settingMembers.remove(item.skbMenuMode)) return
        SkbMenuOrderManager.removeSettingMenu(item.skbMenuMode)
        funItems.removeAll { it.skbMenuMode == item.skbMenuMode }
        settingsAdapter?.notifyDataSetChanged()
        InputFeedbacks.hapticFeedback(mRVMenuLayout)
    }

    private var addPickerOverlay: View? = null

    /** IME 上下文没有 Activity 窗口 token，AlertDialog.show() 会抛 BadTokenException 闪退。改用键盘内覆盖层。 */
    private fun showAddSettingMenuPicker() {
        val missing = menuSkbFunsPreset.values.filter { preset -> funItems.none { it.skbMenuMode == preset.skbMenuMode } }
        if (missing.isEmpty()) {
            context.toast(R.string.skb_menu_no_addable)
            return
        }
        dismissAddPicker()
        val theme = activeTheme
        val overlay = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.keyBackgroundColor)
            isClickable = true
        }
        val titleBar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(8), dp(12))
        }
        val title = TextView(context).apply {
            text = context.getString(R.string.skb_menu_add_item)
            setTextColor(theme.keyTextColor)
            textSize = 16f
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val cancel = TextView(context).apply {
            text = context.getString(R.string.cancel)
            setTextColor(theme.accentKeyBackgroundColor)
            textSize = 15f
            setPadding(dp(12), dp(4), dp(12), dp(4))
            isClickable = true
            setOnClickListener { dismissAddPicker() }
        }
        titleBar.addView(title)
        titleBar.addView(cancel)
        overlay.addView(titleBar)
        // 网格铺满键盘区，可加项多时整块可上下滑动。
        val grid = GridLayout(context).apply {
            columnCount = (EnvironmentSingleton.instance.skbWidth / dp(90)).coerceAtLeast(3)
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            setPadding(dp(8), dp(4), dp(8), dp(8))
        }
        missing.forEach { item ->
            val cell = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(10), dp(6), dp(10))
                isClickable = true
            }
            val icon = ImageView(context).apply {
                setImageResource(item.funImgResource)
                imageTintList = ColorStateList.valueOf(theme.keyTextColor)
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
            }
            val label = TextView(context).apply {
                text = item.funName
                setTextColor(theme.keyTextColor)
                textSize = 13f
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            cell.addView(icon)
            cell.addView(label)
            cell.setOnClickListener {
                if (SkbMenuOrderManager.addSettingMenu(item.skbMenuMode)) {
                    if (editingSettingMenu) settingMembers.add(item.skbMenuMode)
                    funItems.add(item)
                    settingsAdapter?.notifyDataSetChanged()
                    dismissAddPicker()
                }
            }
            grid.addView(cell, GridLayout.LayoutParams().apply {
                width = 0
                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
            })
        }
        val gridScroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            isVerticalScrollBarEnabled = true
            isFillViewport = true
        }
        gridScroll.addView(grid)
        overlay.addView(gridScroll)
        val lp = ConstraintLayout.LayoutParams(
            ConstraintLayout.LayoutParams.MATCH_PARENT,
            ConstraintLayout.LayoutParams.MATCH_PARENT
        )
        lp.topToTop = ConstraintLayout.LayoutParams.PARENT_ID
        lp.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID
        lp.startToStart = ConstraintLayout.LayoutParams.PARENT_ID
        lp.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID
        overlay.layoutParams = lp
        addView(overlay)
        addPickerOverlay = overlay
        InputFeedbacks.hapticFeedback(mRVMenuLayout)
    }

    private fun dismissAddPicker() {
        addPickerOverlay?.let { removeView(it) }
        addPickerOverlay = null
    }

    private fun persistSettingOrder() {
        SkbMenuOrderManager.persistSettingMenus(
            funItems.filter { it.skbMenuMode in settingMembers }
        )
    }

    private fun onMenuItemClick(position: Int) {
        val item = funItems.getOrNull(position) ?: return
        if (editingSettingMenu) return
        InputFeedbacks.hapticFeedback(mRVMenuLayout)
        inputView.onSettingsMenuClick(item.skbMenuMode)
        settingsAdapter?.notifyDataSetChanged()
    }

    /**
     * 候选栏菜单顺序/内容变化后刷新加减号状态
     */
    fun refreshBarMenuState() {
        settingsAdapter?.notifyDataSetChanged()
    }

    /**
     * 定制工具栏：拖拽排序 + 菜单项增删
     */
    fun enableDragItem(enable: Boolean) {
        if (dragEnabled == enable) return
        dragEnabled = enable
        val recyclerView = mRVMenuLayout ?: return
        val touchHelper = ensureItemTouchHelper()
        touchHelper.attachToRecyclerView(if (enable) recyclerView else null)
        settingsAdapter?.dragOverListener = if (enable) dragOverListener else null
        settingsAdapter?.notifyItemRangeChanged(0, settingsAdapter?.itemCount ?: 0)
    }

    private val dragOverListener = object : MenuAdapter.DragOverListener {
        override fun onOptionClick(parent: RecyclerView.Adapter<*>?, v: SkbFunItem, position: Int) {
            val inBarMenu = SkbMenuOrderManager.isInBarMenu(v.skbMenuMode)
            val changed = if (inBarMenu) {
                SkbMenuOrderManager.removeBarMenu(v.skbMenuMode)
            } else {
                SkbMenuOrderManager.addBarMenu(v.skbMenuMode)
            }
            if (!changed) return
            InputFeedbacks.hapticFeedback(mRVMenuLayout)
            inputView.updateCandidateBar()
            settingsAdapter?.notifyDataSetChanged()
        }
    }

    private fun ensureItemTouchHelper(): ItemTouchHelper {
        itemTouchHelper?.let { return it }
        val touchHelper = ItemTouchHelper(object : ItemTouchHelper.Callback() {
            override fun getMovementFlags(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder): Int {
                if (viewHolder.bindingAdapterPosition >= funItems.size) {
                    return makeMovementFlags(0, 0)
                }
                return makeMovementFlags(ItemTouchHelper.UP or ItemTouchHelper.DOWN or ItemTouchHelper.START or ItemTouchHelper.END, 0)
            }

            override fun onMove(recyclerView: RecyclerView, oldHolder: RecyclerView.ViewHolder, targetHolder: RecyclerView.ViewHolder): Boolean {
                val fromPosition = oldHolder.bindingAdapterPosition //得到拖动ViewHolder的position
                val toPosition = targetHolder.bindingAdapterPosition //得到目标ViewHolder的position
                if (fromPosition == RecyclerView.NO_POSITION || toPosition == RecyclerView.NO_POSITION) return false
                if (fromPosition >= funItems.size || toPosition >= funItems.size) return false
                //使用集合工具类Collections，分别把中间所有的item的位置重新交换
                if (fromPosition < toPosition) {
                    for (i in fromPosition until toPosition) {
                        Collections.swap(funItems, i, i + 1)
                    }
                } else {
                    for (i in fromPosition downTo toPosition + 1) {
                        Collections.swap(funItems, i, i - 1)
                    }
                }
                settingsAdapter?.notifyItemMoved(fromPosition, toPosition)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

            override fun canDropOver(recyclerView: RecyclerView, current: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) = true

            // 长按拖拽：交给 ItemTouchHelper 自己判断长按，普通滑动仍然是滚动列表
            override fun isLongPressDragEnabled() = true

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState != ItemTouchHelper.ACTION_STATE_DRAG) return
                viewHolder?.itemView?.let { view ->
                    view.animate().scaleX(1.05f).scaleY(1.05f).setDuration(120L).start()
                    view.alpha = 0.95f
                }
                InputFeedbacks.hapticFeedback(mRVMenuLayout)
            }

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                viewHolder.itemView.animate().scaleX(1f).scaleY(1f).setDuration(120L).start()
                viewHolder.itemView.alpha = 1f
                // 松手后再落库，避免拖拽过程中主线程反复写数据库
                dragPersist?.invoke() ?: SkbMenuOrderManager.persistSettingMenus(funItems)
            }
        })
        itemTouchHelper = touchHelper
        return touchHelper
    }

    /**
     * 弹出键盘界面
     */
    fun showSkbSelelctModeView() {
        currentMenuMode = SkbMenuMode.SwitchKeyboard
        enableDragItem(false)
        selectModeItems.clear()
        selectModeItems.add(
            SkbFunItem(
                mContext.getString(R.string.keyboard_name_t9),
                R.drawable.selece_input_mode_py9,
                SkbMenuMode.PinyinT9
            )
        )
        selectModeItems.add(
            SkbFunItem(
                mContext.getString(R.string.keyboard_name_cn26),
                R.drawable.selece_input_mode_py26,
                SkbMenuMode.Pinyin26Jian
            )
        )
        selectModeItems.add(
            SkbFunItem(
                mContext.getString(R.string.keyboard_name_hand),
                R.drawable.selece_input_mode_handwriting,
                SkbMenuMode.PinyinHandWriting
            )
        )
        val doublePYSchemaMode = AppPrefs.getInstance().input.doublePYSchemaMode.getValue()
        val doublePinyinSchemaName = when (doublePYSchemaMode) {
            DoublePinyinSchemaMode.flypy -> R.string.double_pinyin_flypy_plus
            DoublePinyinSchemaMode.natural -> R.string.double_pinyin_natural
            DoublePinyinSchemaMode.abc -> R.string.double_pinyin_abc
            DoublePinyinSchemaMode.mspy -> R.string.double_pinyin_mspy
            DoublePinyinSchemaMode.sogou -> R.string.double_pinyin_sougou
            DoublePinyinSchemaMode.ziguang -> R.string.double_pinyin_ziguang
        }
        selectModeItems.add(
            SkbFunItem(
                mContext.getString(doublePinyinSchemaName),
                R.drawable.selece_input_mode_dpy26,
                SkbMenuMode.Pinyin26Double
            )
        )
        selectModeItems.add(
            SkbFunItem(
                mContext.getString(R.string.keyboard_name_pinyin_lx_17),
                R.drawable.selece_input_mode_lx17,
                SkbMenuMode.PinyinLx17
            )
        )
        selectModeItems.add(
            SkbFunItem(
                mContext.getString(R.string.keyboard_name_stroke),
                R.drawable.selece_input_mode_stroke,
                SkbMenuMode.PinyinStroke
            )
        )
        val currentAdapter = selectModeAdapter
        if (currentAdapter == null) {
            val menuAdapter = MenuAdapter(context, selectModeItems)
            menuAdapter.setOnItemClickLitener { _: RecyclerView.Adapter<*>?, _: View?, position: Int ->
                InputFeedbacks.hapticFeedback(mRVMenuLayout)
                selectModeItems.getOrNull(position)?.let { onKeyboardMenuClick(it) }
            }
            selectModeAdapter = menuAdapter
            showAdapter(menuAdapter)
        } else {
            showAdapter(currentAdapter)
            currentAdapter.notifyDataSetChanged()
        }
    }

    private fun showAdapter(menuAdapter: MenuAdapter) {
        if (mRVMenuLayout?.adapter !== menuAdapter) mRVMenuLayout?.adapter = menuAdapter
    }

    private fun onKeyboardMenuClick(data: SkbFunItem) {
        val value = when (data.skbMenuMode) {
            SkbMenuMode.Pinyin26Jian -> Pair(InputModeSwitcher.MASK_SKB_LAYOUT_QWERTY_PINYIN, CustomConstant.SCHEMA_ZH_QWERTY)
            SkbMenuMode.PinyinHandWriting -> Pair(InputModeSwitcher.MASK_SKB_LAYOUT_HANDWRITING, CustomConstant.SCHEMA_ZH_HANDWRITING)
            SkbMenuMode.PinyinLx17 -> Pair(InputModeSwitcher.MASK_SKB_LAYOUT_LX17, CustomConstant.SCHEMA_ZH_DOUBLE_LX17)
            SkbMenuMode.PinyinStroke -> Pair(InputModeSwitcher.MASK_SKB_LAYOUT_STROKE, CustomConstant.SCHEMA_ZH_STROKE)
            SkbMenuMode.Pinyin26Double -> Pair(InputModeSwitcher.MASK_SKB_LAYOUT_QWERTY_PINYIN, CustomConstant.SCHEMA_ZH_DOUBLE_FLYPY + AppPrefs.getInstance().input.doublePYSchemaMode.getValue())
            else -> Pair(InputModeSwitcher.MASK_SKB_LAYOUT_T9_PINYIN, CustomConstant.SCHEMA_ZH_T9)
        }
        InputModeSwitcher.switchModeForSetting(value)
        inputView.resetToIdleState()
    }
}