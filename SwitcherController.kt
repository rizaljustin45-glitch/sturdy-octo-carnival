package com.autoappswitcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class Status { IDLE, RUNNING, PAUSED }

data class SwitcherState(
    val status: Status = Status.IDLE,
    val round: Int = 1,            // hanya 1 atau 2
    val currentPkg: String? = null,
    val nextPkg: String? = null,
    val remaining: Int = 0,
    val total: Int = 0,
    val appCount: Int = 0
)

/**
 * Full Cycle Rotation: Putaran 1 (semua aplikasi, durasi D1) -> Putaran 2 (semua aplikasi, durasi D2)
 * -> kembali ke Putaran 1, tanpa batas sampai STOP. Hanya dua putaran.
 */
object SwitcherController {
    private val _state = MutableStateFlow(SwitcherState())
    val state: StateFlow<SwitcherState> = _state.asStateFlow()

    @Volatile
    var service: SwitcherAccessibilityService? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var paused = false
    private var skip = false

    fun isRunning() = job?.isActive == true

    fun start(apps: List<String>, d1: Int, d2: Int): Boolean {
        if (service == null || apps.isEmpty() || isRunning()) return false
        paused = false
        skip = false
        job = scope.launch { runLoop(apps.toList(), d1, d2) }
        return true
    }

    fun pause() {
        if (isRunning() && !paused) {
            paused = true
            _state.update { it.copy(status = Status.PAUSED) }
        }
    }

    fun resume() {
        if (isRunning() && paused) {
            paused = false
            _state.update { it.copy(status = Status.RUNNING) }
        }
    }

    /** Lanjut langsung ke aplikasi berikutnya (juga otomatis melanjutkan jika sedang dijeda). */
    fun next() {
        if (isRunning()) {
            paused = false
            skip = true
            _state.update { it.copy(status = Status.RUNNING) }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        paused = false
        skip = false
        _state.value = SwitcherState()
    }

    private suspend fun runLoop(apps: List<String>, d1: Int, d2: Int) {
        var round = 1
        var idx = 0
        while (true) {
            val duration = if (round == 1) d1 else d2
            val pkg = apps[idx]
            val nextIdx: Int
            val nextRound: Int
            if (idx + 1 < apps.size) {
                nextIdx = idx + 1; nextRound = round
            } else {
                nextIdx = 0; nextRound = if (round == 1) 2 else 1
            }
            val svc = service ?: break
            svc.launchApp(pkg)

            var remaining = duration
            fun publish() {
                _state.value = SwitcherState(
                    if (paused) Status.PAUSED else Status.RUNNING,
                    round, pkg, apps[nextIdx], remaining, duration, apps.size
                )
            }
            publish()
            while (remaining > 0 && !skip) {
                var waited = 0
                while (waited < 1000 && !skip && !paused) { delay(100); waited += 100 }
                if (skip) break
                if (paused) {
                    while (paused && !skip) delay(100)
                    if (skip) break
                    // setelah RESUME, tampilkan lagi aplikasi yang sedang aktif
                    (service ?: return).launchApp(pkg)
                    continue
                }
                remaining--
                publish()
            }
            skip = false
            idx = nextIdx
            round = nextRound
        }
        _state.value = SwitcherState()
    }
}

class ControlReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_TOGGLE = "com.autoappswitcher.TOGGLE"
        const val ACTION_STOP = "com.autoappswitcher.STOP"
        const val ACTION_NEXT = "com.autoappswitcher.NEXT"
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_TOGGLE ->
                if (SwitcherController.state.value.status == Status.PAUSED) SwitcherController.resume()
                else SwitcherController.pause()
            ACTION_NEXT -> SwitcherController.next()
            ACTION_STOP -> SwitcherController.stop()
        }
    }
}
