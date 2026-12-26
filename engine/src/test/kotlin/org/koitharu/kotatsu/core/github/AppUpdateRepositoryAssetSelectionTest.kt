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

	@Test
	fun extractVersionNamePrefersApkAssetForRollingLatestBuild() {
		val version = AppUpdateRepository.extractReleaseVersionName(
			assetName = "Nemuri-v0.2.21-beta-github-arm64-v8a-release.apk",
			tagName = "latest-build",
			releaseName = "Nemuri Latest Build (#21)",
		)
		assertEquals("0.2.21-beta", version)
	}

	@Test
	fun extractVersionNameFallsBackToTagOrReleaseName() {
		val version = AppUpdateRepository.extractReleaseVersionName(
			assetName = "Nemuri-release.apk",
			tagName = "v1.0.0",
			releaseName = "Nemuri v1.0.0",
		)
		assertEquals("1.0.0", version)
	}

	@Test
	fun versionIdOrdersBetaAndStableCorrectly() {
		val v20Beta = VersionId("0.2.20-beta")
		val v21Beta = VersionId("0.2.21-beta")
		val v21Stable = VersionId("0.2.21")
		org.junit.Assert.assertTrue(v21Beta > v20Beta)
		org.junit.Assert.assertTrue(v21Stable > v21Beta)
	}

	@Test
	fun multiAssetReleasePicksHighestVersion() {
		val assets = listOf(
			"Nemuri-v0.1.1-debug.apk",
			"Nemuri-v0.1.37-debug.apk",
			"Nemuri-v0.1.12-arm64-debug.apk",
		)

		val chosen = AppUpdateRepository.pickBestApkAssetName(
			assetNames = assets,
			supportedAbis = listOf("arm64-v8a"),
			isDebugInstall = true,
		)

		assertEquals("Nemuri-v0.1.37-debug.apk", chosen)
	}

	@Test
	fun debugInstallNeverFallsBackToReleaseApk() {
		val assets = listOf(
			"Nemuri-v1.0.0-github-arm64-v8a-release.apk",
		)

		val chosen = AppUpdateRepository.pickBestApkAssetName(
			assetNames = assets,
			supportedAbis = listOf("arm64-v8a"),
			isDebugInstall = true,
		)

		assertNull(chosen)
	}

	@Test
	fun previewInstallRequiresPreviewApk() {
		val assets = listOf(
			"Nemuri-v1.0.0-github-arm64-v8a-release.apk",
			"Nemuri-v1.0.0-github-arm64-v8a-debug.apk",
		)

		val chosen = AppUpdateRepository.pickBestApkAssetName(
			assetNames = assets,
			supportedAbis = listOf("arm64-v8a"),
			isDebugInstall = false,
			isPreviewInstall = true,
		)

		assertNull(chosen)
	}

	@Test
	fun mismatchedAbiDoesNotPickIncompatibleApk() {
		val assets = listOf(
			"Nemuri-v1.0.0-github-arm64-v8a-release.apk",
		)

		val chosen = AppUpdateRepository.pickBestApkAssetName(
			assetNames = assets,
			supportedAbis = listOf("x86_64"),
			isDebugInstall = false,
		)

		assertNull(chosen)
	}
}
