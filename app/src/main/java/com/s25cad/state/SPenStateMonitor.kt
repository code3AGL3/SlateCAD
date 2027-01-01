package com.s25cad.state

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Monitors S Pen docked/detached state on Samsung Galaxy Ultra devices via
 * `com.samsung.pen.INSERT` broadcast (using `RECEIVER_EXPORTED` for modern One UI)
 * combined with a hybrid live-stylus fallback when no hardware broadcast is present.
 */
class SPenStateMonitor(private val context: Context) {
    private val _isSPenOut = MutableStateFlow(false)
    val isSPenOut: StateFlow<Boolean> = _isSPenOut.asStateFlow()

    private var registered = false
    private var hasReceivedInsertTrue = false
    private var isHardwarePenOut = false
    private var isStylusActiveSession = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == ACTION_PEN_INSERT) {
                applyInsertIntent(intent)
            }
        }
    }

    fun start() {
        if (registered) return
        val filter = IntentFilter(ACTION_PEN_INSERT)
        val sticky: Intent? = try {
            ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED,
            )
        } catch (_: SecurityException) {
            null
        }
        registered = true
        if (sticky != null) {
            applyInsertIntent(sticky)
        }
    }

    fun stop() {
        if (!registered) return
        try {
            context.unregisterReceiver(receiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered
        }
        registered = false
    }

    /** Hybrid safety fallback invoked whenever a `TOOL_TYPE_STYLUS` hover/down event is seen. */
    fun onStylusActivityDetected() {
        if (!hasReceivedInsertTrue || isHardwarePenOut) {
            if (!isStylusActiveSession) {
                isStylusActiveSession = true
                emitState()
            }
        }
    }

    /** Allows resetting the hybrid stylus session flag when the user explicitly toggles Finger Draw. */
    fun clearStylusFallbackIfDocked() {
        if (!isHardwarePenOut && isStylusActiveSession) {
            isStylusActiveSession = false
            emitState()
        }
    }

    private fun applyInsertIntent(intent: Intent) {
        val penInsert = intent.getBooleanExtra(EXTRA_PEN_INSERT, true)
        if (penInsert) {
            hasReceivedInsertTrue = true
            isHardwarePenOut = false
            isStylusActiveSession = false
        } else {
            isHardwarePenOut = true
        }
        emitState()
    }

    private fun emitState() {
        val out = isHardwarePenOut || isStylusActiveSession
        if (_isSPenOut.value != out) {
            _isSPenOut.value = out
        }
    }

    companion object {
        const val ACTION_PEN_INSERT = "com.samsung.pen.INSERT"
        const val EXTRA_PEN_INSERT = "penInsert"
    }
}
