package com.nous.hub.data.gmail

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Encrypted, single-record summary cache under noBackupFilesDir (no cloud/transfer backup). */
class EncryptedGmailSummaryCache(context: Context) : GmailSummaryCacheStore {
  private val file = File(context.noBackupFilesDir, CACHE_FILE_NAME)
  private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
  private val ioMutex = Mutex()

  override suspend fun read(accountHash: String): GmailSummaryCacheRecord? = ioMutex.withLock { withContext(Dispatchers.IO) {
    if (!file.isFile) return@withContext null
    try {
      val bytes = file.readBytes()
      require(bytes.size in 2..MAX_CACHE_BYTES)
      val ivLength = bytes[0].toInt() and 0xff
      require(ivLength == GCM_IV_BYTES && bytes.size > 1 + ivLength)
      val iv = bytes.copyOfRange(1, 1 + ivLength)
      val cipherBytes = bytes.copyOfRange(1 + ivLength, bytes.size)
      val cipher = Cipher.getInstance(TRANSFORMATION)
      cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(GCM_TAG_BITS, iv))
      val plaintext = cipher.doFinal(cipherBytes).decodeToString()
      val record = decodeGmailSummaryCacheRecord(plaintext)
      if (record.accountHash != accountHash) {
        clearFile()
        null
      } else record
    } catch (_: Exception) {
      // A corrupt or invalidated ciphertext must never fall back to a different account.
      clearFile()
      null
    }
  } }

  override suspend fun write(record: GmailSummaryCacheRecord) = ioMutex.withLock { withContext(Dispatchers.IO) {
    validateSummaryCacheRecord(record)
    val cipher = Cipher.getInstance(TRANSFORMATION)
    cipher.init(Cipher.ENCRYPT_MODE, key())
    val ciphertext = cipher.doFinal(json.encodeToString(GmailSummaryCacheRecord.serializer(), record).toByteArray())
    require(ciphertext.size <= MAX_CACHE_BYTES)
    val iv = cipher.iv
    val packed = byteArrayOf(iv.size.toByte()) + iv + ciphertext
    file.parentFile?.mkdirs()
    val temporary = File(file.parentFile, "$CACHE_FILE_NAME.tmp")
    temporary.outputStream().use { stream ->
      stream.write(packed)
      stream.flush()
      (stream as? java.io.FileOutputStream)?.fd?.sync()
    }
    try {
      java.nio.file.Files.move(
        temporary.toPath(), file.toPath(),
        java.nio.file.StandardCopyOption.ATOMIC_MOVE,
        java.nio.file.StandardCopyOption.REPLACE_EXISTING,
      )
    } catch (_: Exception) {
      temporary.copyTo(file, overwrite = true)
      temporary.delete()
    }
    Unit
  } }

  override suspend fun clear() = ioMutex.withLock { withContext(Dispatchers.IO) { clearFile() } }

  private fun clearFile() {
    file.delete()
    File(file.parentFile, "$CACHE_FILE_NAME.tmp").delete()
    runCatching {
      KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }.deleteEntry(KEY_ALIAS)
    }
  }

  private fun key(): SecretKey {
    val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
    (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
    generator.init(
      KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setRandomizedEncryptionRequired(true)
        .build(),
    )
    return generator.generateKey()
  }

  private companion object {
    const val CACHE_FILE_NAME = "gmail-summary-v1.bin"
    const val KEY_ALIAS = "com.nous.hub.gmail.summary-cache.v1"
    const val ANDROID_KEYSTORE = "AndroidKeyStore"
    const val TRANSFORMATION = "AES/GCM/NoPadding"
    const val GCM_IV_BYTES = 12
    const val GCM_TAG_BITS = 128
    const val MAX_CACHE_BYTES = 16 * 1024
  }
}
