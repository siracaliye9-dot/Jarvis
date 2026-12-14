package az.jarvis

import android.content.Context

/** Ayarlar telefonda yadda saxlanılır. */
object Prefs {
    const val DEFAULT_MODEL = "gemini-flash-latest"

    private fun p(c: Context) = c.getSharedPreferences("jarvis", Context.MODE_PRIVATE)

    fun geminiKey(c: Context): String = p(c).getString("gemini_key", "") ?: ""
    fun model(c: Context): String = (p(c).getString("model", "") ?: "").ifBlank { DEFAULT_MODEL }
    fun userName(c: Context): String = p(c).getString("user_name", "") ?: ""

    fun save(c: Context, key: String, model: String, name: String) {
        p(c).edit()
            .putString("gemini_key", key.trim())
            .putString("model", model.trim())
            .putString("user_name", name.trim())
            .apply()
    }
}
