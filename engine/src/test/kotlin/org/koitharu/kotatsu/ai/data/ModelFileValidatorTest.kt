package org.koitharu.kotatsu.ai.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ModelFileValidatorTest {

	@Test
	fun validModelHeaders_passFormatChecks() {
		val litertlm = "LITERTLM\u0001\u0000\u0000\u0000\u0007\u0000\u0000\u0000".toByteArray(Charsets.US_ASCII)
		assertNull(ModelFileValidator.validateMagicHeader(litertlm, litertlm.size, "qwen3.litertlm"))

		val taskZip = byteArrayOf(0x50, 0x4B, 0x03, 0x04, 0x14, 0x00, 0x00, 0x00, 0x08, 0x00)
		assertNull(ModelFileValidator.validateMagicHeader(taskZip, taskZip.size, "custom.task"))

		val tflite = byteArrayOf(0x20, 0x00, 0x00, 0x00, 'T'.code.toByte(), 'F'.code.toByte(), 'L'.code.toByte(), '3'.code.toByte(), 0x00, 0x00)
		assertNull(ModelFileValidator.validateMagicHeader(tflite, tflite.size, "upscale.tflite"))

		// ONNX ModelProto header seen in Real-CUGAN / SPAN: field 1 varint (0x08) + field 2 string "pytorch"
		val onnx = byteArrayOf(0x08, 0x08, 0x12, 0x07, 'p'.code.toByte(), 'y'.code.toByte(), 't'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'c'.code.toByte(), 'h'.code.toByte())
		assertNull(ModelFileValidator.validateMagicHeader(onnx, onnx.size, "real_cugan.onnx"))
	}

	@Test
	fun corruptPayloads_areRejectedAcrossFormats() {
		val html = "<!DOCTYPE html><html><body>404</body></html>".toByteArray(Charsets.US_ASCII)
		assertNotNull(ModelFileValidator.validateMagicHeader(html, html.size, "model.onnx"))
		assertNotNull(ModelFileValidator.validateMagicHeader(html, html.size, "model.litertlm"))

		val jsonErr = "{\"error\":\"Unauthorized\"}".toByteArray(Charsets.US_ASCII)
		assertNotNull(ModelFileValidator.validateMagicHeader(jsonErr, jsonErr.size, "model.litertlm"))

		val lfsPointer = "version https://git-lfs.github.com/spec/v1\noid sha256:00".toByteArray(Charsets.US_ASCII)
		assertNotNull(ModelFileValidator.validateMagicHeader(lfsPointer, lfsPointer.size, "model.onnx"))

		val gguf = "GGUF\u0003\u0000\u0000\u0000\u0001\u0000".toByteArray(Charsets.US_ASCII)
		assertNotNull(ModelFileValidator.validateMagicHeader(gguf, gguf.size, "model.onnx"))
		assertNotNull(ModelFileValidator.validateMagicHeader(gguf, gguf.size, "model.litertlm"))

		val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 0x0D, 0x0A, 0x1A, 0x0A)
		assertNotNull(ModelFileValidator.validateMagicHeader(png, png.size, "model.onnx"))
		assertNotNull(ModelFileValidator.validateMagicHeader(ByteArray(4), 4, "model.onnx"))
	}

	@Test
	fun sha256Verification_matchesCaseInsensitiveAndDetectsMismatch() {
		val actual = ModelFileValidator.sha256Hex(byteArrayOf(0x0A, 0xFF.toByte(), 0x00, 0x42))
		assertEquals("0aff0042", actual)
		assertNull(ModelFileValidator.verifySha256(actual, null))
		assertNull(ModelFileValidator.verifySha256(actual, "  "))
		assertNull(ModelFileValidator.verifySha256(actual, "0AFF0042"))
		assertNotNull(ModelFileValidator.verifySha256(actual, "deadbeef"))
	}
}
