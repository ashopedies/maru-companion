package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsPropertyKey
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.data.AttuneDefinitionPackage
import com.example.data.AttuneSnapshot
import com.example.data.CharacterHearthBaseline
import com.example.data.CharacterStoryChapter
import com.example.data.CharacterStoryEntry
import com.example.data.CharacterStoryMomentKind
import com.example.data.CharacterStoryResolver
import com.example.data.EquipmentTenureRecord
import com.example.data.HearthCompanion
import com.example.data.HearthKeepsakeCategory
import com.example.data.HearthKeepsakeEvalContext
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeOwnershipScope
import com.example.data.HearthKeepsakeRecord
import com.example.data.NonMilestoneUtilityItems
import com.example.data.PersonalJourneyResolver
import com.example.data.SavedArmoryProfileRecord
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterStats
import com.example.domain.ForeverCharacter
import com.example.domain.ItemDisplayResolver
import com.example.domain.ItemRarity
import com.example.domain.MarketItemSnapshot
import com.example.domain.WowIconResolver
import com.example.domain.computeRawStatDeltaLines
import com.example.domain.formatGoldCompact
import com.example.domain.formatRelativeAge
import com.example.ui.theme.maruTabularFontFamily
import com.example.ui.theme.maruColors

private const val SKETCHBOOK_INDEX_PAGE_SIZE = 40
private const val STORY_ENTRIES_PAGE_SIZE = 24
private val REDUNDANT_STORY_DATE_SUFFIX = Regex("""\s+(?:on|as of|by)\s+[A-Z][a-z]{2}\s+\d{1,2},\s+\d{4}\.$""")

internal enum class SketchbookTab {
    STORY,
    PAGES,
    KEEPSAKES
}

private fun HearthKeepsakeKind.levelMilestoneThresholdOrNull(): Int? = when (this) {
    HearthKeepsakeKind.LEVEL_10_SIGNPOST -> 10
    HearthKeepsakeKind.LEVEL_20_SATCHEL -> 20
    HearthKeepsakeKind.LEVEL_30_LANTERN -> 30
    HearthKeepsakeKind.LEVEL_40_BRIDLE -> 40
    HearthKeepsakeKind.LEVEL_50_ASTROLABE -> 50
    HearthKeepsakeKind.LEVEL_55_PENNANT -> 55
    HearthKeepsakeKind.LEVEL_60_CREST -> 60
    else -> null
}

/**
 * Deterministically picks one representative [HearthKeepsakeRecord] per [HearthKeepsakeKind]
 * without overwriting the active character's record (avoiding `associateBy`'s last-wins bug).
 *
 * - When [filterByActiveHero] is true and [activeCharacterId] is present, only records strictly
 *   owned by that character are included (unknown/blank ownership is never attributed to a hero).
 * - In combined mode, the active character's record wins whenever present; otherwise confirmed
 *   observations beat baseline sightings, then earliest recorded timestamp, then record id.
 */
internal fun selectRepresentativeKeepsakesByKind(
    keepsakes: List<HearthKeepsakeRecord>,
    activeCharacterId: String?,
    filterByActiveHero: Boolean
): Map<HearthKeepsakeKind, HearthKeepsakeRecord> {
    val filtered = if (filterByActiveHero && activeCharacterId != null) {
        keepsakes.filter { it.characterId == activeCharacterId }
    } else {
        keepsakes
    }
    val ordered = filtered.sortedWith(
        compareByDescending<HearthKeepsakeRecord> {
            activeCharacterId != null && it.characterId == activeCharacterId
        }.thenByDescending { !it.isBaselineSighting }
            .thenBy { it.earnedAtEpochMs }
            .thenBy { it.id }
    )
    val selected = LinkedHashMap<HearthKeepsakeKind, HearthKeepsakeRecord>()
    for (record in ordered) {
        if (record.kind !in selected) {
            selected[record.kind] = record
        }
    }
    return selected
}

/**
 * Returns the Sketchbook memories visible in the UI and counts: deduplicated by id, excluding
 * temporary utility swaps ([NonMilestoneUtilityItems]) without deleting stored records, scoped
 * to the active character when requested, and sorted newest-first.
 */
internal fun visibleSketchbookMemories(
    memories: List<SketchbookMemoryRecord>,
    activeCharacterId: String?,
    filterByActiveHero: Boolean
): List<SketchbookMemoryRecord> {
    val deduplicated = memories
        .distinctBy { it.id }
        .filterNot { NonMilestoneUtilityItems.isUtilitySwap(it) }
    val scoped = if (filterByActiveHero && activeCharacterId != null) {
        deduplicated.filter { it.characterId == activeCharacterId }
    } else {
        deduplicated
    }
    return scoped.sortedWith(
        compareByDescending<SketchbookMemoryRecord> { it.observedAtEpochMs }
            .thenBy { it.id }
    )
}

/**
 * Returns the exact unlocked keepsakes displayed in the Sketchbook Keepsakes tab and counted
 * on buttons/tabs: character-owned representative keepsakes plus account-shared Hearth keepsakes
 * when filtering by the active character.
 */
internal fun displayedUnlockedKeepsakesByKind(
    keepsakes: List<HearthKeepsakeRecord>,
    activeCharacterId: String?,
    filterByActiveHero: Boolean
): Map<HearthKeepsakeKind, HearthKeepsakeRecord> {
    val selected = LinkedHashMap(
        selectRepresentativeKeepsakesByKind(
            keepsakes = keepsakes,
            activeCharacterId = activeCharacterId,
            filterByActiveHero = filterByActiveHero
        )
    )
    if (filterByActiveHero && activeCharacterId != null) {
        keepsakes
            .asSequence()
            .filter {
                it.isSharedHearthOwner &&
                    it.kind.ownershipScope == HearthKeepsakeOwnershipScope.ACCOUNT_SHARED
            }
            .sortedWith(
                compareByDescending<HearthKeepsakeRecord> { !it.isBaselineSighting }
                    .thenBy { it.earnedAtEpochMs }
                    .thenBy { it.id }
            )
            .forEach { rec ->
                if (rec.kind !in selected) {
                    selected[rec.kind] = rec
                }
            }
    }
    return selected
}

/**
 * Formats natural, non-repetitive keepsake copy grounded strictly in stored fields.
 * Never fabricates an earned date for baseline observations.
 */
internal fun formatKeepsakeStoryText(
    keepsake: HearthKeepsakeRecord,
    includeCharacterName: Boolean
): String {
    val threshold = keepsake.kind.levelMilestoneThresholdOrNull()
    val heroName = keepsake.characterName.trim().ifBlank { "this character" }
    if (threshold != null) {
        return if (keepsake.isBaselineSighting) {
            val observedLevel = keepsake.observedValue
            when {
                observedLevel != null && includeCharacterName ->
                    "Already achieved when Maru met $heroName at level $observedLevel."
                observedLevel != null ->
                    "Already achieved when Maru first saw you at level $observedLevel."
                includeCharacterName ->
                    "Already achieved when Maru first met $heroName."
                else ->
                    "Already achieved when Maru first met you."
            }
        } else {
            if (includeCharacterName) {
                "Maru was there when $heroName reached level $threshold."
            } else {
                "Maru was there for level $threshold."
            }
        }
    }
    val cleaned = keepsake.story.trim().replace(REDUNDANT_STORY_DATE_SUFFIX, ".")
    return cleaned.ifBlank { keepsake.kind.unlockRequirement }
}

private fun formatKeepsakeDateLabel(keepsake: HearthKeepsakeRecord): String {
    val formattedDate = HearthCompanion.formatHearthDate(keepsake.earnedAtEpochMs)
    return if (keepsake.isBaselineSighting) "Recorded $formattedDate" else formattedDate
}

@Composable
fun HearthKeepsakeStoryDialog(
    keepsake: HearthKeepsakeRecord,
    allMatchingKind: List<HearthKeepsakeRecord>,
    onDismiss: () -> Unit,
    onOpenSketchbook: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val resolvedAsset = remember(context, keepsake.kind) {
        resolveSketchbookKeepsakeAsset(context, keepsake.kind)
    }
    val hasIllustratedArt = resolvedAsset is SketchbookKeepsakeAsset.StandaloneIllustration ||
        resolvedAsset is SketchbookKeepsakeAsset.CroppedOverlay
    val dialogArtworkSize = if (resolvedAsset is SketchbookKeepsakeAsset.StandaloneIllustration) 104.dp else 88.dp
    val others = remember(keepsake, allMatchingKind) {
        allMatchingKind
            .filterNot { it.id == keepsake.id }
            .sortedWith(
                compareByDescending<HearthKeepsakeRecord> { !it.isBaselineSighting }
                    .thenBy { it.earnedAtEpochMs }
                    .thenBy { it.id }
            )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!hasIllustratedArt) {
                    SketchbookKeepsakeThumbnail(
                        kind = keepsake.kind,
                        isUnlocked = true,
                        artworkTestTag = "hearth_keepsake_dialog_fallback",
                        modifier = Modifier.size(40.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = keepsake.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = when {
                            keepsake.isSharedHearthOwner -> "Shared Hearth milestone"
                            keepsake.isBaselineSighting -> "Already achieved when first met"
                            else -> "Observed milestone"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (hasIllustratedArt) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        SketchbookKeepsakeThumbnail(
                            kind = keepsake.kind,
                            isUnlocked = true,
                            cornerRadius = 14.dp,
                            artworkTestTag = "hearth_keepsake_dialog_artwork",
                            modifier = Modifier.size(dialogArtworkSize)
                        )
                    }
                }
                Text(
                    text = formatKeepsakeStoryText(keepsake, includeCharacterName = true),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("hearth_keepsake_dialog_story")
                )
                Text(
                    text = "${keepsake.characterName.ifBlank { "Unknown character" }} · ${formatKeepsakeDateLabel(keepsake)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Resting place · ${keepsake.kind.placementLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.maruColors.mutedText,
                    modifier = Modifier.testTag("hearth_keepsake_dialog_placement")
                )
                if (others.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                    Text(
                        text = "Also earned by",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    others.forEach { extra ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = formatKeepsakeStoryText(extra, includeCharacterName = true),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.testTag("hearth_keepsake_dialog_other_${extra.id}")
                            )
                            Text(
                                text = "${extra.characterName.ifBlank { "Unknown character" }} · ${formatKeepsakeDateLabel(extra)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.maruColors.mutedText
                            )
                        }
                    }
                }
            }
        },
        dismissButton = onOpenSketchbook?.let { openBook ->
            {
                TextButton(
                    onClick = openBook,
                    modifier = Modifier.testTag("hearth_keepsake_dialog_open_sketchbook")
                ) {
                    Text("Open Sketchbook")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("hearth_keepsake_dialog_close")
            ) {
                Text("Close")
            }
        }
    )
}

