package com.shrivatsav.cardamom

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlin.math.abs

enum class ExternalAppSource(
    val title: String,
    val extensions: String,
    val repoHint: String,
    val instructions: String,
) {
    AUTO(
        title = "Auto-detect file",
        extensions = ".zip, .pkpass, .csv, .json",
        repoHint = "All supported formats",
        instructions = "Pick any exported backup or pass file and Cardamom will detect the app format automatically.",
    ),
    CATIMA(
        title = "Catima Loyalty",
        extensions = ".zip, catima.csv",
        repoHint = "github.com/CatimaLoyalty/Android",
        instructions = "In Catima: Menu > Import/Export > Export (unencrypted ZIP or CSV).",
    ),
    ZCARD(
        title = "zCard",
        extensions = ".json, .zip",
        repoHint = "github.com/ziadOUA/zCard",
        instructions = "In zCard: Settings > Export cards / backup file.",
    ),
    PKPASS(
        title = "Apple Wallet / FossWallet / PassAndroid",
        extensions = ".pkpass, .pkpasses",
        repoHint = "pass.json · FossWallet & PassAndroid",
        instructions = "Select any .pkpass pass file or .pkpasses bundle.",
    ),
    VOUCHER_VAULT(
        title = "Voucher Vault",
        extensions = ".json",
        repoHint = "Voucher Vault JSON",
        instructions = "Export your vouchers/cards as a JSON file from Voucher Vault.",
    ),
    LOYALTY_KEYCHAIN(
        title = "Loyalty Card Keychain",
        extensions = ".csv, .zip",
        repoHint = "github.com/brarcher/loyalty-card-locker",
        instructions = "Export a CSV/backup file from Loyalty Card Keychain / Locker.",
    ),
    CARDABASE(
        title = "Cardabase",
        extensions = ".json",
        repoHint = "github.com/GeorgeYT9769/cardabase-app",
        instructions = "Export an unencrypted backup file from Cardabase.",
    ),
    LOYALTY_VAULT(
        title = "Loyalty Card Vault (PWA)",
        extensions = ".json",
        repoHint = "github.com/maxgfr/loyalty-card-vault",
        instructions = "Use Export JSON inside Loyalty Card Vault.",
    ),
    FIDME_STOCARD(
        title = "Stocard / Klarna / FidMe",
        extensions = ".zip, .json, .csv",
        repoHint = "GDPR or legacy export",
        instructions = "Select your Stocard GDPR archive or FidMe export. You can verify barcode formats before importing.",
    ),
    GENERIC_CSV_JSON(
        title = "Generic CSV / JSON",
        extensions = ".csv, .json",
        repoHint = "Custom spreadsheet or app",
        instructions = "Any CSV or JSON with columns/keys like name/store, code/barcode, format, and notes.",
    ),
}

data class ImportedCardItem(
    val card: WalletCard,
    val needsFormatCheck: Boolean = false,
    val note: String? = null,
)

data class ExternalImportResult(
    val sourceLabel: String,
    val items: List<ImportedCardItem>,
    val warnings: List<String> = emptyList(),
)

object ExternalImporters {
    private const val MAX_IMPORT_FILE_BYTES = 50_000_000L
    private const val MAX_CARDS = 5_000

    fun parseStream(
        input: InputStream,
        source: ExternalAppSource = ExternalAppSource.AUTO,
        fileName: String = "",
        saveImage: ((cardId: String, side: String, bytes: ByteArray) -> String?)? = null,
    ): ExternalImportResult {
        val out = ByteArrayOutputStream()
        Files.copyBounded(input, out, max = MAX_IMPORT_FILE_BYTES)
        return parseBytes(out.toByteArray(), source, fileName, saveImage)
    }

