package org.koitharu.kotatsu.core.github

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppUpdateRepositoryAssetSelectionTest {

	@Test
	fun releaseInstallSelectsReleaseApkEvenWhenDebugAppearsFirst() {
		val assets = listOf(
			"Nemuri-v1.0.0-github-arm64-v8a-debug.apk",
			"Nemuri-v1.0.0-github-arm64-v8a-release.apk",
			"Nemuri-v1.0.0-fdroid-arm64-v8a-release.apk",
		)

		val chosen = AppUpdateRepository.pickBestApkAssetName(
			assetNames = assets,
			supportedAbis = listOf("arm64-v8a", "armeabi-v7a"),
			isDebugInstall = false,
		)

		assertEquals("Nemuri-v1.0.0-github-arm64-v8a-release.apk", chosen)
	}

	@Test
	fun releaseInstallNeverFallsBackToDebugApk() {
		val assets = listOf(
			"Nemuri-v1.0.0-github-arm64-v8a-debug.apk",
			"Nemuri-v1.0.0-fdroid-arm64-v8a-release.apk",
		)

		val chosen = AppUpdateRepository.pickBestApkAssetName(
			assetNames = assets,
			supportedAbis = listOf("arm64-v8a"),
			isDebugInstall = false,
		)

		assertNull(chosen)
	}

	@Test
	fun debugInstallSelectsMatchingAbiDebugApk() {
		val assets = listOf(
			"Nemuri-v1.0.0-github-arm64-v8a-release.apk",
			"Nemuri-v1.0.0-github-arm64-v8a-debug.apk",
		)

		val chosen = AppUpdateRepository.pickBestApkAssetName(
			assetNames = assets,
			supportedAbis = listOf("arm64-v8a"),
			isDebugInstall = true,
		)

		assertEquals("Nemuri-v1.0.0-github-arm64-v8a-debug.apk", chosen)
	}
}
