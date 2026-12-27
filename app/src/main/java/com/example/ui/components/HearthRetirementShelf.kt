package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.EquipmentTenureNarration
import com.example.data.EquipmentTenureRecord
import com.example.domain.EquippedSlotItem
import com.example.domain.ItemRarity

/** One closed row in the Sketchbook. Nothing at all while [shelf] is empty. */
internal fun LazyListScope.retirementShelf(
    shelf: List<EquipmentTenureRecord>,
    isOpen: Boolean,
    maruLine: String?,
    /** The item as a Sketchbook page drew it, for its icon and quality. The records don't have either. */
    drawnItem: (EquipmentTenureRecord) -> EquippedSlotItem?,
    onToggle: () -> Unit
) {
    if (shelf.isEmpty()) return
    item(key = "retirement_shelf") { RetirementShelfEntry(shelf.size, isOpen, maruLine, onToggle) }
    if (isOpen) {
        items(shelf, key = { "retired_${it.key}" }) { record -> RetiredItemCard(record, drawnItem(record)) }
    }
}

@Composable
private fun RetirementShelfEntry(count: Int, isOpen: Boolean, maruLine: String?, onToggle: () -> Unit) {
    val palette = rememberHearthChroniclePalette()
    Surface(
        onClick = onToggle,
        shape = RoundedCornerShape(ChronicleCardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = ChronicleEntryCardAlpha),
        border = BorderStroke(1.dp, palette.lockedCardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .semantics { stateDescription = if (isOpen) "Expanded" else "Collapsed" }
            .testTag("sketchbook_retirement_shelf")
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = "Retirement shelf",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Gear Maru saw for a good while, since replaced",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (isOpen && maruLine != null) {
                    Text(
                        text = maruLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .padding(top = 3.dp)
                            .testTag("sketchbook_retirement_shelf_line")
                    )
                }
            }
            HearthChronicleBadgeChip(
                text = "$count",
                tint = palette.accentText,
                containerColor = palette.pillContainer,
                borderColor = palette.pillBorder,
                tabular = true
            )
            Icon(
                imageVector = if (isOpen) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = palette.accentText,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun RetiredItemCard(record: EquipmentTenureRecord, drawn: EquippedSlotItem?) {
    HearthChronicleMilestoneCard(
        title = record.itemName,
        statusLabel = "",
        isUnlocked = true,
        primaryMeta = EquipmentTenureNarration.span(record),
        description = EquipmentTenureNarration.replacement(record),
        footerMeta = EquipmentTenureNarration.dates(record),
        leadingContent = {
            // Silent for TalkBack: the name is right next to it, and an unknown quality shouldn't be read as common.
            Box(Modifier.clearAndSetSemantics {}) {
                HearthItemIcon(
                    slot = record.lastSlot,
                    rarity = drawn?.rarity ?: ItemRarity.COMMON,
                    itemName = record.itemName,
                    itemId = record.itemId,
                    iconName = drawn?.iconName
                )
            }
        },
        modifier = Modifier.testTag("sketchbook_retired_${record.itemId}")
    )
}
