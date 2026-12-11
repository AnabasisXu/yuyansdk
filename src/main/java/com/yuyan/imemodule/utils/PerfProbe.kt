package com.yuyan.imemodule.utils

import android.content.Context
import android.util.Log
import android.widget.Toast

/**
 * 临时性能诊断：统计每个按键的 Rime 查询耗时与候选栏刷新耗时。
 * 每次上屏后用 Toast 汇报，便于在无 logcat 的设备上直接读数。
 * 定位完卡顿后把 ENABLED 置为 false，或整体移除本文件与调用点。
 */
object PerfProbe {
    private const val TAG = "metroInput-perf"

    /** 诊断开关：正式版置 false。 */
    const val ENABLED = true

    private var rimeSum = 0L
    private var rimeMax = 0L
    private var uiSum = 0L
    private var uiMax = 0L
    private var keys = 0

    @Synchronized
    fun rime(ms: Long) {
        if (!ENABLED) return
        rimeSum += ms
        if (ms > rimeMax) rimeMax = ms
        keys++
        Log.d(TAG, "rime=${ms}ms")
    }

    @Synchronized
    fun ui(ms: Long) {
        if (!ENABLED) return
        uiSum += ms
        if (ms > uiMax) uiMax = ms
        Log.d(TAG, "ui=${ms}ms")
    }

    /** 上屏后汇报本轮统计并清零。 */
    @Synchronized
    fun report(context: Context) {
        if (!ENABLED || keys == 0) return
        val msg = "诊断:键$keys Rime均${rimeSum / keys}峰${rimeMax} UI均${uiSum / keys}峰${uiMax}"
        Log.d(TAG, msg)
        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        clear()
    }

    @Synchronized
    fun clear() {
        rimeSum = 0
        rimeMax = 0
        uiSum = 0
        uiMax = 0
        keys = 0
    }
}
