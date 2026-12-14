package az.jarvis

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Arxa plandakı "beyin" ilə ekrandakı kamera arasında körpü. */
object CameraBridge {
    @Volatile var host: MainActivity? = null
    @Volatile private var latch: CountDownLatch? = null
    @Volatile private var result: File? = null

    /** Bloklayıcıdır (arxa plan axınından çağırın): şəkil çəkilənə qədər gözləyir. */
    fun capture(): File? {
        val h = host ?: return null
        val file = File(h.cacheDir, "jarvis_look.jpg").apply { delete() }
        val l = CountDownLatch(1)
        latch = l
        result = null
        h.runOnUiThread { h.launchCamera(file) }
        l.await(120, TimeUnit.SECONDS)
        return result
    }

    fun done(file: File?) {
        result = file?.takeIf { it.exists() && it.length() > 0 }
        latch?.countDown()
    }
}
