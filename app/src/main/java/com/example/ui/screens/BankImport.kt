package com.example.ui.screens

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.ForeverCatalog
import com.example.domain.ForeverCharacter
import com.example.domain.MakeGoldEngine
import com.example.ui.components.MaruCard
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import java.util.TreeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MB_MAX_BYTES = 858

internal data class BankPage(
    val magic: String,
    val region: String,
    val name: String,
    val faction: String,
    val number: Int,
    val total: Int,
    val tokens: List<Int>,
    val ids: Set<Int>
)

internal data class BankScanDecoded(
    val magic: String,
    val region: String,
    val name: String,
    val faction: String,
    val total: Int,
    val ids: Set<Int>
)

internal data class PendingBankScanSummary(
    val magic: String,
    val region: String,
    val name: String,
    val faction: String,
    val scannedCount: Int,
    val total: Int,
    val missingPageNumbers: List<Int>
)

internal sealed interface BankScanStepResult {
    data class Updated(
        val rawPages: List<String>,
        val scannedCount: Int,
        val totalPages: Int,
        val feedbackMessage: String? = null,
        val complete: BankScanDecoded? = null,
        val missingPageNumbers: List<Int> = emptyList()
    ) : BankScanStepResult

    data class Rejected(val message: String) : BankScanStepResult
}

private val StringListSaver = listSaver<List<String>, String>(
    save = { it },
    restore = { it }
)

private fun normalizeBankName(name: String): String =
    java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFC)
        .filterNot { it.isWhitespace() || it == '-' }
        .lowercase(java.util.Locale.ROOT)

internal fun parseBankPage(raw: String): BankPage? {
    val fields = raw.split('|')
    if (fields.size != 6) return null
    val magic = fields[0]
    if (magic != "MB1" && magic != "MB2") return null
    if (raw.toByteArray().size > MB_MAX_BYTES) return null
    if (fields[1] !in setOf("EU", "US") || fields[2].isBlank() ||
        fields[3] !in setOf("Alliance", "Horde")
    ) return null
    val pages = fields[4].split('/')
    if (pages.size != 2) return null
    val page = pages[0].toIntOrNull() ?: return null
    val total = pages[1].toIntOrNull() ?: return null
    if (total !in 1..999 || page !in 1..total) return null

    val tokens = mutableListOf<Int>()
    val ids = linkedSetOf<Int>()
    if (magic == "MB2") {
        var previous = 0
        for (token in fields[5].split('.')) {
            val delta = token.toIntOrNull(36) ?: return null
            if (delta <= 0 || previous > Int.MAX_VALUE - delta) return null
            previous += delta
            tokens.add(delta)
            if (page == 1) {
                ids.add(previous)
            }
        }
    } else {
        for (token in fields[5].split(',')) {
            val id = token.toIntOrNull()?.takeIf { it > 0 } ?: return null
            tokens.add(id)
            ids.add(id)
        }
    }
    return BankPage(
        magic = magic,
        region = fields[1],
        name = fields[2],
        faction = fields[3],
        number = page,
        total = total,
        tokens = tokens,
        ids = ids
    )
}

internal fun decodeBankPages(pages: Collection<BankPage>): BankScanDecoded? {
    val first = pages.firstOrNull() ?: return null
    val total = first.total
    if (pages.size < total) return null
    val expectedName = normalizeBankName(first.name)
    val byNumber = TreeMap<Int, BankPage>()
    for (page in pages) {
        if (page.magic != first.magic ||
            page.region != first.region ||
            normalizeBankName(page.name) != expectedName ||
            !page.faction.equals(first.faction, ignoreCase = true) ||
            page.total != total
        ) {
            return null
        }
        byNumber[page.number] = page
    }
    if (byNumber.size != total || (1..total).any { it !in byNumber }) return null

    val decoded = linkedSetOf<Int>()
    if (first.magic == "MB2") {
        var previous = 0
        for (pageNum in 1..total) {
            val page = byNumber.getValue(pageNum)
            for (delta in page.tokens) {
                if (delta <= 0 || previous > Int.MAX_VALUE - delta) return null
                previous += delta
                decoded.add(previous)
            }
        }
    } else {
        for (pageNum in 1..total) {
            val page = byNumber.getValue(pageNum)
            decoded.addAll(page.ids)
        }
    }
    return BankScanDecoded(
        magic = first.magic,
        region = first.region,
        name = first.name,
        faction = first.faction,
        total = total,
        ids = decoded
    )
}

