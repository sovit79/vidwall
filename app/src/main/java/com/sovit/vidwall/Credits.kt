package com.sovit.vidwall

import android.content.Context
import androidx.core.content.edit

/** 벽홈/잠금 배경 변경 횟수(크레딧) 관리. SharedPreferences "vidwall". */
object Credits {
    private const val KEY_CREDITS = "credits"
    const val FREE_INITIAL = 3

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(VideoRepo.PREFS, Context.MODE_PRIVATE)

    fun balance(ctx: Context): Int {
        val p = prefs(ctx)
        if (!p.contains(KEY_CREDITS)) {
            p.edit { putInt(KEY_CREDITS, FREE_INITIAL) }
            return FREE_INITIAL
        }
        return p.getInt(KEY_CREDITS, 0).coerceAtLeast(0)
    }

    fun add(ctx: Context, amount: Int) {
        val p = prefs(ctx)
        val cur = if (p.contains(KEY_CREDITS)) p.getInt(KEY_CREDITS, 0) else FREE_INITIAL
        p.edit { putInt(KEY_CREDITS, cur + amount) }
    }

    /** 1회 차감. 부족하면 false. */
    fun consume(ctx: Context): Boolean {
        val b = balance(ctx)
        if (b <= 0) return false
        prefs(ctx).edit { putInt(KEY_CREDITS, b - 1) }
        return true
    }
}
