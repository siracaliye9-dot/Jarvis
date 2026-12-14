package az.jarvis

import android.Manifest
import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Jarvis-in "əlləri": telefonda real işlər görən alətlər. */
class ToolExecutor(private val ctx: Context) {

    private val appsDir = File(ctx.filesDir, "apps").apply { mkdirs() }

    // ---------- Süni intellekt üçün alətlərin təsviri ----------

    fun definitions(): JSONArray = JSONArray()
        .put(tool("call_contact", "Kontakta və ya nömrəyə telefon zəngi edir.",
            mapOf("contact" to "Kontaktın adı (kök formada) və ya telefon nömrəsi"), listOf("contact")))
        .put(tool("send_whatsapp", "WhatsApp-da kontakta mesaj yazıb göndərir.",
            mapOf("contact" to "Kontaktın adı (kök formada) və ya nömrə",
                "message" to "Göndəriləcək mesajın mətni"), listOf("contact", "message")))
        .put(tool("play_music", "Musiqi qoşur (Spotify, YouTube Music və s. vasitəsilə). Boş sorğu musiqi proqramını açır.",
            mapOf("query" to "Mahnı, ifaçı və ya janr"), listOf()))
        .put(tool("play_video", "YouTube-da video axtarıb açır.",
            mapOf("query" to "Nə axtarılsın"), listOf("query")))
        .put(tool("record_video", "Kameranı video çəkmə rejimində açır.", mapOf(), listOf()))
        .put(tool("web_search", "İnternette Google ile canlı arama yapar: haberler, hava durumu, döviz, fiyatlar, maç skorları, güncel olaylar, bilmediğin her şey.",
            mapOf("query" to "Aranacak şey"), listOf("query")))
        .put(tool("look", "Kamerayı açar, kullanıcı fotoğraf çeker, sen fotoğrafa bakıp anlatırsın. 'Önümdekini göster/anlat', 'bu ne', 'etrafıma bak', 'şunu oku' gibi isteklerde kullan.",
            mapOf("question" to "Fotoğrafla ilgili ne sorulduğu (ör. 'Bu nesne nedir, ne işe yarar?')"), listOf()))
        .put(tool("take_photo", "Kameranı şəkil çəkmə rejimində açır.", mapOf(), listOf()))
        .put(tool("open_app", "Telefonda quraşdırılmış proqramı adına görə açır (Instagram, Telegram, Kamera...).",
            mapOf("name" to "Proqramın adı"), listOf("name")))
        .put(tool("open_url", "Brauzerdə link açır. Google axtarışı üçün https://www.google.com/search?q=... istifadə et.",
            mapOf("url" to "Tam link"), listOf("url")))
        .put(tool("set_alarm", "Zəngli saat qurur.",
            mapOf("hour" to "Saat (0-23)", "minute" to "Dəqiqə (0-59)", "label" to "Qeyd"), listOf("hour", "minute")))
        .put(tool("set_timer", "Taymer qurur.",
            mapOf("seconds" to "Neçə saniyə", "label" to "Qeyd"), listOf("seconds")))
        .put(tool("flashlight", "Fənəri yandırır və ya söndürür.",
            mapOf("on" to "\"true\" yandır, \"false\" söndür"), listOf("on")))
        .put(tool("create_mini_app", "Yeni oyun və ya kiçik proqram yaradıb dərhal ekranda açır.",
            mapOf("name" to "Qısa ad (məs. 'Köstəbək oyunu')",
                "html" to "Tam, tək faylda işlək HTML sənədi (CSS və JS daxil)"), listOf("name", "html")))
        .put(tool("remember", "Kullanıcı hakkında kalıcı olarak hatırlanacak bir bilgiyi kaydeder (ör. 'annesi rehberde Mama diye kayıtlı', 'Tarkan sever', 'adı Rəşad').",
            mapOf("fact" to "Kısa bilgi cümlesi"), listOf("fact")))
        .put(tool("forget", "Hatırlanan bir bilgiyi siler.",
            mapOf("fact" to "Silinecek bilginin bir parçası"), listOf("fact")))
        .put(tool("open_mini_app", "Əvvəl yaradılmış oyunu/proqramı açır.",
            mapOf("name" to "Proqramın adı"), listOf("name")))

