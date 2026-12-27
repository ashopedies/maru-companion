package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.GuildChronicleGuildRecord
import com.example.data.GuildFamiliarity
import com.example.data.GuildMemberOwner
import com.example.data.GuildMemberPlanningNote
import com.example.data.GuildPlanning
import com.example.data.GuildPlanningRole
import com.example.domain.ItemDisplayResolver
import com.example.domain.MarketItemSnapshot
import com.example.domain.formatRelativeAge
import com.example.ui.GuildmateInspectionState
import com.example.ui.theme.maruTabularFontFamily
import com.example.ui.theme.maruColors

/**
 * Strictly read-only inspection sheet for a guildmate's public Forever Armory profile,
 * with local guild-planning controls (Mine/Friend's, usual & secondary role, pairing)
 * that never mutate the user's active character, Gear scoring preference, or market pool.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GuildmateReadOnlySheet(
    state: GuildmateInspectionState,
    marketItems: Map<Int, MarketItemSnapshot>,
    alreadySavedAsCharacter: Boolean,
    onAddAsMyCharacter: () -> Unit,
    onDismiss: () -> Unit,
    planningNote: GuildMemberPlanningNote? = null,
    activeCharacterName: String? = null,
    isPairedWithActive: Boolean = false,
    isActiveCharacterSelf: Boolean = false,
    onUpdatePlanningNote: ((owner: GuildMemberOwner?, usualRole: GuildPlanningRole?, secondaryRole: GuildPlanningRole?) -> Unit)? = null,
    onTogglePairWithActive: (() -> Unit)? = null,
    guildChronicle: GuildChronicleGuildRecord? = null,
    nowMs: Long = System.currentTimeMillis()
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("guildmate_readonly_sheet")
    ) {
        GuildmateReadOnlySheetContent(
            state = state,
            marketItems = marketItems,
            alreadySavedAsCharacter = alreadySavedAsCharacter,
            onAddAsMyCharacter = onAddAsMyCharacter,
            onDismiss = onDismiss,
            planningNote = planningNote,
            activeCharacterName = activeCharacterName,
            isPairedWithActive = isPairedWithActive,
            isActiveCharacterSelf = isActiveCharacterSelf,
            onUpdatePlanningNote = onUpdatePlanningNote,
            onTogglePairWithActive = onTogglePairWithActive,
            guildChronicle = guildChronicle,
            nowMs = nowMs
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GuildmateReadOnlySheetContent(
    state: GuildmateInspectionState,
    marketItems: Map<Int, MarketItemSnapshot>,
    alreadySavedAsCharacter: Boolean,
    onAddAsMyCharacter: () -> Unit,
    onDismiss: () -> Unit,
    planningNote: GuildMemberPlanningNote? = null,
    activeCharacterName: String? = null,
    isPairedWithActive: Boolean = false,
    isActiveCharacterSelf: Boolean = false,
    onUpdatePlanningNote: ((owner: GuildMemberOwner?, usualRole: GuildPlanningRole?, secondaryRole: GuildPlanningRole?) -> Unit)? = null,
    onTogglePairWithActive: (() -> Unit)? = null,
    guildChronicle: GuildChronicleGuildRecord? = null,
    nowMs: Long = System.currentTimeMillis()
) {
    val preview = state.preview
    val cached = state.cachedProfile
    val displayName = preview?.character?.name ?: cached?.name ?: state.member.name
    val baseReconciledLevel = GuildPlanning.reconcileVerifiedLevel(
        rosterLevel = state.member.level,
        rosterObservedAtMs = state.rosterObservedAtMs,
        profileLevel = cached?.level,
        profileObservedAtMs = cached?.lastCheckedAtEpochMs ?: 0L
    )
    val resolvedLevel = if (preview != null) {
        GuildPlanning.reconcileVerifiedLevel(
            rosterLevel = baseReconciledLevel,
            rosterObservedAtMs = maxOf(state.rosterObservedAtMs, cached?.lastCheckedAtEpochMs ?: 0L),
            profileLevel = preview.character.level,
            profileObservedAtMs = preview.fetchedAtEpochMs
        )
    } else {
        baseReconciledLevel
    }
    val displayLevelLabel = resolvedLevel?.let { "Lv $it" } ?: "Level unknown"
    val displayClass = preview?.character?.wowClass ?: cached?.wowClass ?: state.member.wowClass
    val rankLabel = state.member.displayRank

    val effectiveTalentTrees = preview?.talentTrees?.takeIf { it.isNotEmpty() }
        ?: cached?.talentTrees.orEmpty()
    val effectiveRawSpec = preview?.character?.spec
        ?.takeIf { it.isNotBlank() && !it.equals("Unknown", true) }
        ?: cached?.verifiedSpec
        ?: state.member.rosterSpecName
    val specState = remember(displayClass, effectiveRawSpec, effectiveTalentTrees) {
        GuildPlanning.resolveSpecState(
            wowClass = displayClass,
            rawSpec = effectiveRawSpec,
            talentTrees = effectiveTalentTrees
        )
    }
    val effectiveProfessions = remember(preview?.professions, cached?.professions) {
        val raw = preview?.professions?.takeIf { it.isNotEmpty() } ?: cached?.professions.orEmpty()
        raw.map { p ->
            val canon = GuildPlanning.canonicalProfessionName(p.name)
            p.copy(
                name = canon.ifBlank { p.name },
                isPrimary = !GuildPlanning.isSecondaryProfession(canon)
            )
        }.sortedWith(
            compareByDescending<com.example.data.ArmoryProfessionSnapshot> { it.isPrimary }
                .thenByDescending { it.skillPoints }
                .thenBy { it.name.lowercase() }
        )
    }
    val blizzardUpdatedIso = preview?.blizzardLastUpdatedIso ?: cached?.blizzardLastUpdatedIso
    val lastCheckedMs = preview?.fetchedAtEpochMs ?: cached?.lastCheckedAtEpochMs?.takeIf { it > 0L }
    val reducedMotion = rememberReducedMotion()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        // Explicit read-only notice banner
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("guildmate_readonly_badge")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.Visibility,
                    contentDescription = "Read-only profile",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Read-only guildmate profile · keeps your active hero, Gear scoring, and market unchanged",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Identity header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    displayClass?.let { wowClass ->
                        WowIconBadge(
                            iconName = com.example.domain.WowIconResolver.classIconName(wowClass),
                            size = 28.dp,
                            cornerRadius = 7.dp,
                            borderColor = wowClass.color.copy(alpha = 0.85f),
                            borderWidth = 1.25.dp,
                            backgroundColor = wowClass.color.copy(alpha = 0.16f),
                            contentDescription = null,
                            iconTestTag = "guildmate_sheet_class_icon",
                            fallback = {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(wowClass.color)
                                )
                            }
                        )
                    }
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .testTag("guildmate_sheet_name")
                    )
                    planningNote?.owner?.let { owner ->
                        HearthInkStampBadge(
                            stampKey = owner.name,
                            reducedMotion = reducedMotion,
                            modifier = Modifier.testTag("guildmate_owner_ink_stamp")
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.testTag("guildmate_sheet_owner_badge")
                            ) {
                                Text(
                                    text = owner.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
                val subtitleParts = buildList {
                    add(if (displayClass != null) "$displayLevelLabel ${displayClass.displayName}" else displayLevelLabel)
                    specState.canonicalSpec?.let { add(it) }
                    add("<${state.guildName}>")
                    rankLabel?.let { add(it) }
                    add(state.region.code)
                }
                Text(
                    text = subtitleParts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("guildmate_sheet_close_icon")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Close guildmate profile",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Verified Armory spec & timestamps card (shown from live preview OR cached fallback)
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("guildmate_sheet_spec_card")
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Armory spec and freshness",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )
                val specLine = when {
                    specState.canonicalSpec != null -> {
                        val split = specState.splitLabel?.let { " ($it)" }.orEmpty()
                        "${specState.canonicalSpec}${displayClass?.let { " ${it.displayName}" }.orEmpty()}$split"
                    }
                    specState.isAmbiguous -> {
                        val split = specState.splitLabel?.let { " ($it)" }.orEmpty()
                        "Ambiguous talent split$split — no single spec inferred"
                    }
                    else -> "${displayClass?.displayName ?: "Class"} · Spec unknown"
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val specIcon = displayClass?.let { cls ->
                        com.example.domain.WowIconResolver.specIconName(cls, specState.canonicalSpec)
                            ?: com.example.domain.WowIconResolver.classIconName(cls)
                    }
                    if (specIcon != null && displayClass != null) {
                        WowIconBadge(
                            iconName = specIcon,
                            size = 22.dp,
                            cornerRadius = 6.dp,
                            borderColor = displayClass.color.copy(alpha = 0.75f),
                            backgroundColor = displayClass.color.copy(alpha = 0.14f),
                            contentDescription = null,
                            iconTestTag = "guildmate_sheet_spec_icon",
                            fallback = {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(displayClass.color)
                                )
                            }
                        )
                    }
                    Text(
                        text = specLine,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("guildmate_sheet_verified_spec")
                    )
                }
                val sourceRole = GuildPlanning.parseSourceReportedRole(state.member.rosterRoleRaw)
                val inferredText = when {
                    sourceRole != null ->
                        "Reported by Armory: ${sourceRole.label}"
                    specState.inferredRole != null ->
                        "Likely ${specState.inferredRole.label.lowercase()} (from Armory spec)"
                    specState.canonicalSpec != null ->
                        "Role unknown from ${specState.canonicalSpec} — set your own note below if helpful."
                    else ->
                        "Role unknown from class alone or missing talents."
                }
                Text(
                    text = inferredText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val timestampParts = buildList {
                    lastCheckedMs?.let { add("Maru checked ${formatRelativeAge(it, nowMs)}") }
                    blizzardUpdatedIso?.let { iso ->
                        add("Blizzard updated ${iso.take(10)}")
                    }
                }
                if (timestampParts.isNotEmpty()) {
                    Text(
                        text = timestampParts.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText,
                        modifier = Modifier.testTag("guildmate_sheet_timestamps")
                    )
                }
            }
        }

        // Only from the guild this member was opened from; the active guild can change underneath the sheet.
        val history = remember(guildChronicle, state.member.normalizedSlug, state.guildName, state.region) {
            guildChronicle
                ?.takeIf { it.region == state.region && it.name.equals(state.guildName, ignoreCase = true) }
                ?.let { GuildFamiliarity.memberHistory(it, state.member.normalizedSlug) }
        }
        history?.let { GuildmateLedgerCard(it) }

        // Local two-player planning controls (owner, usual role, optional second role, pairing)
        if (onUpdatePlanningNote != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("guildmate_sheet_planning_card")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Your local planning note",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Saved on your phone for guild planning only — never shown as your friend's declaration and never changes Gear rankings.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText
                    )

                    // Ownership selector: Mine / Friend's
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Character belongs to",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GuildMemberOwner.entries.forEach { option ->
                                val selected = planningNote?.owner == option
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        onUpdatePlanningNote(
                                            if (selected) null else option,
                                            planningNote?.usualRole,
                                            planningNote?.secondaryRole
                                        )
                                    },
                                    label = { Text(option.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("guildmate_owner_${option.name.lowercase()}")
                                )
                            }
                        }
                    }

                    // Usually plays (primary role)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Usually plays with us",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GuildPlanningRole.entries.forEach { role ->
                                val selected = planningNote?.usualRole == role
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        val nextPrimary = if (selected) null else role
                                        val nextSecondary = planningNote?.secondaryRole?.takeIf { it != nextPrimary }
                                        onUpdatePlanningNote(planningNote?.owner, nextPrimary, nextSecondary)
                                    },
                                    label = { Text(role.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("guildmate_usual_role_${role.name.lowercase()}")
                                )
                            }
                        }
                    }

                    // Optional second role (for hybrids / switchers)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Optional second role (switches to)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            GuildPlanningRole.entries.forEach { role ->
                                val isPrimary = planningNote?.usualRole == role
                                val selected = planningNote?.secondaryRole == role
                                FilterChip(
                                    selected = selected,
                                    enabled = !isPrimary,
                                    onClick = {
                                        val nextSecondary = if (selected) null else role
                                        onUpdatePlanningNote(planningNote?.owner, planningNote?.usualRole, nextSecondary)
                                    },
                                    label = {
                                        Text(
                                            when (role) {
                                                GuildPlanningRole.HEALER -> "Also heals"
                                                GuildPlanningRole.TANK -> "Also tanks"
                                                GuildPlanningRole.DAMAGE -> "Also damage"
                                            }
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("guildmate_secondary_role_${role.name.lowercase()}")
                                )
                            }
                        }
                    }

                    // Quick pair toggle with active character
                    if (!isActiveCharacterSelf && !activeCharacterName.isNullOrBlank() && onTogglePairWithActive != null) {
                        OutlinedButton(
                            onClick = onTogglePairWithActive,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("guildmate_pair_toggle_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Handshake,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(6.dp))
                            Text(
                                text = if (isPairedWithActive) {
                                    "Paired with $activeCharacterName · Unpair"
                                } else {
                                    "Pair with $activeCharacterName"
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Loading / Unavailable / Error status notices (never hide cached professions below!)
        if (state.isLoading) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp
                )
                Text(
                    text = if (cached != null) {
                        "Refreshing public Armory profile (showing cached details below)…"
                    } else {
                        "Loading public Forever Armory profile…"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (state.profileUnavailableNote != null) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("guildmate_sheet_unavailable")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Public Armory profile not published",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = state.profileUnavailableNote,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (state.errorMessage != null) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("guildmate_sheet_error")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Could not load fresh Armory profile",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = state.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Known professions (from live preview OR cached fallback, including secondary professions)
        if (effectiveProfessions.isNotEmpty()) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("guildmate_sheet_professions_card")
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Professions",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                    effectiveProfessions.forEach { prof ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                val profIcon = com.example.domain.WowIconResolver.professionIconName(prof.name)
                                if (profIcon != null) {
                                    WowIconBadge(
                                        iconName = profIcon,
                                        size = 22.dp,
                                        cornerRadius = 5.dp,
                                        borderColor = MaterialTheme.maruColors.cardBorder,
                                        backgroundColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                        contentDescription = null,
                                        fallback = {
                                            Text(
                                                text = prof.name.take(1).uppercase(),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    )
                                }
                                Text(
                                    text = prof.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (!prof.isPrimary) {
                                    Text(
                                        text = "Secondary",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.maruColors.mutedText
                                    )
                                }
                            }
                            HearthInkStampBadge(
                                stampKey = "${prof.name}:${prof.skillPoints}",
                                reducedMotion = reducedMotion
                            ) {
                                Text(
                                    text = GuildPlanning.formatProfessionSkill(prof.skillPoints, prof.maxSkillPoints),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontFamily = maruTabularFontFamily(),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    Text(
                        text = "Skill level only — Blizzard Armory does not expose individual known recipes.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText
                    )
                }
            }
        }

        // Talents summary (from live preview OR cached fallback)
        val talentsSummary = preview?.character?.talentsSummary
            ?.takeIf { it.isNotBlank() }
            ?: cached?.talentsSummary?.takeIf { it.isNotBlank() }
            ?: effectiveTalentTrees
                .takeIf { it.isNotEmpty() }
                ?.joinToString(" / ") { "${ItemDisplayResolver.canonicalSpecName(it.id, it.name)} ${it.spent}" }
        if (!talentsSummary.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Talents",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText
                    )
                    Text(
                        text = talentsSummary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Equipped gear list (canonical English item names via ItemDisplayResolver)
        if (preview != null && preview.character.equippedItems.isNotEmpty()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.testTag("guildmate_sheet_gear_list")
            ) {
                Text(
                    text = "Equipped gear (${preview.character.equippedItems.size} slots)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                preview.character.equippedItems.forEach { item ->
                    val resolved = ItemDisplayResolver.resolve(
                        itemId = item.itemId,
                        rawName = item.name,
                        sourceLocale = preview.locale,
                        marketItems = marketItems
                    )
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.75.dp, MaterialTheme.maruColors.cardBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = resolved.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = itemRarityColor(item.rarity),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "${item.slot.label} · iLvl ${item.itemLevel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.maruColors.mutedText
                                )
                            }
                            resolved.importedSubtitle?.let { subtitle ->
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.maruColors.mutedText
                                )
                            }
                            item.enchantName?.takeIf { it.isNotBlank() }?.let { enchant ->
                                Text(
                                    text = "Enchant: $enchant",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.maruColors.dealGreen
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)

        // Explicit opt-in action row (omit dead-end Add action when no public Armory profile exists)
        val canAddAsCharacter = preview != null || state.member.hasPublicArmoryProfile
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier
                    .then(if (!canAddAsCharacter) Modifier.fillMaxWidth() else Modifier)
                    .heightIn(min = 48.dp)
                    .testTag("guildmate_close_button")
            ) {
                Text("Close")
            }
            if (canAddAsCharacter) {
                Button(
                    onClick = onAddAsMyCharacter,
                    enabled = !state.isLoading,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("guildmate_add_as_character_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PersonAdd,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        text = if (alreadySavedAsCharacter) "Open / refresh in my roster" else "Add as my character",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
    }
}
