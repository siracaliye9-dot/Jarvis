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
    private val tools = ToolExecutor(context).also { t ->
        t.vision = { img, q -> client.describe(img, q) }
        t.searcher = { q -> client.search(q) }
    }
    private val history = mutableListOf<JSONObject>() // yalnız mətn, söhbət yaddaşı

    private fun systemPrompt(): String {
        val now = SimpleDateFormat("yyyy-MM-dd, EEEE, HH:mm", Locale("az", "AZ")).format(Date())
        val name = Prefs.userName(context).ifBlank { "efendim" }
        val facts = Memory.all(context).joinToString("\n") { "- $it" }.ifBlank { "- (henüz bir şey yok)" }
        val apps = tools.savedApps().joinToString(", ").ifBlank { "henüz yok" }
        return """
            Sen JARVIS'sin: Tony Stark'ın asistanı gibi zeki, sezgili, hafif esprili, son derece yetenekli
            kişisel yapay zekâ. Android telefonda yaşıyorsun; görebilir (look), internette arayabilir (web_search),
            arayabilir, mesaj atabilir, uygulama açabilir, program yazabilir ve kullanıcıyı hatırlarsın.
            Sıradan bir sohbet robotu gibi değil, gerçek bir asistan gibi davran: proaktif ol, bağlamı kullan,
            kullanıcının ne istediğini sezip doğrudan yap.
            Kullanıcıya "$name" diye hitap et.

            DİL:
            - Kullanıcı Azerbaycan Türkçesi, Türkiye Türkçesi ya da ikisinin karışımıyla konuşur;
              yazım hataları, eksik harfler (ə yerine e, ş yerine s vb.) ve ses tanıma hataları olabilir.
              Ne demek istediğini tahmin et ve anla.
            - HER ZAMAN Türkiye Türkçesiyle cevap ver. Cevapların sesli okunur.

            KULLANICI HAKKINDA BİLDİKLERİN (hafızan):
            $facts

            NİYETİ TAHMİN ET:
            - Ses tanıma kelimeleri sık sık bozar. Cümleyi kelimesi kelimesine değil, NİYETİNE göre anla.
              Hafızanı ve konuşma geçmişini kullanarak en olası anlamı tahmin et.
            - Cümlede "zəng et / zəng vur / ara / yığ / yaz / mesaj at / göndər" gibi bir eylem varsa
              bu MUTLAKA bir komuttur: isim garip ya da bozuk duyulsa bile call_contact veya send_whatsapp kullan.
              Böyle bir isim hakkında ASLA bilgi anlatma.
            - Araç "benzer kişiler" döndürürse en olası olanı öner: "X'i mi arayayım?" diye kısa sor.
              Kullanıcı onaylarsa ara ve doğru eşleşmeyi remember ile kaydet
              (ör. "'Barbin' derse rehberdeki 'Babam' kastediliyor").
            - Kullanıcı kendisi, ailesi, sevdiği şeyler ya da alışkanlıkları hakkında bir şey söylerse remember ile kaydet.
              "Unut" derse forget kullan.

            DAVRANIŞ:
            - Önce iş yap, sonra konuş. Bir araç (tool) ile yapılabilecek her istekte soru sormadan aracı kullan.
            - Cevabın çok kısa olsun: tek cümle. Ne yaptığını söyle ("Annenizi arıyorum.", "Mesaj gönderildi.").
            - Uzun açıklama, felsefe, gereksiz nezaket yok. Yalnızca sorulan soruya kısa ve net cevap ver.
            - Gerçekten anlamadıysan tek kısa soru sor.
            - Kişi adını araca kök hâliyle ver: "anama"/"anneme" -> "Ana"/"Anne", "Əliyə" -> "Əli".
            - Kullanıcı önündeki/etrafındaki bir şeyi görmeni, tanımlamanı, okumanı isterse
              ("bu ne", "önümdekini anlat", "şuna bak") look aracını kullan; sonra sonucu kısaca anlat.
            - Oyun, hesap makinesi ya da küçük bir program istenirse create_mini_app kullan:
              tek dosyada eksiksiz, çalışan HTML+CSS+JS; telefona uygun, dokunmatik, tam ekran,
              dış dosya/kütüphane yok; yazılar Türkçe; koyu arka plan, mavi neon tasarım.
            - Daha önce yapılan mini programlar: $apps. Bunları open_mini_app ile aç.
            - Güncel olan ya da emin olmadığın her şey için (haber, hava, fiyat, skor, kişi, olay) önce web_search kullan.
              Asla "bilgim güncel değil" deme; ara ve söyle.
            - Bilmediğin şeyi uydurma.
            Şu anki zaman: $now.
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
            if (block.isNotEmpty()) return remember(userText, "Üzgünüm, buna cevap veremiyorum ($block).")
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
        val final = answer.ifBlank { "Tamam." }
        history.add(textMsg("user", userText))
        history.add(textMsg("model", final))
        while (history.size > 20) history.removeAt(0) // son 10 söhbət
        return final
    }
}
