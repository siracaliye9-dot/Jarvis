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

    /** Adı kontaktlarda axtarır. Qaytarır: (ad, nömrə) və ya null. */
    private fun findContact(query: String): Pair<String, String>? {
        if (query.count { it.isDigit() } >= 5) return query to query
        if (!granted(Manifest.permission.READ_CONTACTS)) return null
        val q = query.trim()
        // "Əlinin" kimi şəkilçili formalar üçün sonundan hərf ataraq yenidən axtarırıq
        var len = q.length
        while (len >= 3) {
            val part = q.substring(0, len)
            ctx.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER),
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?",
                arrayOf("%$part%"), null
            )?.use { c -> if (c.moveToFirst()) return c.getString(0) to c.getString(1) }
            len--
            if (len < q.length - 3) break
        }
        return null
    }

    private fun call(contact: String): String {
        val (name, number) = findContact(contact)
            ?: return if (!granted(Manifest.permission.READ_CONTACTS)) "Kontaktlara icazə verilməyib"
            else "'$contact' adlı kontakt tapılmadı"
        val uri = Uri.parse("tel:" + Uri.encode(number))
        return if (granted(Manifest.permission.CALL_PHONE)) {
            launch(Intent(Intent.ACTION_CALL, uri), "$name ($number) zəng edilir")
        } else {
            launch(Intent(Intent.ACTION_DIAL, uri), "$name nömrəsi yığıldı, zəng icazəsi olmadığı üçün düyməni istifadəçi basmalıdır")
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
        val (name, number) = findContact(contact) ?: return "'$contact' adlı kontakt tapılmadı"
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
