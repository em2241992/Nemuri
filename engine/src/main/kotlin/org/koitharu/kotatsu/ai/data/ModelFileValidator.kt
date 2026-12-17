package org.koitharu.kotatsu.ai.data

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/**
 * Lightweight header magic-byte & SHA-256 validator for downloaded or imported AI / super-resolution
 * models so corrupt HTML error pages, Git LFS pointers, JSON errors, or mismatched binaries are
 * rejected before reaching native LiteRT-LM / ONNX loaders.
 */
object ModelFileValidator {

	private val HEX_CHARS = charArrayOf(
		'0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b', 'c', 'd', 'e', 'f',
	)

	fun validateFileHeader(file: File, expectedFileName: String = file.name): String? {
		if (!file.isFile) return "Model file does not exist: ${file.name}"
		val header = ByteArray(64)
		val readLen = runCatching {
			FileInputStream(file).use { input ->
				var offset = 0
				while (offset < header.size) {
					val n = input.read(header, offset, header.size - offset)
					if (n < 0) break
					offset += n
				}
				offset
			}
		}.getOrDefault(-1)
		if (readLen < 0) return "Unable to read header from ${file.name}"
		return validateMagicHeader(header, readLen, expectedFileName)
	}

	fun validateMagicHeader(header: ByteArray, length: Int, fileName: String): String? {
		if (length < 8) {
			return "Downloaded file is too small or empty ($length bytes)"
		}
		val cappedLen = length.coerceAtMost(header.size)
		val asciiPrefix = String(header, 0, cappedLen, Charsets.US_ASCII)
		val trimmedAscii = asciiPrefix.trimStart()
		val trimmedLower = trimmedAscii.lowercase()
		if (trimmedLower.startsWith("<!doctype") ||
			trimmedLower.startsWith("<html") ||
			trimmedLower.startsWith("<?xml") ||
			trimmedLower.startsWith("<")
		) {
			return "Server returned an HTML/XML page instead of model weights"
		}
		if (trimmedAscii.startsWith("{") && trimmedAscii.contains("\"")) {
			return "Server returned a JSON error payload instead of model weights"
		}
		if (trimmedLower.startsWith("version https://git-lfs")) {
			return "Downloaded a Git LFS pointer stub instead of actual model weights"
		}

		val lowerName = fileName.lowercase()
		return when {
			lowerName.endsWith(".litertlm") -> {
				val matches = header[0] == 'L'.code.toByte() &&
					header[1] == 'I'.code.toByte() &&
					header[2] == 'T'.code.toByte() &&
					header[3] == 'E'.code.toByte() &&
					header[4] == 'R'.code.toByte() &&
					header[5] == 'T'.code.toByte() &&
					header[6] == 'L'.code.toByte() &&
					header[7] == 'M'.code.toByte()
				if (matches) null else "Invalid .litertlm header (expected LITERTLM container)"
			}
			lowerName.endsWith(".task") -> {
				val isZip = header[0] == 0x50.toByte() &&
					header[1] == 0x4B.toByte() &&
					header[2] == 0x03.toByte() &&
					header[3] == 0x04.toByte()
				if (isZip) null else "Invalid .task bundle header (expected ZIP archive)"
			}
			lowerName.endsWith(".tflite") -> {
				val isTfl3 = header[4] == 'T'.code.toByte() &&
					header[5] == 'F'.code.toByte() &&
					header[6] == 'L'.code.toByte() &&
					header[7] == '3'.code.toByte()
				if (isTfl3) null else "Invalid .tflite FlatBuffer header (missing TFL3 identifier)"
			}
			lowerName.endsWith(".onnx") -> validateOnnxHeader(header, cappedLen)
			else -> null
		}
	}

	private fun validateOnnxHeader(header: ByteArray, len: Int): String? {
		val isZip = header[0] == 0x50.toByte() &&
			header[1] == 0x4B.toByte() &&
			header[2] == 0x03.toByte() &&
			header[3] == 0x04.toByte()
		if (isZip) return "Expected .onnx weights, got a ZIP archive"
		val isPng = header[0] == 0x89.toByte() &&
			header[1] == 'P'.code.toByte() &&
			header[2] == 'N'.code.toByte() &&
			header[3] == 'G'.code.toByte()
		if (isPng) return "Expected .onnx weights, got a PNG image"
		val isJpeg = header[0] == 0xFF.toByte() && header[1] == 0xD8.toByte()
		if (isJpeg) return "Expected .onnx weights, got a JPEG image"
		if (len >= 4) {
			val s4 = String(header, 0, 4, Charsets.US_ASCII)
			if (s4 == "%PDF") return "Expected .onnx weights, got a PDF document"
			if (s4 == "GGUF") return "Expected .onnx weights, got a GGUF file"
		}
		if (len >= 8) {
			val s8 = String(header, 0, 8, Charsets.US_ASCII)
			if (s8 == "LITERTLM") return "Expected .onnx weights, got a .litertlm file"
			if (header[4] == 'T'.code.toByte() && header[5] == 'F'.code.toByte() &&
				header[6] == 'L'.code.toByte() && header[7] == '3'.code.toByte()
			) {
				return "Expected .onnx weights, got a .tflite FlatBuffer"
			}
		}
		val b0 = header[0].toInt() and 0xFF
		val wireType = b0 and 0x07
		val fieldNumber = (b0 ushr 3) and 0x1F
		val validProtoTag = (wireType == 0 || wireType == 2) && fieldNumber in 1..15
		return if (validProtoTag) null else "Invalid .onnx Protobuf header (corrupt or unsupported format)"
	}

	fun sha256File(file: File): String {
		val digest = MessageDigest.getInstance("SHA-256")
		val buf = ByteArray(64 * 1024)
		FileInputStream(file).use { input ->
			while (true) {
				val n = input.read(buf)
				if (n < 0) break
				digest.update(buf, 0, n)
			}
		}
		return sha256Hex(digest.digest())
	}

	fun verifySha256(actualHex: String, expectedSha256: String?): String? {
		val expected = expectedSha256?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
		val actual = actualHex.trim().lowercase()
		return if (actual == expected) {
			null
		} else {
			"SHA-256 verification failed (expected ${expected.take(12)}…, got ${actual.take(12)}…)"
		}
	}

	fun sha256Hex(digestBytes: ByteArray): String {
		val chars = CharArray(digestBytes.size * 2)
		for (i in digestBytes.indices) {
			val v = digestBytes[i].toInt() and 0xFF
			chars[i * 2] = HEX_CHARS[v ushr 4]
			chars[i * 2 + 1] = HEX_CHARS[v and 0x0F]
		}
		return String(chars)
	}
}