internal fun keepsakeUnlockTriggerLabel(keepsake: HearthKeepsakeRecord): String {
    val prefix = if (keepsake.isBaselineSighting) "Already earned" else "Unlocked"
    return when (keepsake.kind.category) {
        HearthKeepsakeCategory.LEVEL_MILESTONES -> when (keepsake.kind) {
            HearthKeepsakeKind.LEVEL_10_SIGNPOST -> "$prefix · Reached Level 10"
            HearthKeepsakeKind.LEVEL_20_SATCHEL -> "$prefix · Reached Level 20"
            HearthKeepsakeKind.LEVEL_30_LANTERN -> "$prefix · Reached Level 30"
            HearthKeepsakeKind.LEVEL_40_BRIDLE -> "$prefix · Reached Level 40 (Mount)"
            HearthKeepsakeKind.LEVEL_50_ASTROLABE -> "$prefix · Reached Level 50"
            HearthKeepsakeKind.LEVEL_55_PENNANT -> "$prefix · Reached Level 55"
            HearthKeepsakeKind.LEVEL_60_CREST -> "$prefix · Reached Level 60"
            else -> "$prefix · ${keepsake.kind.unlockRequirement}"
        }
        HearthKeepsakeCategory.PROFESSION_MASTERY -> when (keepsake.kind) {
            HearthKeepsakeKind.PROF_SKILL_150 -> {
                val prof = keepsake.professionName ?: "Profession"
                val skill = keepsake.observedValue ?: 150
                "$prefix · $prof $skill/300 (150+ tier)"
            }
            HearthKeepsakeKind.PROF_SKILL_225 -> {
                val prof = keepsake.professionName ?: "Profession"
                val skill = keepsake.observedValue ?: 225
                "$prefix · $prof $skill/300 (225+ tier)"
            }
            HearthKeepsakeKind.PROF_DUAL_300 ->
                "$prefix · 2 primary professions at 300/300"
            HearthKeepsakeKind.RECIPE_COLLECTOR_10 -> {
                val count = keepsake.observedValue ?: 10
                "$prefix · $count learned recipes"
            }
            HearthKeepsakeKind.CRAFT_TRACKER_FIRST ->
                "$prefix · Profitable craft verdict logged"
            else -> {
                val prof = keepsake.professionName ?: keepsake.kind.professionCanonicalName ?: "Profession"
                val skill = keepsake.observedValue ?: 300
                "$prefix · $prof $skill/300 mastery"
            }
        }
        HearthKeepsakeCategory.EPIC_GEAR ->
            "$prefix · First Epic equipped"
        HearthKeepsakeCategory.ECONOMY_AH -> when (keepsake.kind) {
            HearthKeepsakeKind.FIRST_VERIFIED_AH_DEAL -> "$prefix · Verified AH deal spotted"
            HearthKeepsakeKind.COFFERS_100G -> "$prefix · Reached 100g coffers"
            HearthKeepsakeKind.COFFERS_500G -> "$prefix · Reached 500g coffers"
            HearthKeepsakeKind.COFFERS_1000G -> "$prefix · Reached 1,000g coffers"
            HearthKeepsakeKind.SUFFIX_SCAVENGER -> "$prefix · Legacy suffix price matched"
            else -> "$prefix · ${keepsake.kind.unlockRequirement}"
        }
        HearthKeepsakeCategory.HABITS_SYNCS -> when (keepsake.kind) {
            HearthKeepsakeKind.FIRST_LUA_IMPORT -> "$prefix · SavedVariables Lua imported"
            HearthKeepsakeKind.FULL_KIT_FRESH -> "$prefix · All 4 sources fresh (<24h)"
            HearthKeepsakeKind.HEARTH_STREAK_7D -> {
                val days = keepsake.observedValue ?: 7
                "$prefix · $days-day Hearth streak"
            }
            else -> "$prefix · ${keepsake.kind.unlockRequirement}"
        }
    }
}

/**
 * Concise secondary metadata line shown on already earned keepsake cards without repeating
 * "Unlocked" or duplicating level milestone story copy.
 */
internal fun keepsakeEarnedMetaLine(keepsake: HearthKeepsakeRecord): String? {
    if (keepsake.kind.category == HearthKeepsakeCategory.LEVEL_MILESTONES) {
        return null
    }
    if (keepsake.isBaselineSighting) {
        return null
    }
    return when (keepsake.kind.category) {
        HearthKeepsakeCategory.LEVEL_MILESTONES -> null
        HearthKeepsakeCategory.PROFESSION_MASTERY -> when (keepsake.kind) {
            HearthKeepsakeKind.PROF_SKILL_150,
            HearthKeepsakeKind.PROF_SKILL_225 -> {
                val prof = keepsake.professionName ?: "Profession"
                val skill = keepsake.observedValue
                if (skill != null) "$prof $skill/300" else null
            }
            HearthKeepsakeKind.PROF_DUAL_300 -> "2 primary professions at 300"
            HearthKeepsakeKind.RECIPE_COLLECTOR_10 ->
                keepsake.observedValue?.let { "$it learned recipes" }
            HearthKeepsakeKind.CRAFT_TRACKER_FIRST -> null
            else -> {
                val prof = keepsake.professionName ?: keepsake.kind.professionCanonicalName ?: return null
                val skill = keepsake.observedValue ?: 300
                "$prof $skill/300"
            }
        }
        HearthKeepsakeCategory.EPIC_GEAR -> null
        HearthKeepsakeCategory.ECONOMY_AH -> null
        HearthKeepsakeCategory.HABITS_SYNCS -> when (keepsake.kind) {
            HearthKeepsakeKind.HEARTH_STREAK_7D ->
                keepsake.observedValue?.let { "$it-day streak" }
            else -> null
        }
    }
}

internal data class SketchbookMemoryPresentation(
    val headline: String?,
    val subtitle: String?,
    val progressionText: String?,
    val gearOutgoingName: String?,
    val gearIncomingName: String?,
    val gearOutgoingRarity: ItemRarity?,
    val gearIncomingRarity: ItemRarity?,
    val showGearDelta: Boolean
)

/**
 * Normalizes Sketchbook memory text at the presentation layer so Single Page and All Pages
 * stay concise, avoid duplicate profession/level lines, and keep historical scoring warnings
 * inside the detailed comparison sheet.
 */
internal fun formatSketchbookMemoryPresentation(
    mem: SketchbookMemoryRecord,
    marketItems: Map<Int, MarketItemSnapshot>
): SketchbookMemoryPresentation = when (mem.kind) {
    SketchbookMemoryKind.GEAR_CHANGE -> {
        val inc = mem.incomingItem
        val out = mem.outgoingItem?.takeIf { it.itemId > 0 || it.name.trim().isNotEmpty() }
        val outgoingName = out?.let { ItemDisplayResolver.displayName(it, marketItems).ifBlank { it.name.trim() } }
            ?.takeIf { it.isNotBlank() }
        val incomingName = inc?.let { ItemDisplayResolver.displayName(it, marketItems).ifBlank { it.name.trim() } }
            ?.takeIf { it.isNotBlank() }
        val headline = inc?.let {
            CharacterStoryResolver.naturalGearChangeHeadlineForSlot(it.slot, hasOutgoing = outgoingName != null)
        } ?: mem.headline.trim().ifBlank { "A change of equipment" }
        val cleanSubtitle = if (inc != null) {
            null
        } else {
            mem.caption.trim()
                .takeIf { it.isNotBlank() && !it.contains("score unavailable", ignoreCase = true) }
        }
        SketchbookMemoryPresentation(
            headline = headline,
            subtitle = cleanSubtitle,
            progressionText = null,
            gearOutgoingName = outgoingName,
            gearIncomingName = incomingName,
            gearOutgoingRarity = out?.rarity,
            gearIncomingRarity = inc?.rarity,
            showGearDelta = mem.scoreDeltaPoints != null
        )
    }
    SketchbookMemoryKind.PROFESSION_MILESTONE,
    SketchbookMemoryKind.PROFESSION_GAIN -> {
        val prof = mem.professionName?.trim()?.takeIf { it.isNotBlank() } ?: "Profession"
        val isMastery = (mem.newSkill ?: 0) >= 300
        val range = when {
            mem.oldSkill != null && mem.newSkill != null -> "${mem.oldSkill} → ${mem.newSkill}"
            mem.newSkill != null -> "${mem.newSkill}"
            else -> null
        }
        val progression = when {
            range != null && mem.isMilestoneCrossing && !isMastery -> "$prof $range · Milestone"
            range != null -> "$prof $range"
            else -> prof
        }
        val headline = when {
            isMastery -> "Mastered $prof"
            mem.isMilestoneCrossing -> "$prof milestone"
            else -> null
        }
        SketchbookMemoryPresentation(
            headline = headline,
            subtitle = null,
            progressionText = if (headline != null && range != null) {
                range
            } else {
                progression
            },
            gearOutgoingName = null,
            gearIncomingName = null,
            gearOutgoingRarity = null,
            gearIncomingRarity = null,
            showGearDelta = false
        )
    }
    SketchbookMemoryKind.LEVEL_UP -> {
        val heading = mem.newLevel?.let { "Reached level $it" } ?: mem.headline.trim().ifBlank { "Level up" }
        val range = if (mem.oldLevel != null && mem.newLevel != null) {
            "Level ${mem.oldLevel} → ${mem.newLevel}"
        } else {
            mem.caption.trim().takeIf { it.isNotBlank() && !it.equals(heading, ignoreCase = true) }
        }
        SketchbookMemoryPresentation(
            headline = heading,
            subtitle = null,
            progressionText = range,
            gearOutgoingName = null,
            gearIncomingName = null,
            gearOutgoingRarity = null,
            gearIncomingRarity = null,
            showGearDelta = false
        )
    }
    SketchbookMemoryKind.BANK_INSIGHT,
    SketchbookMemoryKind.FRIEND_PAIRED -> SketchbookMemoryPresentation(
        headline = mem.headline.trim().ifBlank { null },
        subtitle = mem.caption.trim().ifBlank { null },
        progressionText = null,
        gearOutgoingName = null,
        gearIncomingName = null,
        gearOutgoingRarity = null,
        gearIncomingRarity = null,
        showGearDelta = false
    )
}

internal val ChronicleSheetHorizontalPadding = 20.dp
internal val ChronicleSheetTopPadding = 6.dp
internal val ChronicleSheetSectionSpacing = 10.dp
internal val ChronicleSheetBottomPadding = 16.dp
internal val ChronicleHeaderMinHeight = 48.dp
internal val ChronicleSnapshotCornerRadius = 16.dp
internal val ChronicleCardCornerRadius = 14.dp
internal val ChronicleBadgeCornerRadius = 8.dp
internal val ChronicleBadgeBorderWidth = 1.dp
internal const val ChronicleUnlockedCardAlpha = 0.44f
internal const val ChronicleEntryCardAlpha = 0.36f
internal const val ChronicleLockedCardAlpha = 0.22f

/**
 * Test-only semantics keys verifying that Campfire's Sketchbook and Guild's Ledger
 * share the exact same Chronicle book token system, badge chip primitive, and trigger styling.
 */
internal object HearthChronicleSemantics {
    val bookChrome = SemanticsPropertyKey<String>("hearthChronicleBookChrome")
    val triggerStyle = SemanticsPropertyKey<String>("hearthChronicleTriggerStyle")
    val badgeStyle = SemanticsPropertyKey<String>("hearthChronicleBadgeStyle")
}

@Immutable
internal data class HearthChroniclePalette(
    val accent: Color,
    val accentText: Color,
    val iconBadgeContainer: Color,
    val iconBadgeBorder: Color,
    val pillContainer: Color,
    val pillBorder: Color,
    val mutedPillContainer: Color,
    val mutedPillBorder: Color,
    val snapshotBorder: Color,
    val unlockedCardBorder: Color,
    val newCardBorder: Color,
    val lockedCardBorder: Color,
    val triggerContainer: Color,
    val triggerBorder: Color,
    val dividerColor: Color
)

/**
 * Resolves the unified warm Hearth Chronicle amber-gold palette shared across:
 * - [MaruSketchbookSheet] & [GuildLedgerSheet] (header emblem, snapshot card, bordered chips, milestone rows)
 * - Campfire's `Sketchbook` trigger bar & `New` badge chip + Guild's `5/12` ledger badge chip
 */
