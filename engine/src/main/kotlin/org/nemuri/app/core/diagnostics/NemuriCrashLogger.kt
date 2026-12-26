package org.nemuri.app.core.diagnostics

import android.content.Context
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicBoolean

object NemuriCrashLogger {

	const val LOG_FILE_NAME = "nemuri_last_crash.log"
	const val MAX_STACK_FRAMES = 35
	private const val MAX_REPORT_CHARS = 32_768

	private val installed = AtomicBoolean(false)

	data class CrashReportSummary(
		val timestampMs: Long,
		val versionLabel: String,
		val threadName: String,
		val freeHeapMb: Long,
		val summaryLine: String,
		val fullReport: String,
	)

	private val SENSITIVE_QUERY_REGEX = Regex(
		"""(?i)([?&](?:api[_-]?key|key|token|access[_-]?token|refresh[_-]?token|password|passwd|secret|auth|code|session)=)([^&\s"']+)""",
	)
	private val SENSITIVE_HEADER_REGEX = Regex(
		"""(?i)((?:Authorization|Bearer|X-Api-Key|Cookie|Set-Cookie)\s*[:=]\s*)([^\r\n"']+)""",
	)
	private val TOKEN_REGEX = Regex(
		"""\b(AIza[0-9A-Za-z_-]{20,}|sk-[0-9A-Za-z_-]{20,}|ya29\.[0-9A-Za-z_-]{20,})\b""",
	)

	fun redactSensitive(raw: String): String = raw
		.replace(SENSITIVE_QUERY_REGEX, "$1[REDACTED]")
		.replace(SENSITIVE_HEADER_REGEX, "$1[REDACTED]")
		.replace(TOKEN_REGEX, "[REDACTED_TOKEN]")

	fun install(
		context: Context,
		versionName: String,
		buildType: String,
	) {
		if (!installed.compareAndSet(false, true)) return
		val appContext = context.applicationContext
		val versionLabel = buildString {
			append(versionName.ifBlank { "1.0" })
			if (buildType.isNotBlank()) {
				append(" (")
				append(buildType)
				append(')')
			}
		}
		val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
		Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
			runCatching {
				writeReport(
					targetFile = File(appContext.filesDir, LOG_FILE_NAME),
					threadName = thread.name,
					throwable = throwable,
					versionLabel = versionLabel,
				)
			}
			previousHandler?.uncaughtException(thread, throwable)
		}
	}

	fun writeReport(
		targetFile: File,
		threadName: String,
		throwable: Throwable,
		versionLabel: String,
		timestampMs: Long = System.currentTimeMillis(),
		freeHeapMb: Long = computeFreeHeapMb(),
	): Boolean = runCatching {
		targetFile.parentFile?.mkdirs()
		val rootCause = generateSequence(throwable) { it.cause }.last()
		val excName = throwable::class.java.simpleName.ifBlank { throwable::class.java.name }
		val excMsg = redactSensitive(throwable.message?.replace('\n', ' ')?.trim().orEmpty())
		val summaryLine = if (excMsg.isNotEmpty()) "$excName: $excMsg" else excName
		val isoTime = DateTimeFormatter.ISO_OFFSET_DATE_TIME
			.withZone(ZoneOffset.UTC)
			.format(Instant.ofEpochMilli(timestampMs))

		val report = buildString(2048) {
			appendLine("TIMESTAMP_MS=$timestampMs")
			appendLine("TIMESTAMP=$isoTime")
			appendLine("VERSION=$versionLabel")
			appendLine("THREAD=$threadName")
			appendLine("FREE_HEAP_MB=$freeHeapMb")
			appendLine("SUMMARY=$summaryLine")
			appendLine()
			appendLine("Stack trace (top $MAX_STACK_FRAMES frames):")
			throwable.stackTrace.take(MAX_STACK_FRAMES).forEach { frame ->
				append("\tat ")
				appendLine(redactSensitive(frame.toString()))
			}
			if (rootCause !== throwable) {
				val causeName = rootCause::class.java.simpleName.ifBlank { rootCause::class.java.name }
				val causeMsg = redactSensitive(rootCause.message?.replace('\n', ' ')?.trim().orEmpty())
				appendLine()
				appendLine(if (causeMsg.isNotEmpty()) "Caused by: $causeName: $causeMsg" else "Caused by: $causeName")
				rootCause.stackTrace.take(MAX_STACK_FRAMES).forEach { frame ->
					append("\tat ")
					appendLine(redactSensitive(frame.toString()))
				}
			}
		}.take(MAX_REPORT_CHARS)

		targetFile.writeText(report, Charsets.UTF_8)
		true
	}.getOrDefault(false)

	fun readLastCrashReport(context: Context): CrashReportSummary? =
		parseReportFile(File(context.applicationContext.filesDir, LOG_FILE_NAME))

	fun parseReportFile(targetFile: File): CrashReportSummary? = runCatching {
		if (!targetFile.isFile || targetFile.length() == 0L) return null
		val raw = targetFile.readText(Charsets.UTF_8).trim()
		if (raw.isEmpty()) return null
		var timestampMs = targetFile.lastModified().coerceAtLeast(0L)
		var versionLabel = "Unknown build"
		var threadName = "unknown"
		var freeHeapMb = 0L
		var summaryLine = "Uncaught exception recorded"
		for (line in raw.lineSequence().take(12)) {
			when {
				line.startsWith("TIMESTAMP_MS=") ->
					timestampMs = line.substringAfter('=').toLongOrNull() ?: timestampMs
				line.startsWith("VERSION=") ->
					versionLabel = line.substringAfter('=').trim().ifEmpty { versionLabel }
				line.startsWith("THREAD=") ->
					threadName = line.substringAfter('=').trim().ifEmpty { threadName }
				line.startsWith("FREE_HEAP_MB=") ->
					freeHeapMb = line.substringAfter('=').toLongOrNull() ?: freeHeapMb
				line.startsWith("SUMMARY=") ->
					summaryLine = line.substringAfter('=').trim().ifEmpty { summaryLine }
			}
		}
		CrashReportSummary(
			timestampMs = timestampMs,
			versionLabel = versionLabel,
			threadName = threadName,
			freeHeapMb = freeHeapMb,
			summaryLine = summaryLine,
			fullReport = raw,
		)
	}.getOrNull()

	fun clearLastCrashReport(context: Context) {
		runCatching {
			File(context.applicationContext.filesDir, LOG_FILE_NAME).delete()
		}
	}

	fun computeFreeHeapMb(): Long {
		val runtime = Runtime.getRuntime()
		val usedBytes = (runtime.totalMemory() - runtime.freeMemory()).coerceAtLeast(0L)
		val availableBytes = (runtime.maxMemory() - usedBytes).coerceAtLeast(0L)
		return availableBytes / (1024L * 1024L)
	}
}
