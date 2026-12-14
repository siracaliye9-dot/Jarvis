package az.jarvis

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.graphics.Typeface
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {

    companion object {
        const val EXTRA_LISTEN = "listen"
        private const val REQ_SPEECH = 42
        private const val REQ_CAMERA = 43
    }

    private lateinit var logView: TextView
    private lateinit var statusView: TextView
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var wakeSwitch: Switch
    private lateinit var orb: ArcReactorView
    private lateinit var liveText: TextView

    private var tts: TextToSpeech? = null
    private var recognizer: SpeechRecognizer? = null
    private var brain: JarvisBrain? = null
    private var brainKey = ""
    private var busy = false
    private var listenOnResume = false
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        logView = findViewById(R.id.log)
        statusView = findViewById(R.id.status)
        scroll = findViewById(R.id.scroll)
        input = findViewById(R.id.input)
        wakeSwitch = findViewById(R.id.wakeSwitch)
        orb = findViewById(R.id.orb)
        liveText = findViewById(R.id.liveText)
        orb.setOnClickListener {
            // danışırsa və ya düşünürsə — toxunuş dayandırır
            if (busy || tts?.isSpeaking == true || orb.mode == ArcReactorView.Mode.LISTENING) stopAll()
            else startListening()
        }
        findViewById<Button>(R.id.stopButton).apply {
            setOnClickListener { stopAll() }
            setOnLongClickListener { shutdown(); true }
        }

        // Google-un keyfiyyətli səs mühərrikini üstün tuturuq
        val googleTts = "com.google.android.tts"
        val hasGoogleTts = runCatching { packageManager.getPackageInfo(googleTts, 0) }.isSuccess
        tts = if (hasGoogleTts) TextToSpeech(this, this, googleTts) else TextToSpeech(this, this)

        findViewById<Button>(R.id.micButton).setOnClickListener { startListening() }
        findViewById<Button>(R.id.sendButton).setOnClickListener { sendTyped() }
        findViewById<Button>(R.id.settingsButton).setOnClickListener { showSettings() }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) { sendTyped(); true } else false
        }

        wakeSwitch.isChecked = WakeWordService.instance != null
        wakeSwitch.setOnCheckedChangeListener { _, on ->
            if (on) startWakeService() else stopService(Intent(this, WakeWordService::class.java))
        }

        CameraBridge.host = this
        askPermissions()
        if (Prefs.geminiKey(this).isBlank()) showSettings()
        if (savedInstanceState == null) bootSequence()
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(i: Intent?) {
        if (i?.getBooleanExtra(EXTRA_LISTEN, false) == true) {
            i.removeExtra(EXTRA_LISTEN)
            if (Build.VERSION.SDK_INT >= 27) { // kilid ekranının üstündə açıl
                setShowWhenLocked(true)
                setTurnScreenOn(true)
            }
            listenOnResume = true
        }
    }

    override fun onResume() {
        super.onResume()
        wakeSwitch.isChecked = WakeWordService.instance != null
        if (listenOnResume) {
            listenOnResume = false
            main.postDelayed({ startListening() }, 400)
        }
    }

    // ---------- Dayandırmaq ----------

    /** Danışığı, dinləməni və gedən sorğunu dərhal dayandırır. */
    private fun stopAll() {
        tts?.stop()
        recognizer?.cancel()
        requestId++ // gedən sorğunun cavabı gəlsə belə göstərilməyəcək
        busy = false
        main.removeCallbacks(ticker)
        WakeWordService.instance?.resume()
        orb.level = 0f
        orb.mode = ArcReactorView.Mode.IDLE
        hideLive()
        setStatus("▮ DURDURULDU — uzun basın: tamamen kapat")
    }

    /** Jarvis-i tamamilə bağlayır: arxa plan dinləməsi də dayanır. */
    private fun shutdown() {
        stopAll()
        stopService(Intent(this, WakeWordService::class.java))
        wakeSwitch.isChecked = false
        Toast.makeText(this, "Jarvis tamamen kapatıldı", Toast.LENGTH_SHORT).show()
        finishAndRemoveTask()
    }

    // ---------- Səs çıxışı ----------

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) return
        val t = tts ?: return
        // Səliqəli türk səsi: ən yüksək keyfiyyətli tr-TR səsini seçirik
        t.setLanguage(Locale("tr", "TR"))
        val best = runCatching {
            t.voices?.filter {
                it.locale.language == "tr" &&
                    !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)
            }?.maxWithOrNull(compareBy({ it.quality }, { if (it.name.contains("male", true) && !it.name.contains("female", true)) 1 else 0 }))
        }.getOrNull()
        if (best != null) t.voice = best
        t.setSpeechRate(0.95f)
        t.setPitch(0.95f)
        t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                main.post { orb.mode = ArcReactorView.Mode.SPEAKING }
            }
            override fun onDone(utteranceId: String?) {
                main.post { if (orb.mode == ArcReactorView.Mode.SPEAKING) orb.mode = ArcReactorView.Mode.IDLE }
            }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                main.post { if (orb.mode == ArcReactorView.Mode.SPEAKING) orb.mode = ArcReactorView.Mode.IDLE }
            }
        })
    }

    private fun speak(text: String) {
        // Azərbaycan hərflərini türk səsinin düzgün oxuyacağı formaya salırıq
        val clean = text.replace(Regex("[*#_`]"), "")
            .replace('ə', 'e').replace('Ə', 'E')
            .replace('x', 'h').replace('X', 'H')
            .replace('q', 'g').replace('Q', 'G')
        tts?.speak(clean.take(3900), TextToSpeech.QUEUE_FLUSH, null, "jarvis")
    }

    // ---------- Səs girişi ----------

    private fun startListening() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            askPermissions(); return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            setStatus("Bu telefonda səs tanıma yoxdur (Google proqramını yeniləyin)"); return
        }
        tts?.stop()
        setStatus("Hazırlanır...")
        val wake = WakeWordService.instance
        if (wake != null) {
            wake.pause()
            // "Jarvis" dinləyicisi mikrofonu tam buraxsın deyə bir az gözləyirik
            main.postDelayed({ startRecognizer() }, 1100)
        } else {
            startRecognizer()
        }
        retries = 0
    }

    private var retries = 0

    private fun errorText(code: Int) = when (code) {
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "İnternet zəifdir"
        SpeechRecognizer.ERROR_AUDIO -> "Mikrofon başqa proqram tərəfindən tutulub"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Səs tanıma məşğuldur"
        SpeechRecognizer.ERROR_CLIENT -> "Səs tanıma xətası"
        else -> "Səs tanıma xətası"
    }

    private fun speechIntent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "az-AZ")
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "az-AZ")
        .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        .putExtra(RecognizerIntent.EXTRA_PROMPT, "Sizi dinləyirəm, ser")

    /** Samsung-da standart səs tanıyıcı Samsung-unku ola bilər; Google-unkunu üstün tuturuq. */
    private fun createRecognizer(): SpeechRecognizer {
        val google = ComponentName(
            "com.google.android.googlequicksearchbox",
            "com.google.android.voicesearch.serviceapi.GoogleRecognitionService"
        )
        val hasGoogle = runCatching { packageManager.getServiceInfo(google, 0) }.isSuccess
        return if (hasGoogle) SpeechRecognizer.createSpeechRecognizer(this, google)
        else SpeechRecognizer.createSpeechRecognizer(this)
    }

    private fun startRecognizer() {
        recognizer?.destroy()
        recognizer = createRecognizer().apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    orb.mode = ArcReactorView.Mode.LISTENING
                    setStatus("◉ DİNLİYORUM...")
                    showLive("…")
                }
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {
                    orb.level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                }
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    orb.level = 0f
                    orb.mode = ArcReactorView.Mode.THINKING
                    setStatus("◈ İŞLENİYOR...")
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!t.isNullOrBlank()) showLive("“$t”")
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onError(error: Int) {
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                            WakeWordService.instance?.resume()
                            setStatus("Eşitmədim, ser. Yenidən cəhd edin.")
                        }
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            WakeWordService.instance?.resume()
                            setStatus("Mikrofon icazəsi yoxdur.")
                            askPermissions()
                        }
                        12, 13 -> {
                            // Bu dil səssiz rejimdə dəstəklənmir: yalnız onda Google pəncərəsi
                            setStatus("Dil dəstəklənmir ($error), Google pəncərəsi açılır...")
                            fallbackListen()
                        }
                        else -> {
                            if (retries < 2) {
                                // Mikrofon hələ azad olmayıb və s.: səssizcə yenidən cəhd
                                retries++
                                setStatus("◉ BİR AN...")
                                main.postDelayed({ startRecognizer() }, 900L * retries)
                            } else {
                                WakeWordService.instance?.resume()
                                orb.mode = ArcReactorView.Mode.IDLE
                                hideLive()
                                setStatus("${errorText(error)} ($error). Yenidən toxunun.")
                            }
                        }
                    }
                }

                override fun onResults(results: Bundle?) {
                    WakeWordService.instance?.resume()
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (text.isNullOrBlank()) { hideLive(); setStatus("Eşitmədim, ser.") }
                    else { showLive("“$text”"); handleCommand(text) }
                }
            })
            startListening(speechIntent())
        }
    }

    private fun fallbackListen() {
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(speechIntent(), REQ_SPEECH)
        } catch (e: Exception) {
            WakeWordService.instance?.resume()
            setStatus("Səs tanıma işləmir. \"Google\" proqramını Play Store-dan quraşdırın/yeniləyin.")
        }
    }

    // ---------- Kamera (görmə) ----------

    private var pendingPhoto: java.io.File? = null

    fun launchCamera(file: java.io.File) {
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(this, "az.jarvis.files", file)
            val i = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE)
                .putExtra(android.provider.MediaStore.EXTRA_OUTPUT, uri)
                .addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            pendingPhoto = file
            setStatus("◉ GÖRÜNTÜ BEKLENİYOR — FOTOĞRAF ÇEKİN")
            @Suppress("DEPRECATION")
            startActivityForResult(i, REQ_CAMERA)
        } catch (e: Exception) {
            CameraBridge.done(null)
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_CAMERA) {
            CameraBridge.done(if (resultCode == RESULT_OK) pendingPhoto else null)
            pendingPhoto = null
            return
        }
        if (requestCode != REQ_SPEECH) return
        WakeWordService.instance?.resume()
        val text = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (resultCode == RESULT_OK && !text.isNullOrBlank()) handleCommand(text)
        else setStatus("Eşitmədim, ser. Yenidən cəhd edin.")
    }

    private fun sendTyped() {
        val t = input.text.toString().trim()
        if (t.isNotEmpty()) {
            input.setText("")
            handleCommand(t)
        }
    }

    // ---------- Düşünmə ----------

    private var busySince = 0L
    private var requestId = 0

    private val ticker = object : Runnable {
        override fun run() {
            if (!busy) return
            if (pendingPhoto != null) { main.postDelayed(this, 1000); return }
            val sec = (System.currentTimeMillis() - busySince) / 1000
            setStatus("◈ DÜŞÜNÜYORUM · ${sec}s")
            main.postDelayed(this, 1000)
        }
    }

    private val stopWords = setOf("dur", "sus", "dayan", "stop", "kes", "yeter", "bəsdir", "besdir", "kifayət", "kifayet")

    private fun handleCommand(text: String) {
        if (text.trim().lowercase().trimEnd('.', '!') in stopWords) { stopAll(); return }
        val key = Prefs.geminiKey(this)
        if (key.isBlank()) { showSettings(); return }
        if (busy && System.currentTimeMillis() - busySince < 100_000) {
            setStatus("Bir saniyə, ser, əvvəlki əmr üzərində işləyirəm."); return
        }
        val config = key + "|" + Prefs.model(this)
        if (brain == null || brainKey != config) {
            brain = JarvisBrain(applicationContext, key, Prefs.model(this))
            brainKey = config
        }

        addLog("Siz", text)
        busy = true
        busySince = System.currentTimeMillis()
        val myId = ++requestId
        orb.mode = ArcReactorView.Mode.THINKING
        main.removeCallbacks(ticker)
        main.post(ticker)
        val b = brain!!
        Thread {
            val reply = try {
                b.ask(text)
            } catch (e: java.net.SocketTimeoutException) {
                "Bağışlayın, ser, serverdən cavab gəlmədi. İnternet və ya VPN-i yoxlayın."
            } catch (e: java.net.UnknownHostException) {
                "İnternet bağlantısı yoxdur, ser."
            } catch (e: java.io.IOException) {
                "Bağışlayın, ${e.message}."
            } catch (e: Throwable) {
                "Bağışlayın, ser, xəta: ${e.javaClass.simpleName}: ${e.message}"
            }
            runOnUiThread {
                if (myId != requestId) return@runOnUiThread // köhnə, ləğv olunmuş sorğu
                busy = false
                main.removeCallbacks(ticker)
                hideLive()
                addLog("Jarvis", reply)
                setStatus("▮ HAZIR")
                orb.mode = ArcReactorView.Mode.IDLE
                speak(reply)
            }
        }.start()
    }

    private var logBase: CharSequence = ""
    private var typeToken = 0

    private fun addLog(who: String, text: String) {
        val jarvis = who == "Jarvis"
        val label = if (jarvis) "◆ JARVIS" else "▸ SİZ"
        val line = SpannableString("$label\n$text\n\n")
        val labelColor = if (jarvis) 0xFF00D4FF.toInt() else 0xFF7FA3B8.toInt()
        line.setSpan(ForegroundColorSpan(labelColor), 0, label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        line.setSpan(StyleSpan(Typeface.BOLD), 0, label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (jarvis) {
            line.setSpan(ForegroundColorSpan(0xFFBFF3FF.toInt()), label.length, line.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        typewrite(line, if (jarvis) 2 else line.length)
    }

    private fun bootSequence() {
        val boot = SpannableString(
            "> nöral çekirdek başlatılıyor...\n> ses modülleri: aktif\n> görme modülü: aktif\n" +
                "> bağlantı kuruldu.\n> merhaba. emrinizi bekliyorum.\n\n"
        )
        boot.setSpan(ForegroundColorSpan(0xFF3F7F99.toInt()), 0, boot.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        boot.setSpan(android.text.style.TypefaceSpan("monospace"), 0, boot.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        typewrite(boot, 1)
    }

    /** Sətri hərf-hərf yazır — "canlı düşünən" effekti. */
    private fun typewrite(line: CharSequence, perTick: Int) {
        val base = logBase
        logBase = android.text.SpannableStringBuilder(base).append(line)
        val token = ++typeToken
        var n = 0
        val r = object : Runnable {
            override fun run() {
                if (token != typeToken) return
                n = minOf(line.length, n + perTick)
                logView.text = android.text.SpannableStringBuilder(base).append(line.subSequence(0, n))
                scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
                if (n < line.length) main.postDelayed(this, 16)
            }
        }
        if (perTick >= line.length) { logView.text = logBase; scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) } }
        else main.post(r)
    }

    private fun showLive(t: String) {
        liveText.visibility = android.view.View.VISIBLE
        liveText.text = t
    }

    private fun hideLive() {
        liveText.visibility = android.view.View.GONE
    }

    private fun setStatus(s: String) {
        statusView.text = s
        if (!busy && (s.startsWith("Eşitmədim") || s.startsWith("Mikrofon") || s.startsWith("Səs tanıma işləmir"))) {
            orb.mode = ArcReactorView.Mode.IDLE
            hideLive()
        }
    }

    // ---------- İcazələr və ayarlar ----------

    private fun askPermissions() {
        val wanted = mutableListOf(
            Manifest.permission.RECORD_AUDIO,
            Manifest.permission.CALL_PHONE,
            Manifest.permission.READ_CONTACTS
        )
        if (Build.VERSION.SDK_INT >= 33) wanted += Manifest.permission.POST_NOTIFICATIONS
        val missing = wanted.filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) requestPermissions(missing.toTypedArray(), 1)
    }

    private fun startWakeService() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            wakeSwitch.isChecked = false
            askPermissions()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this,
                "Jarvis-in özü açıla bilməsi üçün \"Digər proqramların üzərində göstər\" icazəsini verin",
                Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        }
        if (!VoskModel.isReady(this)) {
            Toast.makeText(this, "İlk dəfə səs modeli yüklənir (~40 MB), bir az gözləyin", Toast.LENGTH_LONG).show()
        }
        startForegroundService(Intent(this, WakeWordService::class.java))
    }

    private fun showSettings() {
        fun field(hint: String, value: String, secret: Boolean) = EditText(this).apply {
            this.hint = hint
            setText(value)
            inputType = if (secret) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            else InputType.TYPE_CLASS_TEXT
        }
        val name = field("Sizə necə müraciət etsin? (məs. ser, Rəşad bəy)", Prefs.userName(this), false)
        val key = field("Gemini API açarı (pulsuz, aistudio.google.com)", Prefs.geminiKey(this), true)
        val model = field("Model (boş qoysanız: ${Prefs.DEFAULT_MODEL})", Prefs.model(this), false)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 16, 48, 0)
            addView(name); addView(key); addView(model)
        }
        AlertDialog.Builder(this)
            .setTitle("Ayarlar")
            .setView(box)
            .setPositiveButton("Yadda saxla") { _, _ ->
                Prefs.save(this, key.text.toString(), model.text.toString(), name.text.toString())
                Toast.makeText(this, "Yadda saxlandı", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("WhatsApp avtomatik göndərmə") { _, _ ->
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }
            .show()
    }

    override fun onDestroy() {
        if (CameraBridge.host === this) CameraBridge.host = null
        recognizer?.destroy()
        tts?.shutdown()
        super.onDestroy()
    }
}
