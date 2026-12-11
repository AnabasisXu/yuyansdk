package com.yuyan.imemodule.candidate

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.RelativeLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.text.isDigitsOnly
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.yuyan.imemodule.R
import com.yuyan.imemodule.callback.CandidateViewListener
import com.yuyan.imemodule.callback.IKeyboardView
import com.yuyan.imemodule.data.theme.ThemeManager
import com.yuyan.imemodule.keyboard.KeyboardManager
import com.yuyan.imemodule.manager.InputModeSwitcher
import com.yuyan.imemodule.prefs.AppPrefs.Companion.getInstance
import com.yuyan.imemodule.prefs.InputFeedbacks
import com.yuyan.imemodule.prefs.behavior.SkbMenuMode
import com.yuyan.imemodule.service.DictDecoder
import com.yuyan.imemodule.service.ImeService
import com.yuyan.imemodule.service.InputDispatcher
import com.yuyan.imemodule.service.UserDictCandidateDeleter
import com.yuyan.imemodule.singleton.EnvironmentSingleton.Companion.instance
import com.yuyan.imemodule.utils.StringUtils
import com.yuyan.imemodule.utils.CnPunctuation
import com.yuyan.imemodule.utils.PerfProbe
import splitties.dimensions.dp
import splitties.views.bottomPadding
import splitties.views.leftPadding
import kotlin.math.max

/**
 * 物理键盘输入界面。
 * 包含拼音显示、候选词栏、键盘界面等。
 */
@SuppressLint("ViewConstructor")
class CandidateView(context: Context, private val service: ImeService) : IKeyboardView(context) {
    private var mHorizontalCutoutWidth: Int = 0
    private var mFloatCandidateBarWidth: Int = 0
    private val appPrefs = getInstance()
    private val mChoiceNotifier = ChoiceNotifier()
    var mSkbRoot: RelativeLayout
    var mSkbCandidatesBarView: FloatCandidateBar
    private var mKeyboardHandle: TextView? = null

    init {
        initDisplayCutout(service)
        mFloatCandidateBarWidth = (if(instance.isLandscape)instance.mScreenHeight else instance.mScreenWidth) - dp(40)
        mSkbRoot = LayoutInflater.from(context).inflate(R.layout.sdk_candidate_container, this, false) as RelativeLayout
        addView(mSkbRoot)
        mSkbCandidatesBarView = mSkbRoot.findViewById(R.id.candidates_bar)
        initView()
    }

    override fun onCandidateChanged() {
        mSkbCandidatesBarView.showCandidates()
        updateKeyboardHandle()
    }

