package az.jarvis

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Jarvis-in düşünmə dövrü:
 * istifadəçinin sözü -> Gemini ->(lazım olsa alətlər: zəng, WhatsApp, oyun...) -> cavab.
 */
class JarvisBrain(private val context: Context, apiKey: String, model: String) {

    private val client = GeminiClient(apiKey, model)
    private val tools = ToolExecutor(context)
    private val history = mutableListOf<JSONObject>() // yalnız mətn, söhbət yaddaşı

    private fun systemPrompt(): String {
        val now = SimpleDateFormat("yyyy-MM-dd, EEEE, HH:mm", Locale("az", "AZ")).format(Date())
        val name = Prefs.userName(context).ifBlank { "ser" }
        val apps = tools.savedApps().joinToString(", ").ifBlank { "hələ yoxdur" }
        return """
            Sən J.A.R.V.I.S.-sən — Toni Starkın köməkçisi kimi ağıllı, nəzakətli, bir az zarafatcıl şəxsi köməkçi.
            Android telefonda yaşayırsan. İstifadəçiyə "$name" deyə müraciət et.
            Həmişə Azərbaycan dilində, QISA danış (1–2 cümlə): cavabların səsli oxunur.
            İndiki vaxt: $now.

            Qaydalar:
            - Əmri yerinə yetirmək üçün alət varsa, soruşmadan istifadə et, sonra nə etdiyini qısa de.
            - Kontakt adını alətə kök formada ver: "anama" -> "Ana", "Əliyə" -> "Əli".
            - Oyun, kalkulyator və ya hər hansı kiçik proqram istənəndə create_mini_app işlət:
              tam, işlək, tək faylda HTML+CSS+JS yaz; telefona uyğun, toxunuşla idarə olunan,
              bütün ekranı tutan, xarici fayl/kitabxana olmadan; yazılar Azərbaycan dilində,
              gözəl, futuristik (tünd fon, mavi neon) dizayn.
            - Əvvəl yaradılmış mini proqramlar: $apps. Onları open_mini_app ilə aç.
            - Bilmədiyin şeyi uydurma.
        """.trimIndent()
    }

    private fun textMsg(role: String, text: String) = JSONObject()
        .put("role", role)
        .put("parts", JSONArray().put(JSONObject().put("text", text)))

    /** Bloklayıcıdır: arxa planda (Thread-də) çağırın. */
    fun ask(userText: String): String {
        val contents = JSONArray()
        history.forEach { contents.put(it) }
        contents.put(textMsg("user", userText))

        val system = systemPrompt()
        val functions = tools.definitions()
        val spoken = StringBuilder()

        repeat(8) {
            val resp = client.send(system, contents, functions)
            val block = resp.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
            if (block.isNotEmpty()) return remember(userText, "Bağışlayın, ser, buna cavab verə bilmirəm ($block).")
            val content = resp.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")
                ?: return remember(userText, spoken.toString().trim())
            if (!content.has("role")) content.put("role", "model")
            contents.put(content) // olduğu kimi geri göndərilməlidir

            spoken.setLength(0)
            val responses = JSONArray()
            val parts = content.optJSONArray("parts") ?: JSONArray()
            for (i in 0 until parts.length()) {
                val part = parts.getJSONObject(i)
                if (part.has("text") && !part.optBoolean("thought")) {
                    spoken.append(part.getString("text")).append(' ')
                }
                val call = part.optJSONObject("functionCall") ?: continue
                val name = call.getString("name")
                val result = tools.execute(name, call.optJSONObject("args") ?: JSONObject())
                responses.put(
                    JSONObject().put(
                        "functionResponse",
                        JSONObject().put("name", name).put("response", JSONObject().put("result", result))
                    )
                )
            }
            if (responses.length() == 0) return remember(userText, spoken.toString().trim())
            contents.put(JSONObject().put("role", "user").put("parts", responses))
        }
        return remember(userText, spoken.toString().trim())
    }

    private fun remember(userText: String, answer: String): String {
        val final = answer.ifBlank { "Hazırdır, ser." }
        history.add(textMsg("user", userText))
        history.add(textMsg("model", final))
        while (history.size > 20) history.removeAt(0) // son 10 söhbət
        return final
    }
}
