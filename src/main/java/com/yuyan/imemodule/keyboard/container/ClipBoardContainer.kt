package com.yuyan.imemodule.keyboard.container

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Paint
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import com.yuyan.imemodule.R
import com.yuyan.imemodule.adapter.ClipBoardAdapter
import com.yuyan.imemodule.application.CustomConstant
import com.yuyan.imemodule.data.theme.ThemeManager.activeTheme
import com.yuyan.imemodule.database.DataBaseKT
import com.yuyan.imemodule.database.entry.Clipboard
import com.yuyan.imemodule.libs.recyclerview.SwipeMenu
import com.yuyan.imemodule.libs.recyclerview.SwipeMenuBridge
import com.yuyan.imemodule.libs.recyclerview.SwipeMenuItem
import com.yuyan.imemodule.libs.recyclerview.SwipeRecyclerView
import com.yuyan.imemodule.prefs.AppPrefs
import com.yuyan.imemodule.prefs.behavior.ClipboardLayoutMode
import com.yuyan.imemodule.prefs.behavior.PopupMenuMode
import com.yuyan.imemodule.prefs.behavior.SkbMenuMode
import com.yuyan.imemodule.keyboard.KeyboardManager
import com.yuyan.imemodule.manager.layout.CustomGridLayoutManager
import com.yuyan.imemodule.singleton.EnvironmentSingleton.Companion.instance
import com.yuyan.inputmethod.PhraseOrder
import com.yuyan.inputmethod.PhraseStore
import splitties.dimensions.dp
import splitties.views.textResource
import kotlin.math.ceil

/**
 * 粘贴板列表键盘容器
 *
 * 使用RecyclerView实现垂直ListView列表布局。
 */
@SuppressLint("ViewConstructor")
class ClipBoardContainer(context: Context) : BaseContainer(context) {
    private val mPaint : Paint = Paint() // 测量字符串长度
    private val mRVSymbolsView: SwipeRecyclerView = SwipeRecyclerView(context)
    private var mTVLable: TextView? = null
    private var itemMode:SkbMenuMode? = null

    init {
        mPaint.textSize = dp(22f)
        initView(context)
    }

    private fun initView(context: Context) {
        mTVLable = TextView(context).apply {
            textResource = R.string.clipboard_empty_ltip
            gravity = Gravity.CENTER
            setTextColor(activeTheme.keyTextColor)
            textSize = instance.candidateTextSize
        }
        mRVSymbolsView.setItemAnimator(null)
        val layoutParams2 = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
        mRVSymbolsView.layoutParams = layoutParams2
        this.addView(mRVSymbolsView)
    }

