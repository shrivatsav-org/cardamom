package com.shrivatsav.cardamom

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.io.SequenceInputStream
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-GCM with a key that lives in the Android Keystore.
 * Fail-closed: if the Keystore is unavailable we throw rather than
 * falling back to a file-stored or hardcoded key (which would make the
 * "encryption" pointless — the key would sit next to the ciphertext).
 * The [ctx] parameter is retained for call-site compatibility and ignored.
 */
class SecureStore(private val ctx: Context? = null) {
    private val alias = "cardamom_key"

    private fun key(): SecretKey {
        return try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (ks.getKey(alias, null) as? SecretKey) ?: run {
                val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
                kg.init(
                    KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256).build()
                )
                kg.generateKey()
            }
        } catch (e: Exception) {
            throw IllegalStateException("Android Keystore unavailable; vault cannot be unlocked", e)
        }
    }

    fun encrypt(plain: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return c.iv + c.doFinal(plain)
    }

    fun decrypt(data: ByteArray): ByteArray {
        require(data.size >= 12 + 16) { "ciphertext too short" }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data.copyOfRange(0, 12)))
        return c.doFinal(data, 12, data.size - 12)
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal object VaultIo {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    fun enqueue(block: () -> Unit) {
        scope.launch { block() }
    }
}

class CardRepository(private val ctx: Context) {
    private val store = SecureStore(ctx)
    private val file = File(ctx.filesDir, "cards.bin")
    private val _cards = MutableStateFlow(load())
    val cards: StateFlow<List<WalletCard>> = _cards

    private fun load(): List<WalletCard> = try {
        if (!file.exists()) emptyList() else {
            val arr = JSONArray(String(store.decrypt(file.readBytes()), Charsets.UTF_8))
            (0 until arr.length()).map { arr.getJSONObject(it).toCard() }
        }
    } catch (e: Exception) {
        if (file.exists() && file.length() > 0) {
            val backup = File(ctx.filesDir, "cards_corrupted_${System.currentTimeMillis()}.bin")
            file.copyTo(backup, overwrite = true)
        }
        emptyList()
    }

    private fun writeSnapshot(snapshot: List<WalletCard>) {
        val json = JSONArray(snapshot.map { it.toJson() }).toString()
        file.writeBytes(store.encrypt(json.toByteArray(Charsets.UTF_8)))
        try { CardWidgetProvider.notifyUpdateAll(ctx) } catch (_: Exception) {}
    }

    private fun commit(list: List<WalletCard>) {
        _cards.value = list
        val snapshot = list.toList()
        VaultIo.enqueue { writeSnapshot(snapshot) }
    }

    fun upsert(c: WalletCard) {
        val l = _cards.value.toMutableList()
        val i = l.indexOfFirst { it.id == c.id }
        if (i >= 0) l[i] = c else l.add(0, c)
        commit(l)
    }

    fun saveAll(list: List<WalletCard>) {
        commit(list)
    }

    /** Clears in-memory cards immediately without scheduling a disk write; used by wipeAllData. */
    internal fun clearMemory() {
        _cards.value = emptyList()
    }

    /**
     * Delete with undo support: files are MOVED to trash/<id>/ instead of
     * being destroyed, so [restore] can bring everything back. Trash older
     * than 7 days is purged on next repository creation.
     */
    fun delete(id: String): WalletCard? {
        val c = _cards.value.firstOrNull { it.id == id } ?: run {
            commit(_cards.value.filterNot { it.id == id })
            return null
        }
        val filtered = _cards.value.filterNot { it.id == id }
        _cards.value = filtered
        val paths = listOfNotNull(c.originalPath, c.logoPath, c.customPath, c.frontImagePath, c.backImagePath)
        VaultIo.enqueue {
            moveToTrash(id, paths)
            writeSnapshot(filtered)
        }
        return c
    }

    fun restore(c: WalletCard) {
        val l = _cards.value.toMutableList()
        val i = l.indexOfFirst { it.id == c.id }
        if (i >= 0) l[i] = c else l.add(0, c)
        _cards.value = l
        val snapshot = l.toList()
        VaultIo.enqueue {
            val trashDir = File(ctx.filesDir, "trash/${c.id}")
            if (trashDir.exists()) {
                listOfNotNull(c.originalPath, c.logoPath, c.customPath, c.frontImagePath, c.backImagePath).forEach { orig ->
                    val trashed = File(trashDir, File(orig).name)
                    if (trashed.exists()) {
                        val dest = File(orig)
                        dest.parentFile?.mkdirs()
                        try { trashed.renameTo(dest) } catch (_: Exception) { try { trashed.copyTo(dest, overwrite = true); trashed.delete() } catch (_: Exception) {} }
                    }
                }
                try { trashDir.deleteRecursively() } catch (_: Exception) {}
            }
            writeSnapshot(snapshot)
        }
    }