    private fun tool(name: String, desc: String, props: Map<String, String>, required: List<String>): JSONObject {
        val fn = JSONObject().put("name", name).put("description", desc)
        if (props.isNotEmpty()) {
            val p = JSONObject()
            props.forEach { (k, v) -> p.put(k, JSONObject().put("type", "string").put("description", v)) }
            fn.put("parameters", JSONObject().put("type", "object").put("properties", p).put("required", JSONArray(required)))
        }
        return fn
    }

    // ---------- İcra ----------

    fun execute(name: String, input: JSONObject): String = try {
        when (name) {
            "call_contact" -> call(input.getString("contact"))
            "send_whatsapp" -> whatsapp(input.getString("contact"), input.getString("message"))
            "play_music" -> music(input.optString("query"))
            "play_video" -> launch(Intent(Intent.ACTION_VIEW,
                Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(input.getString("query")))),
                "YouTube açıldı")
            "record_video" -> launch(Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA), "Kamera video rejimində açıldı")
            "web_search" -> "Arama sonucu: " + (searcher?.invoke(input.getString("query")) ?: "arama yapılamadı")
            "look" -> look(input.optString("question").ifBlank { "Ne görüyorsun? Kısaca anlat." })
            "take_photo" -> launch(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "Kamera açıldı")
            "open_app" -> openApp(input.getString("name"))
            "open_url" -> launch(Intent(Intent.ACTION_VIEW, Uri.parse(input.getString("url"))), "Link açıldı")
            "set_alarm" -> launch(Intent(AlarmClock.ACTION_SET_ALARM)
                .putExtra(AlarmClock.EXTRA_HOUR, input.getString("hour").trim().toInt())
                .putExtra(AlarmClock.EXTRA_MINUTES, input.getString("minute").trim().toInt())
                .putExtra(AlarmClock.EXTRA_MESSAGE, input.optString("label", "Jarvis"))
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true), "Zəngli saat quruldu")
            "set_timer" -> launch(Intent(AlarmClock.ACTION_SET_TIMER)
                .putExtra(AlarmClock.EXTRA_LENGTH, input.getString("seconds").trim().toInt())
                .putExtra(AlarmClock.EXTRA_MESSAGE, input.optString("label", "Jarvis"))
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true), "Taymer quruldu")
            "flashlight" -> torch(input.optString("on", "true").contains("true"))
            "create_mini_app" -> createMiniApp(input.getString("name"), input.getString("html"))
            "open_mini_app" -> openMiniApp(input.getString("name"))
            "remember" -> { Memory.add(ctx, input.getString("fact")); "Kaydedildi" }
            "forget" -> if (Memory.remove(ctx, input.getString("fact"))) "Silindi" else "Böyle bir bilgi yok"
            else -> "Naməlum alət: $name"
        }
    } catch (e: Exception) {
        "Xəta: ${e.message}"
    }

    private fun launch(intent: Intent, ok: String): String = try {
        ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        ok
    } catch (e: ActivityNotFoundException) {
        "Bunu aça biləcək proqram tapılmadı"
    }

    private fun granted(perm: String) = ctx.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED

    // ---------- Kontaktlar və zəng ----------

    private var lastCandidates: List<String> = emptyList()

    private fun norm(s: String) = s.lowercase(java.util.Locale.ROOT)
        .replace('ə', 'e').replace('ı', 'i').replace("i̇", "i").replace('ş', 's').replace('ç', 'c')
        .replace('ğ', 'g').replace('ö', 'o').replace('ü', 'u').replace('x', 'h').replace('q', 'g')
        .replace(Regex("[^a-z0-9 ]"), " ").replace(Regex(" +"), " ").trim()

    private fun lev(a: String, b: String): Int {
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]; d[0] = i
            for (j in 1..b.length) {
                val tmp = d[j]
                d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return d[b.length]
    }

    private fun sim(a: String, b: String): Double =
        if (a.isEmpty() || b.isEmpty()) 0.0 else 1.0 - lev(a, b).toDouble() / maxOf(a.length, b.length)

    /** Səs tanıma adı korlasa belə, ən çox bənzəyən kontaktı tapır. */
    private fun score(query: String, contact: String): Double {
        val q = norm(query); val c = norm(contact)
        if (q.isEmpty() || c.isEmpty()) return 0.0
        if (q == c) return 1.0
        if (q.length >= 3 && c.contains(q)) return 0.95
        var best = sim(q, c)
        for (qw in q.split(' ')) for (cw in c.split(' ')) {
            if (qw.length < 2 || cw.length < 2) continue
            best = maxOf(best, when {
                qw == cw -> 0.92
                cw.length >= 3 && qw.startsWith(cw) -> 0.88   // "anama" -> "ana"
                qw.length >= 3 && cw.startsWith(qw) -> 0.85
                else -> sim(qw, cw) * 0.92
            })
        }
        return best
    }

    private fun allContacts(): List<Pair<String, String>> {
        val list = mutableListOf<Pair<String, String>>()
        ctx.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER),
            null, null, null
        )?.use { c ->
            while (c.moveToNext()) {
                val n = c.getString(0) ?: continue
                val num = c.getString(1) ?: continue
                list += n to num
            }
        }
        return list.distinctBy { it.first }
    }

    /** Adı kontaktlarda axtarır. Qaytarır: (ad, nömrə) və ya null (bənzərlər lastCandidates-də). */
    private fun findContact(query: String): Pair<String, String>? {
        lastCandidates = emptyList()
        if (query.count { it.isDigit() } >= 5) return query to query
        if (!granted(Manifest.permission.READ_CONTACTS)) return null
        val ranked = allContacts().map { it to score(query, it.first) }.sortedByDescending { it.second }
        val top = ranked.firstOrNull() ?: return null
        val second = ranked.getOrNull(1)?.second ?: 0.0
        // aydın qalib varsa — birbaşa onu seçirik
        if (top.second >= 0.80 || (top.second >= 0.62 && top.second - second >= 0.15)) return top.first
        lastCandidates = ranked.filter { it.second >= 0.40 }.take(4).map { it.first.first }
        return null
    }

    private fun notFound(contact: String): String {
        if (!granted(Manifest.permission.READ_CONTACTS)) return "Rehber izni verilmemiş"
        return if (lastCandidates.isNotEmpty())
            "'$contact' tam bulunamadı. Benzer kişiler: ${lastCandidates.joinToString()}. " +
                "Kullanıcıya bunlardan hangisini kastettiğini kısaca sor."
        else "'$contact' adlı kişi rehberde yok. Kullanıcıya kimi kastettiğini sor."
    }

    private fun call(contact: String): String {
        val (name, number) = findContact(contact) ?: return notFound(contact)
        val uri = Uri.parse("tel:" + Uri.encode(number))
        return if (granted(Manifest.permission.CALL_PHONE)) {
            launch(Intent(Intent.ACTION_CALL, uri), "$name ($number) aranıyor")
        } else {
            launch(Intent(Intent.ACTION_DIAL, uri), "$name numarası çevrildi, arama izni olmadığı için kullanıcı tuşa basmalı")
        }
    }

    // ---------- WhatsApp ----------

    /** Nömrəni beynəlxalq formata salır (Azərbaycan: 050... -> 99450...). */
    private fun intlNumber(raw: String): String {
        val d = raw.filter { it.isDigit() }
        return when {
            raw.trim().startsWith("+") -> d
            d.startsWith("00") -> d.drop(2)
            d.startsWith("0") && d.length == 10 -> "994" + d.drop(1)
            d.length == 9 -> "994$d"
            else -> d
        }
    }

    private fun whatsapp(contact: String, message: String): String {
        val (name, number) = findContact(contact) ?: return notFound(contact)
        val url = "https://api.whatsapp.com/send?phone=${intlNumber(number)}&text=${Uri.encode(message)}"
        WhatsAppSendService.pendingUntil = System.currentTimeMillis() + 20_000
        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            try {
                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return if (WhatsAppSendService.instance != null)
                    "$name üçün mesaj yazıldı və göndərilir"
                else
                    "$name üçün mesaj yazıldı. Avtomatik göndərmə aktiv deyil, istifadəçi 'Göndər' düyməsini basmalıdır"
            } catch (_: ActivityNotFoundException) { }
        }
        WhatsAppSendService.pendingUntil = 0
        return "WhatsApp quraşdırılmayıb"
    }

    // ---------- Görmə (kamera + süni intellekt) ----------

    /** JarvisBrain tərəfindən verilir: (base64 şəkil, sual) -> izah */
    var vision: ((String, String) -> String)? = null
    var searcher: ((String) -> String)? = null

    private fun look(question: String): String {
        val file = CameraBridge.capture() ?: return "Fotoğraf çekilmedi (kullanıcı vazgeçti ya da kamera açılmadı)"
        val b64 = encodeImage(file) ?: return "Fotoğraf okunamadı"
        return try {
            "Fotoğrafta görülen: " + (vision?.invoke(b64, question) ?: "analiz edilemedi")
        } catch (e: Exception) {
            "Görüntü analiz edilemedi: ${e.message}"
        }
    }

    private fun encodeImage(file: File): String? {
        val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1280) sample *= 2
        val bmp = android.graphics.BitmapFactory.decodeFile(
            file.absolutePath, android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: return null
        val out = java.io.ByteArrayOutputStream()
        bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, out)
        bmp.recycle()
        return android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
    }

    // ---------- Musiqi, proqramlar, fənər ----------

    private fun music(query: String): String {
        if (query.isBlank()) {
            return launch(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_MUSIC),
                "Musiqi proqramı açıldı")
        }
        val search = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            .putExtra(SearchManager.QUERY, query)
            .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
        val r = launch(search, "'$query' qoşulur")
        if (r.startsWith("'")) return r
        return launch(Intent(Intent.ACTION_VIEW,
            Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query))),
            "'$query' YouTube-da açıldı")
    }

    private fun openApp(name: String): String {
        val pm = ctx.packageManager
        val apps = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        val match = apps.firstOrNull { it.loadLabel(pm).toString().equals(name, true) }
            ?: apps.firstOrNull { it.loadLabel(pm).toString().contains(name, true) }
            ?: return "'$name' adlı proqram tapılmadı"
        val intent = pm.getLaunchIntentForPackage(match.activityInfo.packageName)
            ?: return "Proqramı açmaq olmadı"
        return launch(intent, "${match.loadLabel(pm)} açıldı")
    }

    private fun torch(on: Boolean): String {
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull {
            cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "Fənər yoxdur"
        cm.setTorchMode(id, on)
        return if (on) "Fənər yandı" else "Fənər söndü"
    }

    // ---------- Mini proqramlar (oyunlar) ----------

    private fun fileName(name: String) =
        name.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), "_").trim('_').take(40) + ".html"

    fun savedApps(): List<String> =
        appsDir.listFiles()?.map { it.nameWithoutExtension.replace('_', ' ') } ?: emptyList()

    private fun createMiniApp(name: String, html: String): String {
        val file = File(appsDir, fileName(name))
        file.writeText(html)
        return showMiniApp(file, name, "'$name' yaradıldı və ekranda açıldı")
    }

    private fun openMiniApp(name: String): String {
        val exact = File(appsDir, fileName(name))
        val file = if (exact.exists()) exact else appsDir.listFiles()?.firstOrNull {
            it.nameWithoutExtension.contains(fileName(name).removeSuffix(".html").take(6))
        } ?: return "'$name' tapılmadı. Mövcud olanlar: ${savedApps().joinToString()}"
        return showMiniApp(file, name, "'$name' açıldı")
    }

    private fun showMiniApp(file: File, title: String, ok: String) = launch(
        Intent(ctx, MiniAppActivity::class.java)
            .putExtra(MiniAppActivity.EXTRA_PATH, file.absolutePath)
            .putExtra(MiniAppActivity.EXTRA_TITLE, title), ok
    )
}
