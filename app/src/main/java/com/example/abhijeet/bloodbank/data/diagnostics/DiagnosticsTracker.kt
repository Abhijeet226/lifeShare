package com.example.abhijeet.bloodbank.data.diagnostics

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.ConcurrentLinkedQueue

/**
 * Enterprise Production Diagnostics & Crash Vault for LifeShare:
 * Collects lightweight user-journey breadcrumbs in a thread-safe ring-buffer,
 * intercepts fatal crashes, and provides a one-tap formatted diagnostic export for technical support.
 */
object DiagnosticsTracker {

    private const val TAG = "LifeShareDiagnostics"
    private const val MAX_BREADCRUMBS = 50
    private const val CRASH_LOG_FILENAME = "lifeshare_crash.log"

    private val breadcrumbs = ConcurrentLinkedQueue<String>()
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    private var isInstalled = false

    /**
     * Installs global crash handler and initializes diagnostic vault
     */
    fun install(context: Context) {
        if (isInstalled) return
        isInstalled = true

        logBreadcrumb("App Launch", "Application process initialized")

        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                recordFatalCrash(context, thread, throwable)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to write diagnostic crash dump", e)
            } finally {
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    /**
     * Records a diagnostic breadcrumb (e.g. navigation, network events, status updates)
     */
    fun logBreadcrumb(category: String, message: String) {
        val timestamp = dateFormat.format(Date())
        val entry = "[$timestamp] [$category] $message"
        breadcrumbs.add(entry)
        while (breadcrumbs.size > MAX_BREADCRUMBS) {
            breadcrumbs.poll()
        }
        Log.d(TAG, entry)
    }

    private fun recordFatalCrash(context: Context, thread: Thread, throwable: Throwable) {
        val crashFile = File(context.filesDir, CRASH_LOG_FILENAME)
        val writer = FileWriter(crashFile, true)
        val timestamp = dateFormat.format(Date())

        writer.use { out ->
            out.write("\n=======================================================\n")
            out.write("FATAL CRASH DETECTED AT: $timestamp\n")
            out.write("Thread: ${thread.name}\n")
            out.write("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, SDK ${Build.VERSION.SDK_INT})\n")
            out.write("Exception: ${throwable.javaClass.name}: ${throwable.message}\n")
            out.write("----------------- STACK TRACE -----------------\n")
            out.write(Log.getStackTraceString(throwable))
            out.write("\n----------------- RECENT BREADCRUMBS -----------------\n")
            breadcrumbs.forEach { out.write("$it\n") }
            out.write("=======================================================\n")
        }
    }

    /**
     * Generates a comprehensive plaintext diagnostic report of the system
     */
    fun generateDiagnosticReport(context: Context): String {
        val runtime = Runtime.getRuntime()
        val usedMemMb = (runtime.totalMemory() - runtime.freeMemory()) / (1024 * 1024)
        val maxMemMb = runtime.maxMemory() / (1024 * 1024)

        val sb = StringBuilder()
        sb.append("=== LIFESHARE ENTERPRISE SYSTEM DIAGNOSTICS ===\n")
        sb.append("Generated At: ${dateFormat.format(Date())}\n")
        sb.append("App Version: 3.0-Compose (Code: 3)\n")
        sb.append("Device: ${Build.MANUFACTURER} ${Build.MODEL}\n")
        sb.append("Android OS: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\n")
        sb.append("Memory Usage: ${usedMemMb}MB / ${maxMemMb}MB max\n")
        sb.append("Arch: ${Build.SUPPORTED_ABIS.joinToString(", ")}\n\n")

        sb.append("--- RECENT DIAGNOSTIC BREADCRUMBS (${breadcrumbs.size}) ---\n")
        if (breadcrumbs.isEmpty()) {
            sb.append("No breadcrumbs recorded.\n")
        } else {
            breadcrumbs.forEach { sb.append("$it\n") }
        }

        // Include last crash if recorded
        val crashFile = File(context.filesDir, CRASH_LOG_FILENAME)
        if (crashFile.exists()) {
            sb.append("\n--- LAST CRASH LOG ARCHIVE ---\n")
            try {
                sb.append(crashFile.readText().takeLast(2000))
            } catch (ignored: Exception) {}
        }

        return sb.toString()
    }

    /**
     * Shares the diagnostic report via Android Share Intent
     */
    fun shareDiagnosticReport(context: Context) {
        val report = generateDiagnosticReport(context)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "LifeShare Android System Diagnostic Report")
            putExtra(Intent.EXTRA_TEXT, report)
        }
        try {
            context.startActivity(Intent.createChooser(sendIntent, "Share LifeShare Diagnostic Report"))
        } catch (e: Exception) {
            Toast.makeText(context, "No app available to share report", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Clears local crash dump file
     */
    fun clearCrashLog(context: Context) {
        val crashFile = File(context.filesDir, CRASH_LOG_FILENAME)
        if (crashFile.exists()) {
            crashFile.delete()
        }
        breadcrumbs.clear()
        logBreadcrumb("Diagnostics", "Diagnostic logs cleared by user")
    }
}
