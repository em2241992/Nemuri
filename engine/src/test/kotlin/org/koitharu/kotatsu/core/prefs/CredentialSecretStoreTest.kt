package org.koitharu.kotatsu.core.prefs

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class CredentialSecretStoreTest {

	private fun generateAes256Key(): SecretKey =
		KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

	@Test
	fun encryptsAndDecryptsSecretsWithRandomIv() {
		val key = generateAes256Key()
		val prefs = InMemorySharedPreferences()
		val store = CredentialSecretStore(prefs) { key }

		assertTrue(store.putSecret("proxy_password_enc", "  s3cr3t pass!  "))
		assertEquals("  s3cr3t pass!  ", store.getSecret("proxy_password_enc"))
		val firstRaw = prefs.getString("proxy_password_enc", null)
		assertNotEquals("  s3cr3t pass!  ", firstRaw)

		assertTrue(store.putSecret("proxy_password_enc", "  s3cr3t pass!  "))
		val secondRaw = prefs.getString("proxy_password_enc", null)
		assertNotEquals(firstRaw, secondRaw)
		assertEquals("  s3cr3t pass!  ", store.getSecret("proxy_password_enc"))

		assertTrue(store.putSecret("discord_token_enc", "mfa.test-token-123"))
		assertEquals("mfa.test-token-123", store.getSecret("discord_token_enc"))
	}

	@Test
	fun tamperedCiphertextReturnsNullSafely() {
		val key = generateAes256Key()
		val prefs = InMemorySharedPreferences()
		val store = CredentialSecretStore(prefs) { key }

		assertTrue(store.putSecret("discord_token_enc", "token-abc-xyz"))
		val raw = prefs.getString("discord_token_enc", null)!!
		val flipped = raw.toCharArray().apply {
			val idx = lastIndex - 2
			this[idx] = if (this[idx] == 'A') 'B' else 'A'
		}.concatToString()
		prefs.edit().putString("discord_token_enc", flipped).apply()

		assertNull(store.getSecret("discord_token_enc"))
	}

	@Test
	fun migratesPlaintextAndRemovesLegacyKey() {
		val key = generateAes256Key()
		val legacyPrefs = InMemorySharedPreferences().apply {
			edit().putString(AppSettings.KEY_DISCORD_TOKEN, "  legacy-token  ").apply()
			edit().putString(AppSettings.KEY_PROXY_PASSWORD, "  pw  ").apply()
		}
		val secretPrefs = InMemorySharedPreferences()
		val store = CredentialSecretStore(secretPrefs) { key }

		assertTrue(store.migrateFromPlaintext(legacyPrefs, AppSettings.KEY_DISCORD_TOKEN, "discord_token_enc", trimValue = true))
		assertFalse(legacyPrefs.contains(AppSettings.KEY_DISCORD_TOKEN))
		assertEquals("legacy-token", store.getSecret("discord_token_enc"))

		assertTrue(store.migrateFromPlaintext(legacyPrefs, AppSettings.KEY_PROXY_PASSWORD, "proxy_password_enc", trimValue = false))
		assertFalse(legacyPrefs.contains(AppSettings.KEY_PROXY_PASSWORD))
		assertEquals("  pw  ", store.getSecret("proxy_password_enc"))
	}

	@Test
	fun preservesLegacyPlaintextWhenKeyProviderUnavailable() {
		val legacyPrefs = InMemorySharedPreferences().apply {
			edit().putString(AppSettings.KEY_PROXY_PASSWORD, "keep-me").apply()
		}
		val secretPrefs = InMemorySharedPreferences()
		val store = CredentialSecretStore(secretPrefs) { null }

		assertFalse(store.putSecret("proxy_password_enc", "keep-me"))
		assertNull(secretPrefs.getString("proxy_password_enc", null))
		assertFalse(store.migrateFromPlaintext(legacyPrefs, AppSettings.KEY_PROXY_PASSWORD, "proxy_password_enc", trimValue = false))
		assertEquals("keep-me", legacyPrefs.getString(AppSettings.KEY_PROXY_PASSWORD, null))
	}

	@Test
	fun clearingSecretRemovesEntry() {
		val key = generateAes256Key()
		val prefs = InMemorySharedPreferences()
		val store = CredentialSecretStore(prefs) { key }

		assertTrue(store.putSecret("discord_token_enc", "token"))
		assertTrue(prefs.contains("discord_token_enc"))
		assertTrue(store.putSecret("discord_token_enc", ""))
		assertFalse(prefs.contains("discord_token_enc"))
		assertTrue(store.putSecret("discord_token_enc", null))
		assertNull(store.getSecret("discord_token_enc"))
	}

	@Test
	fun sensitiveBackupKeysIncludeProxyPasswordAndDiscordToken() {
		assertTrue(AppSettings.KEY_PROXY_PASSWORD in AppSettings.SENSITIVE_BACKUP_KEYS)
		assertTrue(AppSettings.KEY_DISCORD_TOKEN in AppSettings.SENSITIVE_BACKUP_KEYS)
	}

	private class InMemorySharedPreferences : SharedPreferences {
		private val data = LinkedHashMap<String, Any?>()

		override fun getAll(): MutableMap<String, *> = HashMap(data)
		override fun getString(key: String?, defValue: String?): String? = (data[key] as? String) ?: defValue
		@Suppress("UNCHECKED_CAST")
		override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
			(data[key] as? Set<String>)?.toMutableSet() ?: defValues
		override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue
		override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue
		override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue
		override fun getBoolean(key: String?, defValue: Boolean): Boolean = (data[key] as? Boolean) ?: defValue
		override fun contains(key: String?): Boolean = data.containsKey(key)
		override fun edit(): SharedPreferences.Editor = EditorImpl()
		override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
		override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

		private inner class EditorImpl : SharedPreferences.Editor {
			private var clearRequested = false
			private val pending = LinkedHashMap<String, Any?>()
			private val removals = HashSet<String>()

			override fun putString(key: String?, value: String?) = apply { if (key != null) { removals.remove(key); pending[key] = value } }
			override fun putStringSet(key: String?, values: MutableSet<String>?) = apply { if (key != null) { removals.remove(key); pending[key] = values?.toSet() } }
			override fun putInt(key: String?, value: Int) = apply { if (key != null) { removals.remove(key); pending[key] = value } }
			override fun putLong(key: String?, value: Long) = apply { if (key != null) { removals.remove(key); pending[key] = value } }
			override fun putFloat(key: String?, value: Float) = apply { if (key != null) { removals.remove(key); pending[key] = value } }
			override fun putBoolean(key: String?, value: Boolean) = apply { if (key != null) { removals.remove(key); pending[key] = value } }
			override fun remove(key: String?) = apply { if (key != null) { pending.remove(key); removals.add(key) } }
			override fun clear() = apply { clearRequested = true; pending.clear(); removals.clear() }
			override fun commit(): Boolean {
				apply()
				return true
			}
			override fun apply() {
				if (clearRequested) data.clear()
				removals.forEach(data::remove)
				for ((k, v) in pending) {
					if (v == null) data.remove(k) else data[k] = v
				}
			}
		}
	}
}
