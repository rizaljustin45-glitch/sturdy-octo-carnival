package com.autoappswitcher

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect

/**
 * Accessibility Service dipakai agar aplikasi bisa dibuka dari background
 * (Android 10+ membatasi startActivity dari service biasa) dan untuk menampilkan
 * kontrol mengambang (TYPE_ACCESSIBILITY_OVERLAY, tidak perlu izin "tampil di atas aplikasi lain").
 * Aplikasi sebelumnya TIDAK ditutup; Android menaruhnya di background.
 */
class SwitcherAccessibilityService : AccessibilityService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var nm: NotificationManager
    private lateinit var wm: WindowManager
    private lateinit var prefs: Prefs

    private var overlay: LinearLayout? = null
    private var overlayText: TextView? = null
    private var overlayToggle: TextView? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        SwitcherController.service = this
        prefs = Prefs(this)
        nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Auto App Switcher", NotificationManager.IMPORTANCE_LOW)
            )
        }
        scope.launch {
            SwitcherController.state.collect {
                updateNotification(it)
                updateOverlay(it)
            }
        }
    }

    fun launchApp(pkg: String): Boolean {
        val intent = packageManager.getLaunchIntentForPackage(pkg) ?: return false
        // NEW_TASK + RESET_TASK_IF_NEEDED: membawa task yang ada ke depan, tanpa force close / clear task
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return try { startActivity(intent); true } catch (e: Exception) { false }
    }

    // ---------- Kontrol mengambang ----------
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    fun refreshOverlay() = updateOverlay(SwitcherController.state.value)

    private fun updateOverlay(s: SwitcherState) {
        if (s.status == Status.IDLE || !prefs.overlay) { removeOverlay(); return }
        if (overlay == null) createOverlay()
        val paused = s.status == Status.PAUSED
        overlayText?.text = "P${s.round} • " + (s.currentPkg?.let { appLabel(it) } ?: "-") +
            " • ${s.remaining}s"
        overlayToggle?.text = if (paused) "▶ Resume" else "⏸ Pause"
    }

    private fun createOverlay() {
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(8); y = dp(120) }

        fun label(t: String, onClick: () -> Unit) = TextView(this).apply {
            text = t; textSize = 13f; setTextColor(Color.WHITE)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setOnClickListener { onClick() }
        }

        val info = TextView(this).apply {
            textSize = 12f; setTextColor(0xFFB0BEC5.toInt())
            setPadding(dp(10), dp(6), dp(10), dp(0))
            maxWidth = dp(220); maxLines = 1
        }
        overlayText = info
        val toggle = label("⏸ Pause") {
            if (SwitcherController.state.value.status == Status.PAUSED) SwitcherController.resume()
            else SwitcherController.pause()
        }
        overlayToggle = toggle

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(toggle)
            addView(label("⏭ Next") { SwitcherController.next() })
            addView(label("⏹ Stop") { SwitcherController.stop() })
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(0xE6263238.toInt()); cornerRadius = dp(14).toFloat()
            }
            addView(info)
            addView(buttons)
        }

        // geser kontrol dengan menyeret teks info
        var sx = 0; var sy = 0; var tx = 0f; var ty = 0f
        info.setOnTouchListener { _, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = lp.x; sy = lp.y; tx = e.rawX; ty = e.rawY }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = sx + (e.rawX - tx).toInt()
                    lp.y = sy + (e.rawY - ty).toInt()
                    try { wm.updateViewLayout(box, lp) } catch (_: Exception) {}
                }
            }
            true
        }
        try {
            wm.addView(box, lp)
            overlay = box
        } catch (e: Exception) {
            overlay = null
        }
    }

    private fun removeOverlay() {
        overlay?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        overlay = null; overlayText = null; overlayToggle = null
    }

    // ---------- Notifikasi ----------
    @Suppress("DEPRECATION")
    private fun updateNotification(s: SwitcherState) {
        if (s.status == Status.IDLE) { nm.cancel(NOTIF_ID); return }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        fun action(a: String, code: Int) = PendingIntent.getBroadcast(
            this, code,
            Intent(this, ControlReceiver::class.java).setAction(a),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val paused = s.status == Status.PAUSED
        val title = "Putaran ${s.round} • " + (s.currentPkg?.let { appLabel(it) } ?: "-")
        val text = if (paused) "Dijeda • sisa ${s.remaining} dtk"
        else "Sisa ${s.remaining} dtk • berikutnya: " + (s.nextPkg?.let { appLabel(it) } ?: "-")

        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else Notification.Builder(this)
        b.setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, if (paused) "RESUME" else "PAUSE", action(ControlReceiver.ACTION_TOGGLE, 1))
            .addAction(0, "NEXT", action(ControlReceiver.ACTION_NEXT, 3))
            .addAction(0, "STOP", action(ControlReceiver.ACTION_STOP, 2))
        nm.notify(NOTIF_ID, b.build())
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        SwitcherController.stop()
        SwitcherController.service = null
        scope.cancel()
        if (::wm.isInitialized) removeOverlay()
        if (::nm.isInitialized) nm.cancel(NOTIF_ID)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "switcher"
        private const val NOTIF_ID = 1
    }
}