    private fun moveToTrash(id: String, paths: List<String>) {
        val trashDir = File(ctx.filesDir, "trash/$id")
        trashDir.mkdirs()
        paths.forEach { p ->
            val src = File(p)
            if (src.exists()) {
                val dest = File(trashDir, src.name)
                try { src.renameTo(dest) } catch (_: Exception) { try { src.copyTo(dest, overwrite = true); src.delete() } catch (_: Exception) {} }
            }
        }
    }
}

class DocumentRepository(private val ctx: Context) {
    private val store = SecureStore(ctx)
    private val file = File(ctx.filesDir, "documents.bin")
    private val _documents = MutableStateFlow(load())
    val documents: StateFlow<List<WalletDocument>> = _documents

    private fun load(): List<WalletDocument> = try {
        if (!file.exists()) emptyList() else {
            val arr = JSONArray(String(store.decrypt(file.readBytes()), Charsets.UTF_8))
            (0 until arr.length()).map { arr.getJSONObject(it).toDocument() }
        }
    } catch (e: Exception) {
        if (file.exists() && file.length() > 0) {
            val backup = File(ctx.filesDir, "docs_corrupted_${System.currentTimeMillis()}.bin")
            file.copyTo(backup, overwrite = true)
        }
        emptyList()
    }

    private fun writeSnapshot(snapshot: List<WalletDocument>) {
        val json = JSONArray(snapshot.map { it.toJson() }).toString()
        file.writeBytes(store.encrypt(json.toByteArray(Charsets.UTF_8)))
    }

    private fun commit(list: List<WalletDocument>) {
        _documents.value = list
        val snapshot = list.toList()
        VaultIo.enqueue { writeSnapshot(snapshot) }
    }

    fun upsert(d: WalletDocument) {
        val l = _documents.value.toMutableList()
        val i = l.indexOfFirst { it.id == d.id }
        if (i >= 0) l[i] = d else l.add(0, d)
        commit(l)
    }

    fun saveAll(list: List<WalletDocument>) = commit(list)

    /** Clears in-memory documents immediately without scheduling a disk write; used by wipeAllData. */
    internal fun clearMemory() {
        _documents.value = emptyList()
    }

    fun delete(id: String): WalletDocument? {
        val d = _documents.value.firstOrNull { it.id == id } ?: run {
            commit(_documents.value.filterNot { it.id == id })
            return null
        }
        val filtered = _documents.value.filterNot { it.id == id }
        _documents.value = filtered
        val paths = (d.pagePaths + listOfNotNull(d.uriPath, d.pdfPath)).toSet()
        VaultIo.enqueue {
            val trashDir = File(ctx.filesDir, "trash/$id")
            trashDir.mkdirs()
            paths.forEach { p ->
                val src = File(p)
                if (src.exists()) {
                    val dest = File(trashDir, src.name)
                    try { src.renameTo(dest) } catch (_: Exception) { try { src.copyTo(dest, overwrite = true); src.delete() } catch (_: Exception) {} }
                }
            }
            writeSnapshot(filtered)
        }
        return d
    }

    fun restore(d: WalletDocument) {
        val l = _documents.value.toMutableList()
        val i = l.indexOfFirst { it.id == d.id }
        if (i >= 0) l[i] = d else l.add(0, d)
        _documents.value = l
        val snapshot = l.toList()
        VaultIo.enqueue {
            val trashDir = File(ctx.filesDir, "trash/${d.id}")
            if (trashDir.exists()) {
                val paths = (d.pagePaths + listOfNotNull(d.uriPath, d.pdfPath)).toSet()
                paths.forEach { orig ->
                    val trashed = File(trashDir, File(orig).name)
                    if (trashed.exists()) {
                        val dest = File(orig)
                        dest.parentFile?.mkdirs()
                        try { trashed.renameTo(dest) } catch (_: Exception) { try { trashed.copyTo(dest, overwrite = true); trashed.delete() } catch (_: Exception) {} }
                    }
                }
                try { trashDir.deleteRecursively() } catch (_: Exception) {}
            }
            writeSnapshot(snapshot)
        }
    }
}


/** Backup / card-file format: JSON or ZIP archive, optionally encrypted with a password (PBKDF2 + AES-GCM).
 * v3 stream format: "CARDAMOM3" | int32 iterations | 16B salt | 12B baseIv | int32 chunkSize | chunks...
 * v2 format: "CARDAMOM2" | int32 iterations | 16B salt | 12B iv | ciphertext.
 * v1 ("CARDAMOM1", 120k iterations) is still readable for old backups. */