@Composable
internal fun rememberHearthChroniclePalette(): HearthChroniclePalette {
    val isDark = MaterialTheme.colorScheme.surface.luminance() <= 0.5f
    val mutedText = MaterialTheme.maruColors.mutedText
    val cardBorder = MaterialTheme.maruColors.cardBorder
    return remember(isDark, mutedText, cardBorder) {
        if (isDark) {
            val goldRim = Color(0xFFE8A44C)
            val lanternGold = Color(0xFFFFE4A4)
            HearthChroniclePalette(
                accent = goldRim,
                accentText = lanternGold,
                iconBadgeContainer = Color(0xFF241C14),
                iconBadgeBorder = goldRim.copy(alpha = 0.48f),
                pillContainer = Color(0xFF231B13),
                pillBorder = goldRim.copy(alpha = 0.46f),
                mutedPillContainer = mutedText.copy(alpha = 0.12f),
                mutedPillBorder = cardBorder.copy(alpha = 0.72f),
                snapshotBorder = goldRim.copy(alpha = 0.44f),
                unlockedCardBorder = goldRim.copy(alpha = 0.36f),
                newCardBorder = goldRim.copy(alpha = 0.72f),
                lockedCardBorder = cardBorder.copy(alpha = 0.58f),
                triggerContainer = Color(0xFF1A1612),
                triggerBorder = goldRim.copy(alpha = 0.28f),
                dividerColor = cardBorder.copy(alpha = 0.72f)
            )
        } else {
            val bronzeGold = Color(0xFF9A5B14)
            val deepBronze = Color(0xFF7A440A)
            HearthChroniclePalette(
                accent = bronzeGold,
                accentText = deepBronze,
                iconBadgeContainer = bronzeGold.copy(alpha = 0.12f),
                iconBadgeBorder = bronzeGold.copy(alpha = 0.42f),
                pillContainer = bronzeGold.copy(alpha = 0.11f),
                pillBorder = bronzeGold.copy(alpha = 0.38f),
                mutedPillContainer = mutedText.copy(alpha = 0.10f),
                mutedPillBorder = cardBorder.copy(alpha = 0.80f),
                snapshotBorder = bronzeGold.copy(alpha = 0.38f),
                unlockedCardBorder = bronzeGold.copy(alpha = 0.32f),
                newCardBorder = bronzeGold.copy(alpha = 0.68f),
                lockedCardBorder = cardBorder.copy(alpha = 0.70f),
                triggerContainer = Color(0xFFF9F3EA),
                triggerBorder = bronzeGold.copy(alpha = 0.30f),
                dividerColor = cardBorder.copy(alpha = 0.78f)
            )
        }
    }
}

/**
 * Unified Chronicle badge/chip primitive (`8.dp` corner radius, `1.dp` border, `labelSmall` SemiBold,
 * muted warm surface tint) shared across Campfire's `New` badge, Guild's `5/12` ledger pill,
 * and every count/status badge inside [MaruSketchbookSheet] and [GuildLedgerSheet].
 */
@Composable
internal fun HearthChronicleBadgeChip(
    text: String,
    tint: Color,
    containerColor: Color,
    borderColor: Color,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    leadingIconTint: Color = tint,
    tabular: Boolean = false
) {
    val chipShape = RoundedCornerShape(ChronicleBadgeCornerRadius)
    Surface(
        shape = chipShape,
        color = containerColor,
        border = BorderStroke(ChronicleBadgeBorderWidth, borderColor),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier.semantics {
            this[HearthChronicleSemantics.badgeStyle] = "chronicle_chip_v1"
        }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = leadingIconTint,
                    modifier = Modifier.size(13.dp)
                )
            }
            Text(
                text = text,
                style = if (tabular) {
                    MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily())
                } else {
                    MaterialTheme.typography.labelSmall
                },
                color = tint,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Shared Chronicle sheet header used by both Campfire's [MaruSketchbookSheet] and Guild's
 * [GuildLedgerSheet] so both tabs open into the exact same book chrome and divider cadence.
 */
@Composable
internal fun HearthChronicleSheetHeader(
    title: String,
    subtitle: String,
    closeContentDescription: String,
    closeButtonTag: String,
    onDismiss: () -> Unit
) {
    val palette = rememberHearthChroniclePalette()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                this[HearthChronicleSemantics.bookChrome] = "hearth_chronicle_v2"
            },
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ChronicleHeaderMinHeight),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.iconBadgeContainer)
                        .border(
                            width = 1.dp,
                            color = palette.iconBadgeBorder,
                            shape = RoundedCornerShape(10.dp)
                        )
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoStories,
                        contentDescription = null,
                        tint = palette.accentText,
                        modifier = Modifier.size(19.dp)
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag(closeButtonTag)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = closeContentDescription
                )
            }
        }
        HorizontalDivider(color = palette.dividerColor)
    }
}

/**
 * Shared top snapshot card used by both [GuildLedgerSheet] and [MaruSketchbookSheet] with
 * identical padding, bordered tabular count pill, subtitle rhythm, and progress bar geometry.
 */
@Composable
internal fun HearthChronicleSnapshotCard(
    title: String,
    badgeText: String,
    progressFraction: Float,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    footerCaption: String? = null
) {
    val palette = rememberHearthChroniclePalette()
    Surface(
        shape = RoundedCornerShape(ChronicleSnapshotCornerRadius),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = ChronicleUnlockedCardAlpha),
        border = BorderStroke(1.dp, palette.snapshotBorder),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(end = 8.dp)
                )
                HearthChronicleBadgeChip(
                    text = badgeText,
                    tint = palette.accentText,
                    containerColor = palette.pillContainer,
                    borderColor = palette.pillBorder,
                    tabular = true
                )
            }

            subtitle?.takeIf { it.isNotBlank() }?.let { meta ->
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            LinearProgressIndicator(
                progress = { progressFraction.coerceIn(0f, 1f) },
                color = palette.accent,
                trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(999.dp))
            )

            footerCaption?.takeIf { it.isNotBlank() }?.let { caption ->
                Text(
                    text = caption,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.maruColors.mutedText
                )
            }
        }
    }
}

/**
 * Shared section divider + heading + bordered count pill rhythm used by both
 * [GuildLedgerSheet] and [MaruSketchbookSheet].
 */
@Composable
internal fun HearthChronicleSectionHeader(
    title: String,
    subtitle: String,
    trailingCount: String? = null,
    trailingPillText: String? = null,
    modifier: Modifier = Modifier
) {
    val palette = rememberHearthChroniclePalette()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        HorizontalDivider(
            modifier = Modifier.padding(bottom = 4.dp),
            color = palette.dividerColor
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(end = 8.dp)
            )
            when {
                trailingPillText != null -> HearthChronicleBadgeChip(
                    text = trailingPillText,
                    tint = palette.accentText,
                    containerColor = palette.pillContainer,
                    borderColor = palette.pillBorder,
                    tabular = true
                )
                trailingCount != null -> HearthChronicleBadgeChip(
                    text = trailingCount,
                    tint = MaterialTheme.maruColors.mutedText,
                    containerColor = palette.mutedPillContainer,
                    borderColor = palette.mutedPillBorder,
                    tabular = true
                )
            }
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Shared locked/unlocked milestone row card used by both [GuildLedgerSheet] and
 * [MaruSketchbookSheet] so both books share identical row padding, 44dp leading badge slot,
 * bordered status pill, progress bar geometry, and vertical line density.
 */
@Composable
internal fun HearthChronicleMilestoneCard(
    title: String,
    statusLabel: String,
    isUnlocked: Boolean,
    primaryMeta: String?,
    description: String,
    footerMeta: String?,
    leadingContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    rowContentTag: String? = null,
    isNew: Boolean = false,
    statusPillTag: String? = null,
    primaryMetaTag: String? = null,
    primaryMetaMuted: Boolean = false,
    secondaryProgressLabel: String? = null,
    secondaryProgressLabelTag: String? = null,
    secondaryProgressMuted: Boolean = false,
    progressFraction: Float? = null,
    progressBarTag: String? = null,
    progressDetail: String? = null,
    descriptionTag: String? = null,
    accessibilityStateLabel: String? = null,
    onClick: (() -> Unit)? = null
) {
    val palette = rememberHearthChroniclePalette()
    val cardColor = if (isUnlocked) {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = ChronicleUnlockedCardAlpha)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = ChronicleLockedCardAlpha)
    }
    val cardBorder = BorderStroke(
        width = if (isNew) 1.25.dp else 1.dp,
        color = when {
            isNew -> palette.newCardBorder
            isUnlocked -> palette.unlockedCardBorder
            else -> palette.lockedCardBorder
        }
    )

    val rowBody: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .then(if (rowContentTag != null) Modifier.testTag(rowContentTag) else Modifier),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(44.dp)
            ) {
                leadingContent()
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (isUnlocked) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = if (statusLabel.isNotBlank()) 6.dp else 0.dp)
                    )
                    if (statusLabel.isNotBlank()) {
                        HearthChronicleBadgeChip(
                            text = statusLabel,
                            tint = if (isUnlocked || isNew) palette.accentText else MaterialTheme.maruColors.mutedText,
                            containerColor = if (isUnlocked || isNew) palette.pillContainer else palette.mutedPillContainer,
                            borderColor = if (isUnlocked || isNew) palette.pillBorder else palette.mutedPillBorder,
                            modifier = if (statusPillTag != null) Modifier.testTag(statusPillTag) else Modifier
                        )
                    }
                }

                primaryMeta?.takeIf { it.isNotBlank() }?.let { meta ->
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = maruTabularFontFamily()
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = when {
                            isUnlocked -> palette.accentText
                            primaryMetaMuted || secondaryProgressLabel != null -> MaterialTheme.maruColors.mutedText
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        modifier = if (primaryMetaTag != null) Modifier.testTag(primaryMetaTag) else Modifier
                    )
                }

                if (!isUnlocked) {
                    secondaryProgressLabel?.takeIf { it.isNotBlank() }?.let { progText ->
                        Text(
                            text = progText,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFamily = maruTabularFontFamily()
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = if (secondaryProgressMuted) {
                                MaterialTheme.maruColors.mutedText
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            modifier = if (secondaryProgressLabelTag != null) {
                                Modifier.testTag(secondaryProgressLabelTag)
                            } else {
                                Modifier
                            }
                        )
                    }
                    progressFraction?.let { fraction ->
                        LinearProgressIndicator(
                            progress = { fraction.coerceIn(0f, 1f) },
                            color = palette.accent.copy(alpha = 0.88f),
                            trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 1.dp, bottom = 2.dp)
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .then(if (progressBarTag != null) Modifier.testTag(progressBarTag) else Modifier)
                        )
                    }
                    progressDetail?.takeIf { it.isNotBlank() }?.let { detailText ->
                        Text(
                            text = detailText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = maruTabularFontFamily()
                            ),
                            color = palette.accentText.copy(alpha = 0.88f)
                        )
                    }
                }

                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = if (descriptionTag != null) Modifier.testTag(descriptionTag) else Modifier
                )

                footerMeta?.takeIf { it.isNotBlank() }?.let { meta ->
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText
                    )
                }
            }
        }
    }

    val a11yModifier = if (!accessibilityStateLabel.isNullOrBlank()) {
        modifier
            .fillMaxWidth()
            .semantics { stateDescription = accessibilityStateLabel }
    } else {
        modifier.fillMaxWidth()
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            enabled = isUnlocked,
            shape = RoundedCornerShape(ChronicleCardCornerRadius),
            color = cardColor,
            border = cardBorder,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = a11yModifier
        ) {
            rowBody()
        }
    } else {
        Surface(
            shape = RoundedCornerShape(ChronicleCardCornerRadius),
            color = cardColor,
            border = cardBorder,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = a11yModifier
        ) {
            rowBody()
        }
    }
}

/**
 * Shared warm empty-page card for [GuildLedgerSheet] and [MaruSketchbookSheet].
 */