internal fun summarizePendingBankPages(rawPages: List<String>): PendingBankScanSummary? {
    val parsed = rawPages.mapNotNull(::parseBankPage)
    val first = parsed.firstOrNull() ?: return null
    val expectedName = normalizeBankName(first.name)
    val byNumber = TreeMap<Int, BankPage>()
    for (page in parsed) {
        if (page.magic == first.magic &&
            page.region == first.region &&
            normalizeBankName(page.name) == expectedName &&
            page.faction.equals(first.faction, ignoreCase = true) &&
            page.total == first.total
        ) {
            byNumber[page.number] = page
        }
    }
    val missing = (1..first.total).filter { it !in byNumber }
    return PendingBankScanSummary(
        magic = first.magic,
        region = first.region,
        name = first.name,
        faction = first.faction,
        scannedCount = byNumber.size,
        total = first.total,
        missingPageNumbers = missing
    )
}

internal fun processBankScanInput(
    currentRawPages: List<String>,
    raw: String,
    invalidMessage: String
): BankScanStepResult {
    val incoming = parseBankPage(raw) ?: return BankScanStepResult.Rejected(invalidMessage)
    val existingPages = TreeMap<Int, Pair<String, BankPage>>()
    for (existingRaw in currentRawPages) {
        val parsed = parseBankPage(existingRaw) ?: continue
        existingPages[parsed.number] = existingRaw to parsed
    }

    if (existingPages.isNotEmpty()) {
        val first = existingPages.values.first().second
        val sameScan = incoming.magic == first.magic &&
            incoming.region == first.region &&
            normalizeBankName(incoming.name) == normalizeBankName(first.name) &&
            incoming.faction.equals(first.faction, ignoreCase = true) &&
            incoming.total == first.total
        if (!sameScan) {
            return BankScanStepResult.Rejected(
                "Page doesn't match the active ${first.name} (${existingPages.size} of ${first.total}) scan. Cancel to start a new scan."
            )
        }
        val duplicate = existingPages[incoming.number]?.second
        if (duplicate != null) {
            return if (duplicate.tokens == incoming.tokens) {
                val missing = (1..incoming.total).filter { it !in existingPages }
                val progress = "${existingPages.size} of ${incoming.total} pages scanned."
                BankScanStepResult.Updated(
                    rawPages = existingPages.values.map { it.first },
                    scannedCount = existingPages.size,
                    totalPages = incoming.total,
                    feedbackMessage = "Page ${incoming.number} already scanned · $progress",
                    complete = null,
                    missingPageNumbers = missing
                )
            } else {
                BankScanStepResult.Rejected(
                    "Page ${incoming.number} doesn't match the active scan. Cancel to start a new scan."
                )
            }
        }
    }

    existingPages[incoming.number] = raw to incoming
    val orderedRaw = existingPages.values.map { it.first }
    val orderedParsed = existingPages.values.map { it.second }
    val missing = (1..incoming.total).filter { it !in existingPages }
    if (missing.isNotEmpty()) {
        return BankScanStepResult.Updated(
            rawPages = orderedRaw,
            scannedCount = orderedParsed.size,
            totalPages = incoming.total,
            feedbackMessage = "${orderedParsed.size} of ${incoming.total} pages scanned.",
            complete = null,
            missingPageNumbers = missing
        )
    }

    val decoded = decodeBankPages(orderedParsed) ?: return BankScanStepResult.Rejected(invalidMessage)
    return BankScanStepResult.Updated(
        rawPages = orderedRaw,
        scannedCount = orderedParsed.size,
        totalPages = incoming.total,
        feedbackMessage = null,
        complete = decoded,
        missingPageNumbers = emptyList()
    )
}

internal fun recognizedBankReagentIds(): Set<Int> {
    val inputs = MakeGoldEngine.craftSpecs().flatMap { it.reagents }.map { it.first }.toSet()
    val trackedTradeGoods = ForeverCatalog.trackedMarketItems
        .filter { it.category in setOf("Trade Goods", "Enchants") }
        .map { it.itemId }
    return inputs + trackedTradeGoods
}