    /**
     * 显示候选词界面 , 点击候选词时执行
     */
    fun showClipBoardView(item: SkbMenuMode) {
        CustomConstant.lockClipBoardEnable = false
        itemMode = item
        mRVSymbolsView.setHasFixedSize(true)
        val copyContents : MutableList<Clipboard> =
            if(itemMode == SkbMenuMode.ClipBoard) {
                DataBaseKT.instance.clipboardDao().getAll().toMutableList()
            } else {
                val phrases = PhraseStore.list()
                PhraseOrder.displayedOrder(context, phrases.map { it.content })
                    .map { content -> Clipboard(content) }.toMutableList()
            }
        val manager =  when (AppPrefs.getInstance().clipboard.clipboardLayoutCompact.getValue()){
            ClipboardLayoutMode.ListView ->  LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false)
            ClipboardLayoutMode.GridView -> CustomGridLayoutManager(context, 2)
            ClipboardLayoutMode.FlexboxView -> {
                calculateColumn(copyContents)
                CustomGridLayoutManager(context, 6).apply {
                    spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
                        override fun getSpanSize(i: Int) = mHashMapSymbols[i] ?: 1
                    }
                }
            }
        }
        mRVSymbolsView.setLayoutManager(manager)
        val viewParent = mTVLable?.parent
        if (viewParent != null) {
            (viewParent as ViewGroup).removeView(mTVLable)
        }
        if(copyContents.isEmpty()){
            this.addView(mTVLable, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        }
        val adapter = ClipBoardAdapter(context, copyContents)
        adapter.onItemLongClick = { position ->
            if (position in copyContents.indices) {
                if (itemMode == SkbMenuMode.ClipBoard) {
                    showClipboardItemMenu(copyContents, position)
                } else if (itemMode == SkbMenuMode.Phrases) {
                    showPhraseItemMenu(copyContents, position)
                }
            }
        }
        mRVSymbolsView.setAdapter(null)
        mRVSymbolsView.setOnItemClickListener{ _: View?, position: Int ->
            if (position in copyContents.indices) {
                inputView.responseLongKeyEvent(Pair(PopupMenuMode.Text, copyContents[position].content))
                if(!CustomConstant.lockClipBoardEnable)KeyboardManager.instance.switchKeyboard()
            }
        }
        if (itemMode != SkbMenuMode.ClipBoard) {
            mRVSymbolsView.setSwipeMenuCreator{ _: SwipeMenu, rightMenu: SwipeMenu, position: Int ->
                val topItem = SwipeMenuItem(mContext).apply {
                    setImage(if(itemMode == SkbMenuMode.ClipBoard) {
                        if(copyContents[position].isKeep == 1)R.drawable.ic_baseline_untop_circle_32 else R.drawable.ic_baseline_top_circle_32 }
                    else R.drawable.ic_menu_edit)
                    image.setTint(activeTheme.keyTextColor)
                }
                rightMenu.addMenuItem(topItem)
                val deleteItem = SwipeMenuItem(mContext).apply {
                    setImage(R.drawable.ic_menu_delete)
                    image.setTint(activeTheme.keyTextColor)
                }
                rightMenu.addMenuItem(deleteItem)
            }
            mRVSymbolsView.setOnItemMenuClickListener { menuBridge: SwipeMenuBridge, position: Int ->
                menuBridge.closeMenu()
                val content = copyContents[position].content
                if(menuBridge.position == 0) {
                    inputView.onSettingsMenuClick(SkbMenuMode.AddPhrases, PhraseStore.list().firstOrNull { it.content == content })
                } else if(menuBridge.position == 1){
                    PhraseStore.remove(content)
                    showClipBoardView(SkbMenuMode.Phrases)
                }
            }
        } else {
            mRVSymbolsView.setSwipeMenuCreator(null)
            mRVSymbolsView.setOnItemMenuClickListener(null)
        }
        mRVSymbolsView.setAdapter(adapter)
    }

    private var actionOverlay: View? = null

    private fun dismissActionOverlay() {
        actionOverlay?.let { removeView(it) }
        actionOverlay = null
    }

    /** 长按剪切板条目弹出的操作菜单：固定、编辑、删除。 */
    private fun showClipboardItemMenu(items: MutableList<Clipboard>, position: Int) {
        val data = items.getOrNull(position) ?: return
        val content = data.content
        dismissActionOverlay()
        val theme = activeTheme
        val overlay = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.keyBackgroundColor)
            isClickable = true
        }
        fun addRow(text: String, accent: Boolean = false, action: () -> Unit) {
            val row = TextView(context).apply {
                this.text = text
                textSize = 16f
                gravity = Gravity.CENTER_VERTICAL
                setTextColor(if (accent) theme.accentKeyBackgroundColor else theme.keyTextColor)
                setPadding(dp(20), dp(14), dp(20), dp(14))
                isClickable = true
                setOnClickListener { action() }
            }
            overlay.addView(row)
        }
        addRow(if (data.isKeep == 1) context.getString(R.string.clipboard_unpin) else context.getString(R.string.clipboard_pin)) {
            data.isKeep = 1 - data.isKeep
            DataBaseKT.instance.clipboardDao().update(data)
            dismissActionOverlay()
            showClipBoardView(SkbMenuMode.ClipBoard)
        }
        addRow(context.getString(R.string.clipboard_edit)) {
            dismissActionOverlay()
            inputView.editClipboardText(content) { newText -> saveClipboardEdit(content, newText) }
        }
        addRow(context.getString(R.string.delete)) {
            DataBaseKT.instance.clipboardDao().deleteByContent(content)
            dismissActionOverlay()
            showClipBoardView(SkbMenuMode.ClipBoard)
        }
        addRow(context.getString(R.string.cancel), accent = true) {
            dismissActionOverlay()
        }
        addView(overlay, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        actionOverlay = overlay
    }

    /** 长按常用语条目弹出的操作菜单：编辑、删除、置顶、上移、下移。 */
    private fun showPhraseItemMenu(items: MutableList<Clipboard>, position: Int) {
        val data = items.getOrNull(position) ?: return
        val content = data.content
        val contents = items.map { it.content }
        dismissActionOverlay()
        val theme = activeTheme
        val overlay = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(theme.keyBackgroundColor)
            isClickable = true
        }
        fun addRow(text: String, accent: Boolean = false, action: () -> Unit) {
            val row = TextView(context).apply {
                this.text = text
                textSize = 16f
                gravity = Gravity.CENTER_VERTICAL
                setTextColor(if (accent) theme.accentKeyBackgroundColor else theme.keyTextColor)
                setPadding(dp(20), dp(14), dp(20), dp(14))
                isClickable = true
                setOnClickListener { action() }
            }
            overlay.addView(row)
        }
        addRow(context.getString(R.string.clipboard_edit)) {
            dismissActionOverlay()
            inputView.onSettingsMenuClick(SkbMenuMode.AddPhrases, PhraseStore.list().firstOrNull { it.content == content })
        }
        addRow(context.getString(R.string.delete)) {
            PhraseStore.remove(content)
            PhraseOrder.remove(context, content)
            dismissActionOverlay()
            showClipBoardView(SkbMenuMode.Phrases)
        }
        addRow(context.getString(R.string.phrase_pin_top)) {
            PhraseOrder.moveToTop(context, contents, content)
            dismissActionOverlay()
            showClipBoardView(SkbMenuMode.Phrases)
        }
        addRow(context.getString(R.string.pc_key_bar_move_up)) {
            PhraseOrder.moveUp(context, contents, content)
            dismissActionOverlay()
            showClipBoardView(SkbMenuMode.Phrases)
        }
        addRow(context.getString(R.string.pc_key_bar_move_down)) {
            PhraseOrder.moveDown(context, contents, content)
            dismissActionOverlay()
            showClipBoardView(SkbMenuMode.Phrases)
        }
        addRow(context.getString(R.string.cancel), accent = true) {
            dismissActionOverlay()
        }
        addView(overlay, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        actionOverlay = overlay
    }

    /** 编辑保存：删旧插新，保留固定状态；与已有条目重复时合并。 */
    private fun saveClipboardEdit(oldContent: String, newContent: String) {
        val dao = DataBaseKT.instance.clipboardDao()
        if (newContent.isNotBlank() && newContent != oldContent) {
            val all = dao.getAll()
            val old = all.firstOrNull { it.content == oldContent }
            if (old != null) {
                val duplicated = all.firstOrNull { it.content == newContent }
                DataBaseKT.instance.runInTransaction {
                    if (duplicated != null) {
                        dao.deleteByContent(oldContent)
                        if (old.isKeep == 1 && duplicated.isKeep == 0) {
                            duplicated.isKeep = 1
                            dao.update(duplicated)
                        }
                    } else {
                        dao.deleteByContent(oldContent)
                        dao.insert(Clipboard(content = newContent, isKeep = old.isKeep, time = System.currentTimeMillis()))
                    }
                }
            }
        }
        KeyboardManager.instance.switchKeyboard(KeyboardManager.KeyboardType.ClipBoard)
        (KeyboardManager.instance.currentContainer as? ClipBoardContainer)?.showClipBoardView(SkbMenuMode.ClipBoard)
    }

    private val mHashMapSymbols = HashMap<Int, Int>() //候选词索引列数对应表
    private fun calculateColumn(data : MutableList<Clipboard>) {
        mHashMapSymbols.clear()
        val itemWidth = instance.skbWidth/6 - dp(10)
        var mCurrentColumn = 0
        val contents = data.map { it.content }
        contents.forEachIndexed { position, candidate ->
            var count = getSymbolsCount(candidate, itemWidth)
            var nextCount = 0
            if (contents.size > position + 1) {
                val nextCandidate = contents[position + 1]
                nextCount = getSymbolsCount(nextCandidate, itemWidth)
            }
            mCurrentColumn = if (mCurrentColumn + count + nextCount > 6) {
                count = 6 - mCurrentColumn
                0
            } else  (mCurrentColumn + count) % 6
            mHashMapSymbols[position] = count
        }
    }

    private fun getSymbolsCount(data: String, itemWidth:Int): Int {
        return if (!TextUtils.isEmpty(data)) ceil(mPaint.measureText(data).div(itemWidth)).toInt() else 0
    }
    fun getMenuMode():SkbMenuMode? {
       return itemMode
    }
}
