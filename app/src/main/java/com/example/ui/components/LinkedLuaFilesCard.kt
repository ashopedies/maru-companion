package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.LinkedLuaFile
import com.example.domain.DataFreshnessPolicy
import com.example.domain.DataFreshnessTier
import com.example.domain.FreshnessSource
import com.example.domain.formatRelativeAge
import com.example.ui.theme.maruColors
import com.example.ui.theme.maruTabularFontFamily

/**
 * Multi-file SavedVariables `.lua` sync card supporting Syndicator, TrainerSpells, and
 * Journalator_Statistics in one device-local list with manual "Sync all now", per-file status,
 * detected addon tags, and removal.
 */
@Composable
fun LinkedLuaFilesCard(
    linkedFiles: List<LinkedLuaFile>,
    isSyncing: Boolean,
    lastSyncSummary: String?,
    onLinkFiles: () -> Unit,
    onSyncAllNow: () -> Unit,
    onRemoveFile: (String) -> Unit,
    modifier: Modifier = Modifier,
    nowMs: Long = System.currentTimeMillis(),
    testTagPrefix: String = "linked_lua",
    relinkHints: List<com.example.data.LinkedLuaRelinkHint> = emptyList(),
    sourceModifiedMsByUri: Map<String, Long> = emptyMap()
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("${testTagPrefix}_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Link Syndicator.lua, TrainerSpells.lua, Journalator_Statistics.lua, or Attune.lua once, then tap Sync all now whenever you want fresh data. If they live under Google Drive → My Computer, Star them once in Drive so Android's picker shows them.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("${testTagPrefix}_helper_note")
            )

            if (relinkHints.isNotEmpty()) {
                val names = relinkHints.map { it.displayName }.distinct().take(4)
                val extra = (relinkHints.size - names.size).coerceAtLeast(0)
                val listText = names.joinToString(", ") + if (extra > 0) " (+$extra more)" else ""
                Text(
                    text = "Imported snapshots were restored, but ${relinkHints.size} source file${if (relinkHints.size == 1) "" else "s"} need${if (relinkHints.size == 1) "s" else ""} reconnecting on this phone: $listText. Your restored data stays intact.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.maruColors.volatilityAmber,
                    modifier = Modifier.testTag("${testTagPrefix}_relink_banner")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onLinkFiles,
                    enabled = !isSyncing,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("${testTagPrefix}_pick_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "+ Link .lua files",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val anyFileModified = linkedFiles.any { file ->
                    val currentMod = sourceModifiedMsByUri[file.uriString]
                    val syncedMod = file.lastSyncedSourceModifiedMs
                    currentMod != null && syncedMod != null && currentMod > syncedMod
                }
                val anyFileFailed = linkedFiles.any { !it.lastError.isNullOrBlank() }
                val oldestSyncedMs = linkedFiles.mapNotNull { it.lastSyncedAtMs }.minOrNull()
                val anyUnsynced = linkedFiles.any { it.lastSyncedAtMs == null }
                val luaEval = DataFreshnessPolicy.evaluate(
                    source = FreshnessSource.LINKED_SAVED_VARIABLES,
                    nowMs = nowMs,
                    lastSyncedAtMs = if (anyUnsynced && !anyFileFailed) null else oldestSyncedMs,
                    dataObservedAtMs = if (anyUnsynced && !anyFileFailed) null else oldestSyncedMs,
                    isScanning = isSyncing,
                    lastAttemptFailed = anyFileFailed,
                    isSourceFileModified = anyFileModified,
                    scanNoun = "sync"
                )
                val syncAllLabel = when {
                    isSyncing -> "Syncing…"
                    anyFileFailed -> "Retry sync"
                    anyFileModified -> "Updated · Sync all"
                    luaEval.tier == DataFreshnessTier.FRESH -> "✓ Synced ${luaEval.relativeAgeLabel}"
                    luaEval.tier == DataFreshnessTier.NEVER_SCANNED -> "Sync all now"
                    else -> "Sync all · ${luaEval.relativeAgeLabel ?: "now"}"
                }
                MaruFreshnessScanButton(
                    evaluation = luaEval,
                    labelOverride = syncAllLabel,
                    showSecondaryInline = false,
                    enabled = linkedFiles.isNotEmpty() && !isSyncing,
                    onClick = onSyncAllNow,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("${testTagPrefix}_sync_all_button")
                )
            }

            if (!lastSyncSummary.isNullOrBlank()) {
                val hasWarning = linkedFiles.any { !it.lastError.isNullOrBlank() }
                Text(
                    text = lastSyncSummary,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (hasWarning) {
                        MaterialTheme.maruColors.volatilityAmber
                    } else {
                        MaterialTheme.maruColors.dealGreen
                    },
                    modifier = Modifier.testTag("${testTagPrefix}_summary_text")
                )
            }

            if (linkedFiles.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.7f))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    linkedFiles.forEachIndexed { idx, file ->
                        val hasError = !file.lastError.isNullOrBlank()
                        val titleLine = if (!file.detectedKind.isNullOrBlank()) {
                            "${file.displayName} · ${file.detectedKind}"
                        } else {
                            file.displayName
                        }
                        val fileCurrentMod = sourceModifiedMsByUri[file.uriString]
                        val fileModifiedSinceSync = fileCurrentMod != null &&
                            file.lastSyncedSourceModifiedMs != null &&
                            fileCurrentMod > file.lastSyncedSourceModifiedMs
                        val statusLine = when {
                            isSyncing -> "Syncing…"
                            hasError -> file.lastError!!
                            fileModifiedSinceSync -> {
                                val syncedPart = file.lastSyncedAtMs?.let {
                                    "Last synced ${formatRelativeAge(it, nowMs)}"
                                } ?: "Never synced"
                                "File updated on disk · $syncedPart"
                            }
                            file.lastSyncedAtMs != null -> {
                                val syncedPart = "Synced ${formatRelativeAge(file.lastSyncedAtMs, nowMs)}"
                                val note = file.syncNote?.trim()?.takeIf { it.isNotEmpty() }
                                if (note != null) "$syncedPart · $note" else syncedPart
                            }
                            else -> "Linked · tap Sync all now"
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (hasError) {
                                    MaterialTheme.maruColors.alertRed.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.maruColors.cardBorder
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("${testTagPrefix}_row_$idx")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (hasError) Icons.Rounded.SyncProblem else Icons.Rounded.Description,
                                    contentDescription = if (hasError) "Sync warning" else "Linked Lua file",
                                    tint = when {
                                        hasError -> MaterialTheme.maruColors.alertRed
                                        !file.detectedKind.isNullOrBlank() -> MaterialTheme.maruColors.dealGreen
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = titleLine,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("${testTagPrefix}_row_title_$idx")
                                    )
                                    Text(
                                        text = statusLine,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                                        fontWeight = if (hasError) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (hasError) {
                                            MaterialTheme.maruColors.alertRed
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("${testTagPrefix}_row_status_$idx")
                                    )
                                }
                                IconButton(
                                    onClick = { onRemoveFile(file.uriString) },
                                    enabled = !isSyncing,
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("${testTagPrefix}_remove_$idx")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Remove ${file.displayName}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
