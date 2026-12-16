
package com.block.song

import android.content.Context
import android.content.SharedPreferences

object Prefs {

    private const val PREF_NAME = "block_song_settings"
    private const val KEY_MONITOR_VOL = "monitor_volume"

    private fun prefs(ctx: Context): SharedPreferences {
        return ctx.getSharedPreferences(
            PREF_NAME,
            Context.MODE_PRIVATE
        )
    }

    fun monitorVol(ctx: Context): Int {
        return prefs(ctx).getInt(KEY_MONITOR_VOL, 50)
            .coerceIn(0, 100)
    }

    fun setMonitorVol(ctx: Context, volume: Int) {
        prefs(ctx).edit()
            .putInt(KEY_MONITOR_VOL, volume.coerceIn(0, 100))
            .apply()
    }
}
