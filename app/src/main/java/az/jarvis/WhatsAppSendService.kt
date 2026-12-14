package az.jarvis

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Jarvis WhatsApp-da mesajı hazırladıqdan sonra "Göndər" düyməsini basır.
 * Yalnız Jarvis mesaj hazırladıqdan sonrakı 20 saniyədə işləyir.
 */
class WhatsAppSendService : AccessibilityService() {

    companion object {
        @Volatile var pendingUntil = 0L
        @Volatile var instance: WhatsAppSendService? = null
        private val SEND_LABELS = listOf("Send", "Göndər", "Gönder", "Отправить")
    }

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (System.currentTimeMillis() > pendingUntil) return
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        if (!pkg.startsWith("com.whatsapp")) return

        val button = root.findAccessibilityNodeInfosByViewId("$pkg:id/send").firstOrNull()
            ?: SEND_LABELS.asSequence()
                .flatMap { root.findAccessibilityNodeInfosByText(it).asSequence() }
                .firstOrNull { it.contentDescription != null }
            ?: return

        val target = clickable(button) ?: return
        if (target.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
            pendingUntil = 0L
        }
    }

    private fun clickable(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        var n = node
        while (n != null && !n.isClickable) n = n.parent
        return n
    }

    override fun onInterrupt() {}
}