    fun parseBytes(
        bytes: ByteArray,
        source: ExternalAppSource = ExternalAppSource.AUTO,
        fileName: String = "",
        saveImage: ((cardId: String, side: String, bytes: ByteArray) -> String?)? = null,
    ): ExternalImportResult {
        require(bytes.isNotEmpty()) { "Empty file" }
        val isZip = bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()

        if (isZip) {
            return parseZipBytes(bytes, source, fileName, saveImage)
        }

        val text = bytes.toString(Charsets.UTF_8).removePrefix("\uFEFF")
        val trimmed = text.trimStart()

        return when {
            trimmed.startsWith("{") || trimmed.startsWith("[") -> parseJsonText(text, source)
            looksLikeCatimaCsv(text) -> parseCatimaCsv(text, sourceLabel = if (source == ExternalAppSource.AUTO) "Catima CSV" else source.title)
            else -> parseGenericCsv(text, source)
        }
    }

    private fun parseZipBytes(
        bytes: ByteArray,
        source: ExternalAppSource,
        fileName: String,
        saveImage: ((cardId: String, side: String, bytes: ByteArray) -> String?)?,
    ): ExternalImportResult {
        val entries = linkedMapOf<String, ByteArray>()
        var totalSize = 0L
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (!entry.isDirectory && !entry.name.contains("..")) {
                        val buf = ByteArrayOutputStream()
                        Files.copyBounded(zis, buf, max = 20_000_000L)
                        totalSize += buf.size()
                        require(totalSize <= MAX_IMPORT_FILE_BYTES) { "Archive too large" }
                        entries[entry.name.replace('\\', '/')] = buf.toByteArray()
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
        } catch (e: Exception) {
            val msg = e.message.orEmpty()
            if (msg.contains("encrypted", ignoreCase = true) || msg.contains("LOC", ignoreCase = true)) {
                throw IllegalArgumentException("Encrypted ZIP backups are not supported directly. Export an unencrypted backup or CSV first.")
            }
            throw e
        }

        // 1. Catima ZIP (contains catima.csv)
        val catimaCsvEntry = entries.entries.firstOrNull { it.key.equals("catima.csv", ignoreCase = true) || it.key.endsWith("/catima.csv", ignoreCase = true) }
        if (catimaCsvEntry != null) {
            val csvText = catimaCsvEntry.value.toString(Charsets.UTF_8).removePrefix("\uFEFF")
            val parsed = parseCatimaCsv(csvText, sourceLabel = "Catima Loyalty", zipImages = entries, saveImage = saveImage)
            return parsed
        }

        // 2. Apple Wallet / FossWallet / PassAndroid .pkpass (contains pass.json)
        val passJsonEntry = entries.entries.firstOrNull { it.key.equals("pass.json", ignoreCase = true) }
        if (passJsonEntry != null) {
            return parseSinglePkpass(entries, saveImage)
        }

        // 3. .pkpasses bundle (nested .pkpass files)
        val nestedPkpasses = entries.entries.filter { it.key.endsWith(".pkpass", ignoreCase = true) }
        if (nestedPkpasses.isNotEmpty()) {
            val allItems = mutableListOf<ImportedCardItem>()
            val warnings = mutableListOf<String>()
            nestedPkpasses.forEach { (_, pkBytes) ->
                runCatching {
                    parseZipBytes(pkBytes, ExternalAppSource.PKPASS, "", saveImage)
                }.onSuccess { res ->
                    allItems.addAll(res.items)
                    warnings.addAll(res.warnings)
                }.onFailure { err ->
                    warnings.add("Skipped a pass in bundle: ${err.message}")
                }
            }
            return ExternalImportResult("PKPass Bundle", allItems.take(MAX_CARDS), warnings)
        }

        // 4. Cardamom native backup check
        if (entries.keys.any { it.equals("manifest.json", ignoreCase = true) }) {
            val manifest = entries.entries.first { it.key.equals("manifest.json", ignoreCase = true) }.value.toString(Charsets.UTF_8)
            if (manifest.contains("\"cardamom\"", ignoreCase = true)) {
                throw IllegalArgumentException("This is a Cardamom backup file. Use Backup & Restore to import it with its images.")
            }
        }

        // 5. Generic ZIP containing JSON or CSV files (e.g., Stocard GDPR archive, zCard ZIP, Keychain)
        val allItems = mutableListOf<ImportedCardItem>()
        val warnings = mutableListOf<String>()
        entries.entries
            .filter { (name, _) ->
                name.endsWith(".json", ignoreCase = true) || name.endsWith(".csv", ignoreCase = true)
            }
            .forEach { (name, data) ->
                val text = data.toString(Charsets.UTF_8).removePrefix("\uFEFF")
                runCatching {
                    if (name.endsWith(".json", ignoreCase = true)) {
                        parseJsonText(text, source)
                    } else if (looksLikeCatimaCsv(text)) {
                        parseCatimaCsv(text, sourceLabel = source.title)
                    } else {
                        parseGenericCsv(text, source)
                    }
                }.onSuccess { res ->
                    allItems.addAll(res.items)
                    warnings.addAll(res.warnings)
                }
            }

        if (allItems.isEmpty()) {
            throw IllegalArgumentException("No supported card data found inside ${fileName.ifBlank { "archive" }}")
        }

        val label = if (source == ExternalAppSource.AUTO) "Archive Import" else source.title
        return ExternalImportResult(label, allItems.take(MAX_CARDS), warnings.distinct())
    }

