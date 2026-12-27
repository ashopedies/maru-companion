package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.GuildChronicleDisplayEntry
import com.example.data.GuildMemberHistory
import com.example.data.HearthCompanion
import com.example.ui.theme.maruColors

/** "In Maru's ledger": what the Chronicle holds on this guildmate. */
@Composable
internal fun GuildmateLedgerCard(history: GuildMemberHistory) {
    val firstNoted = listOfNotNull(
        HearthCompanion.formatHearthShortDate(history.member.firstSeenEpochMs).ifBlank { null }?.let { "First noted $it" },
        // Kept apart from the date: the level can have been recorded later than the first sighting.
        history.member.firstSeenLevel?.let { "First level on record: $it" }
    ).joinToString(" · ").ifBlank { "Noted, date unknown" }
    val gains = listOfNotNull(
        history.levelsSeen?.let { (from, to) -> "Lv $from → $to" }
    ) + history.skillsSeen.map { "${it.profession} ${it.from} → ${it.to}" }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("guildmate_sheet_ledger")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "In Maru's ledger",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = firstNoted,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("guildmate_ledger_first_noted")
            )
            if (history.isBackOnRoster) {
                val date = HearthCompanion.formatHearthShortDate(history.member.lastJoinedEpochMs ?: 0L)
                Text(
                    text = if (date.isBlank()) "Back on the roster" else "Back on the roster, noted $date",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("guildmate_ledger_rejoined")
                )
            }
            Text(
                text = when {
                    gains.isEmpty() -> "No gains noted ${if (history.isBackOnRoster) "since the return" else "yet"}"
                    history.isBackOnRoster -> "Seen since the return: ${gains.joinToString(" · ")}"
                    else -> "Seen so far: ${gains.joinToString(" · ")}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("guildmate_ledger_gains")
            )
            if (history.entries.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.maruColors.cardBorder)
                history.entries.forEach { LedgerEntry(it) }
            }
        }
    }
}

@Composable
private fun LedgerEntry(entry: GuildChronicleDisplayEntry) {
    // The date is when Maru noticed, which isn't always when it happened.
    val date = HearthCompanion.formatHearthShortDate(entry.observedAtEpochMs).ifBlank { null }?.let { "Noted $it" }
    Column(Modifier.testTag("guildmate_ledger_entry_${entry.id}")) {
        Text(
            text = entry.title,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        val meta = listOfNotNull(date, entry.evidenceCaption).joinToString(" · ")
        if (meta.isNotEmpty()) {
            Text(text = meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.maruColors.mutedText)
        }
    }
}