@Composable
internal fun HearthChronicleEmptyCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(ChronicleCardCornerRadius),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = ChronicleEntryCardAlpha),
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SketchbookTabBar(
    activeTab: SketchbookTab,
    storyCount: Int,
    pagesCount: Int,
    keepsakesCountLabel: String,
    onSelectTab: (SketchbookTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = rememberHearthChroniclePalette()
    val containerShape = RoundedCornerShape(ChronicleCardCornerRadius)
    val tabShape = RoundedCornerShape(ChronicleBadgeCornerRadius)

    Surface(
        shape = containerShape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("sketchbook_tab_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val tabs = listOf(
                Triple(SketchbookTab.STORY, "Story", storyCount.toString()),
                Triple(SketchbookTab.PAGES, "Pages", pagesCount.toString()),
                Triple(SketchbookTab.KEEPSAKES, "Keepsakes", keepsakesCountLabel)
            )
            tabs.forEach { (tab, title, countText) ->
                val isSelected = activeTab == tab
                val tag = when (tab) {
                    SketchbookTab.STORY -> "sketchbook_tab_story"
                    SketchbookTab.PAGES -> "sketchbook_tab_pages"
                    SketchbookTab.KEEPSAKES -> "sketchbook_tab_keepsakes"
                }
                Surface(
                    shape = tabShape,
                    color = if (isSelected) palette.pillContainer else Color.Transparent,
                    border = if (isSelected) BorderStroke(ChronicleBadgeBorderWidth, palette.pillBorder) else null,
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .clip(tabShape)
                        .selectable(
                            selected = isSelected,
                            role = Role.Tab,
                            onClick = { onSelectTab(tab) }
                        )
                        .testTag(tag)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) palette.accentText else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = countText,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (isSelected) palette.accentText.copy(alpha = 0.9f) else MaterialTheme.maruColors.mutedText,
                            maxLines = 1,
                            softWrap = false,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SketchbookLevelNumberBadge(
    levelNumber: Int,
    modifier: Modifier = Modifier
) {
    val palette = rememberHearthChroniclePalette()
    val shape = RoundedCornerShape(8.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(32.dp)
            .clip(shape)
            .background(palette.pillContainer)
            .border(1.dp, palette.pillBorder, shape)
    ) {
        Text(
            text = levelNumber.toString(),
            style = MaterialTheme.typography.labelMedium.copy(fontFamily = maruTabularFontFamily()),
            fontWeight = FontWeight.Bold,
            color = palette.accentText,
            maxLines = 1
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SketchbookPageListRow(
    mem: SketchbookMemoryRecord,
    marketItems: Map<Int, MarketItemSnapshot>,
    nowMs: Long,
    showCharacterBadge: Boolean,
    onInspectGearMemory: (SketchbookMemoryRecord) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = rememberHearthChroniclePalette()
    val hasGearCompare = mem.kind == SketchbookMemoryKind.GEAR_CHANGE && mem.incomingItem != null
    val display = remember(mem, marketItems) {
        formatSketchbookMemoryPresentation(mem, marketItems)
    }

    val cardColor = MaterialTheme.colorScheme.surfaceVariant.copy(
        alpha = if (hasGearCompare) ChronicleUnlockedCardAlpha else ChronicleEntryCardAlpha
    )
    val cardBorder = BorderStroke(
        width = 1.dp,
        color = if (hasGearCompare) palette.unlockedCardBorder else MaterialTheme.maruColors.cardBorder
    )

    val rowContent: @Composable () -> Unit = {
        if (mem.kind == SketchbookMemoryKind.LEVEL_UP) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                mem.newLevel?.takeIf { it > 0 }?.let { newLv ->
                    SketchbookLevelNumberBadge(
                        levelNumber = newLv,
                        modifier = Modifier.testTag("sketchbook_page_level_badge_${mem.id}")
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (showCharacterBadge) {
                            Text(
                                text = mem.characterName,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.accentText
                            )
                        }
                        Text(
                            text = "${HearthCompanion.formatHearthDate(mem.observedAtEpochMs)} · ${formatRelativeAge(mem.observedAtEpochMs, nowMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.mutedText,
                            modifier = Modifier.testTag("sketchbook_page_date_${mem.id}")
                        )
                    }
                    Text(
                        text = display.headline ?: display.progressionText ?: mem.headline,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    display.progressionText?.takeIf { it != display.headline }?.let { prog ->
                        Text(
                            text = prog,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                            color = palette.accentText
                        )
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (showCharacterBadge) {
                        HearthChronicleBadgeChip(
                            text = mem.characterName,
                            tint = palette.accentText,
                            containerColor = palette.pillContainer,
                            borderColor = palette.pillBorder
                        )
                    }
                    Text(
                        text = "${HearthCompanion.formatHearthDate(mem.observedAtEpochMs)} · ${formatRelativeAge(mem.observedAtEpochMs, nowMs)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText,
                        modifier = Modifier
                            .align(Alignment.CenterVertically)
                            .testTag("sketchbook_page_date_${mem.id}")
                    )
                }

                display.headline?.let { heading ->
                    Text(
                        text = heading,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                when (mem.kind) {
                    SketchbookMemoryKind.GEAR_CHANGE -> {
                        display.subtitle?.let { sub ->
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val inc = mem.incomingItem
                        if (inc != null) {
                            val outgoingName = display.gearOutgoingName
                            val incomingName = display.gearIncomingName ?: inc.name.ifBlank { inc.slot.label }
                            val incomingColor = if (inc.rarity == ItemRarity.COMMON) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                itemRarityColor(inc.rarity)
                            }
                            val outgoingColor = display.gearOutgoingRarity
                                ?.takeIf { it != ItemRarity.COMMON }
                                ?.let { itemRarityColor(it) }
                                ?: MaterialTheme.colorScheme.onSurfaceVariant
                            val transitionAnnotated = remember(outgoingName, incomingName, outgoingColor, incomingColor) {
                                buildAnnotatedString {
                                    if (outgoingName != null) {
                                        withStyle(SpanStyle(color = outgoingColor)) {
                                            append(outgoingName)
                                        }
                                        append(" → ")
                                    }
                                    withStyle(SpanStyle(color = incomingColor, fontWeight = FontWeight.SemiBold)) {
                                        append(incomingName)
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                HearthItemIcon(
                                    slot = inc.slot,
                                    rarity = inc.rarity,
                                    itemName = incomingName,
                                    size = 30.dp,
                                    itemId = inc.itemId.takeIf { it > 0 },
                                    iconName = inc.iconName
                                )
                                Text(
                                    text = transitionAnnotated,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                        if (display.showGearDelta && mem.scoreDeltaPoints != null) {
                            val roleLabel = mem.scoreRoleLabel ?: "Saved score"
                            Text(
                                text = "$roleLabel: ${"%+.2f pts".format(mem.scoreDeltaPoints)}",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = maruTabularFontFamily(),
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.testTag("sketchbook_page_score_delta_${mem.id}")
                            )
                            mem.scoringContextLabel?.takeIf { it.isNotBlank() }?.let { contextLabel ->
                                Text(
                                    text = "Scored with $contextLabel",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.maruColors.mutedText,
                                    modifier = Modifier.testTag("sketchbook_page_scoring_context_${mem.id}")
                                )
                            }
                            if (mem.alternateRoleLabel != null && mem.alternateDeltaPoints != null) {
                                Text(
                                    text = "${mem.alternateRoleLabel}: ${"%+.2f pts".format(mem.alternateDeltaPoints)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = maruTabularFontFamily(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (mem.statBreakdown.isNotEmpty()) {
                                Text(
                                    text = mem.statBreakdown.take(3).joinToString(" · ") { (stat, pts) ->
                                        "$stat ${"%+.1f".format(pts)}"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontFamily = maruTabularFontFamily(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (hasGearCompare) {
                            Row(
                                modifier = Modifier.padding(top = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Compare equipment",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = palette.accentText
                                )
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = null,
                                    tint = palette.accentText,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }

                    SketchbookMemoryKind.PROFESSION_MILESTONE,
                    SketchbookMemoryKind.PROFESSION_GAIN -> {
                        display.subtitle?.let { sub ->
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val prof = mem.professionName ?: "Profession"
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            WowIconBadge(
                                iconName = WowIconResolver.professionIconName(prof),
                                size = 24.dp,
                                cornerRadius = 6.dp,
                                borderColor = palette.iconBadgeBorder,
                                backgroundColor = palette.iconBadgeContainer
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AutoStories,
                                    contentDescription = null,
                                    tint = palette.accentText,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            display.progressionText?.let { prog ->
                                Text(
                                    text = prog,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontFamily = maruTabularFontFamily(),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        mem.recipeName?.trim()?.takeIf { recipe ->
                            recipe.isNotEmpty() &&
                                display.headline?.contains(recipe, ignoreCase = true) != true &&
                                display.subtitle?.contains(recipe, ignoreCase = true) != true
                        }?.let { recipe ->
                            Text(
                                text = recipe,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    SketchbookMemoryKind.BANK_INSIGHT -> {
                        display.subtitle?.let { sub ->
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val recipe = mem.recipeName
                        val gain = mem.recipeGainCopper
                        if (!recipe.isNullOrBlank() && gain != null) {
                            Text(
                                text = "$recipe (+${formatGoldCompact(gain)} vs selling materials)",
                                style = MaterialTheme.typography.labelMedium,
                                fontFamily = maruTabularFontFamily(),
                                color = MaterialTheme.colorScheme.primary
                            )
                        } else if (!recipe.isNullOrBlank()) {
                            Text(
                                text = "Around $recipe",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    SketchbookMemoryKind.FRIEND_PAIRED -> {
                        display.subtitle?.let { sub ->
                            Text(
                                text = sub,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = "Companion pairing for ${mem.characterName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    SketchbookMemoryKind.LEVEL_UP -> Unit
                }
            }
        }
    }

    if (hasGearCompare) {
        Surface(
            onClick = { onInspectGearMemory(mem) },
            shape = RoundedCornerShape(ChronicleCardCornerRadius),
            color = cardColor,
            border = cardBorder,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = modifier
                .fillMaxWidth()
                .testTag("sketchbook_memory_${mem.id}")
        ) {
            rowContent()
        }
    } else {
        Surface(
            shape = RoundedCornerShape(ChronicleCardCornerRadius),
            color = cardColor,
            border = cardBorder,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = modifier
                .fillMaxWidth()
                .testTag("sketchbook_memory_${mem.id}")
        ) {
            rowContent()
        }
    }
}

/**
 * Maru's automatic Sketchbook sheet: three focused tabs — Story (opens first), Pages (newest-first
 * list), and Keepsakes (including the character's retirement shelf) — with consistent counts and
 * utility-swap filtering across every tab and control.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MaruSketchbookSheet(
    memories: List<SketchbookMemoryRecord>,
    activeCharacter: ForeverCharacter?,
    marketItems: Map<Int, MarketItemSnapshot>,
    marketPoolLabel: String,
    nowMs: Long,
    selectedMemoryId: String? = null,
    onSelectedMemoryChange: (String?) -> Unit = {},
    reducedMotion: Boolean = false,
    onInspectGearSketch: (MaruItemSheetData) -> Unit,
    onInspectGearSketchMemory: ((SketchbookMemoryRecord, MaruItemSheetData) -> Unit)? = null,
    keepsakes: List<HearthKeepsakeRecord> = emptyList(),
    unseenKeepsakeIds: Set<String> = emptySet(),
    onInspectKeepsake: ((HearthKeepsakeRecord) -> Unit)? = null,
    campfireMemoriesByKey: Map<String, com.example.data.CampfireMemory> = emptyMap(),
    characterHearthBaselines: Map<String, CharacterHearthBaseline> = emptyMap(),
    savedArmoryProfiles: Map<String, SavedArmoryProfileRecord> = emptyMap(),
    keepsakeEvalContext: HearthKeepsakeEvalContext = HearthKeepsakeEvalContext(),
    activeProfessions: List<CharacterProfessionEntry> = emptyList(),
    attuneSnapshot: AttuneSnapshot? = null,
    attunePackage: AttuneDefinitionPackage? = null,
    filterByActiveHero: Boolean? = null,
    onFilterByActiveHeroChange: ((Boolean) -> Unit)? = null,
    savedViewModeKey: String? = null,
    onSavedViewModeKeyChange: ((String) -> Unit)? = null,
    savedScrollIndex: Int = 0,
    savedScrollOffset: Int = 0,
    onSaveScrollPosition: ((Int, Int) -> Unit)? = null,
    savedDisplayedIndexCount: Int? = null,
    onSavedDisplayedIndexCountChange: ((Int) -> Unit)? = null,
    savedDisplayedStoryEntries: Int? = null,
    onSavedDisplayedStoryEntriesChange: ((Int) -> Unit)? = null,
    savedExpandedBundleIds: Set<String>? = null,
    onSavedExpandedBundleIdsChange: ((Set<String>) -> Unit)? = null,
    retiredGear: List<EquipmentTenureRecord> = emptyList(),
    /** Called each time the shelf is opened; returns what Maru says about it, if anything. */
    onOpenRetirementShelf: () -> String? = { null },
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var localFilterByActiveHero by remember(activeCharacter?.id) {
        mutableStateOf(activeCharacter != null)
    }
    val effectiveFilterByActiveHero = if (activeCharacter == null) {
        false
    } else {
        filterByActiveHero ?: localFilterByActiveHero
    }
    val updateFilterByActiveHero: (Boolean) -> Unit = { newValue ->
        val resolved = if (activeCharacter == null) false else newValue
        if (onFilterByActiveHeroChange != null) {
            onFilterByActiveHeroChange(resolved)
        } else {
            localFilterByActiveHero = resolved
        }
    }
    val resolvedSavedTab = SketchbookTab.entries.firstOrNull { it.name == savedViewModeKey }
    var localTab by remember(activeCharacter?.id) {
        mutableStateOf(resolvedSavedTab ?: SketchbookTab.STORY)
    }
    val activeTab = if (onSavedViewModeKeyChange != null && resolvedSavedTab != null) {
        resolvedSavedTab
    } else {
        localTab
    }
    val setActiveTab: (SketchbookTab) -> Unit = { tab ->
        localTab = tab
        onSavedViewModeKeyChange?.invoke(tab.name)
    }
    var localDisplayedIndexCount by remember(activeCharacter?.id, effectiveFilterByActiveHero, activeTab) {
        mutableIntStateOf(savedDisplayedIndexCount ?: SKETCHBOOK_INDEX_PAGE_SIZE)
    }
    val displayedIndexCount = savedDisplayedIndexCount ?: localDisplayedIndexCount
    val updateDisplayedIndexCount: (Int) -> Unit = { count ->
        localDisplayedIndexCount = count
        onSavedDisplayedIndexCountChange?.invoke(count)
    }
    var localDisplayedStoryEntries by remember(activeCharacter?.id, effectiveFilterByActiveHero, activeTab) {
        mutableIntStateOf(savedDisplayedStoryEntries ?: STORY_ENTRIES_PAGE_SIZE)
    }
    val displayedStoryEntries = savedDisplayedStoryEntries ?: localDisplayedStoryEntries
    val updateDisplayedStoryEntries: (Int) -> Unit = { count ->
        localDisplayedStoryEntries = count
        onSavedDisplayedStoryEntriesChange?.invoke(count)
    }
    var localExpandedBundleIds by remember(activeCharacter?.id) {
        mutableStateOf(savedExpandedBundleIds ?: emptySet())
    }
    val expandedBundleIds = savedExpandedBundleIds ?: localExpandedBundleIds
    val toggleBundleExpanded: (String) -> Unit = { bundleId ->
        val updated = if (bundleId in expandedBundleIds) expandedBundleIds - bundleId else expandedBundleIds + bundleId
        localExpandedBundleIds = updated
        onSavedExpandedBundleIdsChange?.invoke(updated)
    }
    var inspectedKeepsake by remember { mutableStateOf<HearthKeepsakeRecord?>(null) }
    var isShelfOpen by remember(activeCharacter?.id) { mutableStateOf(false) }
    var shelfLine by remember(activeCharacter?.id) { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = savedScrollIndex.coerceAtLeast(0),
        initialFirstVisibleItemScrollOffset = savedScrollOffset.coerceAtLeast(0)
    )

    var lastTab by remember { mutableStateOf(activeTab) }
    LaunchedEffect(activeTab) {
        if (lastTab != activeTab) {
            lastTab = activeTab
            listState.scrollToItem(0)
        }
    }

    val openGearMemory: (SketchbookMemoryRecord) -> Unit = { mem ->
        if (mem.kind == SketchbookMemoryKind.GEAR_CHANGE && mem.incomingItem != null) {
            onSelectedMemoryChange(mem.id)
            if (savedViewModeKey != activeTab.name) {
                onSavedViewModeKeyChange?.invoke(activeTab.name)
            }
            onSaveScrollPosition?.invoke(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
            val sheetData = buildImmutableSketchComparisonSheetData(
                sketch = mem,
                marketItems = marketItems,
                marketPoolLabel = marketPoolLabel,
                nowMs = nowMs,
                allMemories = memories,
                campfireMemoryForCharacter = campfireMemoriesByKey[mem.characterKey]
            )
            if (onInspectGearSketchMemory != null) {
                onInspectGearSketchMemory(mem, sheetData)
            } else {
                onInspectGearSketch(sheetData)
            }
        }
    }

    val visibleAllMemories = remember(memories) {
        visibleSketchbookMemories(
            memories = memories,
            activeCharacterId = null,
            filterByActiveHero = false
        )
    }
    val visibleHeroMemories = remember(memories, activeCharacter?.id) {
        if (activeCharacter != null) {
            visibleSketchbookMemories(
                memories = memories,
                activeCharacterId = activeCharacter.id,
                filterByActiveHero = true
            )
        } else {
            visibleAllMemories
        }
    }
    val visibleMemories = if (effectiveFilterByActiveHero && activeCharacter != null) {
        visibleHeroMemories
    } else {
        visibleAllMemories
    }

    val matchingRecordsByKind = remember(keepsakes) {
        keepsakes.groupBy { it.kind }
    }
    val heroDisplayedUnlockedByKind = remember(keepsakes, activeCharacter?.id) {
        if (activeCharacter != null) {
            displayedUnlockedKeepsakesByKind(
                keepsakes = keepsakes,
                activeCharacterId = activeCharacter.id,
                filterByActiveHero = true
            )
        } else {
            emptyMap()
        }
    }
    val allDisplayedUnlockedByKind = remember(keepsakes, activeCharacter?.id) {
        displayedUnlockedKeepsakesByKind(
            keepsakes = keepsakes,
            activeCharacterId = activeCharacter?.id,
            filterByActiveHero = false
        )
    }
    val displayedUnlockedByKind = if (effectiveFilterByActiveHero && activeCharacter != null) {
        heroDisplayedUnlockedByKind
    } else {
        allDisplayedUnlockedByKind
    }
    val visibleKinds = remember(displayedUnlockedByKind) {
        HearthKeepsakeKind.visibleEntries(displayedUnlockedByKind.keys)
    }
    val totalKinds = visibleKinds.size

    LaunchedEffect(activeTab, selectedMemoryId, visibleMemories.size) {
        if (activeTab == SketchbookTab.PAGES &&
            selectedMemoryId != null &&
            savedScrollIndex == 0 &&
            savedScrollOffset == 0
        ) {
            val idx = visibleMemories.indexOfFirst { it.id == selectedMemoryId }
            if (idx >= 0) {
                if (idx >= displayedIndexCount) {
                    val needed = ((idx / SKETCHBOOK_INDEX_PAGE_SIZE) + 1) * SKETCHBOOK_INDEX_PAGE_SIZE
                    updateDisplayedIndexCount(needed)
                }
                if (idx >= 2) {
                    listState.scrollToItem(1 + idx)
                }
            }
        }
    }

    inspectedKeepsake?.let { activeKs ->
        HearthKeepsakeStoryDialog(
            keepsake = activeKs,
            allMatchingKind = keepsakes.filter { it.kind == activeKs.kind },
            onDismiss = { inspectedKeepsake = null }
        )
    }

    val chroniclePalette = rememberHearthChroniclePalette()
    val chronicleChipColors = FilterChipDefaults.filterChipColors(
        selectedContainerColor = chroniclePalette.pillContainer,
        selectedLabelColor = chroniclePalette.accentText,
        selectedLeadingIconColor = chroniclePalette.accentText
    )

    val journeySummary = remember(
        activeCharacter,
        effectiveFilterByActiveHero,
        characterHearthBaselines,
        memories,
        keepsakes,
        campfireMemoriesByKey,
        savedArmoryProfiles,
        totalKinds,
        nowMs,
        activeProfessions,
        attuneSnapshot,
        attunePackage
    ) {
        PersonalJourneyResolver.resolve(
            activeCharacter = activeCharacter,
            filterByActiveHero = effectiveFilterByActiveHero,
            baselines = characterHearthBaselines,
            memories = memories,
            keepsakes = keepsakes,
            campfireMemoriesByKey = campfireMemoriesByKey,
            savedArmoryProfiles = savedArmoryProfiles,
            totalVisibleKeepsakeKinds = totalKinds,
            nowMs = nowMs,
            professions = activeProfessions,
            attuneSnapshot = attuneSnapshot,
            attunePackage = attunePackage
        )
    }
    val storySummaryLine = remember(journeySummary, activeCharacter) {
        PersonalJourneyResolver.formatStorySummaryLine(journeySummary, activeCharacter)
    }
    val storyTimeline = remember(
        activeCharacter,
        effectiveFilterByActiveHero,
        characterHearthBaselines,
        memories,
        keepsakes,
        campfireMemoriesByKey,
        savedArmoryProfiles,
        marketItems,
        attuneSnapshot,
        attunePackage,
        nowMs
    ) {
        CharacterStoryResolver.resolve(
            activeCharacter = activeCharacter,
            filterByActiveHero = effectiveFilterByActiveHero,
            baselines = characterHearthBaselines,
            memories = memories,
            keepsakes = keepsakes,
            campfireMemoriesByKey = campfireMemoriesByKey,
            savedArmoryProfiles = savedArmoryProfiles,
            marketItems = marketItems,
            attuneSnapshot = attuneSnapshot,
            attunePackage = attunePackage,
            nowMs = nowMs
        )
    }
    val visibleStoryChapters = remember(storyTimeline, displayedStoryEntries) {
        var remaining = displayedStoryEntries
        buildList {
            for (chapter in storyTimeline.chapters) {
                if (remaining <= 0) break
                val slice = chapter.entries.take(remaining)
                if (slice.isNotEmpty()) {
                    add(chapter.copy(entries = slice))
                    remaining -= slice.size
                }
            }
        }
    }

    val sheetSubtitle = remember(activeCharacter, effectiveFilterByActiveHero, marketPoolLabel) {
        if (effectiveFilterByActiveHero && activeCharacter != null) {
            listOfNotNull(
                activeCharacter.name.takeIf { it.isNotBlank() },
                "Lv ${activeCharacter.level} ${activeCharacter.wowClass.displayName}",
                marketPoolLabel.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
        } else {
            listOfNotNull(
                "All characters",
                marketPoolLabel.takeIf { it.isNotBlank() }
            ).joinToString(" · ")
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(
                    horizontal = ChronicleSheetHorizontalPadding,
                    vertical = ChronicleSheetTopPadding
                )
                .testTag("maru_sketchbook_sheet"),
            verticalArrangement = Arrangement.spacedBy(ChronicleSheetSectionSpacing)
        ) {
            HearthChronicleSheetHeader(
                title = "Maru's Sketchbook",
                subtitle = sheetSubtitle,
                closeContentDescription = "Close sketchbook",
                closeButtonTag = "close_sketchbook_sheet",
                onDismiss = onDismiss
            )

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .testTag("sketchbook_lazy_list"),
                contentPadding = PaddingValues(bottom = ChronicleSheetBottomPadding),
                verticalArrangement = Arrangement.spacedBy(ChronicleSheetSectionSpacing)
            ) {
                item(key = "sketchbook_filter_controls") {
                    val chipShape = RoundedCornerShape(ChronicleBadgeCornerRadius)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (activeCharacter != null) {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val heroCount = visibleHeroMemories.size + heroDisplayedUnlockedByKind.size
                                FilterChip(
                                    selected = effectiveFilterByActiveHero,
                                    onClick = { updateFilterByActiveHero(true) },
                                    shape = chipShape,
                                    label = {
                                        Text(
                                            text = "${activeCharacter.name} ($heroCount)",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = chronicleChipColors,
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = effectiveFilterByActiveHero,
                                        borderColor = MaterialTheme.maruColors.cardBorder,
                                        selectedBorderColor = chroniclePalette.pillBorder,
                                        borderWidth = ChronicleBadgeBorderWidth,
                                        selectedBorderWidth = ChronicleBadgeBorderWidth
                                    ),
                                    modifier = Modifier.testTag("sketchbook_filter_hero")
                                )
                                val totalAll = visibleAllMemories.size + allDisplayedUnlockedByKind.size
                                FilterChip(
                                    selected = !effectiveFilterByActiveHero,
                                    onClick = { updateFilterByActiveHero(false) },
                                    shape = chipShape,
                                    label = {
                                        Text(
                                            text = "All characters ($totalAll)",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = chronicleChipColors,
                                    border = FilterChipDefaults.filterChipBorder(
                                        enabled = true,
                                        selected = !effectiveFilterByActiveHero,
                                        borderColor = MaterialTheme.maruColors.cardBorder,
                                        selectedBorderColor = chroniclePalette.pillBorder,
                                        borderWidth = ChronicleBadgeBorderWidth,
                                        selectedBorderWidth = ChronicleBadgeBorderWidth
                                    ),
                                    modifier = Modifier.testTag("sketchbook_filter_all")
                                )
                            }
                        }

                        SketchbookTabBar(
                            activeTab = activeTab,
                            storyCount = storyTimeline.totalEntryCount,
                            pagesCount = visibleMemories.size,
                            keepsakesCountLabel = "${displayedUnlockedByKind.size}/$totalKinds",
                            onSelectTab = setActiveTab
                        )
                    }
                }

                when (activeTab) {
                    SketchbookTab.STORY -> {
                        if (!storySummaryLine.isNullOrBlank()) {
                            item(key = "sketchbook_story_summary") {
                                Text(
                                    text = storySummaryLine,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = maruTabularFontFamily()
                                    ),
                                    fontWeight = FontWeight.SemiBold,
                                    color = chroniclePalette.accentText,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 2.dp)
                                        .testTag("sketchbook_story_summary_line")
                                )
                            }
                        }

                        if (storyTimeline.isEmpty) {
                            item(key = "sketchbook_story_empty") {
                                HearthChronicleEmptyCard(
                                    title = "The opening page is waiting",
                                    body = storyTimeline.introLine,
                                    modifier = Modifier.testTag("sketchbook_story_empty")
                                )
                            }
                        } else {
                            visibleStoryChapters.forEach { chapter ->
                                item(key = "story_chapter_${chapter.kind.name.lowercase()}") {
                                    CharacterStoryChapterHeader(
                                        chapter = chapter,
                                        modifier = Modifier.testTag("sketchbook_story_chapter_${chapter.kind.name.lowercase()}")
                                    )
                                }
                                items(
                                    items = chapter.entries,
                                    key = { entry -> entry.id }
                                ) { entry ->
                                    CharacterStoryEntryRow(
                                        entry = entry,
                                        showCharacterAttribution = storyTimeline.isAllCharactersMode,
                                        marketItems = marketItems,
                                        isBundleExpanded = entry.id in expandedBundleIds,
                                        onToggleBundleExpanded = { toggleBundleExpanded(entry.id) },
                                        onInspectGearMemory = openGearMemory,
                                        onInspectKeepsake = { ks ->
                                            inspectedKeepsake = ks
                                            onInspectKeepsake?.invoke(ks)
                                        },
                                        modifier = Modifier.testTag("sketchbook_story_entry_${entry.id}")
                                    )
                                }
                            }

                            if (storyTimeline.totalEntryCount > displayedStoryEntries) {
                                val remainingMoments = storyTimeline.totalEntryCount - displayedStoryEntries
                                item(key = "sketchbook_story_load_more") {
                                    OutlinedButton(
                                        onClick = { updateDisplayedStoryEntries(displayedStoryEntries + STORY_ENTRIES_PAGE_SIZE) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("sketchbook_story_load_more_btn")
                                    ) {
                                        Text("Show more moments ($remainingMoments remaining)")
                                    }
                                }
                            }
                        }
                    }

                    SketchbookTab.PAGES -> {
                        if (visibleMemories.isEmpty()) {
                            item(key = "sketchbook_empty") {
                                HearthChronicleEmptyCard(
                                    title = "Blank pages waiting for your next session",
                                    body = "As you adventure and sync, Maru gathers gear changes, level milestones, craft progress, and keepsakes here.",
                                    modifier = Modifier.testTag("sketchbook_empty")
                                )
                            }
                        } else {
                            val pagedMemories = visibleMemories.take(displayedIndexCount)
                            val showCharacterBadge = !effectiveFilterByActiveHero || activeCharacter == null
                            items(pagedMemories, key = { "page_${it.id}" }) { mem ->
                                SketchbookPageListRow(
                                    mem = mem,
                                    marketItems = marketItems,
                                    nowMs = nowMs,
                                    showCharacterBadge = showCharacterBadge,
                                    onInspectGearMemory = openGearMemory
                                )
                            }
                            if (visibleMemories.size > displayedIndexCount) {
                                val remainingPages = visibleMemories.size - displayedIndexCount
                                item(key = "sketchbook_index_load_more") {
                                    OutlinedButton(
                                        onClick = { updateDisplayedIndexCount(displayedIndexCount + SKETCHBOOK_INDEX_PAGE_SIZE) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp)
                                            .testTag("sketchbook_load_more_pages_btn")
                                    ) {
                                        Text("Show more pages ($remainingPages remaining)")
                                    }
                                }
                            }
                        }
                    }

                    SketchbookTab.KEEPSAKES -> {
                        retirementShelf(
                            // It belongs to the active character, so it isn't part of the shared view.
                            shelf = if (effectiveFilterByActiveHero) retiredGear else emptyList(),
                            isOpen = isShelfOpen,
                            maruLine = shelfLine,
                            drawnItem = { record ->
                                memories.firstNotNullOfOrNull { page ->
                                    listOfNotNull(page.outgoingItem, page.incomingItem).firstOrNull { it.itemId == record.itemId }
                                }
                            },
                            onToggle = {
                                isShelfOpen = !isShelfOpen
                                shelfLine = if (isShelfOpen) onOpenRetirementShelf() else null
                            }
                        )

                        item(key = "hearth_table_keepsakes_header") {
                            HearthChronicleSectionHeader(
                                title = "Hearth Keepsakes",
                                subtitle = "Relics from leveling, crafting, trading, and time by the fire",
                                trailingPillText = "${displayedUnlockedByKind.size} / $totalKinds unlocked",
                                modifier = Modifier.testTag("sketchbook_keepsakes_section")
                            )
                        }

                        HearthKeepsakeCategory.entries.forEach { category ->
                            val categoryKinds = visibleKinds.filter { it.category == category }
                            val categoryUnlockedCount = categoryKinds.count { it in displayedUnlockedByKind }

                            item(key = "keepsake_category_${category.name.lowercase()}") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 6.dp)
                                        .testTag("sketchbook_keepsake_category_${category.name.lowercase()}"),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = category.displayTitle,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = chroniclePalette.accentText
                                    )
                                    HearthChronicleBadgeChip(
                                        text = "$categoryUnlockedCount / ${categoryKinds.size}",
                                        tint = if (categoryUnlockedCount > 0) chroniclePalette.accentText else MaterialTheme.maruColors.mutedText,
                                        containerColor = if (categoryUnlockedCount > 0) chroniclePalette.pillContainer else chroniclePalette.mutedPillContainer,
                                        borderColor = if (categoryUnlockedCount > 0) chroniclePalette.pillBorder else chroniclePalette.mutedPillBorder,
                                        tabular = true
                                    )
                                }
                            }

                            items(
                                items = categoryKinds,
                                key = { kind ->
                                    val unlocked = displayedUnlockedByKind[kind]
                                    if (unlocked != null) "keepsake_${unlocked.id}" else "keepsake_slot_${kind.name.lowercase()}"
                                }
                            ) { kind ->
                                val displayKs = displayedUnlockedByKind[kind]
                                val isUnlocked = displayKs != null
                                val isNew = displayKs != null && displayKs.id in unseenKeepsakeIds
                                val progress = remember(kind, activeCharacter, activeProfessions, keepsakeEvalContext, displayKs, nowMs) {
                                    HearthCompanion.resolveKeepsakeProgress(
                                        kind = kind,
                                        hero = activeCharacter,
                                        professions = activeProfessions,
                                        context = keepsakeEvalContext,
                                        unlockedRecord = displayKs,
                                        nowMs = nowMs
                                    )
                                }
                                val statusText = when {
                                    isNew -> "New"
                                    displayKs != null && displayKs.isSharedHearthOwner -> "Shared"
                                    isUnlocked -> ""
                                    progress.isFutureGoal -> "Upcoming"
                                    else -> "Locked"
                                }
                                val accessibilityState = when {
                                    isNew -> "Unlocked, new"
                                    displayKs != null && displayKs.isSharedHearthOwner -> "Unlocked, shared"
                                    isUnlocked -> "Unlocked"
                                    progress.isFutureGoal -> "Upcoming"
                                    else -> "Locked"
                                }
                                val otherEarnersCount = if (displayKs != null && !effectiveFilterByActiveHero) {
                                    (matchingRecordsByKind[kind]?.count { it.id != displayKs.id } ?: 0)
                                } else {
                                    0
                                }
                                val footerText = if (displayKs != null) {
                                    val dateLabel = formatKeepsakeDateLabel(displayKs)
                                    when {
                                        displayKs.isSharedHearthOwner -> "Shared Hearth · $dateLabel"
                                        effectiveFilterByActiveHero && activeCharacter != null -> dateLabel
                                        else -> {
                                            val ownerLabel = displayKs.characterName.ifBlank { "Unknown character" }
                                            val othersSuffix = if (otherEarnersCount > 0) " (+$otherEarnersCount more)" else ""
                                            "$ownerLabel$othersSuffix · $dateLabel"
                                        }
                                    }
                                } else {
                                    null
                                }
                                val lockedProgressDetail = if (!isUnlocked) {
                                    progress.detail ?: when {
                                        kind.ownershipScope == HearthKeepsakeOwnershipScope.ACCOUNT_SHARED && !progress.isFutureGoal ->
                                            "Shared across your Hearth"
                                        !effectiveFilterByActiveHero && activeCharacter != null && !progress.isFutureGoal ->
                                            "For ${activeCharacter.name}"
                                        else -> null
                                    }
                                } else {
                                    null
                                }
                                val cardDescription = if (displayKs != null) {
                                    formatKeepsakeStoryText(
                                        keepsake = displayKs,
                                        includeCharacterName = !effectiveFilterByActiveHero || activeCharacter == null
                                    )
                                } else {
                                    kind.unlockRequirement
                                }
                                val earnedMeta = displayKs?.let { keepsakeEarnedMetaLine(it) }
                                HearthChronicleMilestoneCard(
                                    title = displayKs?.title ?: kind.defaultTitle,
                                    statusLabel = statusText,
                                    isUnlocked = isUnlocked,
                                    isNew = isNew,
                                    statusPillTag = if (isNew && displayKs != null) "sketchbook_keepsake_new_${displayKs.id}" else null,
                                    primaryMeta = if (displayKs != null) earnedMeta else progress.label,
                                    primaryMetaTag = if (displayKs != null && earnedMeta != null) {
                                        "sketchbook_keepsake_trigger_${displayKs.id}"
                                    } else if (displayKs == null) {
                                        "sketchbook_keepsake_progress_label_${kind.name.lowercase()}"
                                    } else {
                                        null
                                    },
                                    primaryMetaMuted = !isUnlocked && progress.isFutureGoal,
                                    progressFraction = if (!isUnlocked && !progress.isFutureGoal) progress.fraction else null,
                                    progressBarTag = if (!isUnlocked && !progress.isFutureGoal) {
                                        "sketchbook_keepsake_progress_${kind.name.lowercase()}"
                                    } else {
                                        null
                                    },
                                    progressDetail = lockedProgressDetail,
                                    description = cardDescription,
                                    descriptionTag = displayKs?.let { "sketchbook_keepsake_story_${it.id}" },
                                    footerMeta = footerText,
                                    accessibilityStateLabel = accessibilityState,
                                    leadingContent = {
                                        SketchbookKeepsakeThumbnail(
                                            kind = kind,
                                            isUnlocked = isUnlocked,
                                            isNew = isNew,
                                            modifier = Modifier.size(44.dp)
                                        )
                                    },
                                    rowContentTag = "sketchbook_keepsake_kind_${kind.name.lowercase()}",
                                    onClick = {
                                        if (displayKs != null) {
                                            inspectedKeepsake = displayKs
                                            onInspectKeepsake?.invoke(displayKs)
                                        }
                                    },
                                    modifier = Modifier.testTag(
                                        if (displayKs != null) "sketchbook_keepsake_${displayKs.id}"
                                        else "sketchbook_keepsake_slot_${kind.name.lowercase()}"
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Constructs an immutable [MaruItemSheetData] directly from a historical [SketchbookMemoryRecord]
 * so opening an earlier wand/gear comparison still displays the exact outgoing item, incoming item,
 * raw stat deltas, and weighted score breakdown from that date — unaffected by later upgrades.
 */
fun buildImmutableSketchComparisonSheetData(
    sketch: SketchbookMemoryRecord,
    marketItems: Map<Int, MarketItemSnapshot>,
    marketPoolLabel: String,
    nowMs: Long = System.currentTimeMillis(),
    allMemories: List<SketchbookMemoryRecord> = emptyList(),
    campfireMemoryForCharacter: com.example.data.CampfireMemory? = null
): MaruItemSheetData {
    val incoming = requireNotNull(sketch.incomingItem) {
        "SketchbookMemoryRecord ${sketch.id} must have an incomingItem for gear comparison"
    }
    val outgoing = sketch.outgoingItem
    val marketSnap = marketItems[incoming.itemId]
    val base = HearthItemCatalogIndex.resolveBaseItemFacts(
        itemId = incoming.itemId,
        fallbackName = incoming.name,
        fallbackSlot = incoming.slot,
        fallbackRarity = incoming.rarity,
        fallbackItemLevel = incoming.itemLevel,
        fallbackSource = "Saved Sketchbook entry · ${HearthCompanion.formatHearthDate(sketch.observedAtEpochMs)}",
        fallbackStats = incoming.stats,
        marketItem = marketSnap
    )
    val safeOutgoingName = outgoing
        ?.takeIf { it.itemId > 0 || it.name.trim().isNotEmpty() }
        ?.let { ItemDisplayResolver.displayName(it, marketItems).ifBlank { it.name.trim() } }
        ?.takeIf { it.isNotBlank() }
    val replacedName = safeOutgoingName ?: "Empty ${incoming.slot.label} slot"
    val transitionLine = if (safeOutgoingName != null) {
        "$safeOutgoingName → ${base.name}"
    } else {
        "Equipped ${base.name}"
    }
    val rawDeltas = computeRawStatDeltaLines(
        old = outgoing?.stats ?: CharacterStats(),
        new = incoming.stats,
        slot = incoming.slot
    )
    val weightedNotes = buildList {
        sketch.scoringContextLabel?.takeIf { it.isNotBlank() }?.let { label ->
            add("Scored with $label")
        }
        sketch.statBreakdown.forEach { (stat, pts) ->
            add("$stat ${"%+.2f".format(pts)} pts")
        }
        if (sketch.alternateRoleLabel != null && sketch.alternateDeltaPoints != null) {
            add("${sketch.alternateRoleLabel}: ${"%+.2f".format(sketch.alternateDeltaPoints)} pts")
        }
    }
    val observedDate = com.example.data.GearSlotHistoryResolver.formatFirstObservedDate(sketch.observedAtEpochMs)
        ?: HearthCompanion.formatHearthDate(sketch.observedAtEpochMs)
    val mainReason = sketch.statBreakdown.maxByOrNull { kotlin.math.abs(it.second) }?.let { (stat, pts) ->
        val sign = if (pts >= 0.0) "+" else ""
        "Observed $observedDate vs $replacedName ($sign${"%.1f".format(pts)} pts from $stat)."
    } ?: "Observed $observedDate vs $replacedName."

    val historySources = if (allMemories.any { it.id == sketch.id }) {
        allMemories
    } else {
        allMemories + sketch
    }
    val resolvedSlotHistory = com.example.data.GearSlotHistoryResolver.resolveForCharacterSlot(
        characterKey = sketch.characterKey,
        characterId = sketch.characterId,
        characterName = sketch.characterName,
        slot = incoming.slot,
        sketchbookMemories = historySources,
        campfireMemory = campfireMemoryForCharacter,
        marketItems = marketItems
    )
    val dryReaction = com.example.data.GearSlotHistoryResolver.dryReactionForGearChange(
        slot = incoming.slot,
        wowClass = sketch.wowClass,
        outgoingItem = outgoing?.takeIf { it.itemId > 0 || it.name.trim().isNotEmpty() },
        incomingItem = incoming
    )

    val assumptionsParts = buildList {
        sketch.scoringContextLabel?.takeIf { it.isNotBlank() }?.let { label ->
            add("Scored with $label.")
        }
        if (sketch.alternateRoleLabel != null && sketch.alternateDeltaPoints != null) {
            add("${sketch.alternateRoleLabel}: ${"%+.2f".format(sketch.alternateDeltaPoints)} pts.")
        }
        add("Immutable historical snapshot recorded on $observedDate for ${sketch.characterName}.")
    }

    return MaruItemSheetData(
        baseItem = base,
        equippedInstance = EquippedInstanceFacts(
            slot = incoming.slot,
            equippedItem = incoming,
            isViewingEquippedItem = true
        ),
        marketQuote = null,
        swapComparison = ItemSwapComparison(
            slot = incoming.slot,
            candidateName = base.name,
            candidateRarity = incoming.rarity,
            candidateItemLevel = incoming.itemLevel,
            candidateStats = incoming.stats,
            replacedName = replacedName,
            replacedRarity = outgoing?.rarity,
            replacedItemLevel = outgoing?.itemLevel,
            replacedStats = outgoing?.stats,
            profileLabel = sketch.scoreRoleLabel ?: "Saved snapshot score",
            deltaPoints = sketch.scoreDeltaPoints,
            gainPerGold = null,
            priceCopper = null,
            marketPoolLabel = marketPoolLabel,
            quoteAgeLabel = observedDate,
            scoreNotes = weightedNotes,
            rawStatDeltas = rawDeltas,
            weightedContributions = sketch.statBreakdown,
            mainReason = mainReason,
            scoringAssumptions = assumptionsParts.joinToString(" "),
            sketchMemoryHeader = SketchbookGearMemoryHeader(
                characterName = sketch.characterName,
                slotLabel = incoming.slot.label,
                transitionLine = transitionLine,
                observedAtEpochMs = sketch.observedAtEpochMs,
                dryReaction = dryReaction,
                currentMemoryId = sketch.id
            )
        ),
        slotHistory = resolvedSlotHistory
    )
}

@Composable
private fun CharacterStoryChapterHeader(
    chapter: CharacterStoryChapter,
    modifier: Modifier = Modifier
) {
    val palette = rememberHearthChroniclePalette()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 2.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        HorizontalDivider(
            modifier = Modifier.padding(bottom = 4.dp),
            color = palette.snapshotBorder.copy(alpha = 0.65f)
        )
        Text(
            text = chapter.title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = palette.accentText
        )
        Text(
            text = chapter.subtitle,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        chapter.maruReflection?.takeIf { it.isNotBlank() }?.let { note ->
            Text(
                text = "\"$note\"",
                style = MaterialTheme.typography.bodySmall,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CharacterStoryEntryRow(
    entry: CharacterStoryEntry,
    showCharacterAttribution: Boolean,
    marketItems: Map<Int, MarketItemSnapshot>,
    isBundleExpanded: Boolean = false,
    onToggleBundleExpanded: () -> Unit = {},
    onInspectGearMemory: (SketchbookMemoryRecord) -> Unit,
    onInspectKeepsake: (HearthKeepsakeRecord) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = rememberHearthChroniclePalette()
    val isBundle = entry.kind == CharacterStoryMomentKind.SYNC_GEAR_BUNDLE && entry.groupedGearMemories.size > 1
    val singleGear = entry.primaryGearMemory?.takeIf { !isBundle && it.incomingItem != null }
    val keepsake = entry.linkedKeepsake
    val compactLevelNumber = entry.levelNumber?.takeIf { it > 0 }

    val primaryAction: (() -> Unit)? = when {
        isBundle -> null
        singleGear != null -> { { onInspectGearMemory(singleGear) } }
        keepsake != null -> { { onInspectKeepsake(keepsake) } }
        else -> null
    }
    val actionHintLabel: String? = when {
        isBundle -> null
        singleGear != null -> "Compare equipment"
        keepsake != null -> "Read keepsake story"
        else -> null
    }

    val titleColor = singleGear?.incomingItem?.rarity
        ?.takeIf { it != ItemRarity.COMMON }
        ?.let { itemRarityColor(it) }
        ?: MaterialTheme.colorScheme.onSurface

    val primaryItemRarity = entry.primaryGearMemory?.incomingItem?.rarity
    val milestoneTag: String? = when (entry.kind) {
        CharacterStoryMomentKind.LEVEL_MILESTONE -> "Milestone"
        CharacterStoryMomentKind.PROFESSION_MILESTONE -> when {
            entry.title.startsWith("Mastered ") -> "Mastery"
            entry.title.startsWith("Learned ") -> "Recipe"
            else -> "Skill tier"
        }
        CharacterStoryMomentKind.LONG_SERVING_GEAR -> "Long-serving"
        CharacterStoryMomentKind.ATTUNEMENT_COMPLETED -> "Attuned"
        CharacterStoryMomentKind.KEEPSAKE_EARNED -> "Keepsake"
        CharacterStoryMomentKind.GEAR_REPLACEMENT,
        CharacterStoryMomentKind.SYNC_GEAR_BUNDLE -> when (primaryItemRarity) {
            ItemRarity.LEGENDARY -> "Legendary"
            ItemRarity.EPIC -> "Epic"
            else -> null
        }
        CharacterStoryMomentKind.FIRST_SNAPSHOT,
        CharacterStoryMomentKind.PRIOR_ACHIEVEMENTS,
        CharacterStoryMomentKind.MEMORY_PAGE -> null
    }
    val isTrueMilestone = milestoneTag != null
    val milestoneAccentColor = when {
        primaryItemRarity == ItemRarity.LEGENDARY -> itemRarityColor(ItemRarity.LEGENDARY)
        primaryItemRarity == ItemRarity.EPIC -> itemRarityColor(ItemRarity.EPIC)
        else -> palette.accent
    }

    val cardAlpha = when {
        isTrueMilestone -> 0.42f
        entry.isMemorableHighlight -> 0.30f
        else -> 0.20f
    }
    val borderColor = when {
        isTrueMilestone -> milestoneAccentColor.copy(alpha = 0.55f)
        entry.isMemorableHighlight -> palette.unlockedCardBorder
        else -> MaterialTheme.maruColors.cardBorder.copy(alpha = 0.65f)
    }

    val content: @Composable () -> Unit = {
        if (compactLevelNumber != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        if (isTrueMilestone) {
                            val barWidth = 3.dp.toPx()
                            val insetY = 7.dp.toPx()
                            drawRoundRect(
                                color = milestoneAccentColor.copy(alpha = 0.85f),
                                topLeft = Offset(0f, insetY),
                                size = Size(barWidth, (size.height - insetY * 2f).coerceAtLeast(barWidth)),
                                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                            )
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SketchbookLevelNumberBadge(
                    levelNumber = compactLevelNumber,
                    modifier = Modifier.testTag("sketchbook_story_level_badge_${entry.id}")
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = entry.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = if (isTrueMilestone) FontWeight.Bold else FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp)
                        )
                        Text(
                            text = entry.dateLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.mutedText,
                            maxLines = 1
                        )
                    }
                    val metaLine = buildList {
                        if (showCharacterAttribution && !entry.characterName.isNullOrBlank()) {
                            add(entry.characterName)
                        }
                        if (entry.subtitle.isNotBlank()) {
                            add(entry.subtitle)
                        }
                    }.joinToString(" · ")
                    if (metaLine.isNotBlank()) {
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = maruTabularFontFamily()),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    entry.maruNote?.takeIf { it.isNotBlank() }?.let { note ->
                        Text(
                            text = "\"$note\"",
                            style = MaterialTheme.typography.bodySmall,
                            fontStyle = FontStyle.Italic,
                            color = palette.accentText.copy(alpha = 0.94f)
                        )
                    }
                    if (actionHintLabel != null) {
                        Row(
                            modifier = Modifier.padding(top = 1.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = actionHintLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.accentText
                            )
                            Icon(
                                imageVector = Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = palette.accentText,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawBehind {
                        if (isTrueMilestone) {
                            val barWidth = 3.dp.toPx()
                            val insetY = 10.dp.toPx()
                            drawRoundRect(
                                color = milestoneAccentColor.copy(alpha = 0.85f),
                                topLeft = Offset(0f, insetY),
                                size = Size(barWidth, (size.height - insetY * 2f).coerceAtLeast(barWidth)),
                                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                            )
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                CharacterStoryArtwork(
                    entry = entry,
                    marketItems = marketItems
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = entry.dateLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.mutedText
                        )
                        if (milestoneTag != null) {
                            Text(
                                text = milestoneTag,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (primaryItemRarity == ItemRarity.EPIC || primaryItemRarity == ItemRarity.LEGENDARY) {
                                    milestoneAccentColor
                                } else {
                                    palette.accentText
                                },
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(palette.pillContainer.copy(alpha = 0.85f))
                                    .border(0.75.dp, borderColor.copy(alpha = 0.7f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                                    .testTag("sketchbook_story_milestone_tag_${entry.id}")
                            )
                        }
                        if (showCharacterAttribution && !entry.characterName.isNullOrBlank()) {
                            Text(
                                text = "· ${entry.characterName}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.accentText
                            )
                        }
                        if (entry.isPriorToFirstMeeting) {
                            Text(
                                text = "· Before we met",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = if (isTrueMilestone) FontWeight.Bold else FontWeight.SemiBold,
                        color = titleColor
                    )

                    if (singleGear != null) {
                        val inc = singleGear.incomingItem!!
                        val out = singleGear.outgoingItem?.takeIf { it.itemId > 0 || it.name.trim().isNotEmpty() }
                        val incName = ItemDisplayResolver.displayName(inc, marketItems).ifBlank { inc.name.ifBlank { inc.slot.label } }
                        val outName = out?.let { ItemDisplayResolver.displayName(it, marketItems).ifBlank { it.name } }
                            ?.takeIf { it.isNotBlank() && !it.startsWith("Item #") }
                        val incColor = if (inc.rarity == ItemRarity.COMMON) MaterialTheme.colorScheme.onSurface else itemRarityColor(inc.rarity)
                        val outColor = out?.rarity?.takeIf { it != ItemRarity.COMMON }?.let { itemRarityColor(it) }
                            ?: MaterialTheme.colorScheme.onSurfaceVariant
                        val gearSubtitle = remember(outName, incName, outColor, incColor) {
                            buildAnnotatedString {
                                if (outName != null) {
                                    withStyle(SpanStyle(color = outColor)) { append(outName) }
                                    append(" → ")
                                }
                                withStyle(SpanStyle(color = incColor, fontWeight = FontWeight.Medium)) { append(incName) }
                            }
                        }
                        Text(
                            text = gearSubtitle,
                            style = MaterialTheme.typography.bodySmall
                        )
                    } else if (entry.subtitle.isNotBlank()) {
                        val useNumericFont = entry.kind == CharacterStoryMomentKind.PROFESSION_MILESTONE ||
                            entry.kind == CharacterStoryMomentKind.LEVEL_MILESTONE
                        Text(
                            text = entry.subtitle,
                            style = if (useNumericFont) {
                                MaterialTheme.typography.bodySmall.copy(fontFamily = maruTabularFontFamily())
                            } else {
                                MaterialTheme.typography.bodySmall
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    entry.maruNote?.takeIf { it.isNotBlank() }?.let { note ->
                        val ruleColor = palette.accent.copy(alpha = 0.55f)
                        Text(
                            text = "\"$note\"",
                            style = MaterialTheme.typography.bodySmall,
                            fontStyle = FontStyle.Italic,
                            color = palette.accentText.copy(alpha = 0.94f),
                            modifier = Modifier
                                .padding(top = 3.dp)
                                .drawBehind {
                                    val ruleW = 2.dp.toPx()
                                    drawRoundRect(
                                        color = ruleColor,
                                        topLeft = Offset(0f, 2.dp.toPx()),
                                        size = Size(ruleW, (size.height - 4.dp.toPx()).coerceAtLeast(ruleW)),
                                        cornerRadius = CornerRadius(ruleW / 2f, ruleW / 2f)
                                    )
                                }
                                .padding(start = 8.dp)
                        )
                    }

                    if (isBundle) {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            entry.groupedGearMemories.forEach { gearMem ->
                                val inc = gearMem.incomingItem ?: return@forEach
                                val incName = ItemDisplayResolver.displayName(inc, marketItems)
                                    .ifBlank { inc.name.ifBlank { inc.slot.label } }
                                Box(
                                    modifier = Modifier.clickable(
                                        role = Role.Button,
                                        onClickLabel = "Compare $incName",
                                        onClick = { onInspectGearMemory(gearMem) }
                                    )
                                ) {
                                    HearthItemIcon(
                                        slot = inc.slot,
                                        rarity = inc.rarity,
                                        itemName = incName,
                                        size = 28.dp,
                                        itemId = inc.itemId.takeIf { it > 0 },
                                        iconName = inc.iconName
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(
                                    role = Role.Button,
                                    onClickLabel = if (isBundleExpanded) "Hide equipment items" else "Show equipment comparisons",
                                    onClick = onToggleBundleExpanded
                                )
                                .padding(vertical = 4.dp, horizontal = 2.dp)
                                .testTag("sketchbook_story_bundle_toggle_${entry.id}"),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isBundleExpanded) "Hide items" else "Compare ${entry.groupedGearMemories.size} items",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.accentText
                            )
                            Icon(
                                imageVector = if (isBundleExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = null,
                                tint = palette.accentText,
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        if (isBundleExpanded) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                entry.groupedGearMemories.forEach { gearMem ->
                                    val inc = gearMem.incomingItem ?: return@forEach
                                    val incName = ItemDisplayResolver.displayName(inc, marketItems)
                                        .ifBlank { inc.name.ifBlank { inc.slot.label } }
                                    val incColor = if (inc.rarity == ItemRarity.COMMON) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        itemRarityColor(inc.rarity)
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable(
                                                role = Role.Button,
                                                onClickLabel = "Compare $incName",
                                                onClick = { onInspectGearMemory(gearMem) }
                                            )
                                            .padding(vertical = 4.dp, horizontal = 2.dp)
                                            .testTag("sketchbook_story_bundle_item_${gearMem.id}"),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        HearthItemIcon(
                                            slot = inc.slot,
                                            rarity = inc.rarity,
                                            itemName = incName,
                                            size = 24.dp,
                                            itemId = inc.itemId.takeIf { it > 0 },
                                            iconName = inc.iconName
                                        )
                                        Text(
                                            text = incName,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = incColor,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = Icons.Filled.ChevronRight,
                                            contentDescription = null,
                                            tint = palette.accentText.copy(alpha = 0.8f),
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else if (actionHintLabel != null) {
                        Row(
                            modifier = Modifier.padding(top = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = actionHintLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = palette.accentText
                            )
                            Icon(
                                imageVector = Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = palette.accentText,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }

    if (primaryAction != null) {
        Surface(
            onClick = primaryAction,
            shape = RoundedCornerShape(ChronicleCardCornerRadius),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = cardAlpha),
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = modifier.fillMaxWidth()
        ) {
            content()
        }
    } else {
        Surface(
            shape = RoundedCornerShape(ChronicleCardCornerRadius),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = cardAlpha),
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            modifier = modifier.fillMaxWidth()
        ) {
            content()
        }
    }
}

@Composable
private fun CharacterStoryArtwork(
    entry: CharacterStoryEntry,
    marketItems: Map<Int, MarketItemSnapshot>
) {
    val palette = rememberHearthChroniclePalette()
    val size = 40.dp
    val shape = RoundedCornerShape(10.dp)

    when (entry.kind) {
        CharacterStoryMomentKind.FIRST_SNAPSHOT -> {
            val wowClass = entry.wowClass
            if (wowClass != null) {
                Surface(
                    shape = shape,
                    color = palette.pillContainer,
                    border = BorderStroke(1.dp, palette.snapshotBorder),
                    tonalElevation = 0.dp,
                    shadowElevation = 0.dp,
                    modifier = Modifier.size(size)
                ) {
                    Image(
                        painter = painterResource(MaruMascotResolver.portraitDrawableRes(wowClass)),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("sketchbook_story_portrait_${entry.id}")
                    )
                }
                return
            }
        }

        CharacterStoryMomentKind.GEAR_REPLACEMENT,
        CharacterStoryMomentKind.LONG_SERVING_GEAR,
        CharacterStoryMomentKind.SYNC_GEAR_BUNDLE -> {
            val inc = entry.primaryGearMemory?.incomingItem
            if (inc != null) {
                val incName = ItemDisplayResolver.displayName(inc, marketItems).ifBlank { inc.name }
                HearthItemIcon(
                    slot = inc.slot,
                    rarity = inc.rarity,
                    itemName = incName,
                    size = size,
                    itemId = inc.itemId.takeIf { it > 0 },
                    iconName = inc.iconName
                )
                return
            }
        }

        CharacterStoryMomentKind.PROFESSION_MILESTONE -> {
            val profIcon = WowIconResolver.professionIconName(entry.professionName)
            if (profIcon != null) {
                WowIconBadge(
                    iconName = profIcon,
                    size = size,
                    cornerRadius = 10.dp,
                    borderColor = palette.iconBadgeBorder,
                    backgroundColor = palette.iconBadgeContainer
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoStories,
                        contentDescription = null,
                        tint = palette.accentText,
                        modifier = Modifier.size(18.dp)
                    )
                }
                return
            }
            entry.linkedKeepsake?.let { ks ->
                SketchbookKeepsakeThumbnail(
                    kind = ks.kind,
                    isUnlocked = true,
                    cornerRadius = 10.dp,
                    modifier = Modifier.size(size)
                )
                return
            }
        }

        CharacterStoryMomentKind.KEEPSAKE_EARNED,
        CharacterStoryMomentKind.PRIOR_ACHIEVEMENTS -> {
            entry.linkedKeepsake?.let { ks ->
                SketchbookKeepsakeThumbnail(
                    kind = ks.kind,
                    isUnlocked = true,
                    cornerRadius = 10.dp,
                    modifier = Modifier.size(size)
                )
                return
            }
        }

        CharacterStoryMomentKind.LEVEL_MILESTONE -> {
            entry.linkedKeepsake?.let { ks ->
                SketchbookKeepsakeThumbnail(
                    kind = ks.kind,
                    isUnlocked = true,
                    cornerRadius = 10.dp,
                    modifier = Modifier.size(size)
                )
                return
            }
        }

        CharacterStoryMomentKind.ATTUNEMENT_COMPLETED -> {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size)
                    .clip(shape)
                    .background(palette.iconBadgeContainer)
                    .border(1.dp, palette.iconBadgeBorder, shape)
            ) {
                Icon(
                    imageVector = Icons.Filled.Star,
                    contentDescription = null,
                    tint = palette.accentText,
                    modifier = Modifier.size(20.dp)
                )
            }
            return
        }

        CharacterStoryMomentKind.MEMORY_PAGE -> {
            if (entry.professionName != null) {
                val profIcon = WowIconResolver.professionIconName(entry.professionName)
                if (profIcon != null) {
                    WowIconBadge(
                        iconName = profIcon,
                        size = size,
                        cornerRadius = 10.dp,
                        borderColor = palette.iconBadgeBorder,
                        backgroundColor = palette.iconBadgeContainer
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AutoStories,
                            contentDescription = null,
                            tint = palette.accentText,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    return
                }
            }
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(palette.iconBadgeContainer)
            .border(1.dp, palette.iconBadgeBorder, shape)
    ) {
        Icon(
            imageVector = Icons.Filled.AutoStories,
            contentDescription = null,
            tint = palette.accentText,
            modifier = Modifier.size(19.dp)
        )
    }
}

