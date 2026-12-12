package com.darkwisp.app.repo

import android.content.Context
import android.util.Log
import java.io.BufferedWriter
import java.io.File
import java.io.FileWriter
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Zero-cost diagnostic file logger. All hot-path calls check [isEnabled] first —
 * when disabled, no string formatting, object allocation, or disk I/O occurs.
 *
 * Activated by long-pressing the version string in Interface settings 5 times.
 * Logs are written to app-internal storage and can be shared via ACTION_SEND.
 */
object DiagnosticLogger {
    @Volatile var isEnabled: Boolean = false

    private var writer: BufferedWriter? = null
    private val lock = Any()
    private const val MAX_SIZE = 512 * 1024L  // 512KB
    private const val LOG_FILE_NAME = "postilla_diagnostic.log"
    private const val LEGACY_LOG_FILE_NAME = "wisp_diagnostic.log"
    private var legacyMigrationDone = false
    private val dateFormat = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)

    fun init(context: Context) {
        isEnabled = context.getSharedPreferences("wisp_settings", Context.MODE_PRIVATE)
            .getBoolean("diagnostic_mode", false)
        if (isEnabled) {
            openWriter(context)
            log("DIAG", "Diagnostic logging resumed")
        }
    }

    private val sensitive = Regex("""(?i)(?:\b(?:nsec1|ncryptsec1|lnbc|lntb|lnurl1)\S+|(?:https?|wss?|nostr\+walletconnect|nwc|bunker|nostrconnect)://\S+|\b[0-9a-f]{64,}\b|\b(?:seed|mnemonic|privkey|preimage|secret|authorization|apikey|password|content|plaintext)\b.*)""")
    private fun redact(value: String) = sensitive.replace(value.take(1024), "[…]").replace('\n', ' ').replace('\r', ' ')

    fun log(tag: String, msg: String) {
        if (!isEnabled) return
        synchronized(lock) {
            try {
                writer?.appendLine("[${dateFormat.format(Date())}] ${redact(tag)}: ${redact(msg)}")
                writer?.flush()
            } catch (e: Exception) {
                Log.w("DiagLogger", "Write failed: ${e.message}")
            }
        }
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences("wisp_settings", Context.MODE_PRIVATE)
            .edit().putBoolean("diagnostic_mode", enabled).apply()
        isEnabled = enabled
        if (enabled) {
            openWriter(context)
            log("DIAG", "Diagnostic logging enabled")
        } else {
            synchronized(lock) {
                try { writer?.close() } catch (_: Exception) {}
                writer = null
            }
        }
    }

    private fun diagnosticsDir(context: Context): File =
        File(context.filesDir, "diagnostics").apply { mkdirs() }

    fun getLogFile(context: Context): File {
        migrateLegacyLogFiles(context)
        return File(diagnosticsDir(context), LOG_FILE_NAME)
    }

    /**
     * Preserve diagnostic history created by older Dark Wisp builds while moving
     * the user-facing filename to the Postilla brand. Existing destination data
     * is never overwritten.
     */
    private fun migrateLegacyLogFiles(context: Context) {
        synchronized(lock) {
            if (legacyMigrationDone) return
            val directory = diagnosticsDir(context)
            val legacy = File(directory, LEGACY_LOG_FILE_NAME)
            val current = File(directory, LOG_FILE_NAME)
            try {
                if (legacy.exists()) {
                    if (!current.exists()) {
                        if (!legacy.renameTo(current)) {
                            Log.w("DiagLogger", "Could not rename legacy diagnostic log")
                        }
                    } else {
                        FileInputStream(legacy).use { input ->
                            FileOutputStream(current, true).use { output -> input.copyTo(output) }
                        }
                        legacy.delete()
                    }
                }
                val legacyBackup = File(directory, "$LEGACY_LOG_FILE_NAME.old")
                val currentBackup = File(directory, "$LOG_FILE_NAME.old")
                if (legacyBackup.exists() && !currentBackup.exists()) {
                    legacyBackup.renameTo(currentBackup)
                }
            } catch (e: Exception) {
                Log.w("DiagLogger", "Legacy diagnostic migration failed: ${e.message}")
            } finally {
                legacyMigrationDone = true
            }
        }
    }

    fun clear(context: Context) {
        synchronized(lock) {
            try { writer?.close() } catch (_: Exception) {}
            writer = null
            getLogFile(context).delete()
            if (isEnabled) openWriter(context)
        }
    }

    private fun openWriter(context: Context) {
        synchronized(lock) {
            try {
                val file = getLogFile(context)
                // Rotate if over max size
                if (file.exists() && file.length() > MAX_SIZE) {
                    val backup = File(diagnosticsDir(context), "$LOG_FILE_NAME.old")
                    file.renameTo(backup)
                }
                writer = BufferedWriter(FileWriter(getLogFile(context), true))
            } catch (e: Exception) {
                Log.w("DiagLogger", "Failed to open log file: ${e.message}")
            }
        }
    }
}
