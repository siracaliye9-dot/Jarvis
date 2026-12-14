package az.jarvis

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import android.widget.Toast
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService

/**
 * Arxa planda daim "Jarvis" sözünü gözləyir.
 * Vosk ilə işləyir: pulsuz, internetsiz, səs telefondan çıxmır.
 * Söz eşidiləndə Jarvis ekranını açıb əmri dinləyir.
 */
class WakeWordService : Service(), RecognitionListener {

    companion object {
        @Volatile var instance: WakeWordService? = null
        private const val CHANNEL = "jarvis_wake"
        private const val TAG = "WakeWord"
        private const val RATE = 16000f
        const val ACTION_STOP = "az.jarvis.STOP"
    }

    private var model: Model? = null
    private var speech: SpeechService? = null
    private val handler = Handler(Looper.getMainLooper())
    private var paused = false
    private var lastWake = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        val first = !VoskModel.isReady(this)
        goForeground(if (first) "Səs modeli yüklənir (bir dəfəlik, ~40 MB)..." else "Hazırlanır...")
        Thread {
            try {
                val dir = VoskModel.ensure(this)
                val m = Model(dir.absolutePath)
                handler.post {
                    if (instance == null) { m.close(); return@post }
                    model = m
                    startSpeech()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Model açılmadı", e)
                handler.post {
                    Toast.makeText(this, "Oyanma sözü işə düşmədi: ${e.message}", Toast.LENGTH_LONG).show()
                    stopSelf()
                }
            }
        }.start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    private fun notification(text: String): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setContentTitle("Jarvis")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(
                null, "Dayandır",
                PendingIntent.getService(this, 1,
                    Intent(this, WakeWordService::class.java).setAction(ACTION_STOP),
                    PendingIntent.FLAG_IMMUTABLE)
            ).build())
            .build()
    }

    private fun goForeground(text: String) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Jarvis dinləyir", NotificationManager.IMPORTANCE_LOW)
        )
        val n = notification(text)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(1, n)
        }
    }

    private fun startSpeech() {
        val m = model ?: return
        try {
            // Yalnız "jarvis" sözünü axtarırıq, qalan hər şey [unk] sayılır
            val rec = Recognizer(m, RATE, "[\"jarvis\", \"[unk]\"]")
            speech = SpeechService(rec, RATE).also { it.startListening(this) }
            paused = false
            getSystemService(NotificationManager::class.java)
                .notify(1, notification("Hazıram. Əmr üçün \"Jarvis\" deyin"))
        } catch (e: Exception) {
            Log.e(TAG, "Mikrofon açılmadı", e)
        }
    }

    // ---------- Vosk nəticələri ----------

    private fun heardJarvis(hypothesis: String?): Boolean =
        hypothesis != null &&
            runCatching { JSONObject(hypothesis).optString("text") }.getOrDefault("").contains("jarvis")

    override fun onResult(hypothesis: String?) {
        if (!paused && heardJarvis(hypothesis)) onWakeWord()
    }

    override fun onPartialResult(hypothesis: String?) {}
    override fun onFinalResult(hypothesis: String?) {}
    override fun onError(exception: Exception?) { Log.e(TAG, "Vosk xətası", exception) }
    override fun onTimeout() {}

    private fun onWakeWord() {
        val now = System.currentTimeMillis()
        if (now - lastWake < 3000) return
        lastWake = now
        pause() // mikrofonu əmri dinləmək üçün azad edirik
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                .putExtra(MainActivity.EXTRA_LISTEN, true)
        )
        handler.postDelayed({ resume() }, 20_000) // ehtiyat: nə olursa olsun yenidən dinlə
    }

    fun pause() {
        if (paused) return
        runCatching { speech?.stop() }
        paused = true
    }

    fun resume() {
        if (!paused) return
        paused = false
        runCatching { speech?.startListening(this) }
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacksAndMessages(null)
        runCatching { speech?.stop() }
        runCatching { speech?.shutdown() }
        runCatching { model?.close() }
        speech = null
        model = null
        super.onDestroy()
    }
}
