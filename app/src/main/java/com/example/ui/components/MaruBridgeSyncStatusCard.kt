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
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.SyncProblem
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.MaruBridgeLinkMetadata
import com.example.domain.formatRelativeAge
import com.example.ui.theme.maruColors

/**
 * Compact status and control card for persistent zero-click `MaruBridge.lua` auto-sync.
 * Displays the linked file name, relative sync age, and accessible "Sync now" / "Change file"
 * controls without cluttering the surrounding list.
 */
@Composable
fun MaruBridgeSyncStatusCard(
    link: MaruBridgeLinkMetadata,
    isSyncing: Boolean,
    onSyncNow: () -> Unit,
    onChangeFile: () -> Unit,
    modifier: Modifier = Modifier,
    nowMs: Long = System.currentTimeMillis(),
    testTagPrefix: String = "marubridge"
) {
    val needsReselect = link.needsReselection
    val statusText = when {
        isSyncing -> "${link.displayName} · Syncing…"
        needsReselect -> "${link.displayName} · Re-select file to resume auto-sync"
        link.lastSyncedAtEpochMs != null ->
            "${link.displayName} · Auto-synced ${formatRelativeAge(link.lastSyncedAtEpochMs, nowMs)}"
        else -> "${link.displayName} · Linked for auto-sync"
    }
    val statusIcon = if (needsReselect) Icons.Rounded.SyncProblem else Icons.Rounded.CloudDone
    val statusTint = if (needsReselect) MaterialTheme.maruColors.volatilityAmber else MaterialTheme.maruColors.dealGreen
    val statusDesc = if (needsReselect) {
        "Linked MaruBridge file needs re-selection"
    } else {
        "Linked MaruBridge file auto-sync active"
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
        border = BorderStroke(
            width = 1.dp,
            color = if (needsReselect) {
                MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.6f)
            } else {
                MaterialTheme.maruColors.cardBorder
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("${testTagPrefix}_sync_status_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isSyncing) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Icon(
                        imageVector = statusIcon,
                        contentDescription = statusDesc,
                        tint = statusTint,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("${testTagPrefix}_sync_status_text")
                )
            }
            val radarSummaryText = link.lastRadarSummary?.takeIf { link.lastRadarAlertCount > 0 && it.isNotBlank() }
            if (radarSummaryText != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Radar,
                        contentDescription = "Market Radar alerts after sync",
                        tint = MaterialTheme.maruColors.dealGreen,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = radarSummaryText,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.maruColors.dealGreen,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("${testTagPrefix}_radar_summary_text")
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onSyncNow,
                    enabled = !isSyncing,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("${testTagPrefix}_sync_now_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sync now")
                }
                TextButton(
                    onClick = onChangeFile,
                    enabled = !isSyncing,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("${testTagPrefix}_change_file_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Change file")
                }
            }
        }
    }
}
