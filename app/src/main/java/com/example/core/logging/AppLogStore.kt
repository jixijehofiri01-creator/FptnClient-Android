package com.example.core.logging

import android.util.Log
import com.example.core.lifecycle.AppForegroundTracker
import com.example.domain.model.LogEntry
import com.example.domain.model.LogLevel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

object AppLogStore {

    private const val MAX_ENTRIES = 500
    private const val LOGCAT_PREFIX = "FPTN/"
    private val nextId = AtomicLong(1L)
    private val ringLock = Any()
    private val logRing = ArrayDeque<LogEntry>(MAX_ENTRIES + 4)
    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    fun info(tag: String, message: String) = append(LogLevel.INFO, tag, message)

    fun warn(tag: String, message: String) = append(LogLevel.WARN, tag, message)

    fun warn(tag: String, message: String, throwable: Throwable?) {
        val full = if (throwable != null) "$message\n${formatThrowable(throwable)}" else message
        append(LogLevel.WARN, tag, full)
    }

    fun error(tag: String, message: String) = append(LogLevel.ERROR, tag, message)

    fun error(tag: String, message: String, throwable: Throwable?) {
        val full = if (throwable != null) "$message\n${formatThrowable(throwable)}" else message
        append(LogLevel.ERROR, tag, full)
    }

    fun debug(tag: String, message: String) = append(LogLevel.DEBUG, tag, message)

    fun formatThrowable(throwable: Throwable): String = buildString {
        var current: Throwable? = throwable
        var depth = 0
        while (current != null && depth < 4) {
            if (depth > 0) append("\nCaused by: ")
            append(current.javaClass.name)
            val msg = current.message?.trim()
            if (!msg.isNullOrEmpty()) {
                append(": ").append(msg)
            }
            val frames = current.stackTrace
                .take(if (depth == 0) 6 else 3)
                .joinToString("\n") { "    at $it" }
            if (frames.isNotEmpty()) {
                append("\n").append(frames)
            }
            current = current.cause
            depth++
        }
    }

    internal fun shouldEmitDebugLogcat(): Boolean =
        AppForegroundTracker.isForeground || _logs.subscriptionCount.value > 0

    private fun append(level: LogLevel, tag: String, message: String) {
        val entry = LogEntry(
            id = nextId.getAndIncrement(),
            timestampMillis = System.currentTimeMillis(),
            level = level,
            tag = tag,
            message = message,
        )
        val snapshot = synchronized(ringLock) {
            logRing.addLast(entry)
            while (logRing.size > MAX_ENTRIES) {
                logRing.removeFirst()
            }
            if (_logs.subscriptionCount.value > 0) logRing.toList() else null
        }
        if (snapshot != null) {
            _logs.value = snapshot
        }
        // Avoid waking system logd daemon via Log.d IPC in background when nobody is viewing logs
        if (level == LogLevel.DEBUG && !shouldEmitDebugLogcat()) {
            return
        }
        runCatching {
            val threadName = Thread.currentThread().name
            val logcatTag = (LOGCAT_PREFIX + tag).take(23)
            val logcatMsg = "[$threadName] $message"
            when (level) {
                LogLevel.DEBUG -> Log.d(logcatTag, logcatMsg)
                LogLevel.INFO -> Log.i(logcatTag, logcatMsg)
                LogLevel.WARN -> Log.w(logcatTag, logcatMsg)
                LogLevel.ERROR -> Log.e(logcatTag, logcatMsg)
            }
        }
    }

    fun syncLogsSnapshot(): List<LogEntry> {
        val snapshot = synchronized(ringLock) { logRing.toList() }
        _logs.value = snapshot
        return snapshot
    }

    fun clear() {
        synchronized(ringLock) {
            logRing.clear()
        }
        _logs.value = emptyList()
    }

    fun exportAsText(diagnosticHeader: String? = null): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
        val entries = syncLogsSnapshot()
        val body = entries.joinToString(separator = "\n") { entry ->
            val time = formatter.format(Date(entry.timestampMillis))
            "[$time] [${entry.level.name}] [${entry.tag}] ${entry.message}"
        }
        return if (!diagnosticHeader.isNullOrBlank()) {
            buildString {
                appendLine(diagnosticHeader.trimEnd())
                appendLine("========================================")
                append(body)
            }
        } else {
            body
        }
    }
}
