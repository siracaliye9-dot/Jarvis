package az.jarvis

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Google Gemini API ilə əlaqə (Jarvis-in "beyni", pulsuz plan). */
class GeminiClient(private val apiKey: String, private val model: String) {

    fun send(system: String, contents: JSONArray, functions: JSONArray): JSONObject {
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("maxOutputTokens", 16000).put("temperature", 0.7))

        if (functions.length() > 0) {
            body.put("tools", JSONArray().put(JSONObject().put("functionDeclarations", functions)))
        }

        return post(body)
    }

    private class HttpError(val code: Int, msg: String) : IOException(msg)

    /**
     * Google serverləri yüklü olanda (503) bir neçə dəfə yenidən cəhd edir,
     * limit dolanda (429) və ya alınmayanda ehtiyat modelə keçir.
     */
    private fun post(body: JSONObject): JSONObject {
        val models = listOf(model, "gemini-flash-latest", "gemini-flash-lite-latest").distinct()
        var last: Exception? = null
        for (m in models) {
            for (attempt in 0 until 3) {
                try {
                    return postOnce(m, body)
                } catch (e: HttpError) {
                    last = e
                    when (e.code) {
                        500, 502, 503, 504 -> Thread.sleep(1200L * (attempt + 1)) // yenidən cəhd
                        429, 404 -> break // bu modelin limiti/özü yoxdur: növbəti modelə
                        else -> throw e
                    }
                } catch (e: java.net.SocketTimeoutException) {
                    last = e
                    break
                }
            }
        }
        val code = (last as? HttpError)?.code
        throw IOException(
            when (code) {
                429 -> "pulsuz limit bir anlıq doldu, bir dəqiqə sonra yenidən deyin"
                500, 502, 503, 504 -> "Google serverləri hazırda çox yüklüdür, bir az sonra yenidən cəhd edin"
                else -> last?.message ?: "naməlum xəta"
            }
        )
    }

    private fun postOnce(useModel: String, body: JSONObject): JSONObject {
        val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$useModel:generateContent")
        val conn = url.openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.connectTimeout = 20_000
        conn.readTimeout = 90_000
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("x-goog-api-key", apiKey)
        try {
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val msg = runCatching {
                    JSONObject(text).getJSONObject("error").getString("message")
                }.getOrDefault(text)
                throw HttpError(code, "($code) $msg")
            }
            return JSONObject(text)
        } finally {
            conn.disconnect()
        }
    }

    private fun textOf(resp: JSONObject, fallback: String): String {
        val parts = resp.optJSONArray("candidates")?.optJSONObject(0)
            ?.optJSONObject("content")?.optJSONArray("parts") ?: return fallback
        return (0 until parts.length())
            .mapNotNull { parts.getJSONObject(it).optString("text").takeIf { t -> t.isNotBlank() } }
            .joinToString(" ").ifBlank { fallback }
    }

    /** Google axtarışı ilə canlı, aktual məlumat tapır. */
    fun search(query: String): String {
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text",
                    "Google'da ara ve güncel, doğru cevabı Türkçe, kısa (en fazla 4 cümle) ver: $query")))))
            .put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject())))
        return textOf(post(body), "sonuç bulunamadı")
    }

    /** Şəkli görüb izah edir. */
    fun describe(imageB64: String, question: String): String {
        val contents = JSONArray().put(
            JSONObject().put("role", "user").put(
                "parts", JSONArray()
                    .put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", imageB64)))
                    .put(JSONObject().put("text", question))
            )
        )
        val resp = send(
            "Sen bir görme asistanısın. Fotoğraftakileri Türkçe, net ve kısa (2-4 cümle) anlat: " +
                "nesneleri tanımla, ne işe yaradıklarını açıkla, yazı varsa oku. Emin değilsen tahminini söyle.",
            contents, JSONArray()
        )
        return textOf(resp, "anlaşılamadı")
    }
}
