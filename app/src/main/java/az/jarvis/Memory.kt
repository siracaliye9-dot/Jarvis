package az.jarvis

import android.content.Context
import org.json.JSONArray

/** Jarvis-in uzunmüddətli yaddaşı: istifadəçi haqqında öyrəndikləri. */
object Memory {
    private const val KEY = "facts"
    private const val MAX = 60

    private fun p(c: Context) = c.getSharedPreferences("jarvis_memory", Context.MODE_PRIVATE)

    fun all(c: Context): List<String> {
        val arr = runCatching { JSONArray(p(c).getString(KEY, "[]")) }.getOrDefault(JSONArray())
        return (0 until arr.length()).map { arr.getString(it) }
    }

    private fun save(c: Context, list: List<String>) {
        p(c).edit().putString(KEY, JSONArray(list.takeLast(MAX)).toString()).apply()
    }

    fun add(c: Context, fact: String) {
        val f = fact.trim()
        if (f.isEmpty()) return
        save(c, all(c).filterNot { it.equals(f, true) } + f)
    }

    fun remove(c: Context, part: String): Boolean {
        val before = all(c)
        val after = before.filterNot { it.contains(part.trim(), true) }
        save(c, after)
        return after.size != before.size
    }
}
