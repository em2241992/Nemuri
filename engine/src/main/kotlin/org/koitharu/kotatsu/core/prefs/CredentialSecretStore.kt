package org.koitharu.kotatsu.core.prefs

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.core.content.edit
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Stores sensitive user credentials (proxy password, Discord token) encrypted via Android Keystore
 * (AES-256-GCM) in a dedicated SharedPreferences file excluded from backups and Drive sync.
 */
class CredentialSecretStore internal constructor(
	private val prefs: SharedPreferences,
	private val keyProvider: () -> SecretKey?,
) {

	constructor(context: Context) : this(
		prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
		keyProvider = ::getOrCreateAndroidKeyStoreKey,
	)

	@Synchronized
	fun getSecret(prefKey: String): String? {
		val raw = prefs.getString(prefKey, null)?.takeIf { it.isNotEmpty() } ?: return null
		return runCatching {
			val payload = Base64.getDecoder().decode(raw)
			if (payload.size < 2) return@runCatching null
			val ivLen = payload[0].toInt() and 0xFF
			if (ivLen != GCM_IV_LENGTH || payload.size <= 1 + ivLen) return@runCatching null
			val iv = payload.copyOfRange(1, 1 + ivLen)
			val ciphertext = payload.copyOfRange(1 + ivLen, payload.size)
			val secretKey = keyProvider() ?: return@runCatching null
			val cipher = Cipher.getInstance(TRANSFORMATION)
			cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
			String(cipher.doFinal(ciphertext), Charsets.UTF_8)
		}.getOrNull()
	}

	/**
	 * Encrypts and persists [value] under [prefKey], or removes [prefKey] when null/empty.
	 * Returns false without writing plaintext if encryption fails or the key is unavailable.
	 */
	@Synchronized
	fun putSecret(prefKey: String, value: String?): Boolean {
		if (value.isNullOrEmpty()) {
			prefs.edit { remove(prefKey) }
			return true
		}
		val encoded = runCatching {
			val secretKey = keyProvider() ?: return@runCatching null
			val cipher = Cipher.getInstance(TRANSFORMATION)
			cipher.init(Cipher.ENCRYPT_MODE, secretKey)
			val iv = cipher.iv
			if (iv.size != GCM_IV_LENGTH) return@runCatching null
			val ciphertext = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
			val payload = ByteArray(1 + iv.size + ciphertext.size)
			payload[0] = iv.size.toByte()
			System.arraycopy(iv, 0, payload, 1, iv.size)
			System.arraycopy(ciphertext, 0, payload, 1 + iv.size, ciphertext.size)
			Base64.getEncoder().encodeToString(payload)
		}.getOrNull() ?: return false
		prefs.edit { putString(prefKey, encoded) }
		return true
	}

	/**
	 * One-time migration from plaintext [legacyPrefs] into the encrypted store.
	 * The legacy key is only removed once encrypted persistence succeeds (or the value is empty).
	 */
	@Synchronized
	fun migrateFromPlaintext(
		legacyPrefs: SharedPreferences,
		legacyKey: String,
		secretKey: String,
		trimValue: Boolean,
	): Boolean {
		if (!legacyPrefs.contains(legacyKey)) return false
		val raw = legacyPrefs.getString(legacyKey, null)
		val normalized = (if (trimValue) raw?.trim() else raw)?.takeIf { it.isNotEmpty() }
		if (normalized == null) {
			legacyPrefs.edit { remove(legacyKey) }
			return true
		}
		if (!putSecret(secretKey, normalized)) {
			return false
		}
		legacyPrefs.edit { remove(legacyKey) }
		return true
	}

	private companion object {
		const val PREFS_NAME = "nemuri_app_secrets"
		const val ANDROID_KEYSTORE = "AndroidKeyStore"
		const val KEY_ALIAS = "nemuri_app_secrets_v1"
		const val TRANSFORMATION = "AES/GCM/NoPadding"
		const val GCM_IV_LENGTH = 12
		const val GCM_TAG_BITS = 128

		fun getOrCreateAndroidKeyStoreKey(): SecretKey? = runCatching {
			val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
			val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
			if (existing != null) return@runCatching existing
			val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
			generator.init(
				KeyGenParameterSpec.Builder(
					KEY_ALIAS,
					KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
				)
					.setBlockModes(KeyProperties.BLOCK_MODE_GCM)
					.setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
					.setKeySize(256)
					.build(),
			)
			generator.generateKey()
		}.getOrNull()
	}
}
