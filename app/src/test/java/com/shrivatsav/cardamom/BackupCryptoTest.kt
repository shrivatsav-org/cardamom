package com.shrivatsav.cardamom

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BackupCryptoTest {

    private val card = WalletCard(
        id = "test-id",
        name = "Test Card",
        issuer = "Test Issuer",
        code = "12345",
        format = CodeFormat.QR,
        fields = emptyList(),
    )

    @Test
    fun encryptedBackupRoundTripsWithV2Format() {
        val plain = Backup.build(listOf(card))
        val pass = "correct horse battery staple".toCharArray()
        val encrypted = Backup.encrypt(plain, pass)
        assertTrue(Backup.isEncrypted(encrypted))
        // v2 magic, not legacy v1
        assertEquals("CARDAMOM2", String(encrypted, 0, "CARDAMOM2".length, Charsets.UTF_8))
        val decrypted = Backup.decrypt(encrypted, pass)
        val restored = Backup.parse(decrypted)
        assertEquals(1, restored.size)
        assertEquals("Test Card", restored[0].name)
        assertEquals("12345", restored[0].code)
    }

    @Test
    fun wrongPasswordFails() {
        val plain = Backup.build(listOf(card))
        val encrypted = Backup.encrypt(plain, "correct horse battery staple".toCharArray())
        try {
            Backup.decrypt(encrypted, "wrong password 12345".toCharArray())
            fail("expected decryption to fail with wrong password")
        } catch (e: Exception) {
            // AES-GCM authentication failure expected
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun shortPasswordRejected() {
        Backup.encrypt(Backup.build(emptyList()), "short".toCharArray())
    }

    @Test
    fun backupIncludesDocumentMetadata() {
        val doc = WalletDocument(
            id = "doc-1",
            title = "Passport",
            docType = "National ID",
            issuer = "Govt of India",
            fields = listOf(CardField("Expiry", "2030-01-01")),
        )
        val plain = Backup.build(emptyList(), listOf(doc))
        val docs = Backup.parseDocuments(plain)
        assertEquals(1, docs.size)
        assertEquals("Passport", docs[0].title)
        assertEquals("Govt of India", docs[0].issuer)
        assertEquals("2030-01-01", docs[0].fields.first { it.label == "Expiry" }.value)
        // Local paths must not leak into the backup
        assertTrue(docs[0].pagePaths.isEmpty())
        assertTrue(docs[0].uriPath.isEmpty())
        assertEquals(null, docs[0].pdfPath)
    }

    @Test
    fun legacyCardsOnlyBackupParsesDocumentsAsEmpty() {
        // Pre-v3 backups have no "documents" array -> empty, not a crash.
        val plain = Backup.build(listOf(card))
        assertTrue(Backup.parseDocuments(plain).isEmpty())
    }

    @Test
    fun streamingV3RoundTripsAcrossMultipleChunks() {
        val pass = "correct horse battery staple".toCharArray()
        val payload = ByteArray(17_500) { (it * 31 + 7).toByte() }
        val encOut = ByteArrayOutputStream()
        Backup.encryptStream(ByteArrayInputStream(payload), encOut, pass, chunkSize = 4096)
        val encrypted = encOut.toByteArray()
        assertTrue(Backup.isEncrypted(encrypted))
        assertEquals("CARDAMOM3", String(encrypted, 0, "CARDAMOM3".length, Charsets.UTF_8))

        val decOut = ByteArrayOutputStream()
        Backup.decryptStream(ByteArrayInputStream(encrypted), decOut, pass)
        assertArrayEquals(payload, decOut.toByteArray())
    }

    @Test
    fun streamingV3RejectsWrongPasswordTamperingAndTruncation() {
        val pass = "correct horse battery staple".toCharArray()
        val payload = ByteArray(10_000) { (it % 251).toByte() }
        val encOut = ByteArrayOutputStream()
        Backup.encryptStream(ByteArrayInputStream(payload), encOut, pass, chunkSize = 4096)
        val encrypted = encOut.toByteArray()

        // Wrong password
        try {
            Backup.decryptStream(ByteArrayInputStream(encrypted), ByteArrayOutputStream(), "wrong password 12345".toCharArray())
            fail("expected decryption failure with wrong password")
        } catch (_: Exception) {}

        // Tampered ciphertext byte
        val tampered = encrypted.copyOf()
        tampered[tampered.size - 10] = (tampered[tampered.size - 10].toInt() xor 0xFF).toByte()
        try {
            Backup.decryptStream(ByteArrayInputStream(tampered), ByteArrayOutputStream(), pass)
            fail("expected authentication failure on tampered stream")
        } catch (_: Exception) {}

        // Truncated stream (missing final chunk)
        val truncated = encrypted.copyOfRange(0, encrypted.size - 20)
        try {
            Backup.decryptStream(ByteArrayInputStream(truncated), ByteArrayOutputStream(), pass)
            fail("expected failure on truncated stream")
        } catch (_: Exception) {}
    }

    @Test
    fun archiveRoundTripsWithCardAndDocumentImages() {
        val sourceAssets = mapOf(
            "/device/cards/c1_front.jpg" to byteArrayOf(1, 2, 3, 4, 5),
            "/device/cards/c1_back.jpg" to byteArrayOf(6, 7, 8, 9),
            "/device/logos/c1.png" to byteArrayOf(10, 11, 12),
            "/device/logos/custom_c1.png" to byteArrayOf(13, 14),
            "/device/docs/doc_d1_page_0.jpg" to byteArrayOf(21, 22, 23, 24),
            "/device/docs/doc_d1_page_1.png" to byteArrayOf(25, 26, 27),
        )
        val cardWithPhotos = card.copy(
            id = "c1",
            frontImagePath = "/device/cards/c1_front.jpg",
            backImagePath = "/device/cards/c1_back.jpg",
            logoPath = "/device/logos/c1.png",
            customPath = "/device/logos/custom_c1.png",
            originalPath = "/device/originals/secret.pdf",
        )
        val docWithPages = WalletDocument(
            id = "d1",
            title = "Passport",
            docType = "National ID",
            issuer = "Govt",
            uriPath = "/device/docs/doc_d1_page_0.jpg",
            pageCount = 2,
            pagePaths = listOf("/device/docs/doc_d1_page_0.jpg", "/device/docs/doc_d1_page_1.png"),
            fields = listOf(CardField("Number", "P123")),
        )

        val zipOut = ByteArrayOutputStream()
        Backup.buildArchive(listOf(cardWithPhotos), listOf(docWithPages), zipOut) { path ->
            sourceAssets[path]
        }

        val pass = "strong backup password 99".toCharArray()
        val encOut = ByteArrayOutputStream()
        Backup.encryptStream(ByteArrayInputStream(zipOut.toByteArray()), encOut, pass, chunkSize = 4096)

        val writtenAssets = mutableMapOf<String, ByteArray>()
        val result = Backup.openDecryptedInputStream(ByteArrayInputStream(encOut.toByteArray()), pass).use { dec ->
            Backup.parseArchive(dec) { assetName, bytes ->
                writtenAssets[assetName] = bytes
                "/restored/$assetName"
            }
        }

        assertFalse(result.isLegacyMetadataOnly)
        assertEquals(6, result.restoredAssetCount)
        assertEquals(1, result.cards.size)
        assertEquals(1, result.documents.size)

        val restoredCard = result.cards[0]
        assertEquals("/restored/assets/cards/c1_front.jpg", restoredCard.frontImagePath)
        assertEquals("/restored/assets/cards/c1_back.jpg", restoredCard.backImagePath)
        assertEquals("/restored/assets/logos/c1.png", restoredCard.logoPath)
        assertEquals("/restored/assets/logos/custom_c1.png", restoredCard.customPath)
        assertNull(restoredCard.originalPath)
        assertArrayEquals(sourceAssets["/device/cards/c1_front.jpg"], writtenAssets["assets/cards/c1_front.jpg"])
        assertArrayEquals(sourceAssets["/device/cards/c1_back.jpg"], writtenAssets["assets/cards/c1_back.jpg"])

        val restoredDoc = result.documents[0]
        assertEquals(2, restoredDoc.pagePaths.size)
        assertEquals("/restored/assets/documents/doc_d1_page_0.jpg", restoredDoc.pagePaths[0])
        assertEquals("/restored/assets/documents/doc_d1_page_1.png", restoredDoc.pagePaths[1])
        assertEquals("/restored/assets/documents/doc_d1_page_0.jpg", restoredDoc.uriPath)
        assertEquals(7L, restoredDoc.fileSize)
        assertArrayEquals(sourceAssets["/device/docs/doc_d1_page_0.jpg"], writtenAssets["assets/documents/doc_d1_page_0.jpg"])
        assertArrayEquals(sourceAssets["/device/docs/doc_d1_page_1.png"], writtenAssets["assets/documents/doc_d1_page_1.png"])
    }

    @Test
    fun archiveSkipsDuplicateIdsAndRejectsUnsafePaths() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("../evil.jpg"))
            zos.write(byteArrayOf(1, 2, 3))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("assets/cards/dup_front.jpg"))
            zos.write(byteArrayOf(9, 9))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("manifest.json"))
            val manifest = Backup.build(listOf(card.copy(id = "dup")))
            zos.write(manifest)
            zos.closeEntry()
        }

        val written = mutableListOf<String>()
        val result = Backup.parseArchive(
            decryptedInput = ByteArrayInputStream(baos.toByteArray()),
            existingCardIds = setOf("dup"),
        ) { name, _ ->
            written.add(name)
            "/restored/$name"
        }
        assertTrue(result.cards.isEmpty())
        assertTrue(written.isEmpty())
    }

    @Test
    fun legacyEncryptedV2ParsesThroughStreamApi() {
        val pass = "correct horse battery staple".toCharArray()
        val legacyPlain = Backup.build(listOf(card), listOf(WalletDocument(id = "d1", title = "Doc", fileSize = 9999L)))
        val legacyEnc = Backup.encrypt(legacyPlain, pass)

        val result = Backup.openDecryptedInputStream(ByteArrayInputStream(legacyEnc), pass).use { dec ->
            Backup.parseArchive(dec) { _, _ -> null }
        }
        assertTrue(result.isLegacyMetadataOnly)
        assertEquals(0, result.restoredAssetCount)
        assertEquals(1, result.cards.size)
        assertEquals(1, result.documents.size)
        assertEquals(0L, result.documents[0].fileSize)
    }
}
