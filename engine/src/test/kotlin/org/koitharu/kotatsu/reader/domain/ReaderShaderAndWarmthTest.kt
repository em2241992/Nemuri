package org.koitharu.kotatsu.reader.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderShaderAndWarmthTest {

	@Test
	fun defaultShaderConfigIsInactive() {
		val config = ReaderShaderConfig()
		assertFalse(config.isActive)
		assertEquals("Off", config.summaryLabel())
	}

	@Test
	fun shaderConfigIsActiveWhenAnyFeatureEnabledAndOffWhenAllCleared() {
		val active = ReaderShaderConfig(
			preset = ReaderShaderPreset.ANIME4K,
			descreen = true,
			inkLevels = true,
		)
		assertTrue(active.isActive)
		assertEquals("Anime4K + Descreen + Ink+", active.summaryLabel())

		val descreenOnly = active.copy(preset = ReaderShaderPreset.OFF, inkLevels = false)
		assertTrue(descreenOnly.isActive)
		assertEquals("Descreen", descreenOnly.summaryLabel())

		val inkOnly = active.copy(preset = ReaderShaderPreset.OFF, descreen = false)
		assertTrue(inkOnly.isActive)
		assertEquals("Ink+", inkOnly.summaryLabel())

		val cleared = active.copy(preset = ReaderShaderPreset.OFF, descreen = false, inkLevels = false)
		assertFalse(cleared.isActive)
		assertEquals("Off", cleared.summaryLabel())
	}

	@Test
	fun shaderPresetFromKeyMapsKnownValuesAndDefaultsToOff() {
		assertEquals(ReaderShaderPreset.OFF, ReaderShaderPreset.fromKey(null))
		assertEquals(ReaderShaderPreset.OFF, ReaderShaderPreset.fromKey("UNKNOWN"))
		assertEquals(ReaderShaderPreset.OFF, ReaderShaderPreset.fromKey("OFF"))
		assertEquals(ReaderShaderPreset.ANIME4K, ReaderShaderPreset.fromKey("ANIME4K"))
		assertEquals(ReaderShaderPreset.ARTCNN, ReaderShaderPreset.fromKey("ARTCNN"))
		assertEquals(ReaderShaderPreset.FSR_1, ReaderShaderPreset.fromKey("FSR_1"))
		assertEquals(ReaderShaderPreset.SGSR_1, ReaderShaderPreset.fromKey("SGSR_1"))
		assertEquals("AMD FSR 1.0", ReaderShaderConfig(preset = ReaderShaderPreset.FSR_1).summaryLabel())
		assertEquals("Qualcomm SGSR 1.0", ReaderShaderConfig(preset = ReaderShaderPreset.SGSR_1).summaryLabel())
	}

	@Test
	fun colorFilterEmptyReflectsBedtimeWarmAndAdjustments() {
		assertTrue(ReaderColorFilter.EMPTY.isEmpty)
		assertFalse(ReaderColorFilter.EMPTY.isBookBackground)

		val warm = ReaderColorFilter.EMPTY.copy(isBookBackground = true, contrast = 0.14f)
		assertFalse(warm.isEmpty)

		val reset = warm.copy(isBookBackground = false, contrast = 0f)
		assertTrue(reset.isEmpty)
	}
}
