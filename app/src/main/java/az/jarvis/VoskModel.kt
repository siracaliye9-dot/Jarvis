package az.jarvis

import android.content.Context
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * "Jarvis" sözünü tanımaq üçün kiçik səs modeli (~40 MB, pulsuz).
 * İlk dəfə internetdən bir dəfəlik yüklənir, sonra internetsiz işləyir.
 */
object VoskModel {
    private const val NAME = "vosk-model-small-en-us-0.15"
    private const val LINK = "https://alphacephei.com/vosk/models/$NAME.zip"

    fun isReady(ctx: Context) = File(File(File(ctx.filesDir, "vosk"), NAME), ".ready").exists()

    /** Bloklayıcıdır: arxa planda çağırın. Model qovluğunu qaytarır. */
    fun ensure(ctx: Context): File {
        val root = File(ctx.filesDir, "vosk")
        val dir = File(root, NAME)
        if (File(dir, ".ready").exists()) return dir

        root.deleteRecursively()
        root.mkdirs()
        val conn = URL(LINK).openConnection() as HttpURLConnection
        conn.connectTimeout = 30_000
        conn.readTimeout = 60_000
        try {
            if (conn.responseCode !in 200..299) throw IOException("Model yüklənmədi (${conn.responseCode})")
            ZipInputStream(BufferedInputStream(conn.inputStream)).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val out = File(root, entry.name)
                    if (!out.canonicalPath.startsWith(root.canonicalPath)) throw IOException("Səhv fayl")
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        FileOutputStream(out).use { zip.copyTo(it) }
                    }
                    entry = zip.nextEntry
                }
            }
        } finally {
            conn.disconnect()
        }
        File(dir, ".ready").createNewFile()
        return dir
    }
}
