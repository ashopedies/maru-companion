package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.HearthCompanion
import com.example.data.HearthKeepsakeCategory
import com.example.data.HearthKeepsakeEvalContext
import com.example.data.HearthKeepsakeKind
import com.example.data.HearthKeepsakeRecord
import com.example.data.SketchbookMemoryKind
import com.example.data.SketchbookMemoryRecord
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterStats
import com.example.domain.ForeverCharacter
import com.example.domain.ItemDisplayResolver
import com.example.domain.MarketItemSnapshot
import com.example.domain.computeRawStatDeltaLines
import com.example.domain.formatGoldCompact
import com.example.domain.formatRelativeAge
import com.example.ui.theme.maruTabularFontFamily
import com.example.ui.theme.maruColors

@Composable
fun HearthKeepsakeStoryDialog(
    keepsake: HearthKeepsakeRecord,
    allMatchingKind: List<HearthKeepsakeRecord>,
    onDismiss: () -> Unit
) {
    val others = remember(keepsake, allMatchingKind) {
        allMatchingKind.filterNot { it.id == keepsake.id }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SketchbookKeepsakeThumbnail(
                    kind = keepsake.kind,
                    isUnlocked = true,
                    modifier = Modifier.size(36.dp)
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = keepsake.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (keepsake.isBaselineSighting) {
                            "Baseline sighting"
                        } else {
                            "Confirmed hearth keepsake"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = keepsake.story,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("hearth_keepsake_dialog_story")
                )
                Text(
                    text = "${keepsake.characterName} · ${HearthCompanion.formatHearthDate(keepsake.earnedAtEpochMs)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (others.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                    others.forEach { extra ->
                        Text(
                            text = "${extra.characterName}: ${extra.story}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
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
    val prefix = if (keepsake.isBaselineSighting) "Baseline" else "Unlocked"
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
            HearthKeepsakeKind.SUFFIX_SCAVENGER -> "$prefix · Auctionator suffix price matched"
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
 * Shared Chronicle sheet header used by both Campfire's [MaruSketchbookSheet] and Guild's
 * [GuildLedgerSheet] so both tabs share one cohesive visual system.
 */
@Composable
internal fun HearthChronicleSheetHeader(
    title: String,
    subtitle: String,
    closeContentDescription: String,
    closeButtonTag: String,
    onDismiss: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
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
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f))
                    .border(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.36f),
                        shape = RoundedCornerShape(10.dp)
                    )
            ) {
                Icon(
                    imageVector = Icons.Filled.AutoStories,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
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
}

/**
 * Shared top snapshot card used by both [GuildLedgerSheet] and [MaruSketchbookSheet] to give
 * consistent surface warmth, primary-tinted borders, header pill badge, and progress bar rhythm.
 */
@Composable
internal fun HearthChronicleSnapshotCard(
    title: String,
    badgeText: String,
    progressFraction: Float,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    footerCaption: String? = null,
    compact: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.44f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = if (compact) 14.dp else 16.dp,
                vertical = if (compact) 10.dp else 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = if (compact) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .padding(end = 8.dp)
                )
                HearthMetaPill(
                    text = badgeText,
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            subtitle?.takeIf { it.isNotBlank() }?.let { meta ->
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            LinearProgressIndicator(
                progress = { progressFraction.coerceIn(0f, 1f) },
                color = MaterialTheme.colorScheme.primary,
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
 * Shared section divider + heading rhythm used by both [GuildLedgerSheet] and [MaruSketchbookSheet].
 */
@Composable
internal fun HearthChronicleSectionHeader(
    title: String,
    subtitle: String,
    trailingCount: String? = null,
    trailingPillText: String? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        HorizontalDivider(
            modifier = Modifier.padding(bottom = 4.dp),
            color = MaterialTheme.maruColors.cardBorder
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
                trailingPillText != null -> HearthMetaPill(
                    text = trailingPillText,
                    tint = MaterialTheme.colorScheme.primary
                )
                trailingCount != null -> Text(
                    text = trailingCount,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = maruTabularFontFamily(),
                    color = MaterialTheme.maruColors.mutedText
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
 * Shared warm empty-page card for [GuildLedgerSheet] and [MaruSketchbookSheet].
 */
@Composable
internal fun HearthChronicleEmptyCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f),
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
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

/**
 * Maru's automatic Sketchbook sheet: displays dated pages from the shared hearth while attributing
 * each sketch to the exact character, profession, or vault that produced it, alongside unlocked
 * Hearth Table Keepsakes and why each keepsake unlocked.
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
    keepsakeEvalContext: HearthKeepsakeEvalContext = HearthKeepsakeEvalContext(),
    activeProfessions: List<CharacterProfessionEntry> = emptyList(),
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var filterByActiveHero by remember(activeCharacter?.id) { mutableStateOf(false) }
    var showAllPages by remember(activeCharacter?.id) { mutableStateOf(false) }
    var currentMemoryId by remember(activeCharacter?.id, selectedMemoryId) { mutableStateOf(selectedMemoryId) }
    var pageDirection by remember { mutableIntStateOf(1) }
    var inspectedKeepsake by remember { mutableStateOf<HearthKeepsakeRecord?>(null) }

    val visibleMemories = remember(memories, filterByActiveHero, activeCharacter?.id) {
        val base = if (filterByActiveHero && activeCharacter != null) {
            memories.filter { it.characterId == activeCharacter.id }
        } else {
            memories
        }
        base.sortedWith(
            compareByDescending<SketchbookMemoryRecord> {
                !filterByActiveHero && activeCharacter != null && it.characterId == activeCharacter.id
            }.thenByDescending { it.observedAtEpochMs }
                .thenBy { it.id }
        )
    }

    val visibleKeepsakes = remember(keepsakes, filterByActiveHero, activeCharacter?.id) {
        val base = if (filterByActiveHero && activeCharacter != null) {
            keepsakes.filter { it.characterId == activeCharacter.id }
        } else {
            keepsakes
        }
        base.sortedWith(
            compareByDescending<HearthKeepsakeRecord> {
                !filterByActiveHero && activeCharacter != null && it.characterId == activeCharacter.id
            }.thenByDescending { it.earnedAtEpochMs }
                .thenBy { it.id }
        )
    }

    val currentIndex = remember(visibleMemories, currentMemoryId) {
        visibleMemories.indexOfFirst { it.id == currentMemoryId }.takeIf { it >= 0 } ?: 0
    }
    val currentMemory = visibleMemories.getOrNull(currentIndex)

    LaunchedEffect(currentMemory?.id) {
        if (currentMemory != null && currentMemory.id != selectedMemoryId) {
            onSelectedMemoryChange(currentMemory.id)
        }
    }

    inspectedKeepsake?.let { activeKs ->
        HearthKeepsakeStoryDialog(
            keepsake = activeKs,
            allMatchingKind = keepsakes.filter { it.kind == activeKs.kind },
            onDismiss = { inspectedKeepsake = null }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .testTag("maru_sketchbook_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HearthChronicleSheetHeader(
                title = "Maru's Sketchbook",
                subtitle = "Automatic pages & hearth keepsakes",
                closeContentDescription = "Close sketchbook",
                closeButtonTag = "close_sketchbook_sheet",
                onDismiss = onDismiss
            )

            if (memories.isNotEmpty() || keepsakes.isNotEmpty()) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (activeCharacter != null) {
                        val totalAll = memories.size + keepsakes.size
                        FilterChip(
                            selected = !filterByActiveHero,
                            onClick = { filterByActiveHero = false },
                            label = { Text("All hearth ($totalAll)") },
                            modifier = Modifier.testTag("sketchbook_filter_all")
                        )
                        val heroCount = memories.count { it.characterId == activeCharacter.id } +
                            keepsakes.count { it.characterId == activeCharacter.id }
                        FilterChip(
                            selected = filterByActiveHero,
                            onClick = { filterByActiveHero = true },
                            label = { Text("${activeCharacter.name} ($heroCount)") },
                            modifier = Modifier.testTag("sketchbook_filter_hero")
                        )
                    }
                    if (memories.isNotEmpty()) {
                        FilterChip(
                            selected = showAllPages,
                            onClick = { showAllPages = !showAllPages },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.ViewAgenda,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            label = { Text(if (showAllPages) "Single page" else "All pages") },
                            modifier = Modifier.testTag("sketchbook_view_mode_toggle")
                        )
                    }
                }
            }

            val unlockedByKind = remember(visibleKeepsakes) {
                visibleKeepsakes.associateBy { it.kind }
            }
            val totalKinds = HearthKeepsakeKind.entries.size
            val keepsakeProgress = if (totalKinds > 0) {
                unlockedByKind.size.toFloat() / totalKinds.toFloat()
            } else {
                0f
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .testTag("sketchbook_lazy_list"),
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "sketchbook_snapshot_card") {
                    val snapshotTitle = if (filterByActiveHero && activeCharacter != null) {
                        activeCharacter.name
                    } else {
                        activeCharacter?.let { "${it.name} · Shared Hearth" } ?: "Shared Hearth"
                    }
                    val pagesLabel = "${visibleMemories.size} sketch page${if (visibleMemories.size == 1) "" else "s"}"
                    val keepsakesLabel = "${visibleKeepsakes.size} keepsake${if (visibleKeepsakes.size == 1) "" else "s"} logged"
                    HearthChronicleSnapshotCard(
                        title = snapshotTitle,
                        badgeText = "${unlockedByKind.size} / $totalKinds keepsakes",
                        progressFraction = keepsakeProgress,
                        footerCaption = "$pagesLabel · $keepsakesLabel",
                        compact = true,
                        modifier = Modifier.testTag("sketchbook_snapshot_card")
                    )
                }

                if (visibleMemories.isEmpty() && visibleKeepsakes.isEmpty()) {
                    item(key = "sketchbook_empty") {
                        HearthChronicleEmptyCard(
                            title = "Blank pages waiting for your next session",
                            body = "Maru automatically sketches gear swaps, level-ups, profession milestones, keepsakes, and fresh vault snapshots here.",
                            modifier = Modifier.testTag("sketchbook_empty")
                        )
                    }
                } else if (visibleMemories.isNotEmpty() && !showAllPages && currentMemory != null) {
                    item(key = "sketchbook_pager_controls") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    val prev = visibleMemories.getOrNull(currentIndex - 1) ?: return@OutlinedButton
                                    pageDirection = -1
                                    currentMemoryId = prev.id
                                    onSelectedMemoryChange(prev.id)
                                },
                                enabled = currentIndex > 0,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("sketchbook_prev_page_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ChevronLeft,
                                    contentDescription = "Previous page",
                                    modifier = Modifier.size(18.dp)
                                )
                                Text("Prev")
                            }
                            Text(
                                text = "Page ${currentIndex + 1} of ${visibleMemories.size}",
                                style = MaterialTheme.typography.labelLarge,
                                fontFamily = maruTabularFontFamily(),
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("sketchbook_page_indicator")
                            )
                            OutlinedButton(
                                onClick = {
                                    val next = visibleMemories.getOrNull(currentIndex + 1) ?: return@OutlinedButton
                                    pageDirection = 1
                                    currentMemoryId = next.id
                                    onSelectedMemoryChange(next.id)
                                },
                                enabled = currentIndex < visibleMemories.lastIndex,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("sketchbook_next_page_btn")
                            ) {
                                Text("Next")
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = "Next page",
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    item(key = "sketchbook_active_page") {
                        AnimatedContent(
                            targetState = currentMemory,
                            transitionSpec = {
                                if (reducedMotion) {
                                    EnterTransition.None togetherWith ExitTransition.None
                                } else {
                                    val dir = pageDirection
                                    (slideInHorizontally(animationSpec = tween(200)) { fullWidth -> dir * (fullWidth / 4) } + fadeIn(tween(180)))
                                        .togetherWith(
                                            slideOutHorizontally(animationSpec = tween(160)) { fullWidth -> -dir * (fullWidth / 4) } + fadeOut(tween(150))
                                        )
                                }
                            },
                            label = "sketchbook_page_turn"
                        ) { mem ->
                            val hasGearCompare = mem.kind == SketchbookMemoryKind.GEAR_CHANGE && mem.incomingItem != null
                            val inspectPage: () -> Unit = {
                                if (hasGearCompare) {
                                    onSelectedMemoryChange(mem.id)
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

                            Surface(
                                onClick = inspectPage,
                                enabled = hasGearCompare,
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.44f),
                                border = BorderStroke(
                                    width = 1.dp,
                                    color = if (hasGearCompare) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                    } else {
                                        MaterialTheme.maruColors.cardBorder
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("sketchbook_memory_${mem.id}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        HearthMetaPill(
                                            text = mem.characterName,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = "${HearthCompanion.formatHearthDate(mem.observedAtEpochMs)} · ${formatRelativeAge(mem.observedAtEpochMs, nowMs)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.maruColors.mutedText,
                                            modifier = Modifier.testTag("sketchbook_page_date")
                                        )
                                    }

                                    Text(
                                        text = mem.headline,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = mem.caption,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)

                                    when (mem.kind) {
                                        SketchbookMemoryKind.GEAR_CHANGE -> {
                                            val outgoingName = mem.outgoingItem?.let { ItemDisplayResolver.displayName(it, marketItems) }
                                                ?: mem.incomingItem?.slot?.label?.let { "Empty $it slot" }
                                                ?: "Previous item"
                                            val incomingName = mem.incomingItem?.let { ItemDisplayResolver.displayName(it, marketItems) }
                                                ?: "Equipped item"
                                            Surface(
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                                border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(12.dp),
                                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = "$outgoingName → $incomingName",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    val deltaText = mem.scoreDeltaPoints?.let { delta ->
                                                        val roleLabel = mem.scoreRoleLabel ?: "Saved score"
                                                        "$roleLabel: ${"%+.2f pts".format(delta)}"
                                                    } ?: "Saved item swap (score breakdown unavailable at observation)"
                                                    Text(
                                                        text = deltaText,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        fontFamily = maruTabularFontFamily(),
                                                        color = MaterialTheme.colorScheme.primary,
                                                        fontWeight = FontWeight.SemiBold,
                                                        modifier = Modifier.testTag("sketchbook_page_score_delta")
                                                    )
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
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    }
                                                }
                                            }
                                            if (hasGearCompare) {
                                                OutlinedButton(
                                                    onClick = inspectPage,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .heightIn(min = 48.dp)
                                                        .testTag("sketchbook_inspect_gear_btn")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Filled.CompareArrows,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text("Open saved item comparison")
                                                }
                                            }
                                        }

                                        SketchbookMemoryKind.PROFESSION_MILESTONE,
                                        SketchbookMemoryKind.PROFESSION_GAIN -> {
                                            val prof = mem.professionName ?: "Profession"
                                            val progression = when {
                                                mem.oldSkill != null && mem.newSkill != null -> "$prof ${mem.oldSkill} → ${mem.newSkill}"
                                                mem.newSkill != null -> "$prof ${mem.newSkill}"
                                                else -> prof
                                            }
                                            Text(
                                                text = if (mem.isMilestoneCrossing) "$progression · Milestone crossed" else progression,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontFamily = maruTabularFontFamily(),
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }

                                        SketchbookMemoryKind.LEVEL_UP -> {
                                            if (mem.oldLevel != null && mem.newLevel != null) {
                                                Text(
                                                    text = "Level ${mem.oldLevel} → ${mem.newLevel}",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontFamily = maruTabularFontFamily(),
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }

                                        SketchbookMemoryKind.BANK_INSIGHT -> {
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
                                                    text = "Observed around $recipe",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }

                                        SketchbookMemoryKind.FRIEND_PAIRED -> {
                                            Text(
                                                text = "Companion pairing logged for ${mem.characterName}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else if (visibleMemories.isNotEmpty()) {
                    items(visibleMemories, key = { "index_${it.id}" }) { mem ->
                        Surface(
                            onClick = {
                                currentMemoryId = mem.id
                                onSelectedMemoryChange(mem.id)
                                showAllPages = false
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.44f),
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (mem.id == currentMemory?.id) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.maruColors.cardBorder
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("sketchbook_index_${mem.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    HearthMetaPill(
                                        text = mem.characterName,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "${HearthCompanion.formatHearthDate(mem.observedAtEpochMs)} · ${formatRelativeAge(mem.observedAtEpochMs, nowMs)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.maruColors.mutedText
                                    )
                                }
                                Text(
                                    text = mem.headline,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = mem.caption,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                item(key = "hearth_table_keepsakes_header") {
                    HearthChronicleSectionHeader(
                        title = "Hearth Keepsakes",
                        subtitle = "Permanent relics unlocked by leveling, crafting, economy, and daily Hearth habits",
                        trailingPillText = "${unlockedByKind.size} / $totalKinds unlocked",
                        modifier = Modifier
                            .padding(top = if (visibleMemories.isNotEmpty() || visibleKeepsakes.isEmpty()) 4.dp else 0.dp)
                            .testTag("sketchbook_keepsakes_section")
                    )
                }

                HearthKeepsakeCategory.entries.forEach { category ->
                    val categoryKinds = HearthKeepsakeKind.entries.filter { it.category == category }
                    val categoryUnlockedCount = categoryKinds.count { it in unlockedByKind }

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
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "$categoryUnlockedCount / ${categoryKinds.size}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = maruTabularFontFamily(),
                                color = MaterialTheme.maruColors.mutedText
                            )
                        }
                    }

                    items(
                        items = categoryKinds,
                        key = { kind ->
                            val unlocked = unlockedByKind[kind]
                            if (unlocked != null) "keepsake_${unlocked.id}" else "keepsake_slot_${kind.name.lowercase()}"
                        }
                    ) { kind ->
                        val ks = unlockedByKind[kind]
                        val isUnlocked = ks != null
                        val isNew = ks != null && ks.id in unseenKeepsakeIds
                        val progress = remember(kind, activeCharacter, activeProfessions, keepsakeEvalContext, ks, nowMs) {
                            HearthCompanion.resolveKeepsakeProgress(
                                kind = kind,
                                hero = activeCharacter,
                                professions = activeProfessions,
                                context = keepsakeEvalContext,
                                unlockedRecord = ks,
                                nowMs = nowMs
                            )
                        }
                        Surface(
                            onClick = {
                                if (ks != null) {
                                    inspectedKeepsake = ks
                                    onInspectKeepsake?.invoke(ks)
                                }
                            },
                            enabled = isUnlocked,
                            shape = RoundedCornerShape(14.dp),
                            color = if (isUnlocked) {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.44f)
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f)
                            },
                            border = BorderStroke(
                                width = if (isNew) 1.25.dp else 1.dp,
                                color = when {
                                    isNew -> MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                                    isUnlocked -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                    else -> MaterialTheme.maruColors.cardBorder.copy(alpha = 0.55f)
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag(
                                    if (ks != null) "sketchbook_keepsake_${ks.id}"
                                    else "sketchbook_keepsake_slot_${kind.name.lowercase()}"
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp)
                                    .testTag("sketchbook_keepsake_kind_${kind.name.lowercase()}"),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                SketchbookKeepsakeThumbnail(
                                    kind = kind,
                                    isUnlocked = isUnlocked,
                                    modifier = Modifier.size(46.dp)
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = ks?.title ?: kind.defaultTitle,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isUnlocked) {
                                                MaterialTheme.colorScheme.onSurface
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(end = 6.dp)
                                        )
                                        if (ks != null && ks.id in unseenKeepsakeIds) {
                                            HearthMetaPill(
                                                text = "New",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.testTag("sketchbook_keepsake_new_${ks.id}")
                                            )
                                        } else {
                                            HearthMetaPill(
                                                text = when {
                                                    isUnlocked -> "Unlocked"
                                                    progress.isFutureGoal -> "Upcoming"
                                                    else -> "Locked"
                                                },
                                                tint = if (isUnlocked) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.maruColors.mutedText
                                                }
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (ks != null) keepsakeUnlockTriggerLabel(ks) else kind.unlockRequirement,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isUnlocked) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.maruColors.mutedText
                                        },
                                        modifier = if (ks != null) {
                                            Modifier.testTag("sketchbook_keepsake_trigger_${ks.id}")
                                        } else {
                                            Modifier
                                        }
                                    )
                                    if (!isUnlocked) {
                                        Text(
                                            text = progress.label,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontFamily = maruTabularFontFamily()
                                            ),
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (progress.isFutureGoal) {
                                                MaterialTheme.maruColors.mutedText
                                            } else {
                                                MaterialTheme.colorScheme.onSurface
                                            },
                                            modifier = Modifier.testTag(
                                                "sketchbook_keepsake_progress_label_${kind.name.lowercase()}"
                                            )
                                        )
                                        if (!progress.isFutureGoal) {
                                            LinearProgressIndicator(
                                                progress = { progress.fraction },
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                                trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(top = 1.dp, bottom = 2.dp)
                                                    .height(5.dp)
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .testTag("sketchbook_keepsake_progress_${kind.name.lowercase()}")
                                            )
                                        }
                                        progress.detail?.takeIf { it.isNotBlank() }?.let { detailText ->
                                            Text(
                                                text = detailText,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = maruTabularFontFamily()
                                                ),
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.88f)
                                            )
                                        }
                                    }
                                    Text(
                                        text = kind.flavorText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (ks != null) {
                                        Text(
                                            text = ks.story,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.testTag("sketchbook_keepsake_story_${ks.id}")
                                        )
                                        Text(
                                            text = "${ks.characterName} · ${HearthCompanion.formatHearthDate(ks.earnedAtEpochMs)} · ${kind.placementLabel}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.maruColors.mutedText
                                        )
                                    } else {
                                        Text(
                                            text = "Hearth spot · ${kind.placementLabel}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.maruColors.mutedText
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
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
            scoringAssumptions = "Immutable historical snapshot recorded on $observedDate for ${sketch.characterName}.",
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
