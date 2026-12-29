package de.gymos

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// The enrolment fingerprint is public; the random per-install bearer never leaves the
// device except in an explicit HTTPS request to the configured owner-only test endpoint.
internal object OwnerCoachCredential {
    private val format = Regex("gym_owner_[A-Za-z0-9_-]{43}")
    fun valid(token: String) = format.matches(token)
    fun create(): String {
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        return try {
            "gym_owner_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        } finally {
            bytes.fill(0)
        }
    }
    fun fingerprint(token: String): String {
        require(valid(token))
        return MessageDigest.getInstance("SHA-256")
            .digest(token.toByteArray(Charsets.US_ASCII))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}

internal class CoachOwnerAccess(context: Context, storageId: String = "default") {
    init { require(Regex("[A-Za-z0-9_-]{1,60}").matches(storageId)) }
    private val lock = Mutex()
    private val file = AtomicFile(File(context.noBackupFilesDir, "coach-owner-access-$storageId.v1"))
    private val alias = "gymos.coach.owner.aes.$storageId.v1"
    private val mutableFingerprint = MutableStateFlow<String?>(null)
    val fingerprint = mutableFingerprint.asStateFlow()

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(create: Boolean): SecretKey? {
        val ks = keyStore()
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        if (!create) return null
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            generateKey()
        }
    }

    private fun read(): String? {
        if (!file.baseFile.exists() || file.baseFile.length() !in 29..256) return null
        return try {
            val encoded = file.readFully()
            if (encoded.size !in 29..256) return null
            val secretKey = key(false) ?: return null
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, encoded, 0, 12))
            val plaintext = cipher.doFinal(encoded, 12, encoded.size - 12)
            try {
                plaintext.toString(Charsets.US_ASCII).takeIf(OwnerCoachCredential::valid)
            } finally {
                plaintext.fill(0)
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun reload() = withContext(Dispatchers.IO) {
        lock.withLock {
            mutableFingerprint.value = read()?.let(OwnerCoachCredential::fingerprint)
        }
    }

    suspend fun token(): String? = withContext(Dispatchers.IO) {
        lock.withLock {
            read().also { mutableFingerprint.value = it?.let(OwnerCoachCredential::fingerprint) }
        }
    }

    suspend fun create(): String = withContext(Dispatchers.IO) {
        lock.withLock {
            // Recover existing valid access without regenerating or silently revoking it.
            read()?.let {
                return@withLock OwnerCoachCredential.fingerprint(it).also {
                    mutableFingerprint.value = it
                }
            }
            val token = OwnerCoachCredential.create()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, requireNotNull(key(true)))
            check(cipher.iv.size == 12)
            val plaintext = token.toByteArray(Charsets.US_ASCII)
            val ciphertext = try {
                cipher.doFinal(plaintext)
            } finally {
                plaintext.fill(0)
            }
            val stream = file.startWrite()
            try {
                stream.write(cipher.iv)
                stream.write(ciphertext)
                file.finishWrite(stream)
            } catch (e: Exception) {
                file.failWrite(stream)
                throw e
            }
            OwnerCoachCredential.fingerprint(token).also { mutableFingerprint.value = it }
        }
    }

    suspend fun forget() = withContext(Dispatchers.IO) {
        lock.withLock {
            // Delete both ciphertext and its Keystore key; no backup contains them.
            file.delete()
            mutableFingerprint.value = null
            runCatching { keyStore().deleteEntry(alias) }
        }
    }
}
