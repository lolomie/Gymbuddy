package de.gymos

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// The server issues a fixed seven-day session; never extend it on refresh or restore.
internal const val CREW_SESSION_LIFETIME_MILLIS = 7L * 24L * 60L * 60L * 1_000L

internal class CrewStoredSession(val token: String, val expiresAtMillis: Long) {
    fun expired(nowMillis: Long) = nowMillis >= expiresAtMillis
    override fun toString(): String = "CrewStoredSession([redacted])"
}

internal fun validCrewSessionToken(token: String): Boolean = Regex("[A-Za-z0-9_-]{43}").matches(token)

internal interface CrewSessionVault {
    suspend fun load(): CrewStoredSession?
    suspend fun save(session: CrewStoredSession)
    suspend fun clear()
}

/** A dedicated no-backup, endpoint-bound AES-GCM credential; no Room/backup/profile data. */
internal class AndroidCrewSessionVault(
    context: Context,
    storageId: String = "default",
    endpoint: String = BuildConfig.CREW_URL,
) : CrewSessionVault {
    init { require(Regex("[A-Za-z0-9_-]{1,60}").matches(storageId)) }
    private val lock = Mutex()
    private val file = AtomicFile(File(context.applicationContext.noBackupFilesDir, "crew-session-$storageId.v1"))
    private val alias = "gymos.crew.session.aes.$storageId.v1"
    private val associatedData = "$alias|$endpoint".toByteArray(Charsets.UTF_8)
    private val tokenLength = 43
    private val plaintextLength = Long.SIZE_BYTES + tokenLength
    private val encodedLength = 12 + plaintextLength + 16

    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(create: Boolean): SecretKey? {
        val keys = store()
        (keys.getKey(alias, null) as? SecretKey)?.let { return it }
        if (!create) return null
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .setKeySize(256)
                .build())
            generateKey()
        }
    }

    private fun clearLocked() {
        // Delete the key even when the file is absent, and the ciphertext even when key deletion fails.
        val keyCleared = runCatching {
            val keys = store()
            if (keys.containsAlias(alias)) keys.deleteEntry(alias)
            check(!keys.containsAlias(alias))
        }.isSuccess
        file.delete()
        check(keyCleared && !file.baseFile.exists() &&
            !File(file.baseFile.path + ".bak").exists() && !File(file.baseFile.path + ".new").exists())
    }

    override suspend fun load(): CrewStoredSession? = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) {
                if (File(file.baseFile.path + ".new").exists()) clearLocked()
                return@withLock null
            }
            val session = try {
                val encoded = file.readFully()
                require(encoded.size == encodedLength)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, requireNotNull(key(false)), GCMParameterSpec(128, encoded, 0, 12))
                cipher.updateAAD(associatedData)
                val plaintext = cipher.doFinal(encoded, 12, encoded.size - 12)
                try {
                    require(plaintext.size == plaintextLength)
                    val expiry = ByteBuffer.wrap(plaintext).long
                    val token = String(plaintext, Long.SIZE_BYTES, tokenLength, Charsets.US_ASCII)
                    require(validCrewSessionToken(token) && expiry > 0)
                    CrewStoredSession(token, expiry)
                } finally {
                    plaintext.fill(0)
                }
            } catch (_: Exception) {
                // Tampered, invalid, old-endpoint or undecryptable content is never treated as a session.
                clearLocked()
                null
            }
            session
        }
    }

    override suspend fun save(session: CrewStoredSession) = withContext(Dispatchers.IO) {
        lock.withLock {
            require(validCrewSessionToken(session.token) && session.expiresAtMillis > 0)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, requireNotNull(key(true)))
            check(cipher.iv.size == 12)
            cipher.updateAAD(associatedData)
            val token = session.token.toByteArray(Charsets.US_ASCII)
            val plaintext = ByteBuffer.allocate(plaintextLength).putLong(session.expiresAtMillis).put(token).array()
            token.fill(0)
            val encrypted = try { cipher.doFinal(plaintext) } finally { plaintext.fill(0) }
            val stream = file.startWrite()
            try {
                stream.write(cipher.iv)
                stream.write(encrypted)
                file.finishWrite(stream)
            } catch (e: Exception) {
                file.failWrite(stream)
                throw e
            }
        }
    }

    override suspend fun clear() = withContext(Dispatchers.IO) { lock.withLock { clearLocked() } }
}
