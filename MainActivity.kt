package com.autoappswitcher

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect

class MainActivity : Activity() {

    private lateinit var prefs: Prefs
    private val apps = mutableListOf<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var collector: Job? = null

    private lateinit var tvStatus: TextView
    private lateinit var tvActive: TextView
    private lateinit var tvNext: TextView
    private lateinit var tvRound: TextView
    private lateinit var tvTimer: TextView
    private lateinit var tvCount: TextView
    private lateinit var tvAccess: TextView
    private lateinit var etR1: EditText
    private lateinit var etR2: EditText
    private lateinit var listBox: LinearLayout
    private lateinit var btnAdd: Button
    private lateinit var btnStart: Button
    private lateinit var btnPause: Button
    private lateinit var btnResume: Button
    private lateinit var btnStop: Button

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun locked() = SwitcherController.state.value.status != Status.IDLE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        apps.addAll(prefs.apps)
        buildUi()
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onStart() {
        super.onStart()
        collector = scope.launch { SwitcherController.state.collect { render(it) } }
    }

    override fun onStop() {
        collector?.cancel()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        render(SwitcherController.state.value)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    // ---------- UI ----------
    private fun text(size: Float, bold: Boolean = false) = TextView(this).apply {
        textSize = size
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(24), dp(16), dp(24))
        }
        root.addView(text(24f, true).apply { this.text = "Auto App Switcher" })

