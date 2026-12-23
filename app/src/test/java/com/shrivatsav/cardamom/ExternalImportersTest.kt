package com.shrivatsav.cardamom

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ExternalImportersTest {

    @Test
    fun codeFormatMapsExternalStrings() {
        assertEquals(CodeFormat.QR, CodeFormat.fromExternalString("QR_CODE"))
        assertEquals(CodeFormat.QR, CodeFormat.fromExternalString("PKBarcodeFormatQR"))
        assertEquals(CodeFormat.CODE128, CodeFormat.fromExternalString("CODE_128"))
        assertEquals(CodeFormat.CODE128, CodeFormat.fromExternalString("PKBarcodeFormatCode128"))
        assertEquals(CodeFormat.PDF417, CodeFormat.fromExternalString("PKBarcodeFormatPDF417"))
        assertEquals(CodeFormat.AZTEC, CodeFormat.fromExternalString("PKBarcodeFormatAztec"))
        assertEquals(CodeFormat.DATAMATRIX, CodeFormat.fromExternalString("DATA_MATRIX"))
        assertEquals(CodeFormat.EAN13, CodeFormat.fromExternalString("EAN_13"))
        assertEquals(CodeFormat.UPCA, CodeFormat.fromExternalString("UPC_A"))
        assertNull(CodeFormat.fromExternalString(""))
        assertNull(CodeFormat.fromExternalString("UNKNOWN_FMT"))
    }

    @Test
    fun walletCardRoundTripsDisplayCodeAndImportSource() {
        val card = WalletCard(
            name = "IKEA Family",
            code = "https://ikea.example/member/998877",
            displayCode = "627598-998877",
            importSource = "Catima",
            format = CodeFormat.QR,
        )
        val restored = card.toJson().toCard()
        assertEquals("https://ikea.example/member/998877", restored.code)
        assertEquals("627598-998877", restored.displayCode)
        assertEquals("Catima", restored.importSource)
        assertEquals(CodeFormat.QR, restored.format)
    }

    @Test
    fun parsesCatimaV2CsvWithDistinctCardIdAndBarcodeId() {
        val csv = """
            2
            _id
            Groceries
            Fashion
            _id,store,note,validfrom,expiry,balance,balancetype,cardid,barcodeid,barcodetype,barcodeencoding,headercolor,starstatus,lastused,archive
            1,Clothing Store,"Note, with comma",,,150,pts,CARD-100,RAW-BARCODE-999,CODE_128,ISO-8859-1,-45147,1,1730493938,0
            2,Coffee Club,VIP member,,,,0,https://coffee.example/u/42,,QR_CODE,UTF-8,-12345,0,1730493938,0
        """.trimIndent()

        val result = ExternalImporters.parseBytes(csv.toByteArray(Charsets.UTF_8))
        assertEquals("Catima CSV", result.sourceLabel)
        assertEquals(2, result.items.size)

        val first = result.items[0].card
        assertEquals("Clothing Store", first.name)
        assertEquals("RAW-BARCODE-999", first.code)
        assertEquals("CARD-100", first.displayCode)
        assertEquals(CodeFormat.CODE128, first.format)
        assertEquals("150 pts", first.points)
        assertTrue(first.isPinned)
        assertEquals("Note, with comma", first.fields.first { it.label == "Notes" }.value)
        assertEquals("CARD-100", first.fields.first { it.label == "Card ID" }.value)

        val second = result.items[1].card
        assertEquals("Coffee Club", second.name)
        assertEquals("https://coffee.example/u/42", second.code)
        assertEquals("", second.displayCode)
        assertEquals(CodeFormat.QR, second.format)
        assertFalse(second.isPinned)
    }

    @Test
    fun parsesCatimaZipBackup() {
        val csv = """
            2
            _id
            _id,store,note,validfrom,expiry,balance,balancetype,cardid,barcodeid,barcodetype,barcodeencoding,headercolor,starstatus,lastused,archive
            7,SuperMart,Weekly rewards,,,0,,4001234567893,,EAN_13,ISO-8859-1,-1,0,0,0
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("catima.csv"))
            zos.write(csv.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        val result = ExternalImporters.parseBytes(baos.toByteArray())
        assertEquals("Catima Loyalty", result.sourceLabel)
        assertEquals(1, result.items.size)
        assertEquals("SuperMart", result.items[0].card.name)
        assertEquals("4001234567893", result.items[0].card.code)
        assertEquals(CodeFormat.EAN13, result.items[0].card.format)
    }

    @Test
    fun parsesPkpassAndPkpassesArchives() {
        val passJson = """
            {
              "formatVersion": 1,
              "organizationName": "Acme Cinemas",
              "description": "IMAX Ticket",
              "logoText": "Acme Rewards",
              "barcodes": [
                {
                  "format": "PKBarcodeFormatQR",
                  "message": "https://tickets.acme.test/pass/ABC-123",
                  "altText": "ABC-123"
                }
              ],
              "storeCard": {
                "primaryFields": [
                  { "key": "tier", "label": "Tier", "value": "Gold" }
                ]
              }
            }
        """.trimIndent()

        val passZip = ByteArrayOutputStream()
        ZipOutputStream(passZip).use { zos ->
            zos.putNextEntry(ZipEntry("pass.json"))
            zos.write(passJson.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }

        val single = ExternalImporters.parseBytes(passZip.toByteArray())
        assertEquals("PKPass", single.sourceLabel)
        assertEquals(1, single.items.size)
        val c = single.items[0].card
        assertEquals("Acme Rewards", c.name)
        assertEquals("Acme Cinemas", c.issuer)
        assertEquals("Loyalty Card", c.category)
        assertEquals("https://tickets.acme.test/pass/ABC-123", c.code)
        assertEquals("ABC-123", c.displayCode)
        assertEquals(CodeFormat.QR, c.format)
        assertEquals("Gold", c.fields.first { it.label == "Tier" }.value)

        val bundleZip = ByteArrayOutputStream()
        ZipOutputStream(bundleZip).use { zos ->
            zos.putNextEntry(ZipEntry("ticket1.pkpass"))
            zos.write(passZip.toByteArray())
            zos.closeEntry()
        }
        val bundle = ExternalImporters.parseBytes(bundleZip.toByteArray())
        assertEquals("PKPass Bundle", bundle.sourceLabel)
        assertEquals(1, bundle.items.size)
    }

    @Test
    fun parsesVoucherVaultAndZCardJson() {
        val voucherVaultJson = """
            [
              {
                "description": "Bookstore Voucher",
                "barCode": "VV-889900",
                "codeType": "CODE_128",
                "balance": "25.00",
                "expires": "2027-12-31"
              }
            ]
        """.trimIndent()
        val vv = ExternalImporters.parseBytes(voucherVaultJson.toByteArray(Charsets.UTF_8))
        assertEquals(1, vv.items.size)
        assertEquals("Bookstore Voucher", vv.items[0].card.name)
        assertEquals("VV-889900", vv.items[0].card.code)
        assertEquals(CodeFormat.CODE128, vv.items[0].card.format)
        assertEquals("25.00", vv.items[0].card.points)

        val zCardJson = """
            {
              "cards": [
                {
                  "name": "Gym Pass",
                  "code": "987654321098",
                  "barcodeType": "UPC_A",
                  "notes": "Front desk scan"
                }
              ]
            }
        """.trimIndent()
        val zc = ExternalImporters.parseBytes(zCardJson.toByteArray(Charsets.UTF_8), ExternalAppSource.ZCARD)
        assertEquals("zCard", zc.sourceLabel)
        assertEquals(1, zc.items.size)
        assertEquals("Gym Pass", zc.items[0].card.name)
        assertEquals("987654321098", zc.items[0].card.code)
        assertEquals(CodeFormat.UPCA, zc.items[0].card.format)
    }

    @Test
    fun parsesGenericCsvWithMissingSymbologyAndInfersQrForUrls() {
        val csv = """
            name;code;notes
            Local Bakery;https://bakery.example/loyalty/77;Scan at counter
            Grocery Mart;4006381333931;Club card
        """.trimIndent()

        val result = ExternalImporters.parseBytes(csv.toByteArray(Charsets.UTF_8), ExternalAppSource.FIDME_STOCARD)
        assertEquals(2, result.items.size)
        assertTrue(result.items[0].needsFormatCheck)
        assertEquals(CodeFormat.QR, result.items[0].card.format)
        assertEquals("https://bakery.example/loyalty/77", result.items[0].card.code)
        assertEquals(CodeFormat.EAN13, result.items[1].card.format)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsCardamomNativeBackupInExternalImporter() {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write("""{"app":"cardamom","version":4,"cards":[]}""".toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        ExternalImporters.parseBytes(baos.toByteArray())
    }
}
