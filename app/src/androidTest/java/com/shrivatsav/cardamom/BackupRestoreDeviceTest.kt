package com.shrivatsav.cardamom

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(AndroidJUnit4::class)
class BackupRestoreDeviceTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        cleanState()
    }

    private fun cleanState() {
        app.filesDir.listFiles()?.forEach { if (it.isDirectory) it.deleteRecursively() else it.delete() }
        app.getSharedPreferences("cardamom", Application.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("cardamom_secure", Application.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("cardamom_widgets", Application.MODE_PRIVATE).edit().clear().commit()
    }

    private fun createSolidBitmap(color: Int, w: Int = 64, h: Int = 40): Bitmap =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    @Test
    fun encryptedBackupAndRestoreIncludesCardPhotosLogoAndDocumentPages() {
        val cardId = "device-card-1"
        val docId = "device-doc-1"

        val frontPath = Files.saveCardSide(app, cardId, "front", createSolidBitmap(Color.RED))
        val backPath = Files.saveCardSide(app, cardId, "back", createSolidBitmap(Color.BLUE))
        val logoFile = File(Files.dir(app, "logos"), "$cardId.png")
        VaultCrypto.compressEncryptedBitmap(logoFile, createSolidBitmap(Color.GREEN, 32, 32), Bitmap.CompressFormat.PNG, 100)

        val docDir = Files.dir(app, "documents")
        val docPage0 = File(docDir, "doc_${docId}_page_0.jpg")
        val docPage1 = File(docDir, "doc_${docId}_page_1.jpg")
        VaultCrypto.compressEncryptedBitmap(docPage0, createSolidBitmap(Color.YELLOW, 80, 100), Bitmap.CompressFormat.JPEG, 92)
        VaultCrypto.compressEncryptedBitmap(docPage1, createSolidBitmap(Color.CYAN, 80, 100), Bitmap.CompressFormat.JPEG, 92)

        val card = WalletCard(
            id = cardId,
            name = "Device Test Card",
            issuer = "Cardamom Bank",
            code = "CARD-98765",
            format = CodeFormat.CODE128,
            frontImagePath = frontPath,
            backImagePath = backPath,
            logoPath = logoFile.absolutePath,
            isPinned = true,
        )
        val doc = WalletDocument(
            id = docId,
            title = "Device Test Passport",
            docType = "Passport / Visa",
            issuer = "Republic",
            uriPath = docPage0.absolutePath,
            pageCount = 2,
            pagePaths = listOf(docPage0.absolutePath, docPage1.absolutePath),
            fileSize = docPage0.length() + docPage1.length(),
            isPinned = true,
            fields = listOf(CardField("Passport No", "X123456")),
        )

        val pass = "android device test pass".toCharArray()
        val exported = ByteArrayOutputStream()
        Backup.exportToStream(listOf(card), listOf(doc), exported, pass)
        val backupBytes = exported.toByteArray()
        assertTrue(backupBytes.isNotEmpty())
        assertEquals("CARDAMOM3", String(backupBytes, 0, 9, Charsets.UTF_8))

        // Wipe local storage completely to simulate restoring on a clean device
        cleanState()
        assertFalse(File(frontPath).exists())
        assertFalse(docPage0.exists())

        val vm = AppViewModel(app)
        assertTrue(vm.cards.value.isEmpty())
        assertTrue(vm.documents.value.isEmpty())
        assertNull(vm.pinnedCardId)
        assertNull(vm.pinnedDocId)

        val restored = Backup.importFromStream(
            ctx = app,
            input = ByteArrayInputStream(backupBytes),
            pass = pass,
            existingCardIds = emptySet(),
            existingDocIds = emptySet(),
        )

        val nCards = vm.importCards(restored.cards)
        val nDocs = vm.importDocuments(restored.documents)

        assertEquals(1, nCards)
        assertEquals(1, nDocs)
        assertFalse(restored.isLegacyMetadataOnly)
        assertEquals(5, restored.restoredAssetCount)

        // Verify pinned IDs reconciled properly on restore
        assertEquals(cardId, vm.pinnedCardId)
        assertEquals(docId, vm.pinnedDocId)

        // Verify restored card photos & logo exist, are encrypted at rest, and decode cleanly
        val restoredCard = vm.card(cardId)!!
        assertNotNull(restoredCard.frontImagePath)
        assertNotNull(restoredCard.backImagePath)
        assertNotNull(restoredCard.logoPath)
        assertTrue(VaultCrypto.isEncryptedFile(File(restoredCard.frontImagePath!!)))
        assertTrue(VaultCrypto.isEncryptedFile(File(restoredCard.backImagePath!!)))
        assertNotNull(VaultCrypto.decodeBitmapPath(restoredCard.frontImagePath))
        assertNotNull(VaultCrypto.decodeBitmapPath(restoredCard.backImagePath))
        assertNotNull(VaultCrypto.decodeBitmapPath(restoredCard.logoPath))

        // Verify restored document pages exist, are encrypted at rest, and render via DocumentEngine
        val restoredDoc = vm.doc(docId)!!
        assertEquals(2, restoredDoc.pagePaths.size)
        assertTrue(VaultCrypto.isEncryptedFile(File(restoredDoc.pagePaths[0])))
        assertTrue(VaultCrypto.isEncryptedFile(File(restoredDoc.pagePaths[1])))
        val renderedPages = DocumentEngine.renderDocumentPages(app, restoredDoc)
        assertEquals(2, renderedPages.size)
        assertEquals(80, renderedPages[0].width)
        assertEquals(100, renderedPages[0].height)

        cleanState()
    }

    @Test
    fun unencryptedBackupAndLegacyMetadataDocumentRestoreWorkOnDevice() {
        val docId = "plain-doc-1"
        val docDir = Files.dir(app, "documents")
        val docPage0 = File(docDir, "doc_${docId}_page_0.jpg")
        VaultCrypto.compressEncryptedBitmap(docPage0, createSolidBitmap(Color.MAGENTA, 60, 90), Bitmap.CompressFormat.JPEG, 90)

        val doc = WalletDocument(
            id = docId,
            title = "Plain Backup Doc",
            uriPath = docPage0.absolutePath,
            pageCount = 1,
            pagePaths = listOf(docPage0.absolutePath),
            fileSize = docPage0.length(),
        )

        val exported = ByteArrayOutputStream()
        Backup.exportToStream(emptyList(), listOf(doc), exported, pass = null)
        val zipBytes = exported.toByteArray()
        assertEquals('P'.code.toByte(), zipBytes[0])
        assertEquals('K'.code.toByte(), zipBytes[1])

        cleanState()

        val restored = Backup.importFromStream(
            ctx = app,
            input = ByteArrayInputStream(zipBytes),
            pass = null,
            existingCardIds = emptySet(),
            existingDocIds = emptySet(),
        )
        assertEquals(1, restored.documents.size)
        assertEquals(1, restored.restoredAssetCount)
        val pages = DocumentEngine.renderDocumentPages(app, restored.documents[0])
        assertEquals(1, pages.size)
        assertEquals(60, pages[0].width)

        // Also verify legacy metadata-only doc has no false "VERIFIED STORAGE" placeholder on a clean device
        cleanState()
        val legacyJson = Backup.build(emptyList(), listOf(doc.copy(id = "legacy-doc-1")))
        val legacyRes = Backup.importFromStream(
            ctx = app,
            input = ByteArrayInputStream(legacyJson),
            pass = null,
            existingCardIds = emptySet(),
            existingDocIds = emptySet(),
        )
        assertTrue(legacyRes.isLegacyMetadataOnly)
        assertTrue(DocumentEngine.renderDocumentPages(app, legacyRes.documents[0]).isEmpty())

        cleanState()
    }

    @Test
    fun backupScreenUiPasswordPromptAndMaskToggleWorkOnDevice() {
        val vm = AppViewModel(app)
        composeRule.setContent {
            CardamomTheme(isDark = true) {
                BackupScreen(vm = vm, onBack = {})
            }
        }

        composeRule.onNodeWithText("Export backup file").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Set backup password").assertIsDisplayed()
        composeRule.onNodeWithText("Encrypt & export").assertIsNotEnabled()

        composeRule.onNode(hasSetTextAction()).performTextInput("short")
        composeRule.onNodeWithText("Encrypt & export").assertIsNotEnabled()

        composeRule.onNode(hasSetTextAction()).performTextInput("1234567")
        composeRule.onNodeWithText("Encrypt & export").assertIsEnabled()

        // Toggle password visibility icon
        composeRule.onNodeWithContentDescription("Show password").performClick()
        composeRule.onNodeWithContentDescription("Hide password").assertIsDisplayed()
    }
}