        // Dashboard
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFFEEF2F7.toInt())
            setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        tvStatus = text(16f, true); tvActive = text(15f); tvNext = text(15f)
        tvRound = text(15f); tvCount = text(15f)
        tvTimer = text(40f, true).apply { gravity = Gravity.CENTER }
        tvAccess = text(13f).apply { setTextColor(0xFFC62828.toInt()) }
        listOf(tvStatus, tvActive, tvNext, tvRound, tvTimer, tvCount, tvAccess).forEach { card.addView(it) }
        root.addView(card, lp().apply { topMargin = dp(12) })

        // Durasi
        root.addView(text(16f, true).apply { this.text = "Durasi (detik, berlaku untuk semua aplikasi)" },
            lp().apply { topMargin = dp(16) })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        etR1 = numberField("Putaran 1", prefs.round1)
        etR2 = numberField("Putaran 2", prefs.round2)
        row.addView(etR1, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(etR2, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(row)

        root.addView(CheckBox(this).apply {
            text = "Tampilkan kontrol mengambang (Next / Resume / Stop)"
            isChecked = prefs.overlay
            setOnCheckedChangeListener { _, c -> prefs.overlay = c; SwitcherController.service?.refreshOverlay() }
        }, lp().apply { topMargin = dp(8) })

        // Daftar aplikasi
        root.addView(text(16f, true).apply { this.text = "Aplikasi (urutan putaran, maks. 10)" },
            lp().apply { topMargin = dp(16) })
        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listBox)
        btnAdd = Button(this).apply {
            text = "+ Tambah aplikasi"
            setOnClickListener { pickApp(null) }
        }
        root.addView(btnAdd)

        // Kontrol
        val ctl = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        btnStart = Button(this).apply { text = "START"; setOnClickListener { onStart_() } }
        btnPause = Button(this).apply { text = "PAUSE"; setOnClickListener { SwitcherController.pause() } }
        btnResume = Button(this).apply { text = "RESUME"; setOnClickListener { SwitcherController.resume() } }
        btnStop = Button(this).apply { text = "STOP"; setOnClickListener { SwitcherController.stop() } }
        listOf(btnStart, btnPause, btnResume, btnStop).forEach {
            it.textSize = 12f
            ctl.addView(it, LinearLayout.LayoutParams(0, -2, 1f))
        }
        root.addView(ctl, lp().apply { topMargin = dp(16) })

        setContentView(ScrollView(this).apply { addView(root) })
        renderList()
    }

    private fun lp() = LinearLayout.LayoutParams(-1, -2)

    private fun numberField(hint: String, value: Int) = EditText(this).apply {
        this.hint = hint
        setText(value.toString())
        inputType = InputType.TYPE_CLASS_NUMBER
    }

    private fun renderList() {
        listBox.removeAllViews()
        val canEdit = !locked()
        apps.forEachIndexed { i, pkg ->
            val r = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            r.addView(TextView(this).apply {
                text = "${i + 1}. ${appLabel(pkg)}"; textSize = 15f
            }, LinearLayout.LayoutParams(0, -2, 1f))
            fun btn(t: String, enabled: Boolean, a: () -> Unit) = Button(this).apply {
                text = t; textSize = 11f; minWidth = 0; minimumWidth = 0
                isEnabled = enabled && canEdit
                setOnClickListener { a() }
            }
            r.addView(btn("↑", i > 0) { swap(i, i - 1) })
            r.addView(btn("↓", i < apps.size - 1) { swap(i, i + 1) })
            r.addView(btn("Ganti", true) { pickApp(i) })
            r.addView(btn("✕", true) { apps.removeAt(i); save(); renderList() })
            listBox.addView(r)
        }
        btnAdd.isEnabled = canEdit && apps.size < 10
        tvCount.text = "Jumlah aplikasi dipilih: ${apps.size}/10"
    }

    private fun swap(a: Int, b: Int) {
        val t = apps[a]; apps[a] = apps[b]; apps[b] = t
        save(); renderList()
    }

    private fun save() { prefs.apps = apps.toList() }

    private fun pickApp(replaceIndex: Int?) {
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val list = packageManager.queryIntentActivities(launcher, 0)
            .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString() }
            .distinctBy { it.first }
            .filter { it.first != packageName && it.first !in apps }
            .sortedBy { it.second.lowercase() }
        if (list.isEmpty()) { toast("Tidak ada aplikasi lain yang bisa dipilih"); return }
        AlertDialog.Builder(this)
            .setTitle(if (replaceIndex == null) "Pilih aplikasi" else "Ganti dengan")
            .setItems(list.map { it.second }.toTypedArray()) { _, which ->
                val pkg = list[which].first
                if (replaceIndex == null) apps.add(pkg) else apps[replaceIndex] = pkg
                save(); renderList()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun onStart_() {
        val d1 = etR1.text.toString().toIntOrNull() ?: 0
        val d2 = etR2.text.toString().toIntOrNull() ?: 0
        if (apps.isEmpty()) { toast("Pilih minimal 1 aplikasi"); return }
        if (d1 < 1 || d2 < 1) { toast("Durasi Putaran 1 dan 2 minimal 1 detik"); return }
        if (SwitcherController.service == null) {
            toast("Aktifkan 'Auto App Switcher' di Aksesibilitas terlebih dahulu")
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            return
        }
        prefs.round1 = d1; prefs.round2 = d2
        SwitcherController.start(apps, d1, d2)
    }

    private fun toast(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()

    private fun render(s: SwitcherState) {
        val idle = s.status == Status.IDLE
        tvStatus.text = "Status: " + when (s.status) {
            Status.IDLE -> "Tidak aktif"
            Status.RUNNING -> "Berjalan otomatis"
            Status.PAUSED -> "Dijeda"
        }
        tvActive.text = "Aplikasi aktif: " + (s.currentPkg?.let { appLabel(it) } ?: "-")
        tvNext.text = "Berikutnya: " + (s.nextPkg?.let { appLabel(it) } ?: "-")
        tvRound.text = "Putaran: " + (if (idle) "-" else s.round.toString())
        tvTimer.text = if (idle) "--" else "${s.remaining} dtk"
        tvAccess.visibility =
            if (SwitcherController.service == null) View.VISIBLE else View.GONE
        tvAccess.text = "⚠ Layanan Aksesibilitas belum aktif. Tekan START untuk membuka pengaturannya."
        btnStart.isEnabled = idle
        btnPause.isEnabled = s.status == Status.RUNNING
        btnResume.isEnabled = s.status == Status.PAUSED
        btnStop.isEnabled = !idle
        etR1.isEnabled = idle; etR2.isEnabled = idle
        renderList()
    }
}
