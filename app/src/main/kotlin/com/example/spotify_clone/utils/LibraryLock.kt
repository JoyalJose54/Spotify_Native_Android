package com.example.spotify_clone.utils

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * The password for All Songs. The user picks it on their phone, and only a hash of it is saved there,
 * so it is neither in the code nor readable from the app's files.
 */
class LibraryLock(context: Context) {
    private val prefs = context.getSharedPreferences("library_lock", Context.MODE_PRIVATE)

    val hasPassword: Boolean get() = prefs.contains(KEY_HASH)

    suspend fun setPassword(password: String) = withContext(Dispatchers.Default) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs.edit()
            .putString(KEY_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(KEY_HASH, Base64.encodeToString(hash(password, salt), Base64.NO_WRAP))
            .apply()
    }

    suspend fun isCorrect(password: String): Boolean = withContext(Dispatchers.Default) {
        val salt = Base64.decode(prefs.getString(KEY_SALT, "").orEmpty(), Base64.NO_WRAP)
        val expected = Base64.decode(prefs.getString(KEY_HASH, "").orEmpty(), Base64.NO_WRAP)
        MessageDigest.isEqual(hash(password, salt), expected)
    }

    private fun hash(password: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(password.toCharArray(), salt, 120_000, 256))
            .encoded

    companion object {
        const val MIN_LENGTH = 4
        private const val KEY_SALT = "salt"
        private const val KEY_HASH = "hash"
    }
}