    private fun initDisplayCutout(service: ImeService) {
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val lp: WindowManager.LayoutParams? = service.window.window?.attributes
                lp?.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                service.window.window?.setAttributes(lp)
            }
            val safeLeft = insets.getInsets(WindowInsetsCompat.Type.systemBars()).left
            val safeRight = insets.getInsets(WindowInsetsCompat.Type.systemBars()).right
            val cutout = insets.displayCutout
            val displayCutoutWidth = if(cutout!=null) max(cutout.safeInsetLeft, cutout.safeInsetRight) else 0
            mHorizontalCutoutWidth = resources.displayMetrics.widthPixels - safeLeft - safeRight - displayCutoutWidth
            insets
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun initView() {
        mSkbCandidatesBarView.initialize(mChoiceNotifier)
        mSkbCandidatesBarView.onKeyboardClick = { service.showSoftKeyboardFromHardware() }
        mSkbRoot.layoutParams.width = mFloatCandidateBarWidth
        if (mKeyboardHandle == null) {
            val handle = TextView(context).apply {
                text = "⌨"
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20f)
                setTextColor(ThemeManager.activeTheme.keyTextColor)
                background = GradientDrawable().apply {
                    cornerRadius = dp(20).toFloat()
                    setColor(ThemeManager.activeTheme.keyboardColor)
                }
                setOnClickListener { service.showSoftKeyboardFromHardware() }
            }
            val lp = RelativeLayout.LayoutParams(dp(44), dp(44)).apply {
                addRule(RelativeLayout.ALIGN_PARENT_RIGHT)
                addRule(RelativeLayout.ALIGN_PARENT_BOTTOM)
                rightMargin = dp(10)
                bottomMargin = dp(10)
            }
            mSkbRoot.addView(handle, lp)
            mKeyboardHandle = handle
        }
        updateKeyboardHandle()
        updateTheme()
    }

    /** 没有候选词时，保留一个小键盘把手，避免悬浮窗消失后无法唤回键盘 */
    private fun updateKeyboardHandle() {
        val empty = DictDecoder.isCandidatesEmpty
        mKeyboardHandle?.visibility = if (empty) View.VISIBLE else View.GONE
        if (empty) {
            bottomPadding = 0
            leftPadding = 0
        }
    }

    override fun updateTheme() {
        setBackgroundResource(android.R.color.transparent)
        val activeTheme = ThemeManager.activeTheme
        val keyTextColor = activeTheme.keyTextColor
        mSkbCandidatesBarView.updateTheme(keyTextColor)
        mKeyboardHandle?.setTextColor(keyTextColor)
    }

    override fun updatePosition(anchor: FloatArray) {
        if (DictDecoder.isCandidatesEmpty) {
            bottomPadding = 0
            leftPadding = 0
            return
        }
        val bottom = instance.mScreenHeight - anchor[1].toInt()
        val diffHight = (instance.heightForCandidatesArea * 1.5).toInt()
        leftPadding = if(!instance.isLandscape) 0
        else if(mHorizontalCutoutWidth - anchor[0] > mFloatCandidateBarWidth)anchor[0].toInt() - dp(20)
        else mHorizontalCutoutWidth - mFloatCandidateBarWidth
        bottomPadding = if(bottom > diffHight) bottom - diffHight else bottom + instance.heightForCandidatesArea
    }

    override fun isKeyEventForIme(keyCode: Int, event: KeyEvent): Boolean {
        // 只有组字期间才把数字选词、翻页和 Esc 收进输入法，空闲时交给应用
        if (!InputModeSwitcher.isEnglish && !DictDecoder.isCandidatesEmpty) {
            when (keyCode) {
                KeyEvent.KEYCODE_ESCAPE,
                KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN,
                KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_EQUALS,
                KeyEvent.KEYCODE_NUMPAD_SUBTRACT, KeyEvent.KEYCODE_NUMPAD_ADD,
                in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9,
                in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> return true
            }
        }
        return super.isKeyEventForIme(keyCode, event)
    }

    override fun processKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if(InputModeSwitcher.isEnglish) return false
        val composing = !DictDecoder.isCandidatesEmpty
        // 数字选词、翻页、Esc：组字时才消费，空闲时放给应用
        when (keyCode) {
            KeyEvent.KEYCODE_ESCAPE,
            KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN,
            KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_EQUALS,
            KeyEvent.KEYCODE_NUMPAD_SUBTRACT, KeyEvent.KEYCODE_NUMPAD_ADD,
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9,
            in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9 -> return composing
        }
        if (keyCode == KeyEvent.KEYCODE_SHIFT_LEFT || keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT) {
            if (keyCode == KeyEvent.KEYCODE_SHIFT_RIGHT && PerfProbe.ENABLED) {
                Toast.makeText(context, "诊断:右Shift已到IME", Toast.LENGTH_SHORT).show()
            }
            return true
        }
        // 可打印键统一在 keyup 处理，避免应用收到 keydown 后又补发一次
        if (event.isPrintingKey || event.unicodeChar != 0) return true
        // 字母、符号、空格
        if (keyCode >= KeyEvent.KEYCODE_A && keyCode <= KeyEvent.KEYCODE_Z) return true
        if (keyCode == KeyEvent.KEYCODE_SPACE) return true
        if (keyCode == KeyEvent.KEYCODE_APOSTROPHE || keyCode == KeyEvent.KEYCODE_SEMICOLON) return true   // KEYCODE_SEMICOLON在双拼中使用
        // 编辑键
        if (keyCode == KeyEvent.KEYCODE_DEL) return true
        if (keyCode == KeyEvent.KEYCODE_ENTER) return true
        if (keyCode == KeyEvent.KEYCODE_TAB) return true
        // 方向键
        if (keyCode >= KeyEvent.KEYCODE_DPAD_UP && keyCode <= KeyEvent.KEYCODE_DPAD_RIGHT) return true
        return false
    }

    override fun processKeyUp(event: KeyEvent): Boolean {
        InputModeSwitcher.resetCharCase()
        return if (processFunctionKeys(event)) true
        else if (InputModeSwitcher.isChinese) processInput(event)
        else  false
    }

    private fun processFunctionKeys(event: KeyEvent): Boolean {
        return when (val keyCode = event.keyCode) {
            KeyEvent.KEYCODE_ESCAPE -> {
                // 只取消当前组字，不提交候选
                if (DictDecoder.isCandidatesEmpty) return false
                resetToIdleState()
                service.finishComposingText()
                true
            }
            KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> {
                if (InputModeSwitcher.isEnglish || DictDecoder.isCandidatesEmpty) return false
                mSkbCandidatesBarView.pageChange(KeyEvent.KEYCODE_DPAD_UP)
                true
            }
            KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_NUMPAD_ADD -> {
                if (InputModeSwitcher.isEnglish || DictDecoder.isCandidatesEmpty) return false
                mSkbCandidatesBarView.pageChange(KeyEvent.KEYCODE_DPAD_DOWN)
                true
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_SPACE -> {
                if (DictDecoder.isCandidatesEmpty || (DictDecoder.isAssociate && !mSkbCandidatesBarView.isActiveCand())) {
                    sendKeyEvent(keyCode)
                    resetToIdleState()
                } else {
                    chooseAndUpdate()
                }
                if(keyCode == KeyEvent.KEYCODE_SPACE && event.isCtrlPressed ){
                    InputModeSwitcher.switchModeForUserKey(InputModeSwitcher.USER_KEYCODE_LANG)
                    resetToIdleState()
                    Toast.makeText(context, if(InputModeSwitcher.isEnglish)"地铁输入法-英文" else "地铁输入法-拼音", Toast.LENGTH_LONG).show()
                }
                true
            }
            KeyEvent.KEYCODE_CLEAR -> {
                resetToIdleState()
                true
            }
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> {
                if (!DictDecoder.isCandidatesEmpty) {
                    resetToIdleState()
                    service.finishComposingText()
                }
                val wasEnglish = InputModeSwitcher.isEnglish
                InputModeSwitcher.handleShiftTap()
                if (wasEnglish != InputModeSwitcher.isEnglish) {
                    Toast.makeText(context, if (InputModeSwitcher.isEnglish) "地铁输入法-英文" else "地铁输入法-拼音", Toast.LENGTH_SHORT).show()
                }
                true
            }
            KeyEvent.KEYCODE_ENTER -> {
                if (DictDecoder.isCandidatesEmpty || DictDecoder.isAssociate) sendKeyEvent(keyCode)
                else commitDecInfoText(DictDecoder.composingStrForCommit)
                resetToIdleState()
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (!DictDecoder.isCandidatesEmpty) {
                    mSkbCandidatesBarView.updateActiveCandidateNo(keyCode)
                } else {
                    sendKeyEvent(keyCode)
                }
                true
            }
            KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP -> {
                mSkbCandidatesBarView.pageChange(keyCode)
                true
            }
            else -> false
        }
    }

    private fun processInput(event: KeyEvent): Boolean {
        val keyCode = event.keyCode
        val keyChar = event.unicodeChar
        val visibleNo = digitVisibleNo(keyCode, keyChar)
        return when {
            keyCode == KeyEvent.KEYCODE_DEL -> {
                if (DictDecoder.isCandidatesEmpty || DictDecoder.isAssociate) {
                    sendKeyEvent(keyCode)
                } else {
                    if(!InputDispatcher.isFinish){
                        InputDispatcher.deleteAction()
                    } else {
                        InputDispatcher.reset()
                    }
                    updateCandidate()
                }
                true
            }
            visibleNo != null -> {
                if (DictDecoder.isCandidatesEmpty) return false
                val position = mSkbCandidatesBarView.getVisibleCandPosition(visibleNo)
                if (position >= 0) chooseAndUpdate(position)
                true
            }
            Character.isLetter(keyChar) || keyCode == KeyEvent.KEYCODE_APOSTROPHE || keyCode == KeyEvent.KEYCODE_SEMICOLON -> {
                InputDispatcher.inputKeyCode(event)
                updateCandidate()
                true
            }
            keyChar != 0 -> {
                val ch = keyChar.toChar()
                val cn = if (InputModeSwitcher.isChinese) CnPunctuation.convert(ch)?.toString() else null
                if (!DictDecoder.isCandidatesEmpty && !DictDecoder.isAssociate) chooseAndUpdate()
                service.commitText(cn ?: ch.toString())
                true
            }
            keyCode != 0 -> {
                if (!DictDecoder.isCandidatesEmpty && !DictDecoder.isAssociate) chooseAndUpdate()
                sendKeyEvent(keyCode)
                resetToIdleState()
                true
            }
            else -> false
        }
    }

    /** 主键盘、小键盘数字映射到当前页序号：1-9 直接对应，0 表示第 10 个 */
    private fun digitVisibleNo(keyCode: Int, keyChar: Int): Int? = when {
        keyCode in KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_9 -> keyCode - KeyEvent.KEYCODE_0
        keyCode in KeyEvent.KEYCODE_NUMPAD_1..KeyEvent.KEYCODE_NUMPAD_9 -> keyCode - KeyEvent.KEYCODE_NUMPAD_0
        keyCode == KeyEvent.KEYCODE_0 || keyCode == KeyEvent.KEYCODE_NUMPAD_0 -> 10
        keyChar in '1'.code..'9'.code -> keyChar - '0'.code
        keyChar == '0'.code -> 10
        else -> null
    }

    fun resetToIdleState() {
        DictDecoder.reset()
        InputDispatcher.reset()
    }

    fun chooseAndUpdate(candId: Int = mSkbCandidatesBarView.getActiveCandNo()) {
        val choice = DictDecoder.chooseDecodingCandidate(candId)
        if (DictDecoder.isCandidatesEmpty || DictDecoder.isAssociate) {
            commitDecInfoText(choice)
            resetToIdleState()
        }
        PerfProbe.report(context)
    }

    private fun updateCandidate() {
        DictDecoder.updateDecodingCandidate()
        if (DictDecoder.isCandidatesEmpty) resetToIdleState()
    }

    inner class ChoiceNotifier internal constructor() : CandidateViewListener {
        override fun onClickChoice(choiceId: Int) {
            InputFeedbacks.clickFeedback(KeyboardManager.instance.currentContainer)
            chooseAndUpdate(choiceId)
        }

        override fun onLongClickChoice(choiceId: Int) {
            UserDictCandidateDeleter.confirmDelete(service, this@CandidateView, choiceId) {
                updateCandidate()
                mSkbCandidatesBarView.showCandidates()
            }
        }

        override fun onClickMore(level: Int) {}

        override fun onClickMenu(skbMenuMode: SkbMenuMode){}

        override fun onClickClearCandidate() {}

        override fun onClickClearClipBoard() {}
    }

    private fun sendKeyEvent(keyCode: Int) {
        when (keyCode) {
            KeyEvent.KEYCODE_ENTER -> service.sendEnterKeyEvent()
            in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT -> {
                service.sendCombinationKeyEvents(keyCode)
            }
            else -> service.sendCombinationKeyEvents(keyCode)
        }
    }

    private fun commitDecInfoText(resultText: String?) {
        resultText ?: return
        service.commitText(StringUtils.converted2FlowerTypeface(resultText))
        if (InputModeSwitcher.isEnglish){
            service.finishComposingText()
            if(appPrefs.input.abcSpaceAuto.getValue()) service.commitText(" ")
            resetToIdleState()
        }
    }

    override fun onStartInputView(editorInfo: EditorInfo, restarting: Boolean) {}

    override fun getKeyboardRect(): IntArray {
        val location = intArrayOf(0, 0).also { mSkbRoot.getLocationInWindow(it) }
        return intArrayOf(location[0], location[1], mFloatCandidateBarWidth, (instance.heightForCandidatesArea * 1.2.toInt()))
    }

    override fun showSymbols(symbols: Array<String>) {}

    override fun setConfiguration(newConfig: Configuration) {
        initView()
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int, candidatesEnd: Int) {}

    override fun onWindowShown() {}

    override fun onWindowHidden() {}
}