data class BackupRestoreResult(
    val cards: List<WalletCard>,
    val documents: List<WalletDocument>,
    val isLegacyMetadataOnly: Boolean,
    val restoredAssetCount: Int,
)

object Backup {
    private const val MAGIC = "CARDAMOM1"
    private const val MAGIC_V2 = "CARDAMOM2"
    private const val MAGIC_V3 = "CARDAMOM3"
    const val PBKDF2_ITERATIONS = 600_000
    private const val LEGACY_ITERATIONS = 120_000
    const val DEFAULT_CHUNK_SIZE = 1_048_576
    private const val MAX_JSON_BACKUP_BYTES = 50_000_000L
    private const val MAX_ASSET_BYTES = 50_000_000L
    private const val MAX_ARCHIVE_BYTES = 500_000_000L

    fun build(cards: List<WalletCard>, documents: List<WalletDocument> = emptyList()): ByteArray {
        val arr = JSONArray(cards.map { it.copy(logoPath = null, customPath = null, frontImagePath = null, backImagePath = null, originalPath = null, originalName = null, originalMime = null).toJson() })
        // Documents: metadata + extracted fields only. Local file paths are
        // device-specific and image bytes are NOT embedded (see note below).
        val docArr = JSONArray(documents.map {
            it.copy(uriPath = "", pdfPath = null, pagePaths = emptyList(), fileSize = 0L).toJson()
        })
        return JSONObject().put("app", "cardamom").put("version", 3)
            .put("cards", arr).put("documents", docArr).toString().toByteArray(Charsets.UTF_8)
    }

    fun parse(bytes: ByteArray): List<WalletCard> {
        require(bytes.size <= 20_000_000) { "backup too large" }
        val arr = JSONObject(String(bytes, Charsets.UTF_8)).getJSONArray("cards")
        require(arr.length() <= 10_000) { "too many cards in backup" }
        return (0 until arr.length()).map { arr.getJSONObject(it).toCard() }
    }

    /** Document metadata from a backup (empty for pre-v3 cards-only backups). */
    fun parseDocuments(bytes: ByteArray): List<WalletDocument> {
        require(bytes.size <= 20_000_000) { "backup too large" }
        val obj = JSONObject(String(bytes, Charsets.UTF_8))
        val arr = obj.optJSONArray("documents") ?: return emptyList()
        require(arr.length() <= 10_000) { "too many documents in backup" }
        return (0 until arr.length()).map { arr.getJSONObject(it).toDocument() }
    }

    fun isEncrypted(b: ByteArray): Boolean {
        if (b.size <= MAGIC_V2.length) return false
        val head = String(b, 0, MAGIC_V2.length, Charsets.UTF_8)
        return head == MAGIC || head == MAGIC_V2 || head == MAGIC_V3
    }

    fun isEncryptedHeader(head: ByteArray): Boolean {
        if (head.size < MAGIC_V2.length) return false
        val tag = String(head, 0, MAGIC_V2.length, Charsets.UTF_8)
        return tag == MAGIC || tag == MAGIC_V2 || tag == MAGIC_V3
    }

