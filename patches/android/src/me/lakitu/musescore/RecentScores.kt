package me.lakitu.musescore

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class RecentScore(val path: String, val title: String, val time: Long)

/**
 * Recent scores list owned by the native front end. The engine keeps its own
 * list for the QML shell; the native home screen works without a running
 * engine, so it stores its own entries in SharedPreferences.
 */
object RecentScores {
    private const val PREFS = "native_shell"
    private const val KEY = "recent_scores"
    private const val MAX = 30

    fun list(context: Context): List<RecentScore> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        val out = ArrayList<RecentScore>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val path = o.optString("path")
                if (path.isNotEmpty() && File(path).exists()) {
                    out.add(RecentScore(path, o.optString("title", File(path).name), o.optLong("time")))
                }
            }
        } catch (_: Throwable) {
            return emptyList()
        }
        return out
    }

    fun touch(context: Context, path: String, title: String?) {
        if (path.isEmpty()) return
        val items = list(context).toMutableList()
        items.removeAll { it.path == path }
        val name = if (!title.isNullOrBlank()) title else File(path).nameWithoutExtension
        items.add(0, RecentScore(path, name, System.currentTimeMillis()))
        while (items.size > MAX) {
            items.removeAt(items.size - 1)
        }
        save(context, items)
    }

    fun clear(context: Context) {
        save(context, emptyList())
    }

    /**
     * Deletes the score file and drops the entry from the recent list.
     * A .mscz is a single file; a .mscx is a directory container that also
     * holds META-INF/Thumbnails/etc., so delete it recursively.
     */
    fun delete(context: Context, path: String) {
        val file = File(path)
        if (file.isDirectory) {
            file.walkBottomUp().forEach { it.delete() }
        } else {
            file.delete()
        }
        remove(context, path)
    }

    fun remove(context: Context, path: String) {
        val items = list(context).filter { it.path != path }
        save(context, items)
    }

    private fun save(context: Context, items: List<RecentScore>) {
        val arr = JSONArray()
        for (item in items) {
            arr.put(JSONObject().put("path", item.path).put("title", item.title).put("time", item.time))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, arr.toString()).apply()
    }
}