internal fun formatBankUpdatedLabel(epochMs: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (epochMs <= 0L) return "Bank not imported yet"
    val diffMs = (nowMs - epochMs).coerceAtLeast(0L)
    val mins = diffMs / 60_000L
    val hours = mins / 60L
    val days = hours / 24L
    return when {
        mins < 1L -> "Bank updated just now"
        mins == 1L -> "Bank updated 1 minute ago"
        mins < 60L -> "Bank updated $mins minutes ago"
        hours == 1L -> "Bank updated 1 hour ago"
        hours < 24L -> "Bank updated $hours hours ago"
        days == 1L -> "Bank updated 1 day ago"
        days < 14L -> "Bank updated $days days ago"
        else -> {
            val weeks = days / 7L
            if (weeks == 1L) "Bank updated 1 week ago" else "Bank updated $weeks weeks ago"
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BankImport(
    character: ForeverCharacter,
    marked: Set<Int>,
    reagentIdsOverride: Set<Int>? = null,
    qrScannerOverride: (((String?) -> Unit) -> Unit)? = null,
    nowMs: Long = System.currentTimeMillis(),
    onLastImportedChanged: ((Long) -> Unit)? = null,
    onAdd: (Set<Int>) -> Unit
) {
    val context = LocalContext.current
    val prefs = context.getSharedPreferences("bank_scan_history", Context.MODE_PRIVATE)
    var last by remember(character.id) { mutableStateOf(prefs.getLong(character.id, 0L)) }
    var pendingPages by rememberSaveable(character.id, stateSaver = StringListSaver) {
        mutableStateOf(emptyList())
    }
    var feedback by rememberSaveable(character.id) { mutableStateOf("") }
    var requestedFor by rememberSaveable { mutableStateOf("") }
    var showImportOptions by rememberSaveable(character.id) { mutableStateOf(false) }
    val resolver = context.contentResolver
    val scope = rememberCoroutineScope()

    fun handleScannedRaw(raw: String, invalidMessage: String) {
        when (val step = processBankScanInput(pendingPages, raw, invalidMessage)) {
            is BankScanStepResult.Rejected -> {
                feedback = step.message
            }
            is BankScanStepResult.Updated -> {
                pendingPages = step.rawPages
                if (step.complete != null) {
                    showImportOptions = false
                } else {
                    feedback = step.feedbackMessage.orEmpty()
                    showImportOptions = true
                }
            }
        }
    }

    val photo = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null && requestedFor == character.id) scope.launch {
            val raw = withContext(Dispatchers.IO) {
                try { readBankPhoto(resolver, uri) } catch (_: Exception) { null }
            }
            if (raw != null) {
                handleScannedRaw(raw, "No Maru QR found. Include all four corners and the white border in the photo.")
            } else {
                feedback = "No Maru QR found. Include all four corners and the white border in the photo."
            }
        }
    }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        val raw = result.contents
        if (raw != null && requestedFor == character.id) {
            handleScannedRaw(raw, "Scan a Maru bank code from /marubank.")
        } else if (raw == null) {
            feedback = "Scan closed. Check camera permission if the camera did not open."
        }
    }

    fun launchQrScan() {
        showImportOptions = false
        requestedFor = character.id
        feedback = ""
        val override = qrScannerOverride
        if (override != null) {
            override { raw ->
                if (raw != null && requestedFor == character.id) {
                    handleScannedRaw(raw, "Scan a Maru bank code from /marubank.")
                } else if (raw == null) {
                    feedback = "Scan closed. Check camera permission if the camera did not open."
                }
            }
        } else {
            scanner.launch(
                ScanOptions().setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    .setCaptureActivity(BankCaptureActivity::class.java)
                    .setOrientationLocked(false)
                    .setPrompt("Center the whole /marubank square, including the white border")
                    .setBeepEnabled(false)
            )
        }
    }

    fun cancelActiveScan() {
        pendingPages = emptyList()
        showImportOptions = false
        feedback = "Scan cancelled · nothing saved."
    }

    val parsedPending = remember(pendingPages) { pendingPages.mapNotNull(::parseBankPage) }
    val decodedScan = remember(parsedPending) { decodeBankPages(parsedPending) }
    val partialSummary = remember(pendingPages, decodedScan) {
        if (decodedScan == null) summarizePendingBankPages(pendingPages) else null
    }

    if (showImportOptions) {
        val activePartial = partialSummary
        AlertDialog(
            onDismissRequest = { showImportOptions = false },
            title = {
                Text(if (activePartial != null) "Scan next page" else "Import bank")
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (activePartial != null) {
                        Text(
                            text = "${activePartial.scannedCount} of ${activePartial.total} pages scanned.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("bank_import_dialog_progress")
                        )
                        Text(
                            text = "Remaining page(s): ${activePartial.missingPageNumbers.joinToString(", ")}. Materials are saved only after all pages are scanned.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (feedback.isNotEmpty() && feedback != "${activePartial.scannedCount} of ${activePartial.total} pages scanned.") {
                            Text(
                                text = feedback,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("bank_import_dialog_feedback")
                            )
                        }
                    } else {
                        Text(
                            text = "Export your bags and bank in-game with /marubank, then scan the QR code.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("bank_import_scan_qr_button"),
                        onClick = ::launchQrScan
                    ) {
                        Text(if (activePartial != null) "Scan next page" else "Scan bank QR")
                    }
                    OutlinedButton(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("bank_import_photo_button"),
                        onClick = {
                            showImportOptions = false
                            requestedFor = character.id
                            feedback = ""
                            photo.launch("image/*")
                        }
                    ) { Text("Read QR from photo") }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(
                    onClick = {
                        if (activePartial != null) cancelActiveScan() else showImportOptions = false
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(if (activePartial != null) "bank_import_cancel_scan_button" else "bank_import_close_dialog_button")
                ) {
                    Text(if (activePartial != null) "Cancel scan" else "Cancel")
                }
            }
        )
    }

    val isCompactReturningState = last != 0L && partialSummary == null
    MaruCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(if (isCompactReturningState) "bank_import_compact_card" else "bank_import_full_card"),
        contentPadding = if (isCompactReturningState) {
            PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        } else {
            PaddingValues(horizontal = 14.dp, vertical = 10.dp)
        }
    ) {
        if (isCompactReturningState) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatBankUpdatedLabel(last, nowMs),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                            .testTag("bank_import_last_imported")
                    )
                    OutlinedButton(
                        modifier = Modifier
                            .heightIn(min = 40.dp)
                            .testTag("bank_import_open_button"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        onClick = { showImportOptions = true }
                    ) {
                        Text("Import")
                    }
                }
                if (feedback.isNotEmpty()) {
                    Text(
                        feedback,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("bank_import_feedback")
                    )
                    LaunchedEffect(feedback) { delay(6000); feedback = "" }
                }
            }
        } else {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.Center
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(start = 0.dp, top = 4.dp, end = 8.dp, bottom = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    if (partialSummary != null) {
                        Text(
                            text = "${partialSummary.scannedCount} of ${partialSummary.total} pages scanned.",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("bank_import_progress")
                        )
                        Text(
                            text = "Remaining page(s): ${partialSummary.missingPageNumbers.joinToString(", ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            "Export bags & bank with /marubank",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Scan your /marubank QR code to mark materials in My Materials.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (feedback.isNotEmpty() && partialSummary?.let { "${it.scannedCount} of ${it.total} pages scanned." } != feedback) {
                        Text(
                            feedback,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.testTag("bank_import_feedback")
                        )
                        LaunchedEffect(feedback) { delay(6000); feedback = "" }
                    }
                }
                if (partialSummary != null) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("bank_import_continue_button"),
                            onClick = { showImportOptions = true }
                        ) { Text("Scan next page") }
                        TextButton(
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("bank_import_card_cancel_button"),
                            onClick = ::cancelActiveScan
                        ) { Text("Cancel") }
                    }
                } else {
                    OutlinedButton(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("bank_import_open_button"),
                        onClick = { showImportOptions = true }
                    ) { Text("Import bank") }
                }
            }
        }
    }

    val decoded = decodedScan ?: return
    val same = normalizeBankName(character.name) == normalizeBankName(decoded.name) &&
        character.region.code == decoded.region &&
        character.faction.label.equals(decoded.faction, ignoreCase = true)
    val identity = "bank_source|${decoded.region}|${decoded.faction}|${normalizeBankName(decoded.name)}"
    val linkedCharacter = prefs.getString(identity, null)
    val automatic = linkedCharacter?.let { it == character.id } ?: same
    val reagents = reagentIdsOverride ?: remember(MakeGoldEngine.isTsvCatalogLoaded()) { recognizedBankReagentIds() }
    val recognized = decoded.ids.intersect(reagents)
    val additions = recognized - marked
    fun importDecoded(linkSource: Boolean) {
        val importEpochMs = System.currentTimeMillis()
        if (additions.isNotEmpty()) onAdd(additions)
        last = importEpochMs
        val edit = prefs.edit().putLong(character.id, last)
        if (linkSource) edit.putString(identity, character.id)
        edit.apply()
        onLastImportedChanged?.invoke(last)
        val parts = buildList {
            add(character.name)
            add("${recognized.size} recognized")
            add("${additions.size} new materials")
            if (decoded.total > 1) add("${decoded.total}/${decoded.total} pages")
        }
        feedback = parts.joinToString(" · ")
        pendingPages = emptyList()
        showImportOptions = false
    }
    if (automatic) {
        LaunchedEffect(pendingPages, character.id) { importDecoded(linkSource = false) }
        return
    }
    AlertDialog(
        onDismissRequest = ::cancelActiveScan,
        title = { Text("Link this bank to ${character.name}?") },
        text = {
            Text(
                "Bank: ${decoded.name} · ${decoded.region} · ${decoded.faction}\n" +
                    "Selected: ${character.name} · ${character.region.code} · ${character.faction.label}\n" +
                    "Import now and automatically use this bank's future scans for this character."
            )
        },
        confirmButton = {
            TextButton(onClick = { importDecoded(linkSource = true) }) { Text("Link and import") }
        },
        dismissButton = {
            TextButton(onClick = ::cancelActiveScan) { Text("Cancel") }
        }
    )
}