    private fun derive(pass: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        require(iterations in 100_000..5_000_000) { "invalid iteration count" }
        val k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pass, salt, iterations, 256)).encoded
        return SecretKeySpec(k, "AES")
    }

    private fun chunkIv(baseIv: ByteArray, index: Long): ByteArray {
        val iv = baseIv.copyOf()
        for (i in 0 until 8) {
            val shift = (7 - i) * 8
            iv[4 + i] = (iv[4 + i].toInt() xor ((index ushr shift) and 0xFFL).toInt()).toByte()
        }
        return iv
    }

    private fun chunkAad(index: Long, isFinal: Boolean): ByteArray =
        ByteBuffer.allocate(9).putLong(index).put(if (isFinal) 1.toByte() else 0.toByte()).array()

    fun encrypt(plain: ByteArray, pass: CharArray): ByteArray {
        require(pass.size >= 12) { "backup password must be at least 12 characters" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, derive(pass, salt, PBKDF2_ITERATIONS))
        val iterBytes = ByteBuffer.allocate(4).putInt(PBKDF2_ITERATIONS).array()
        return MAGIC_V2.toByteArray(Charsets.UTF_8) + iterBytes + salt + c.iv + c.doFinal(plain)
    }

    fun decrypt(b: ByteArray, pass: CharArray): ByteArray {
        require(b.size >= MAGIC_V2.length) { "ciphertext too short" }
        val head = String(b, 0, MAGIC_V2.length, Charsets.UTF_8)
        return when (head) {
            MAGIC_V2 -> {
                val o = MAGIC_V2.length
                require(b.size >= o + 4 + 16 + 12 + 16) { "ciphertext too short" }
                val iterations = ByteBuffer.wrap(b, o, 4).int
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, derive(pass, b.copyOfRange(o + 4, o + 20), iterations), GCMParameterSpec(128, b.copyOfRange(o + 20, o + 32)))
                c.doFinal(b, o + 32, b.size - o - 32)
            }
            MAGIC -> {
                val o = MAGIC.length
                require(b.size >= o + 16 + 12 + 16) { "ciphertext too short" }
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, derive(pass, b.copyOfRange(o, o + 16), LEGACY_ITERATIONS), GCMParameterSpec(128, b.copyOfRange(o + 16, o + 28)))
                c.doFinal(b, o + 28, b.size - o - 28)
            }
            MAGIC_V3 -> {
                val out = ByteArrayOutputStream()
                decryptStream(ByteArrayInputStream(b), out, pass)
                out.toByteArray()
            }
            else -> throw IllegalArgumentException("not an encrypted backup")
        }
    }

    fun openEncryptingOutputStream(
        output: OutputStream,
        pass: CharArray,
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
    ): OutputStream {
        require(pass.size >= 12) { "backup password must be at least 12 characters" }
        require(chunkSize in 4096..16_777_216) { "invalid chunk size" }
        val rng = SecureRandom()
        val salt = ByteArray(16).also { rng.nextBytes(it) }
        val baseIv = ByteArray(12).also { rng.nextBytes(it) }
        val key = derive(pass, salt, PBKDF2_ITERATIONS)
        val raw = BufferedOutputStream(output)
        raw.write(MAGIC_V3.toByteArray(Charsets.UTF_8))
        raw.write(ByteBuffer.allocate(4).putInt(PBKDF2_ITERATIONS).array())
        raw.write(salt)
        raw.write(baseIv)
        raw.write(ByteBuffer.allocate(4).putInt(chunkSize).array())
        return object : OutputStream() {
            private val buf = ByteArray(chunkSize)
            private var pos = 0
            private var chunkIndex = 0L
            private var closed = false

            private fun emitChunk(isFinal: Boolean) {
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, chunkIv(baseIv, chunkIndex)))
                c.updateAAD(chunkAad(chunkIndex, isFinal))
                val ct = c.doFinal(buf, 0, pos)
                raw.write(if (isFinal) 1 else 0)
                raw.write(ByteBuffer.allocate(4).putInt(ct.size).array())
                raw.write(ct)
                pos = 0
                chunkIndex++
            }

            override fun write(b: Int) {
                check(!closed) { "stream closed" }
                if (pos == buf.size) emitChunk(isFinal = false)
                buf[pos++] = b.toByte()
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                check(!closed) { "stream closed" }
                require(off >= 0 && len >= 0 && off + len <= b.size) { "invalid write bounds" }
                var offset = off
                var remaining = len
                while (remaining > 0) {
                    if (pos == buf.size) emitChunk(isFinal = false)
                    val copyLen = minOf(remaining, buf.size - pos)
                    System.arraycopy(b, offset, buf, pos, copyLen)
                    pos += copyLen
                    offset += copyLen
                    remaining -= copyLen
                }
            }

            override fun flush() {
                raw.flush()
            }

            override fun close() {
                if (!closed) {
                    closed = true
                    emitChunk(isFinal = true)
                    raw.flush()
                }
            }
        }
    }

    fun encryptStream(
        input: InputStream,
        output: OutputStream,
        pass: CharArray,
        chunkSize: Int = DEFAULT_CHUNK_SIZE,
    ) {
        openEncryptingOutputStream(output, pass, chunkSize).use { enc ->
            val buf = ByteArray(32 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                enc.write(buf, 0, n)
            }
        }
    }

    private fun readExact(input: InputStream, len: Int): ByteArray {
        val out = ByteArray(len)
        var off = 0
        while (off < len) {
            val n = input.read(out, off, len - off)
            if (n < 0) throw EOFException("unexpected end of backup stream")
            off += n
        }
        return out
    }

    private fun openV3DecryptingStream(input: InputStream, pass: CharArray): InputStream {
        val iterations = ByteBuffer.wrap(readExact(input, 4)).int
        val salt = readExact(input, 16)
        val baseIv = readExact(input, 12)
        val chunkSize = ByteBuffer.wrap(readExact(input, 4)).int
        require(chunkSize in 4096..16_777_216) { "invalid chunk size" }
        val key = derive(pass, salt, iterations)

        return object : InputStream() {
            private var plain = ByteArray(0)
            private var pos = 0
            private var chunkIndex = 0L
            private var eof = false
            private val one = ByteArray(1)

            private fun loadNextChunk() {
                val flag = input.read()
                if (flag < 0) throw EOFException("truncated encrypted backup")
                require(flag == 0 || flag == 1) { "invalid encrypted backup chunk" }
                val isFinal = (flag == 1)
                val ctLen = ByteBuffer.wrap(readExact(input, 4)).int
                require(ctLen in 16..(chunkSize + 16)) { "invalid chunk ciphertext length" }
                val ct = readExact(input, ctLen)
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, chunkIv(baseIv, chunkIndex)))
                c.updateAAD(chunkAad(chunkIndex, isFinal))
                plain = c.doFinal(ct)
                pos = 0
                chunkIndex++
                if (isFinal) {
                    require(input.read() == -1) { "trailing data after encrypted backup" }
                    eof = true
                }
            }

            override fun read(): Int {
                val n = read(one, 0, 1)
                return if (n < 0) -1 else (one[0].toInt() and 0xFF)
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                require(off >= 0 && len >= 0 && off + len <= b.size) { "invalid read bounds" }
                if (len == 0) return 0
                while (pos >= plain.size) {
                    if (eof) return -1
                    loadNextChunk()
                }
                val count = minOf(len, plain.size - pos)
                System.arraycopy(plain, pos, b, off, count)
                pos += count
                return count
            }
        }
    }

    fun openDecryptedInputStream(input: InputStream, pass: CharArray?): InputStream {
        val buffered = BufferedInputStream(input)
        val head = ByteArray(MAGIC_V2.length)
        var headRead = 0
        while (headRead < head.size) {
            val n = buffered.read(head, headRead, head.size - headRead)
            if (n < 0) break
            headRead += n
        }
        if (headRead == head.size) {
            val tag = String(head, 0, head.size, Charsets.UTF_8)
            when (tag) {
                MAGIC_V3 -> {
                    require(pass != null && pass.isNotEmpty()) { "password required" }
                    return openV3DecryptingStream(buffered, pass)
                }
                MAGIC_V2, MAGIC -> {
                    require(pass != null && pass.isNotEmpty()) { "password required" }
                    val rest = ByteArrayOutputStream()
                    Files.copyBounded(buffered, rest, max = MAX_JSON_BACKUP_BYTES)
                    val full = head + rest.toByteArray()
                    return ByteArrayInputStream(decrypt(full, pass))
                }
            }
        }
        return SequenceInputStream(ByteArrayInputStream(head, 0, headRead), buffered)
    }

    fun decryptStream(input: InputStream, output: OutputStream, pass: CharArray) {
        openDecryptedInputStream(input, pass).use { dec ->
            val buf = ByteArray(32 * 1024)
            while (true) {
                val n = dec.read(buf)
                if (n < 0) break
                output.write(buf, 0, n)
            }
        }
    }

    private fun assetExt(path: String, fallback: String): String {
        val ext = File(path).extension.lowercase()
        return if (ext in setOf("jpg", "jpeg", "png", "webp")) ext else fallback
    }

    private fun isSafeAssetEntryName(name: String): Boolean {
        if (!name.startsWith("assets/") || name.contains("..") || name.contains('\\')) return false
        val parts = name.split('/')
        return parts.size >= 2 && parts.none { it.isEmpty() || it == "." || it == ".." }
    }

    /**
     * Builds a version-4 backup ZIP containing decrypted card/document images + `manifest.json`.
     * Streams each asset one-by-one before writing `manifest.json` so heap usage stays bounded
     * to a single asset regardless of total backup size.
     */
    fun buildArchive(
        cards: List<WalletCard>,
        documents: List<WalletDocument>,
        output: OutputStream,
        readAsset: (String) -> ByteArray?,
    ) {
        require(cards.size <= 10_000) { "too many cards in backup" }
        require(documents.size <= 10_000) { "too many documents in backup" }

        val writtenAssets = mutableMapOf<String, Int>() // archivePath -> byte size

        ZipOutputStream(BufferedOutputStream(output)).use { zos ->
            zos.setLevel(0)

            fun writeAssetEntry(srcPath: String?, archivePath: String): String? {
                if (srcPath.isNullOrBlank()) return null
                if (writtenAssets.containsKey(archivePath)) return archivePath
                val bytes = try { readAsset(srcPath) } catch (_: Exception) { null } ?: return null
                if (bytes.isEmpty() || bytes.size > MAX_ASSET_BYTES) return null
                zos.putNextEntry(ZipEntry(archivePath))
                zos.write(bytes)
                zos.closeEntry()
                writtenAssets[archivePath] = bytes.size
                return archivePath
            }

            val cardArr = JSONArray()
            cards.forEach { card ->
                val frontAsset = writeAssetEntry(card.frontImagePath, "assets/cards/${card.id}_front.${assetExt(card.frontImagePath ?: "", "jpg")}")
                val backAsset = writeAssetEntry(card.backImagePath, "assets/cards/${card.id}_back.${assetExt(card.backImagePath ?: "", "jpg")}")
                val logoAsset = writeAssetEntry(card.logoPath, "assets/logos/${card.id}.${assetExt(card.logoPath ?: "", "png")}")
                val customAsset = writeAssetEntry(card.customPath, "assets/logos/custom_${card.id}.${assetExt(card.customPath ?: "", "png")}")

                val obj = card.copy(
                    logoPath = null,
                    customPath = null,
                    frontImagePath = null,
                    backImagePath = null,
                    originalPath = null,
                    originalName = null,
                    originalMime = null,
                ).toJson()
                if (frontAsset != null) obj.put("frontImageAsset", frontAsset)
                if (backAsset != null) obj.put("backImageAsset", backAsset)
                if (logoAsset != null) obj.put("logoAsset", logoAsset)
                if (customAsset != null) obj.put("customAsset", customAsset)
                cardArr.put(obj)
            }

            val docArr = JSONArray()
            documents.forEach { doc ->
                val sourcePages = if (doc.pagePaths.isNotEmpty()) {
                    doc.pagePaths
                } else if (doc.uriPath.isNotBlank() && doc.mimeType.startsWith("image/", ignoreCase = true)) {
                    listOf(doc.uriPath)
                } else {
                    emptyList()
                }

                val pageAssets = JSONArray()
                var totalSize = 0L
                sourcePages.forEachIndexed { idx, srcPath ->
                    val ext = assetExt(srcPath, "jpg")
                    val target = "assets/documents/doc_${doc.id}_page_$idx.$ext"
                    val written = writeAssetEntry(srcPath, target)
                    if (written != null) {
                        pageAssets.put(written)
                        totalSize += (writtenAssets[written] ?: 0).toLong()
                    }
                }

                val obj = doc.copy(
                    uriPath = "",
                    pdfPath = null,
                    pagePaths = emptyList(),
                    fileSize = totalSize,
                ).toJson()
                obj.put("pageAssets", pageAssets)
                docArr.put(obj)
            }

            val manifestBytes = JSONObject()
                .put("app", "cardamom")
                .put("version", 4)
                .put("cards", cardArr)
                .put("documents", docArr)
                .toString()
                .toByteArray(Charsets.UTF_8)

            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write(manifestBytes)
            zos.closeEntry()
        }
    }

    /**
     * Parses either a v4 ZIP archive or a legacy v1-v3 plain JSON backup from [decryptedInput],
     * validating entries and delegating asset persistence to [writeAsset].
     * When [stageDir] is provided, asset entries encountered before `manifest.json` are
     * staged on disk rather than held in memory.
     */
    fun parseArchive(
        decryptedInput: InputStream,
        existingCardIds: Set<String> = emptySet(),
        existingDocIds: Set<String> = emptySet(),
        stageDir: File? = null,
        writeAsset: (assetName: String, bytes: ByteArray) -> String?,
    ): BackupRestoreResult {
        val buffered = BufferedInputStream(decryptedInput)
        buffered.mark(4)
        val sig = ByteArray(4)
        var sigRead = 0
        while (sigRead < 4) {
            val n = buffered.read(sig, sigRead, 4 - sigRead)
            if (n < 0) break
            sigRead += n
        }
        buffered.reset()

        val isZip = sigRead >= 2 && sig[0] == 'P'.code.toByte() && sig[1] == 'K'.code.toByte()
        if (!isZip) {
            val out = ByteArrayOutputStream()
            Files.copyBounded(buffered, out, max = 20_000_000L)
            val jsonBytes = out.toByteArray()
            val cards = parse(jsonBytes).filter { it.id !in existingCardIds }
            val docs = parseDocuments(jsonBytes)
                .filter { it.id !in existingDocIds }
                .map { it.copy(uriPath = "", pdfPath = null, pagePaths = emptyList(), fileSize = 0L) }
            return BackupRestoreResult(
                cards = cards,
                documents = docs,
                isLegacyMetadataOnly = true,
                restoredAssetCount = 0,
            )
        }

        var manifestObj: JSONObject? = null
        val allowedAssetNames = mutableSetOf<String>()
        val deferredMemAssets = linkedMapOf<String, ByteArray>()
        val deferredDiskAssets = linkedMapOf<String, File>()
        val persistedAssets = mutableMapOf<String, Pair<String, Int>>() // assetName -> (destPath, byteSize)
        var totalExtracted = 0L
        val activeStageDir = stageDir?.let { File(it, "restore_${java.util.UUID.randomUUID()}").apply { mkdirs() } }

        fun collectAllowedAssets(obj: JSONObject) {
            val cArr = obj.optJSONArray("cards")
            if (cArr != null) {
                require(cArr.length() <= 10_000) { "too many cards in backup" }
                for (i in 0 until cArr.length()) {
                    val cObj = cArr.optJSONObject(i) ?: continue
                    val id = cObj.optString("id", "")
                    if (id in existingCardIds) continue
                    listOf("frontImageAsset", "backImageAsset", "logoAsset", "customAsset").forEach { key ->
                        val a = cObj.optString(key, "")
                        if (a.isNotBlank() && isSafeAssetEntryName(a)) allowedAssetNames.add(a)
                    }
                }
            }
            val dArr = obj.optJSONArray("documents")
            if (dArr != null) {
                require(dArr.length() <= 10_000) { "too many documents in backup" }
                for (i in 0 until dArr.length()) {
                    val dObj = dArr.optJSONObject(i) ?: continue
                    val id = dObj.optString("id", "")
                    if (id in existingDocIds) continue
                    val pArr = dObj.optJSONArray("pageAssets") ?: continue
                    for (j in 0 until pArr.length()) {
                        val a = pArr.optString(j, "")
                        if (a.isNotBlank() && isSafeAssetEntryName(a)) allowedAssetNames.add(a)
                    }
                }
            }
        }

        try {
            ZipInputStream(buffered).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    val name = entry.name
                    if (!entry.isDirectory) {
                        if (name == "manifest.json") {
                            val out = ByteArrayOutputStream()
                            Files.copyBounded(zis, out, max = 20_000_000L)
                            totalExtracted += out.size()
                            require(totalExtracted <= MAX_ARCHIVE_BYTES) { "backup archive too large" }
                            val parsed = JSONObject(String(out.toByteArray(), Charsets.UTF_8))
                            manifestObj = parsed
                            collectAllowedAssets(parsed)
                            if (deferredMemAssets.isNotEmpty()) {
                                deferredMemAssets.forEach { (aName, aBytes) ->
                                    if (aName in allowedAssetNames) {
                                        writeAsset(aName, aBytes)?.let { path ->
                                            persistedAssets[aName] = path to aBytes.size
                                        }
                                    }
                                }
                                deferredMemAssets.clear()
                            }
                            if (deferredDiskAssets.isNotEmpty()) {
                                deferredDiskAssets.forEach { (aName, stagedFile) ->
                                    if (aName in allowedAssetNames && stagedFile.exists()) {
                                        val aBytes = stagedFile.readBytes()
                                        writeAsset(aName, aBytes)?.let { path ->
                                            persistedAssets[aName] = path to aBytes.size
                                        }
                                    }
                                    stagedFile.delete()
                                }
                                deferredDiskAssets.clear()
                            }
                        } else if (isSafeAssetEntryName(name)) {
                            val currentManifest = manifestObj
                            if (currentManifest == null || name in allowedAssetNames) {
                                if (currentManifest == null && activeStageDir != null) {
                                    val staged = File(activeStageDir, "asset_${deferredDiskAssets.size}")
                                    var written = 0L
                                    staged.outputStream().use { fout ->
                                        val buf = ByteArray(32 * 1024)
                                        while (true) {
                                            val n = zis.read(buf)
                                            if (n < 0) break
                                            written += n
                                            require(written <= MAX_ASSET_BYTES) { "backup asset too large" }
                                            totalExtracted += n
                                            require(totalExtracted <= MAX_ARCHIVE_BYTES) { "backup archive too large" }
                                            fout.write(buf, 0, n)
                                        }
                                    }
                                    deferredDiskAssets[name] = staged
                                } else {
                                    val out = ByteArrayOutputStream()
                                    Files.copyBounded(zis, out, max = MAX_ASSET_BYTES)
                                    totalExtracted += out.size()
                                    require(totalExtracted <= MAX_ARCHIVE_BYTES) { "backup archive too large" }
                                    val bytes = out.toByteArray()
                                    if (currentManifest == null) {
                                        deferredMemAssets[name] = bytes
                                    } else {
                                        writeAsset(name, bytes)?.let { path ->
                                            persistedAssets[name] = path to bytes.size
                                        }
                                    }
                                }
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
                // Drain any remaining bytes on the underlying decrypted stream before closing zis
                // so CARDAMOM3 final chunk authentication & EOF checks always execute.
                val drain = ByteArray(8192)
                while (buffered.read(drain) >= 0) {
                    // drain
                }
            }

            val obj = manifestObj ?: throw IllegalArgumentException("missing manifest.json in backup")
            val cArr = obj.getJSONArray("cards")
            require(cArr.length() <= 10_000) { "too many cards in backup" }
            val cards = mutableListOf<WalletCard>()
            for (i in 0 until cArr.length()) {
                val cObj = cArr.getJSONObject(i)
                val base = cObj.toCard().copy(
                    logoPath = null,
                    customPath = null,
                    frontImagePath = null,
                    backImagePath = null,
                    originalPath = null,
                    originalName = null,
                    originalMime = null,
                )
                if (base.id in existingCardIds) continue
                val frontPath = cObj.optString("frontImageAsset", "").takeIf { it.isNotBlank() }?.let { persistedAssets[it]?.first }
                val backPath = cObj.optString("backImageAsset", "").takeIf { it.isNotBlank() }?.let { persistedAssets[it]?.first }
                val logoPath = cObj.optString("logoAsset", "").takeIf { it.isNotBlank() }?.let { persistedAssets[it]?.first }
                val customPath = cObj.optString("customAsset", "").takeIf { it.isNotBlank() }?.let { persistedAssets[it]?.first }
                cards.add(
                    base.copy(
                        frontImagePath = frontPath,
                        backImagePath = backPath,
                        logoPath = logoPath,
                        customPath = customPath,
                    )
                )
            }

            val docs = mutableListOf<WalletDocument>()
            val dArr = obj.optJSONArray("documents")
            if (dArr != null) {
                require(dArr.length() <= 10_000) { "too many documents in backup" }
                for (i in 0 until dArr.length()) {
                    val dObj = dArr.getJSONObject(i)
                    val base = dObj.toDocument().copy(
                        uriPath = "",
                        pdfPath = null,
                        pagePaths = emptyList(),
                        fileSize = 0L,
                    )
                    if (base.id in existingDocIds) continue
                    val pagePaths = mutableListOf<String>()
                    var totalSize = 0L
                    val pArr = dObj.optJSONArray("pageAssets")
                    if (pArr != null) {
                        for (j in 0 until pArr.length()) {
                            val a = pArr.optString(j, "")
                            val saved = persistedAssets[a]
                            if (saved != null) {
                                pagePaths.add(saved.first)
                                totalSize += saved.second.toLong()
                            }
                        }
                    }
                    docs.add(
                        base.copy(
                            uriPath = pagePaths.firstOrNull() ?: "",
                            pagePaths = pagePaths,
                            pageCount = pagePaths.size.coerceAtLeast(1),
                            fileSize = totalSize,
                        )
                    )
                }
            }

            return BackupRestoreResult(
                cards = cards,
                documents = docs,
                isLegacyMetadataOnly = false,
                restoredAssetCount = persistedAssets.size,
            )
        } finally {
            activeStageDir?.deleteRecursively()
        }
    }

    fun exportToStream(
        cards: List<WalletCard>,
        documents: List<WalletDocument>,
        output: OutputStream,
        pass: CharArray?,
    ) {
        val target = if (pass != null) openEncryptingOutputStream(output, pass) else BufferedOutputStream(output)
        target.use { out ->
            buildArchive(cards, documents, out) { path ->
                val f = File(path)
                if (f.exists() && f.length() > 0) VaultCrypto.readDecryptedBytes(f) else null
            }
        }
    }

    fun importFromStream(
        ctx: Context,
        input: InputStream,
        pass: CharArray?,
        existingCardIds: Set<String>,
        existingDocIds: Set<String>,
    ): BackupRestoreResult {
        val dec = openDecryptedInputStream(input, pass)
        return dec.use { stream ->
            parseArchive(
                decryptedInput = stream,
                existingCardIds = existingCardIds,
                existingDocIds = existingDocIds,
                stageDir = ctx.cacheDir,
            ) { assetName, bytes ->
                val dest = resolveAssetDestination(ctx, assetName) ?: return@parseArchive null
                VaultCrypto.writeEncryptedBytes(dest, bytes)
                dest.absolutePath
            }
        }
    }

    private fun resolveAssetDestination(ctx: Context, assetName: String): File? {
        if (!isSafeAssetEntryName(assetName)) return null
        val rel = assetName.removePrefix("assets/")
        val slash = rel.indexOf('/')
        if (slash <= 0 || slash >= rel.length - 1) return null
        val folder = rel.substring(0, slash)
        val fileName = rel.substring(slash + 1)
        if (fileName.contains('/') || folder !in setOf("cards", "logos", "documents")) return null
        return File(Files.dir(ctx, folder), fileName)
    }
}
