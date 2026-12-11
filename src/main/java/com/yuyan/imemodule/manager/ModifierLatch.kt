package com.yuyan.imemodule.manager

/**
 * PC 修饰键（Ctrl / Alt / Shift）的粘滞状态。只保存状态，不发键，便于单测。
 *
 * 单击：ARMED，下一个字母键消费后回到 OFF。
 * ARMED 状态下 [lockWindowMs] 内再点一次：LOCKED，一直生效到再次点击。
 * LOCKED 状态下再点：OFF。
 */
class ModifierLatch(private val lockWindowMs: Long = 400L) {

    enum class Modifier { CTRL, ALT, SHIFT }

    enum class Mode { OFF, ARMED, LOCKED }

    private val modes = Array(Modifier.values().size) { Mode.OFF }
    private val armedAt = LongArray(modes.size)

    fun mode(modifier: Modifier): Mode = modes[modifier.ordinal]

    fun isActive(modifier: Modifier): Boolean = mode(modifier) != Mode.OFF

    fun anyActive(): Boolean = modes.any { it != Mode.OFF }

    fun ctrlActive(): Boolean = isActive(Modifier.CTRL)

    fun altActive(): Boolean = isActive(Modifier.ALT)

    fun shiftActive(): Boolean = isActive(Modifier.SHIFT)

    /** 返回点击后的状态，供按键显示刷新用。 */
    fun onTap(modifier: Modifier, nowMs: Long): Mode {
        val i = modifier.ordinal
        modes[i] = when (modes[i]) {
            Mode.OFF -> {
                armedAt[i] = nowMs
                Mode.ARMED
            }
            Mode.ARMED -> if (nowMs - armedAt[i] <= lockWindowMs) Mode.LOCKED else Mode.OFF
            Mode.LOCKED -> Mode.OFF
        }
        return modes[i]
    }

    /** 发完一次组合键后调用。一次性状态复位，锁定状态保留。 */
    fun consume() {
        for (i in modes.indices) {
            if (modes[i] == Mode.ARMED) modes[i] = Mode.OFF
        }
    }

    fun reset() {
        for (i in modes.indices) modes[i] = Mode.OFF
    }

    /** 按键标签后缀，用来提示当前状态。 */
    fun marker(modifier: Modifier): String = when (mode(modifier)) {
        Mode.OFF -> ""
        Mode.ARMED -> "·"
        Mode.LOCKED -> "●"
    }

    companion object {
        val shared = ModifierLatch()
    }
}