    // ---------------- Catima CSV Parser ----------------

    internal fun looksLikeCatimaCsv(text: String): Boolean {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.take(30).toList()
        if (lines.isEmpty()) return false
        return lines.any { l ->
            val lower = l.lowercase()
            lower.contains("store") && (lower.contains("cardid") || lower.contains("barcodeid")) && lower.contains("barcodetype")
        }
    }

    internal fun parseCatimaCsv(
        text: String,
        sourceLabel: String = "Catima Loyalty",
        zipImages: Map<String, ByteArray> = emptyMap(),
        saveImage: ((cardId: String, side: String, bytes: ByteArray) -> String?)? = null,
    ): ExternalImportResult {
        val rows = parseCsvRows(text)
        if (rows.isEmpty()) return ExternalImportResult(sourceLabel, emptyList(), listOf("Empty CSV"))

        // Locate the card table header row (Catima v1/v2 places version + groups before the card header)
        val headerIdx = rows.indexOfFirst { row ->
            val cols = row.map { it.trim().lowercase() }
            cols.contains("store") && (cols.contains("cardid") || cols.contains("barcodeid"))
        }
        if (headerIdx < 0) {
            return parseGenericCsv(text, ExternalAppSource.CATIMA)
        }

        val headers = rows[headerIdx].map { it.trim().lowercase() }
        val idx = headers.withIndex().associate { (i, h) -> h to i }
        fun cell(row: List<String>, key: String): String =
            idx[key]?.let { if (it < row.size) row[it].trim() else "" } ?: ""

        val items = mutableListOf<ImportedCardItem>()
        val warnings = mutableListOf<String>()

        for (r in (headerIdx + 1) until rows.size) {
            if (items.size >= MAX_CARDS) break
            val row = rows[r]
            if (row.all { it.isBlank() }) continue

            val rawId = cell(row, "_id")
            val store = cell(row, "store")
            val note = cell(row, "note")
            val cardId = cell(row, "cardid")
            val barcodeId = cell(row, "barcodeid")
            val rawType = cell(row, "barcodetype")
            val balance = cell(row, "balance")
            val balanceType = cell(row, "balancetype")
            val validFrom = formatCatimaTimestamp(cell(row, "validfrom"))
            val expiry = formatCatimaTimestamp(cell(row, "expiry"))
            val headerColor = cell(row, "headercolor").toIntOrNull()
            val starred = cell(row, "starstatus") == "1" || cell(row, "starstatus").equals("true", true)

            val encodedValue = barcodeId.ifBlank { cardId }
            val visibleCardNo = if (barcodeId.isNotBlank() && cardId.isNotBlank() && barcodeId != cardId) cardId else ""

            if (store.isBlank() && encodedValue.isBlank()) continue

            val parsedFormat = CodeFormat.fromExternalString(rawType)
            val needsCheck = encodedValue.isNotBlank() && parsedFormat == null
            if (needsCheck && rawType.isNotBlank()) {
                warnings.add("Unrecognized barcode type '$rawType' for ${store.ifBlank { "card" }}; defaulted to Code 128.")
            }

            val id = UUID.randomUUID().toString()
            val fields = mutableListOf<CardField>()
            if (visibleCardNo.isNotBlank()) fields.add(CardField("Card ID", visibleCardNo))
            if (validFrom.isNotBlank()) fields.add(CardField("Valid From", validFrom))
            if (expiry.isNotBlank()) fields.add(CardField("Expires", expiry))
            if (note.isNotBlank()) fields.add(CardField("Notes", note))

            val pointsText = if (balance.isNotBlank() && balance != "0" && balance != "0.0") {
                if (balanceType.isNotBlank()) "$balance $balanceType" else balance
            } else ""

            // Optional Catima ZIP image lookup
            var frontPath: String? = null
            var backPath: String? = null
            if (rawId.isNotBlank() && saveImage != null && zipImages.isNotEmpty()) {
                val frontEntry = zipImages.entries.firstOrNull { (k, _) ->
                    k.contains("card_${rawId}_front", ignoreCase = true) || k.equals("images/$rawId-front.png", ignoreCase = true)
                }
                val backEntry = zipImages.entries.firstOrNull { (k, _) ->
                    k.contains("card_${rawId}_back", ignoreCase = true) || k.equals("images/$rawId-back.png", ignoreCase = true)
                }
                frontPath = frontEntry?.let { saveImage(id, "front", it.value) }
                backPath = backEntry?.let { saveImage(id, "back", it.value) }
            }

            val colorIdx = mapColorIndex(headerColor, store.ifBlank { encodedValue })
            val card = WalletCard(
                id = id,
                name = store.ifBlank { "Loyalty Card" },
                issuer = store,
                category = "Loyalty Card",
                code = encodedValue,
                displayCode = visibleCardNo,
                importSource = "Catima",
                format = parsedFormat ?: CodeFormat.CODE128,
                colorIndex = colorIdx,
                frontImagePath = frontPath,
                backImagePath = backPath,
                fields = fields,
                points = pointsText,
                isPinned = starred,
            )
            items.add(ImportedCardItem(card = card, needsFormatCheck = needsCheck))
        }
        return ExternalImportResult(sourceLabel, items, warnings.distinct())
    }

