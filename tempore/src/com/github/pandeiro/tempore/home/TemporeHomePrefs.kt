package com.github.pandeiro.tempore.home

import android.content.Context
import java.util.Calendar

/**
 * Fork-owned Home preferences (spec §9.3): the day's genre picks, so the row is
 * stable across recomposition and relaunch, and the last time each genre was
 * shown, so the random slots rotate instead of repeating.
 */
object TemporeHomePrefs {
    private const val FILE = "tempore_home_prefs"
    private const val KEY_PICKS_PREFIX = "genre_picks_"
    private const val KEY_LAST_SHOWN = "genre_last_shown"
    private const val PICKS_VERSION = "v2"

    private const val RECORD_SEPARATOR = '\n'
    private const val FIELD_SEPARATOR = '\u0001'

    /** Local calendar day, e.g. 20261208. Avoids java.time (minSdk 24, no desugaring). */
    fun dayKey(now: Long): String {
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = now
        return "%04d%02d%02d".format(
            calendar.get(Calendar.YEAR),
            calendar.get(Calendar.MONTH) + 1,
            calendar.get(Calendar.DAY_OF_MONTH),
        )
    }

    fun picksKey(dayKey: String, serverId: String?): String =
        KEY_PICKS_PREFIX + PICKS_VERSION + "_" + dayKey + "_" + (serverId ?: "")

    fun loadPicks(context: Context, key: String): List<GenreTile>? {
        val stored = prefs(context).getString(key, null) ?: return null
        if (stored.isEmpty()) return null
        return stored.split(RECORD_SEPARATOR).mapNotNull { record ->
            val fields = record.split(FIELD_SEPARATOR)
            if (fields.size != 3 && fields.size != 4) return@mapNotNull null
            val count = fields[1].toIntOrNull() ?: return@mapNotNull null
            val accent = fields[2].toIntOrNull() ?: return@mapNotNull null
            val capped = fields.size == 4 && fields[3] == "1"
            GenreTile(fields[0], count, accent, capped)
        }.ifEmpty { null }
    }

    fun savePicks(context: Context, key: String, tiles: List<GenreTile>) {
        val stored = tiles.joinToString(RECORD_SEPARATOR.toString()) {
            listOf(
                it.name,
                it.albumCount.toString(),
                it.accentIndex.toString(),
                if (it.capped) "1" else "0",
            ).joinToString(FIELD_SEPARATOR.toString())
        }
        prefs(context).edit().putString(key, stored).apply()
    }

    fun loadLastShown(context: Context): MutableMap<String, Long> {
        val stored = prefs(context).getString(KEY_LAST_SHOWN, null).orEmpty()
        val shown = HashMap<String, Long>()
        if (stored.isEmpty()) return shown
        for (record in stored.split(RECORD_SEPARATOR)) {
            val separator = record.lastIndexOf(FIELD_SEPARATOR)
            if (separator <= 0) continue
            val timestamp = record.substring(separator + 1).toLongOrNull() ?: continue
            shown[record.substring(0, separator)] = timestamp
        }
        return shown
    }

    fun saveLastShown(context: Context, shown: Map<String, Long>) {
        val stored = shown.entries.joinToString(RECORD_SEPARATOR.toString()) {
            it.key + FIELD_SEPARATOR + it.value
        }
        prefs(context).edit().putString(KEY_LAST_SHOWN, stored).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