    private fun formatCatimaTimestamp(raw: String): String {
        if (raw.isBlank() || raw == "0") return ""
        val num = raw.toLongOrNull() ?: return raw
        val millis = if (num < 10_000_000_000L) num * 1000L else num
        return DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))
    }

    // ---------------- Apple Wallet / FossWallet / PassAndroid (.pkpass) ----------------

    private fun parseSinglePkpass(
        entries: Map<String, ByteArray>,
        saveImage: ((cardId: String, side: String, bytes: ByteArray) -> String?)?,
    ): ExternalImportResult {
        val passJsonBytes = entries.entries.first { it.key.equals("pass.json", ignoreCase = true) }.value
        val obj = JSONObject(passJsonBytes.toString(Charsets.UTF_8))

        val id = UUID.randomUUID().toString()
        val org = obj.optString("organizationName", "").trim()
        val desc = obj.optString("description", "").trim()
        val logoText = obj.optString("logoText", "").trim()
        val name = logoText.ifBlank { desc }.ifBlank { org }.ifBlank { "Wallet Pass" }

        val category = when {
            obj.has("boardingPass") -> "Flight Ticket"
            obj.has("eventTicket") -> "Event Ticket"
            obj.has("coupon") -> "Coupon"
            obj.has("storeCard") -> "Loyalty Card"
            else -> "Card"
        }

        val barcodeObj = obj.optJSONArray("barcodes")?.optJSONObject(0) ?: obj.optJSONObject("barcode")
        val rawCode = barcodeObj?.optString("message", "")?.trim().orEmpty()
        val altText = barcodeObj?.optString("altText", "")?.trim().orEmpty()
        val rawFormat = barcodeObj?.optString("format", "")?.trim().orEmpty()
        val parsedFormat = CodeFormat.fromExternalString(rawFormat)

        val fields = mutableListOf<CardField>()
        val passBody = obj.optJSONObject("storeCard")
            ?: obj.optJSONObject("boardingPass")
            ?: obj.optJSONObject("eventTicket")
            ?: obj.optJSONObject("coupon")
            ?: obj.optJSONObject("generic")

        if (passBody != null) {
            listOf("primaryFields", "secondaryFields", "auxiliaryFields", "headerFields").forEach { section ->
                val arr = passBody.optJSONArray(section) ?: return@forEach
                for (i in 0 until arr.length()) {
                    val f = arr.optJSONObject(i) ?: continue
                    val label = f.optString("label", "").trim().ifBlank { f.optString("key", "").trim() }
                    val value = f.optString("value", "").trim()
                    if (label.isNotBlank() && value.isNotBlank() && fields.none { it.label.equals(label, true) }) {
                        fields.add(CardField(label, value))
                    }
                }
            }
        }
        if (desc.isNotBlank() && !desc.equals(name, true) && !desc.equals(org, true)) {
            fields.add(CardField("Description", desc))
        }
        val displayCode = if (altText.isNotBlank() && altText != rawCode) altText else ""

        var logoPath: String? = null
        if (saveImage != null) {
            val logoBytes = entries["logo@2x.png"] ?: entries["logo.png"] ?: entries["icon@2x.png"] ?: entries["icon.png"]
            if (logoBytes != null) {
                logoPath = saveImage(id, "logo", logoBytes)
            }
        }

        val card = WalletCard(
            id = id,
            name = name,
            issuer = org,
            website = obj.optString("webServiceURL", "").trim(),
            category = category,
            code = rawCode,
            displayCode = displayCode,
            importSource = "PKPass",
            format = parsedFormat ?: CodeFormat.QR,
            colorIndex = mapColorIndex(null, name + org),
            logoMode = if (logoPath != null) LogoMode.IMAGE else LogoMode.AUTO,
            customPath = logoPath,
            fields = fields.take(10),
        )
        val warnings = if (rawCode.isNotBlank() && parsedFormat == null) {
            listOf("Unknown PKPass barcode format '$rawFormat'; defaulted to QR code.")
        } else emptyList()
        return ExternalImportResult("PKPass", listOf(ImportedCardItem(card, needsFormatCheck = rawCode.isNotBlank() && parsedFormat == null)), warnings)
    }

    // ---------------- JSON Parser (zCard, Voucher Vault, Cardabase, Loyalty Card Vault, Stocard/FidMe) ----------------

    internal fun parseJsonText(text: String, source: ExternalAppSource): ExternalImportResult {
        val trimmed = text.trim()
        val array: JSONArray = when {
            trimmed.startsWith("[") -> JSONArray(trimmed)
            trimmed.startsWith("{") -> {
                val obj = JSONObject(trimmed)
                obj.optJSONArray("cards")
                    ?: obj.optJSONArray("vouchers")
                    ?: obj.optJSONArray("items")
                    ?: obj.optJSONArray("loyaltyCards")
                    ?: obj.optJSONArray("data")
                    ?: JSONArray().apply { put(obj) }
            }
            else -> throw IllegalArgumentException("Invalid JSON format")
        }

        val items = mutableListOf<ImportedCardItem>()
        val warnings = mutableListOf<String>()
        var detectedLabel = if (source == ExternalAppSource.AUTO) "JSON Import" else source.title

        for (i in 0 until minOf(array.length(), MAX_CARDS)) {
            val obj = array.optJSONObject(i) ?: continue
            val name = listOf("name", "store", "title", "merchant", "merchantName", "description", "cardName")
                .firstNotNullOfOrNull { k -> obj.optString(k, "").trim().takeIf { it.isNotBlank() } }
                ?: ""
            val issuer = listOf("issuer", "merchant", "merchantName", "company", "organization", "store")
                .firstNotNullOfOrNull { k -> obj.optString(k, "").trim().takeIf { it.isNotBlank() } }
                ?: ""
            val rawBarcode = listOf("barcodeId", "barcodeid", "barCode", "barcode", "code", "value", "payload", "url", "address")
                .firstNotNullOfOrNull { k -> obj.optString(k, "").trim().takeIf { it.isNotBlank() } }
                ?: ""
            val rawCardId = listOf("cardId", "cardid", "cardNumber", "number", "memberId", "idNumber")
                .firstNotNullOfOrNull { k -> obj.optString(k, "").trim().takeIf { it.isNotBlank() } }
                ?: ""
            val encodedValue = rawBarcode.ifBlank { rawCardId }
            val visibleCardNo = if (rawBarcode.isNotBlank() && rawCardId.isNotBlank() && rawBarcode != rawCardId) rawCardId else ""

            if (name.isBlank() && issuer.isBlank() && encodedValue.isBlank()) continue

            val rawFormat = listOf("format", "barcodeType", "barcodetype", "codeType", "codetype", "symbology", "barcodeFormat", "type")
                .firstNotNullOfOrNull { k -> obj.optString(k, "").trim().takeIf { it.isNotBlank() } }
                ?: ""

            if (source == ExternalAppSource.AUTO) {
                when {
                    obj.has("barCode") || obj.has("codeType") -> detectedLabel = "Voucher Vault"
                    obj.has("barcodeType") || obj.has("cardId") -> detectedLabel = "zCard / Loyalty JSON"
                }
            }

            val parsedFormat = CodeFormat.fromExternalString(rawFormat)
            val needsCheck = encodedValue.isNotBlank() && parsedFormat == null
            val finalFormat = parsedFormat ?: inferLikelyFormat(encodedValue)

            val note = listOf("note", "notes", "memo", "comment", "description")
                .firstNotNullOfOrNull { k -> obj.optString(k, "").trim().takeIf { it.isNotBlank() && !it.equals(name, true) } }
                ?: ""
            val category = obj.optString("category", "").trim().ifBlank {
                if (obj.has("barCode") || obj.has("expires")) "Coupon" else "Loyalty Card"
            }
            val balance = obj.optString("balance", "").trim().takeIf { it.isNotBlank() && it != "0" } ?: ""
            val expiry = obj.optString("expires", "").trim().ifBlank { obj.optString("expiry", "").trim() }

            val fields = mutableListOf<CardField>()
            if (visibleCardNo.isNotBlank()) fields.add(CardField("Card ID", visibleCardNo))
            if (expiry.isNotBlank()) fields.add(CardField("Expires", expiry))
            if (note.isNotBlank()) fields.add(CardField("Notes", note))

            val card = WalletCard(
                name = name.ifBlank { issuer }.ifBlank { "Imported Card" },
                issuer = issuer,
                category = category,
                code = encodedValue,
                displayCode = visibleCardNo,
                importSource = detectedLabel,
                format = finalFormat,
                colorIndex = mapColorIndex(obj.optString("color", "").toIntOrNull(), name + encodedValue),
                fields = fields,
                points = balance,
            )
            items.add(ImportedCardItem(card, needsFormatCheck = needsCheck))
        }

        if (items.any { it.needsFormatCheck }) {
            warnings.add("Some cards did not specify a barcode format; best-match format was pre-selected.")
        }
        return ExternalImportResult(detectedLabel, items, warnings)
    }

    // ---------------- Generic / Keychain / FidMe CSV Parser ----------------

    internal fun parseGenericCsv(text: String, source: ExternalAppSource): ExternalImportResult {
        val rows = parseCsvRows(text)
        if (rows.size < 2) {
            return ExternalImportResult(source.title, emptyList(), listOf("No card rows found in CSV"))
        }

        val headers = rows[0].map { it.trim().lowercase().replace(" ", "").replace("-", "_") }
        fun findCol(vararg candidates: String): Int =
            candidates.firstNotNullOfOrNull { cand ->
                val i = headers.indexOfFirst { it == cand }
                if (i >= 0) i else null
            } ?: -1

        val nameIdx = findCol("name", "store", "title", "merchant", "card_name", "cardname", "brand", "program")
        val issuerIdx = findCol("issuer", "company", "organization", "merchant", "store")
        val barcodeIdx = findCol("barcodeid", "barcode", "code", "value", "payload", "url", "address", "data")
        val cardIdIdx = findCol("cardid", "card_id", "card_number", "cardnumber", "number", "member_id", "memberid")
        val formatIdx = findCol("barcodetype", "barcode_type", "format", "code_type", "codetype", "symbology", "type")
        val noteIdx = findCol("note", "notes", "description", "memo", "comment")
        val categoryIdx = findCol("category", "group", "kind")

        val items = mutableListOf<ImportedCardItem>()
        val warnings = mutableListOf<String>()

        for (r in 1 until rows.size) {
            if (items.size >= MAX_CARDS) break
            val row = rows[r]
            if (row.all { it.isBlank() }) continue
            fun at(i: Int): String = if (i in row.indices) row[i].trim() else ""

            val name = at(nameIdx).ifBlank { if (row.isNotEmpty()) row[0].trim() else "" }
            val issuer = at(issuerIdx)
            val bCode = at(barcodeIdx)
            val cId = at(cardIdIdx)
            val encodedValue = bCode.ifBlank { cId }.ifBlank { if (barcodeIdx < 0 && cardIdIdx < 0 && row.size > 1) row[1].trim() else "" }
            val visibleCardNo = if (bCode.isNotBlank() && cId.isNotBlank() && bCode != cId) cId else ""

            if (name.isBlank() && encodedValue.isBlank()) continue

            val rawFmt = at(formatIdx)
            val parsedFmt = CodeFormat.fromExternalString(rawFmt)
            val needsCheck = encodedValue.isNotBlank() && parsedFmt == null
            val note = at(noteIdx)
            val category = at(categoryIdx).ifBlank { "Loyalty Card" }

            val fields = mutableListOf<CardField>()
            if (visibleCardNo.isNotBlank()) fields.add(CardField("Card ID", visibleCardNo))
            if (note.isNotBlank()) fields.add(CardField("Notes", note))

            val card = WalletCard(
                name = name.ifBlank { "Imported Card" },
                issuer = issuer,
                category = category,
                code = encodedValue,
                displayCode = visibleCardNo,
                importSource = source.title,
                format = parsedFmt ?: inferLikelyFormat(encodedValue),
                colorIndex = mapColorIndex(null, name + encodedValue),
                fields = fields,
            )
            items.add(ImportedCardItem(card, needsFormatCheck = needsCheck))
        }

        if (items.any { it.needsFormatCheck }) {
            warnings.add("Some rows omitted barcode format (common in FidMe/custom CSVs); verify format in preview.")
        }
        val label = if (source == ExternalAppSource.AUTO) "CSV Import" else source.title
        return ExternalImportResult(label, items, warnings)
    }

    // ---------------- Helpers ----------------

    internal fun inferLikelyFormat(code: String): CodeFormat {
        val t = code.trim()
        return when {
            t.startsWith("http://", true) || t.startsWith("https://", true) || t.length > 48 -> CodeFormat.QR
            t.length == 13 && t.all(Char::isDigit) -> CodeFormat.EAN13
            t.length == 12 && t.all(Char::isDigit) -> CodeFormat.UPCA
            t.length == 8 && t.all(Char::isDigit) -> CodeFormat.EAN8
            else -> CodeFormat.CODE128
        }
    }

    private fun mapColorIndex(rawColor: Int?, seedKey: String): Int {
        if (rawColor != null) return abs(rawColor) % 5
        return abs(seedKey.hashCode()) % 5
    }

    /** RFC 4180 CSV parser supporting quoted commas, doubled quotes, and CRLF/LF. */
    internal fun parseCsvRows(text: String): List<List<String>> {
        val normalized = text.replace("\r\n", "\n").replace("\r", "\n")
        val firstLine = normalized.lineSequence().firstOrNull { it.isNotBlank() } ?: ""
        val delimiter = if (firstLine.count { it == ';' } > firstLine.count { it == ',' } && !firstLine.contains(',')) ';' else ','

        val rows = mutableListOf<List<String>>()
        val currentRow = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0

        while (i < normalized.length) {
            val ch = normalized[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < normalized.length && normalized[i + 1] == '"') {
                        cell.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    cell.append(ch)
                }
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    delimiter -> {
                        currentRow.add(cell.toString())
                        cell.clear()
                    }
                    '\n' -> {
                        currentRow.add(cell.toString())
                        cell.clear()
                        rows.add(currentRow.toList())
                        currentRow.clear()
                    }
                    else -> cell.append(ch)
                }
            }
            i++
        }
        if (cell.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow.add(cell.toString())
            rows.add(currentRow.toList())
        }
        return rows
    }
}
