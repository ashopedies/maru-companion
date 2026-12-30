package com.example.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Handshake
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import com.example.ui.components.GuildPartnerPickerBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.gestures.animateScrollBy
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ActiveGuildSelection
import com.example.data.FollowedGuildRecord
import com.example.data.GuildCharacterPairing
import com.example.data.GuildHallSceneResolver
import com.example.data.GuildHallSceneState
import com.example.data.GuildHallTimeAmbience
import com.example.data.GuildLedger
import com.example.data.GuildMemberOwner
import com.example.data.GuildMilestoneKind
import com.example.data.GuildPlanning
import com.example.data.GuildPlanningRole
import com.example.data.GuildProfessionDirectory
import com.example.data.GuildProfessionGroup
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.ResolvedGuildMember
import com.example.domain.DataFreshnessPolicy
import com.example.domain.FreshnessSource
import com.example.domain.WowClass
import com.example.domain.WowRegion
import com.example.domain.formatRelativeAge
import com.example.ui.MaruUiState
import com.example.ui.components.GuildHallSceneCard
import com.example.ui.components.HearthInkStampBadge
import com.example.ui.components.MaruMascotResolver
import com.example.ui.components.MaruSyncActionButton
import com.example.ui.components.MaruSyncButtonSize
import com.example.ui.components.rememberForegroundResumeTick
import com.example.ui.components.rememberGuildHallTimeAmbience
import com.example.ui.components.rememberReducedMotion
import com.example.ui.theme.maruTabularFontFamily
import com.example.ui.theme.maruColors
import com.example.ui.theme.wowClassBorderAccent
import com.example.ui.theme.wowClassTagColors
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GuildScreen(
    uiState: MaruUiState,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    nearLevelOnly: Boolean,
    onNearLevelOnlyChange: (Boolean) -> Unit,
    onBack: () -> Unit = {},
    onFollowGuild: (WowRegion, String, String?) -> Unit,
    onSyncGuild: (String) -> Unit,
    onSelectManualGuild: (String?) -> Unit,
    onInspectGuildmate: (GuildRosterMemberSnapshot, String, WowRegion) -> Unit,
    onOpenArmory: () -> Unit,
    onSetGuildPairing: (guildKey: String, activeCharacterId: String, partnerSlug: String?, nextPlayNote: String) -> Unit = { _, _, _, _ -> },
    onRefreshGuildProfiles: (guildKey: String) -> Unit = {},
    onSearchGuilds: (WowRegion, String) -> Unit = { _, _ -> },
    onUnfollowGuild: (String) -> Unit = {},
    onAcknowledgeGuildHallEvent: (String) -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    isOfflineOverride: Boolean? = null,
    nowMs: Long? = null,
    isTabActive: Boolean = true,
    clock: (() -> Long)? = null
) {
    val context = LocalContext.current
    val isOffline = isOfflineOverride ?: rememberIsDeviceOffline(context)
    val reducedMotion = rememberReducedMotion()
    val activeHero = uiState.activeCharacter
    val foregroundResumeTick = rememberForegroundResumeTick(enabled = nowMs == null)
    val currentNowMs = nowMs ?: remember(
        foregroundResumeTick,
        activeHero?.id,
        uiState.followedGuilds,
        uiState.cachedGuildMemberProfiles,
        uiState.selectedManualGuildKey
    ) { System.currentTimeMillis() }
    val hallTimeAmbience = rememberGuildHallTimeAmbience(nowMs = nowMs, resumeTick = foregroundResumeTick, clock = clock)

    var selectedRoleFilter by rememberSaveable { mutableStateOf<GuildPlanningRole?>(null) }
    var expandedProfessionName by rememberSaveable { mutableStateOf<String?>(null) }
    var showMissingProfiles by rememberSaveable { mutableStateOf(false) }
    var showGuildSearch by rememberSaveable { mutableStateOf(false) }
    val levelUpScope = androidx.compose.runtime.rememberCoroutineScope()
    var guildPendingUnfollow by remember { mutableStateOf<FollowedGuildRecord?>(null) }
    var inlineGuildSearchRegion by remember(uiState.region) { mutableStateOf(uiState.region) }
    var inlineGuildSearchInput by rememberSaveable { mutableStateOf(uiState.guildSearchQuery) }

    val selection = remember(
        activeHero,
        uiState.savedArmoryProfile,
        uiState.followedGuilds,
        uiState.region,
        uiState.selectedManualGuildKey
    ) {
        GuildLedger.resolveActiveGuildSelection(
            activeCharacter = activeHero,
            savedArmoryProfile = uiState.savedArmoryProfile,
            followedGuilds = uiState.followedGuilds,
            fallbackRegion = uiState.region,
            manualSelectedGuildKey = uiState.selectedManualGuildKey
        )
    }

    val guild = selection.resolvedGuild
    val latest = guild?.latest
    val activeLevel = activeHero?.level?.takeIf { it in 1..60 }
    val activeSlug = remember(activeHero?.name, uiState.savedArmoryProfile?.armoryUrl, activeHero?.region) {
        GuildLedger.extractCharacterSlug(
            rawUrl = uiState.savedArmoryProfile?.armoryUrl,
            fallbackName = activeHero?.name,
            region = activeHero?.region
        ).takeIf { it.isNotBlank() }
    }

    val resolvedMembers = remember(
        guild,
        activeHero?.id,
        activeHero?.name,
        activeSlug,
        uiState.savedArmoryProfiles,
        uiState.allProfessionProfiles,
        uiState.cachedGuildMemberProfiles,
        uiState.guildMemberPlanningNotes
    ) {
        guild?.let { g ->
            GuildPlanning.resolveGuildMembers(
                guild = g,
                activeCharacterId = activeHero?.id,
                activeCharacterName = activeHero?.name,
                activeCharacterSlug = activeSlug,
                savedArmoryProfiles = uiState.savedArmoryProfiles,
                professionProfiles = uiState.allProfessionProfiles,
                cachedMemberProfiles = uiState.cachedGuildMemberProfiles,
                planningNotes = uiState.guildMemberPlanningNotes
            )
        }.orEmpty()
    }
    val resolvedBySlug = remember(resolvedMembers) {
        resolvedMembers.associateBy { it.member.normalizedSlug }
    }
    val reconciledLatest = remember(latest, resolvedBySlug) {
        latest?.let { snap ->
            snap.copy(
                members = snap.members.map { m ->
                    resolvedBySlug[m.normalizedSlug]?.member ?: m
                }
            )
        }
    }
    val reconciledGuild = remember(guild, reconciledLatest) {
        if (guild != null && reconciledLatest != null) guild.copy(latest = reconciledLatest) else guild
    }

    val ownedMemberSlugs = remember(resolvedMembers, guild?.region, uiState.characters) {
        resolvedMembers
            .filter { resolved ->
                resolved.isOwnActiveCharacter || GuildPlanning.isOwnedCharacterMatch(
                    memberName = resolved.member.name,
                    memberSlug = resolved.member.normalizedSlug,
                    guildRegion = guild?.region,
                    ownedCharacters = uiState.characters
                )
            }
            .mapTo(mutableSetOf()) { it.member.normalizedSlug }
    }
    val activePairing = remember(guild?.guildKey, activeHero?.id, uiState.guildPairings) {
        if (guild != null && activeHero != null) {
            uiState.guildPairings[GuildPlanning.pairingKey(guild.guildKey, activeHero.id)]
        } else null
    }
    val pairedMember = remember(activePairing, resolvedBySlug, ownedMemberSlugs) {
        activePairing?.partnerMemberSlug?.lowercase(Locale.ROOT)
            ?.takeIf { it !in ownedMemberSlugs }
            ?.let { resolvedBySlug[it] }
    }
    val candidateMembers = remember(resolvedMembers, ownedMemberSlugs) {
        resolvedMembers.filterNot {
            it.isOwnActiveCharacter || it.member.normalizedSlug in ownedMemberSlugs
        }
    }
    var partnerPickerOpen by rememberSaveable(guild?.guildKey, activeHero?.id) { mutableStateOf(false) }
    val activeResolvedSelf = remember(resolvedMembers) {
        resolvedMembers.firstOrNull { it.isOwnActiveCharacter }
    }

    val professionDirectory = remember(resolvedMembers) {
        GuildPlanning.buildProfessionDirectory(resolvedMembers)
    }

    val activeGuildChronicle = remember(guild?.guildKey, uiState.guildChronicle) {
        guild?.let { uiState.guildChronicle.guild(it.guildKey) }
    }

    // One "Sync guild" tap covers everything in a small guild, so it needs no second refresh button.
    val isSmallGuild = GuildPlanning.isSmallGuild(guild?.latest)

    val guildHallSceneState = remember(
        reconciledGuild,
        resolvedMembers,
        uiState.characters,
        uiState.syncingGuildKey,
        activeHero?.name,
        uiState.acknowledgedArrivalKeys,
        activeGuildChronicle,
        pairedMember?.member?.normalizedSlug,
        selection.isManuallySelected,
        currentNowMs
    ) {
        GuildHallSceneResolver.resolve(
            guild = reconciledGuild,
            resolvedMembers = resolvedMembers,
            ownedCharacters = uiState.characters,
            isSyncingGuild = guild != null && uiState.syncingGuildKey == guild.guildKey,
            nowMs = currentNowMs,
            activeCharacterName = activeHero?.name,
            acknowledgedArrivalKeys = uiState.acknowledgedArrivalKeys,
            guildChronicle = activeGuildChronicle,
            pairedMemberSlug = pairedMember?.member?.normalizedSlug,
            isActiveCharactersGuild = !selection.isManuallySelected
        )
    }

    val density = LocalDensity.current
    val isHeaderVisible by remember(listState, density, reconciledGuild != null) {
        derivedStateOf {
            if (reconciledGuild == null) return@derivedStateOf false
            val visibleItems = listState.layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty()) return@derivedStateOf false
            val headerItem = visibleItems.firstOrNull { it.key == "guild_header" }
                ?: return@derivedStateOf false
            val viewportStart = listState.layoutInfo.viewportStartOffset
            val viewportEnd = listState.layoutInfo.viewportEndOffset

            val artworkHeightPx = with(density) { 174.dp.roundToPx() }
            val minVisibleArtworkPx = with(density) { 32.dp.roundToPx() }
            val artworkTop = headerItem.offset
            val artworkBottom = headerItem.offset + minOf(headerItem.size, artworkHeightPx)
            val visibleArtworkSpan = minOf(artworkBottom, viewportEnd) - maxOf(artworkTop, viewportStart)
            visibleArtworkSpan >= minVisibleArtworkPx
        }
    }

    val filteredRoster = remember(reconciledLatest, searchQuery, nearLevelOnly, activeLevel, activeHero?.name, activeSlug) {
        reconciledLatest?.let { snap ->
            GuildLedger.filterGuildRoster(
                snapshot = snap,
                query = searchQuery,
                nearLevelOnly = nearLevelOnly,
                activeLevel = activeLevel,
                activeCharacterName = activeHero?.name,
                activeCharacterSlug = activeSlug,
                window = 5
            )
        }
    }

    val filteredResolvedMembers = remember(filteredRoster, resolvedBySlug) {
        filteredRoster?.members.orEmpty().mapNotNull { resolvedBySlug[it.normalizedSlug] }
    }

    val roleFilterResult = remember(filteredResolvedMembers, selectedRoleFilter) {
        GuildPlanning.filterByRole(filteredResolvedMembers, selectedRoleFilter)
    }

    val marketContextLabel = remember(uiState.region, uiState.ruleset, uiState.faction, guild) {
        if (guild != null) {
            buildList {
                add(guild.region.code)
                (guild.faction ?: uiState.faction).let { add(it.label) }
                (guild.ruleset ?: uiState.ruleset).let { add(it.apiName) }
            }.joinToString(" · ")
        } else {
            "${uiState.region.code} · ${uiState.faction.label} · ${uiState.ruleset.apiName}"
        }
    }

    guildPendingUnfollow?.let { pending ->
        AlertDialog(
            onDismissRequest = { guildPendingUnfollow = null },
            title = { Text("Unfollow ${pending.name}?") },
            text = {
                Text("Maru will stop syncing this guild and remove its cached roster pulse from this device.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onUnfollowGuild(pending.guildKey)
                        guildPendingUnfollow = null
                    },
                    modifier = Modifier.testTag("guild_unfollow_confirm_btn")
                ) {
                    Text("Unfollow", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { guildPendingUnfollow = null },
                    modifier = Modifier.testTag("guild_unfollow_cancel_btn")
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    val hasSyncError = !uiState.guildSyncError.isNullOrBlank()
    val latestLevelUp = guild?.let { GuildLedger.latestGuildmateLevelUp(it, currentNowMs, activeHero?.name) }
    val observationStatusIndex = guildObservationStatusItemIndex(
        hasSyncError = hasSyncError,
        hasPairedMember = pairedMember != null,
        hasLatestLevelUp = latestLevelUp != null
    )

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("guild_screen_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Unified Guild Hall Hero & Header Card: painterly Maru war-table scene + guild meta & actions
        item(key = "guild_header") {
            GuildScreenHeaderCard(
                selection = selection,
                guild = reconciledGuild,
                guildHallSceneState = guildHallSceneState,
                hallTimeAmbience = hallTimeAmbience,
                activeCharacterClass = activeHero?.wowClass,
                reducedMotion = reducedMotion,
                isSceneVisible = isHeaderVisible,
                isTabActive = isTabActive,
                onMarkLevelUpSeen = onAcknowledgeGuildHallEvent,
                marketContextLabel = marketContextLabel,
                isOffline = isOffline,
                isSyncingGuild = guild != null && (
                    uiState.syncingGuildKey == guild.guildKey ||
                        (isSmallGuild && uiState.guildRefreshByKey[guild.guildKey]?.isRefreshing == true)
                    ),
                guildSyncError = uiState.guildSyncError,
                persistedGuildFreshness = guild?.let {
                    uiState.sourceFreshness[DataFreshnessPolicy.guildScopeKey(it.guildKey)]
                },
                nowMs = currentNowMs,
                followedGuilds = uiState.followedGuilds,
                showGuildSearch = showGuildSearch,
                onToggleGuildSearch = { showGuildSearch = !showGuildSearch },
                hasPartner = pairedMember != null,
                canChangePartner = activeHero != null && candidateMembers.isNotEmpty(),
                onOpenPartnerPicker = { partnerPickerOpen = true },
                onRefreshGuild = { guild?.let { onSyncGuild(it.guildKey) } },
                onRequestUnfollowGuild = { guild?.let { guildPendingUnfollow = it } },
                onSelectManualGuild = onSelectManualGuild,
                onFollowVerifiedGuild = {
                    val name = selection.verifiedGuildName ?: return@GuildScreenHeaderCard
                    onFollowGuild(selection.verifiedGuildRegion, GuildLedger.slugify(name), name)
                }
            )
        }

        // 2. Non-destructive Refresh Error Banner (leaves cached roster & professions usable below)
        uiState.guildSyncError?.takeIf { it.isNotBlank() }?.let { err ->
            item(key = "guild_sync_error") {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("guild_sync_error")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.maruColors.volatilityAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // 3. Explicit Choose / Follow Flow when active character has no matched guild and no manual selection
        if (guild == null) {
            item(key = "guild_unselected_state") {
                GuildSelectionRequiredCard(
                    uiState = uiState,
                    selection = selection,
                    activeCharacterName = activeHero?.name,
                    followedGuilds = uiState.followedGuilds,
                    syncingGuildKey = uiState.syncingGuildKey,
                    searchRegion = inlineGuildSearchRegion,
                    onSelectRegion = { inlineGuildSearchRegion = it },
                    searchInput = inlineGuildSearchInput,
                    onSearchInputChange = { inlineGuildSearchInput = it },
                    onSearchGuilds = { onSearchGuilds(inlineGuildSearchRegion, inlineGuildSearchInput) },
                    onFollowGuild = onFollowGuild,
                    onSelectManualGuild = onSelectManualGuild,
                    onOpenArmory = onOpenArmory
                )
            }
        } else {
            // 4. Two-line clickable partner card so name, level, spec, and inferred-role confidence never clip
            if (pairedMember != null) {
                item(key = "guild_selected_pair") {
                    Surface(
                        onClick = { onInspectGuildmate(pairedMember.member, guild.name, guild.region) },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("guild_active_partner_chip")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Handshake,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = "Playing with ${pairedMember.member.name}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("guild_pair_headline")
                                )
                                Text(
                                    text = "${pairedMember.member.displayLevel} · ${pairedMember.compactSpecAndRoleLine}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.testTag("guild_pair_detail")
                                )
                            }
                            Icon(
                                imageVector = Icons.Filled.ChevronRight,
                                contentDescription = "View partner profile",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // 4b. Newest confirmed guildmate level-up: one compact line just below the pair
            if (latestLevelUp != null) {
                item(key = "guild_latest_level_up") {
                    val hasLongerList = guild.recentMilestones(currentNowMs).size > 1
                    val linked = latest?.members?.firstOrNull { it.normalizedSlug == latestLevelUp.characterSlug }
                    Surface(
                        onClick = {
                            if (hasLongerList) {
                                levelUpScope.launch {
                                    val targetIndex = listState.layoutInfo.visibleItemsInfo
                                        .firstOrNull { it.key == "guild_observation_status" }
                                        ?.index
                                        ?: observationStatusIndex
                                    listState.animateScrollToItem(targetIndex)
                                }
                            } else if (linked != null) {
                                onInspectGuildmate(linked, guild.name, guild.region)
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("guild_latest_level_up")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HearthInkStampBadge(
                                stampKey = latestLevelUp.activityLine,
                                reducedMotion = reducedMotion,
                                modifier = Modifier.testTag("guild_latest_level_up_ink_stamp")
                            ) {
                                com.example.ui.components.MilestoneTrophyIcon(
                                    iconSize = 16.dp,
                                    modifier = Modifier.testTag("guild_latest_level_up_trophy")
                                )
                            }
                            Text(
                                text = latestLevelUp.activityLine,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (hasLongerList || linked != null) {
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = if (hasLongerList) "See recent guild activity" else "Inspect ${latestLevelUp.memberName}",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 5. Partial-roster coverage notice, confirmed changes, or compact quiet/baseline status
            val partialComparison = latest?.isPartialRoster == true || guild.previous?.isPartialRoster == true
            val recentMilestones = guild.recentMilestones(currentNowMs)
            val singleMilestoneAlreadyShownAbove = latestLevelUp != null &&
                recentMilestones.size == 1 &&
                recentMilestones.first().let { m ->
                    (m.kind == GuildMilestoneKind.LEVEL_UP || m.kind == GuildMilestoneKind.HIT_MAX_LEVEL) &&
                        m.characterSlug.equals(latestLevelUp.characterSlug, ignoreCase = true) &&
                        m.toLevel == latestLevelUp.toLevel
                }
            val hasMilestones = recentMilestones.isNotEmpty()
            item(key = "guild_observation_status") {
                Column(
                    modifier = Modifier.testTag("guild_observation_status"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (latest != null && latest.isPartialRoster) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("guild_partial_notice")
                        ) {
                            Text(
                                text = "Checked ${latest.checkedMemberCount} of ${latest.memberCount} members.",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.maruColors.volatilityAmber,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }

                    when {
                        hasMilestones && !singleMilestoneAlreadyShownAbove -> {
                            val membersBySlug = remember(latest?.members) {
                                latest?.members.orEmpty().associateBy { it.normalizedSlug }
                            }
                            val fallbackObservedAt = guild.milestonesObservedAtEpochMs()
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("guild_milestones_section")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Confirmed changes",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.testTag("guild_milestones_header")
                                    )
                                    recentMilestones.forEachIndexed { idx, milestone ->
                                        val linkedMember = milestone.characterSlug?.let { membersBySlug[it.lowercase(Locale.ROOT)] }
                                        val eventObservedAt = milestone.effectiveDetectedAtMillis(fallbackObservedAt)
                                        val eventAgeLabel = eventObservedAt?.let { "Observed ${formatRelativeAge(it, currentNowMs)}" }
                                        val detailWithAge = listOfNotNull(
                                            milestone.detail.takeIf { it.isNotBlank() },
                                            eventAgeLabel
                                        ).joinToString(" · ")
                                        Surface(
                                            onClick = {
                                                if (linkedMember != null) {
                                                    onInspectGuildmate(linkedMember, guild.name, guild.region)
                                                }
                                            },
                                            enabled = linkedMember != null,
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .heightIn(min = 48.dp)
                                                .testTag("guild_milestone_$idx")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                HearthInkStampBadge(
                                                    stampKey = "${milestone.headline}|${eventObservedAt ?: 0L}",
                                                    reducedMotion = reducedMotion,
                                                    modifier = Modifier.testTag("guild_milestone_ink_stamp_$idx")
                                                ) {
                                                    com.example.ui.components.MilestoneTrophyIcon(
                                                        iconSize = 16.dp,
                                                        modifier = Modifier.testTag("guild_milestone_trophy_$idx")
                                                    )
                                                }
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Text(
                                                        text = milestone.headline,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                    if (detailWithAge.isNotBlank()) {
                                                        Text(
                                                            text = detailWithAge,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.testTag("guild_milestone_detail_$idx")
                                                        )
                                                    }
                                                }
                                                if (linkedMember != null) {
                                                    Icon(
                                                        imageVector = Icons.Filled.ChevronRight,
                                                        contentDescription = "Inspect ${linkedMember.name}",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        singleMilestoneAlreadyShownAbove -> Unit

                        guild.syncCount <= 1 -> {
                            Text(
                                text = if (latest?.isPartialRoster == true) {
                                    "Baseline saved from checked members. Refresh later to spot changes."
                                } else {
                                    "Baseline saved. Refresh later to spot level-ups, rank changes, and joins."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(horizontal = 2.dp)
                                    .testTag("guild_baseline_state")
                            )
                        }

                        else -> {
                            Text(
                                text = if (partialComparison) {
                                    "No changes among the members checked."
                                } else {
                                    "No confirmed changes since your last check."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(horizontal = 2.dp)
                                    .testTag("guild_quiet_state")
                            )
                        }
                    }
                }
            }

            // 6. Roster & "Who can heal?" Role Filter + Search + ±5 Levels + One-Tap Refresh
            val guildRefresh = uiState.guildRefreshByKey[guild.guildKey]
            val isRefreshingDetails = guildRefresh?.isRefreshing ?: uiState.isRefreshingGuildProfiles
            val refreshButtonLabel = guildRefresh?.actionLabel
                ?: if (isRefreshingDetails) "Checking…" else "Refresh specs & professions"
            val refreshStatusSummary = when {
                // Without its own button, a small guild shows the progress here.
                isSmallGuild && isRefreshingDetails -> refreshButtonLabel
                else -> guildRefresh?.statusSummary?.takeUnless { isRefreshingDetails && it == refreshButtonLabel }
                    ?: if (!isRefreshingDetails) uiState.guildProfileRefreshStatus else null
            }
            val unavailableMemberKeys = guildRefresh?.unavailableMemberKeys.orEmpty()
            val checkedProfilesCount = resolvedMembers.count { it.hasProfileData }
            val totalProfilesCount = resolvedMembers.size

            if (latest != null && filteredRoster != null) {
                item(key = "guild_roster_controls") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Roster and roles",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.testTag("guild_roster_header")
                            )
                            Text(
                                text = if (selectedRoleFilter != null) {
                                    "${roleFilterResult.allMatches.size} of ${filteredRoster.totalCachedCount}"
                                } else {
                                    "${filteredRoster.members.size} of ${filteredRoster.totalCachedCount}"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = maruTabularFontFamily(),
                                modifier = Modifier.testTag("guild_roster_count")
                            )
                        }

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (!isSmallGuild) OutlinedButton(
                                onClick = { onRefreshGuildProfiles(guild.guildKey) },
                                enabled = !isRefreshingDetails && !isOffline,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .heightIn(min = 40.dp)
                                    .testTag("guild_refresh_details_btn")
                            ) {
                                if (isRefreshingDetails) {
                                    CircularProgressIndicator(
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(refreshButtonLabel, style = MaterialTheme.typography.labelMedium)
                                } else {
                                    Icon(
                                        imageVector = Icons.Filled.Sync,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = if (isOffline) "Offline · Cached roster" else "Refresh specs & professions",
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                            val coverageText = when {
                                isRefreshingDetails && guildRefresh != null && guildRefresh.totalCount > 0 ->
                                    "${guildRefresh.checkedCount} of ${guildRefresh.totalCount} profiles checked"
                                else -> "$checkedProfilesCount of $totalProfilesCount profiles checked"
                            }
                            Text(
                                text = coverageText,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .align(Alignment.CenterVertically)
                                    .testTag("guild_profile_coverage")
                            )
                        }

                        val inlineError = if (!isRefreshingDetails && refreshStatusSummary.isNullOrBlank()) {
                            guildRefresh?.syncError?.takeIf { it.isNotBlank() } ?: uiState.guildSyncError?.takeIf { it.isNotBlank() }
                        } else null

                        if (!refreshStatusSummary.isNullOrBlank()) {
                            Text(
                                text = refreshStatusSummary,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(horizontal = 2.dp)
                                    .testTag("guild_profile_refresh_status")
                            )
                        } else if (!inlineError.isNullOrBlank()) {
                            Text(
                                text = inlineError,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.maruColors.volatilityAmber,
                                modifier = Modifier
                                    .padding(horizontal = 2.dp)
                                    .testTag("guild_refresh_inline_error")
                            )
                        }

                        // Quick role filter: All / Healer / Tank / Damage
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.testTag("guild_role_filter_row")
                        ) {
                            FilterChip(
                                selected = selectedRoleFilter == null,
                                onClick = { selectedRoleFilter = null },
                                label = { Text("All") },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("guild_role_filter_all")
                            )
                            GuildPlanningRole.entries.forEach { role ->
                                FilterChip(
                                    selected = selectedRoleFilter == role,
                                    onClick = {
                                        selectedRoleFilter = if (selectedRoleFilter == role) null else role
                                    },
                                    leadingIcon = {
                                        com.example.ui.components.GuildRoleIcon(
                                            role = role,
                                            iconSize = 15.dp
                                        )
                                    },
                                    label = { Text(role.shortChipLabel) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("guild_role_filter_${role.name.lowercase()}")
                                )
                            }
                            if (activeLevel != null) {
                                val low = (activeLevel - 5).coerceAtLeast(1)
                                val high = (activeLevel + 5).coerceAtMost(60)
                                FilterChip(
                                    selected = nearLevelOnly,
                                    onClick = { onNearLevelOnlyChange(!nearLevelOnly) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.FilterList,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = "±5 Lv ($low–$high)",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("guild_near_level_filter_chip")
                                )
                            }
                        }

                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            singleLine = true,
                            placeholder = {
                                Text(
                                    text = "Search roster by character name",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            trailingIcon = if (searchQuery.isNotEmpty()) {
                                {
                                    IconButton(
                                        onClick = { onSearchQueryChange("") },
                                        modifier = Modifier.testTag("guild_roster_search_clear")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Close,
                                            contentDescription = "Clear search",
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            } else null,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedBorderColor = MaterialTheme.maruColors.cardBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("guild_roster_search_input")
                        )
                    }
                }

                // 7. Roster Rows (grouped by Recorded vs Spec-inferred when a role filter is active)
                val showEmpty = if (selectedRoleFilter != null) roleFilterResult.isEmpty else filteredResolvedMembers.isEmpty()
                if (showEmpty) {
                    item(key = "guild_roster_empty") {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                when {
                                    selectedRoleFilter != null -> {
                                        val roleName = selectedRoleFilter!!.label.lowercase(Locale.ROOT)
                                        val unknownNote = if (roleFilterResult.unknownRoleCount > 0) {
                                            " ${roleFilterResult.unknownRoleCount} member${if (roleFilterResult.unknownRoleCount == 1) " has" else "s have"} an unknown role — tap any member to set one."
                                        } else {
                                            ""
                                        }
                                        Text(
                                            text = "No $roleName matches recorded or suggested from Armory spec.$unknownNote",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.testTag("guild_role_filter_empty")
                                        )
                                        TextButton(
                                            onClick = { selectedRoleFilter = null },
                                            modifier = Modifier.testTag("guild_clear_role_filter_btn")
                                        ) {
                                            Text("Show all roles")
                                        }
                                    }

                                    nearLevelOnly && searchQuery.isBlank() -> {
                                        val message = if (latest.isPartialRoster) {
                                            "No nearby match among the members checked."
                                        } else {
                                            "No guildmates within ±5 verified levels of Lv $activeLevel."
                                        }
                                        Text(
                                            text = message,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.testTag("guild_near_level_empty")
                                        )
                                        TextButton(
                                            onClick = { onNearLevelOnlyChange(false) },
                                            modifier = Modifier.testTag("guild_show_all_roster_btn")
                                        ) {
                                            Text("Show all cached members")
                                        }
                                    }

                                    searchQuery.isNotBlank() -> {
                                        Text(
                                            text = "No cached members match \"${searchQuery.trim()}\".",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.testTag("guild_search_empty")
                                        )
                                        TextButton(
                                            onClick = { onSearchQueryChange("") },
                                            modifier = Modifier.testTag("guild_clear_search_empty_btn")
                                        ) {
                                            Text("Clear search")
                                        }
                                    }

                                    else -> {
                                        Text(
                                            text = "No cached roster rows saved yet. Tap Refresh to load the roster.",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else if (selectedRoleFilter != null) {
                    if (roleFilterResult.recordedMatches.isNotEmpty()) {
                        item(key = "role_recorded_header") {
                            Text(
                                text = "Recorded by you (${roleFilterResult.recordedMatches.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .padding(horizontal = 2.dp)
                                    .testTag("guild_role_recorded_header")
                            )
                        }
                        items(
                            items = roleFilterResult.recordedMatches,
                            key = { "rec_${it.memberKey}" }
                        ) { resolved ->
                            GuildRosterMemberRow(
                                resolved = resolved,
                                isPaired = pairedMember?.memberKey == resolved.memberKey,
                                isOwnedAlt = !resolved.isOwnActiveCharacter && resolved.member.normalizedSlug in ownedMemberSlugs,
                                isUnavailableInLastRefresh = resolved.memberKey in unavailableMemberKeys,
                                nowMs = currentNowMs,
                                onClick = { onInspectGuildmate(resolved.member, guild.name, guild.region) }
                            )
                        }
                    }
                    if (roleFilterResult.specInferredMatches.isNotEmpty()) {
                        item(key = "role_inferred_header") {
                            Text(
                                text = "Likely from Armory spec (${roleFilterResult.specInferredMatches.size})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .padding(horizontal = 2.dp, vertical = 2.dp)
                                    .testTag("guild_role_inferred_header")
                            )
                        }
                        items(
                            items = roleFilterResult.specInferredMatches,
                            key = { "inf_${it.memberKey}" }
                        ) { resolved ->
                            GuildRosterMemberRow(
                                resolved = resolved,
                                isPaired = pairedMember?.memberKey == resolved.memberKey,
                                isOwnedAlt = !resolved.isOwnActiveCharacter && resolved.member.normalizedSlug in ownedMemberSlugs,
                                isUnavailableInLastRefresh = resolved.memberKey in unavailableMemberKeys,
                                nowMs = currentNowMs,
                                onClick = { onInspectGuildmate(resolved.member, guild.name, guild.region) }
                            )
                        }
                    }
                    if (roleFilterResult.unknownRoleCount > 0) {
                        item(key = "role_unknown_note") {
                            Text(
                                text = "${roleFilterResult.unknownRoleCount} other member${if (roleFilterResult.unknownRoleCount == 1) " has" else "s have"} an unknown role.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.maruColors.mutedText,
                                modifier = Modifier
                                    .padding(horizontal = 2.dp)
                                    .testTag("guild_role_unknown_count")
                            )
                        }
                    }
                } else {
                    items(
                        items = filteredResolvedMembers,
                        key = { it.member.normalizedSlug.ifBlank { it.member.name } }
                    ) { resolved ->
                        GuildRosterMemberRow(
                            resolved = resolved,
                            isPaired = pairedMember?.memberKey == resolved.memberKey,
                            isOwnedAlt = !resolved.isOwnActiveCharacter && resolved.member.normalizedSlug in ownedMemberSlugs,
                            isUnavailableInLastRefresh = resolved.memberKey in unavailableMemberKeys,
                            nowMs = currentNowMs,
                            onClick = { onInspectGuildmate(resolved.member, guild.name, guild.region) }
                        )
                    }
                }

                // 8. "Our professions" below the whole member list, whatever the filters show
                item(key = "guild_our_professions") {
                    GuildProfessionsCard(
                        directory = professionDirectory,
                        isOffline = isOffline,
                        refreshActionLabel = if (isSmallGuild) "Sync guild" else "Refresh specs & professions",
                        expandedProfessionName = expandedProfessionName,
                        onToggleExpandProfession = { name ->
                            expandedProfessionName = if (expandedProfessionName == name) null else name
                        },
                        showMissingProfiles = showMissingProfiles,
                        onToggleMissingProfiles = { showMissingProfiles = !showMissingProfiles },
                        onInspectMember = { resolved ->
                            onInspectGuildmate(resolved.member, guild.name, guild.region)
                        }
                    )
                }

                item(key = "guild_footer_note") {
                    Text(
                        text = "Usual roles are your local planning notes for how you play together — they do not show who is online or available tonight, and never change Gear rankings.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.mutedText,
                        modifier = Modifier
                            .padding(horizontal = 2.dp, vertical = 4.dp)
                            .testTag("guild_online_caveat")
                    )
                }
            }
        }
    }

    if (partnerPickerOpen && guild != null && activeHero != null) {
        GuildPartnerPickerBottomSheet(
            candidateMembers = candidateMembers,
            pairedMember = pairedMember,
            onDismiss = { partnerPickerOpen = false },
            onSelectPartner = { partnerSlug ->
                onSetGuildPairing(
                    guild.guildKey,
                    activeHero.id,
                    partnerSlug,
                    activePairing?.nextPlayNote.orEmpty()
                )
            }
        )
    }
}

@Composable
private fun GuildProfessionsCard(
    directory: GuildProfessionDirectory,
    isOffline: Boolean,
    refreshActionLabel: String,
    expandedProfessionName: String?,
    onToggleExpandProfession: (String) -> Unit,
    showMissingProfiles: Boolean,
    onToggleMissingProfiles: () -> Unit,
    onInspectMember: (ResolvedGuildMember) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("guild_professions_section")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Our professions",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${directory.highestSkillLabel} · ${directory.coverageLabel}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("guild_professions_coverage")
                )
            }

            if (directory.groups.isEmpty()) {
                Text(
                    text = if (isOffline) {
                        "No cached guild professions yet. Tap $refreshActionLabel when back online."
                    } else {
                        "No guild professions cached yet. Tap $refreshActionLabel above to load public Armory professions."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("guild_professions_empty")
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    directory.groups.forEach { group ->
                        GuildProfessionGroupRow(
                            group = group,
                            isExpanded = expandedProfessionName == group.canonicalName,
                            onToggleExpand = { onToggleExpandProfession(group.canonicalName) },
                            onInspectMember = onInspectMember
                        )
                    }
                }

                Text(
                    text = "Skill level only — high skill does not prove an individual recipe is known (not on Blizzard Armory).",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.maruColors.mutedText,
                    modifier = Modifier.testTag("guild_professions_recipe_caveat")
                )
            }

            // Show who is missing profile data when coverage is partial
            if (directory.missingProfileMembers.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                Surface(
                    onClick = onToggleMissingProfiles,
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .testTag("guild_missing_profiles_toggle")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Missing profile data (${directory.missingProfileMembers.size})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium
                        )
                        Icon(
                            imageVector = if (showMissingProfiles) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = if (showMissingProfiles) "Hide missing profiles" else "Show missing profiles",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                if (showMissingProfiles) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.testTag("guild_missing_profiles_list")
                    ) {
                        directory.missingProfileMembers.forEach { missing ->
                            val reason = if (!missing.member.hasPublicArmoryProfile) {
                                "No public Armory link"
                            } else {
                                "Not checked yet"
                            }
                            Surface(
                                onClick = { onInspectMember(missing) },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 44.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${missing.member.name} · ${missing.member.displayLevel}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = reason,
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
    }
}

@Composable
private fun GuildProfessionGroupRow(
    group: GuildProfessionGroup,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onInspectMember: (ResolvedGuildMember) -> Unit
) {
    val slug = GuildLedger.slugify(group.canonicalName)
    val top = group.topHolder

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.75.dp, MaterialTheme.maruColors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Surface(
                onClick = onToggleExpand,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("guild_prof_row_$slug")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val profIconName = com.example.domain.WowIconResolver.professionIconName(group.canonicalName)
                    if (profIconName != null) {
                        com.example.ui.components.WowIconBadge(
                            iconName = profIconName,
                            size = 28.dp,
                            cornerRadius = 7.dp,
                            borderColor = MaterialTheme.maruColors.cardBorder,
                            backgroundColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            contentDescription = null,
                            iconTestTag = "guild_prof_icon_$slug",
                            fallback = {
                                Text(
                                    text = group.canonicalName.take(1).uppercase(),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = group.canonicalName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (group.holders.size > 1) {
                                Text(
                                    text = "${group.holders.size} members",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.maruColors.mutedText
                                )
                            } else if (!group.isPrimary) {
                                Text(
                                    text = "Secondary",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.maruColors.mutedText
                                )
                            }
                        }
                        Text(
                            text = top.resolvedMember.member.name,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = top.formattedSkill,
                        style = MaterialTheme.typography.bodyMedium,
                        fontFamily = maruTabularFontFamily(),
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("guild_prof_skill_$slug")
                    )
                    Icon(
                        imageVector = if (isExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (isExpanded) "Collapse ${group.canonicalName}" else "Expand ${group.canonicalName}",
                        tint = MaterialTheme.maruColors.mutedText,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (isExpanded) {
                HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                Column(
                    modifier = Modifier
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("guild_prof_holders_$slug"),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    group.holders.forEach { holder ->
                        val ownerTag = holder.resolvedMember.owner?.let { " · ${it.label}" }.orEmpty()
                        Surface(
                            onClick = { onInspectMember(holder.resolvedMember) },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("guild_prof_holder_${slug}_${holder.resolvedMember.member.normalizedSlug}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${holder.resolvedMember.member.name}$ownerTag",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = holder.resolvedMember.compactSpecAndRoleLine,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = holder.formattedSkill,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontFamily = maruTabularFontFamily(),
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = "Inspect ${holder.resolvedMember.member.name}",
                                    tint = MaterialTheme.maruColors.mutedText,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GuildScreenHeaderCard(
    selection: ActiveGuildSelection,
    guild: FollowedGuildRecord?,
    guildHallSceneState: GuildHallSceneState,
    hallTimeAmbience: GuildHallTimeAmbience,
    activeCharacterClass: WowClass?,
    reducedMotion: Boolean,
    isSceneVisible: Boolean = true,
    isTabActive: Boolean = true,
    onMarkLevelUpSeen: (String) -> Unit = {},
    marketContextLabel: String,
    isOffline: Boolean,
    isSyncingGuild: Boolean,
    guildSyncError: String? = null,
    persistedGuildFreshness: com.example.domain.PersistedSourceFreshness? = null,
    nowMs: Long,
    followedGuilds: List<FollowedGuildRecord>,
    showGuildSearch: Boolean,
    hasPartner: Boolean = false,
    canChangePartner: Boolean = false,
    onOpenPartnerPicker: () -> Unit = {},
    onToggleGuildSearch: () -> Unit,
    onRefreshGuild: () -> Unit,
    onRequestUnfollowGuild: () -> Unit,
    onSelectManualGuild: (String?) -> Unit,
    onFollowVerifiedGuild: () -> Unit
) {
    var actionsMenuExpanded by remember(guild?.guildKey) { mutableStateOf(false) }
    val headerBorderColor = if (guild != null && guildHallSceneState.isActiveHall) {
        androidx.compose.ui.graphics.Color(0xFFE8A44C).copy(alpha = 0.45f)
    } else {
        MaterialTheme.maruColors.cardBorder
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, headerBorderColor),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("guild_header_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (guild != null) {
                GuildHallSceneCard(
                    sceneState = guildHallSceneState,
                    timeAmbience = hallTimeAmbience,
                    reducedMotion = reducedMotion,
                    embedded = true,
                    isSceneVisible = isSceneVisible,
                    isTabActive = isTabActive,
                    nowMs = nowMs,
                    onMarkLevelUpSeen = onMarkLevelUpSeen,
                    bottomOverlayContent = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = guild.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = androidx.compose.ui.graphics.Color(0xFFF9EFE1),
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .testTag("guild_header_name")
                                )
                                if (selection.isManuallySelected) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = androidx.compose.ui.graphics.Color(0xFF2B211A).copy(alpha = 0.88f),
                                        border = BorderStroke(0.75.dp, androidx.compose.ui.graphics.Color(0xFFE8A44C).copy(alpha = 0.55f)),
                                        modifier = Modifier.testTag("guild_manual_badge")
                                    ) {
                                        Text(
                                            text = "Manually selected",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = androidx.compose.ui.graphics.Color(0xFFFFE09A),
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                            Box {
                                IconButton(
                                    onClick = { actionsMenuExpanded = true },
                                    modifier = Modifier
                                        .size(32.dp)
                                        .testTag("guild_header_more_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.MoreVert,
                                        contentDescription = "Guild actions",
                                        tint = androidx.compose.ui.graphics.Color(0xFFF5EBDC),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                DropdownMenu(
                                    expanded = actionsMenuExpanded,
                                    onDismissRequest = { actionsMenuExpanded = false }
                                ) {
                                    if (canChangePartner) {
                                        DropdownMenuItem(
                                            text = { Text(if (hasPartner) "Change partner" else "Choose partner") },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Filled.Handshake,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary
                                                )
                                            },
                                            onClick = {
                                                actionsMenuExpanded = false
                                                onOpenPartnerPicker()
                                            },
                                            modifier = Modifier
                                                .testTag("guild_change_partner_menu_item")
                                                .testTag("guild_pair_change_btn")
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Unfollow ${guild.name}") },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Filled.DeleteOutline,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.error
                                            )
                                        },
                                        onClick = {
                                            actionsMenuExpanded = false
                                            onRequestUnfollowGuild()
                                        },
                                        modifier = Modifier.testTag("guild_unfollow_menu_item")
                                    )
                                }
                            }
                        }
                    }
                )

                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    val latest = guild.latest
                    val metaParts = buildList {
                        add(marketContextLabel)
                        if (latest != null) {
                            add("${latest.memberCount} members")
                            if (latest.maxLevelCount > 0) add("${latest.maxLevelCount} at Lv 60")
                        }
                    }
                    val lastCheckText = guild.lastCheckedAtEpochMs?.let { ts ->
                        val age = formatRelativeAge(ts, nowMs)
                        if (isOffline) "Offline · Last checked $age" else "Last checked $age"
                    } ?: if (isOffline) "Offline · Cached roster" else "Cached roster"

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(0.dp)
                        ) {
                            Text(
                                text = metaParts.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = androidx.compose.ui.unit.TextUnit(11.5f, androidx.compose.ui.unit.TextUnitType.Sp),
                                    lineHeight = androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp)
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("guild_header_meta")
                            )
                            Text(
                                text = lastCheckText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = androidx.compose.ui.unit.TextUnit(10.5f, androidx.compose.ui.unit.TextUnitType.Sp),
                                    lineHeight = androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp)
                                ),
                                color = MaterialTheme.maruColors.mutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("guild_last_checked")
                            )
                        }
                        val guildObservedMs = maxOf(
                            guild.latest?.observedAtEpochMs ?: 0L,
                            guild.lastCheckedAtEpochMs ?: 0L,
                            persistedGuildFreshness?.dataObservedAtMs ?: 0L
                        ).takeIf { it > 0L }
                        val guildSyncedMs = maxOf(
                            guild.lastCheckedAtEpochMs ?: 0L,
                            persistedGuildFreshness?.lastSyncedAtMs ?: 0L,
                            guildObservedMs ?: 0L
                        ).takeIf { it > 0L }
                        val guildFreshness = DataFreshnessPolicy.evaluate(
                            source = FreshnessSource.GUILD_ROSTER,
                            nowMs = nowMs,
                            lastSyncedAtMs = guildSyncedMs,
                            dataObservedAtMs = guildObservedMs,
                            isScanning = isSyncingGuild,
                            lastAttemptFailed = !guildSyncError.isNullOrBlank()
                        )
                        MaruSyncActionButton(
                            idleLabel = "Sync guild",
                            syncingLabel = "Syncing…",
                            doneLabel = "Synced",
                            isSyncing = isSyncingGuild,
                            enabled = !isOffline,
                            activeClass = activeCharacterClass,
                            reducedMotion = reducedMotion,
                            buttonSize = MaruSyncButtonSize.COMPACT,
                            showSuccessOnComplete = false,
                            stateResetKey = guild.guildKey,
                            idleSubtitle = if (isOffline) null else guildFreshness.primaryButtonLabel,
                            freshnessTier = if (isOffline) null else guildFreshness.tier,
                            idleContentDescription = "Sync ${guild.name} guild roster",
                            syncingContentDescription = "Syncing ${guild.name} guild roster",
                            idleIconTag = "guild_sync_icon_idle",
                            syncingIconTag = "guild_sync_icon_syncing",
                            onClick = onRefreshGuild,
                            modifier = Modifier.testTag("guild_header_refresh_btn")
                        )
                    }

                    if (followedGuilds.size > 1 || (selection.isManuallySelected && selection.verifiedGuildName != null)) {
                        HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            followedGuilds.forEach { followed ->
                                val isSelected = followed.guildKey == guild.guildKey
                                val isVerified = followed.guildKey == selection.verifiedGuildKey
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        onSelectManualGuild(if (isVerified) null else followed.guildKey)
                                    },
                                    label = {
                                        Text(text = followed.name)
                                    },
                                    modifier = Modifier.testTag("guild_switcher_chip_${followed.slug}")
                                )
                            }
                            if (selection.isManuallySelected && selection.verifiedGuildName != null &&
                                followedGuilds.none { it.guildKey == selection.verifiedGuildKey }
                            ) {
                                OutlinedButton(
                                    onClick = onFollowVerifiedGuild,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Text("Follow ${selection.verifiedGuildName}")
                                }
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Groups,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Guild",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.testTag("guild_header_name")
                    )
                }
            }
        }
    }
}

@Composable
private fun GuildSelectionRequiredCard(
    uiState: MaruUiState,
    selection: ActiveGuildSelection,
    activeCharacterName: String?,
    followedGuilds: List<FollowedGuildRecord>,
    syncingGuildKey: String?,
    searchRegion: WowRegion,
    onSelectRegion: (WowRegion) -> Unit,
    searchInput: String,
    onSearchInputChange: (String) -> Unit,
    onSearchGuilds: () -> Unit,
    onFollowGuild: (WowRegion, String, String?) -> Unit,
    onSelectManualGuild: (String?) -> Unit,
    onOpenArmory: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("guild_selection_required_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (selection.verifiedGuildName != null && selection.verifiedGuildKey != null) {
                val syncing = syncingGuildKey == selection.verifiedGuildKey
                Text(
                    text = "Follow ${selection.verifiedGuildName}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${activeCharacterName ?: "Your character"}'s verified guild (${selection.verifiedGuildRegion.code}) isn't followed yet. Follow it to cache the roster and professions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = {
                        onFollowGuild(
                            selection.verifiedGuildRegion,
                            GuildLedger.slugify(selection.verifiedGuildName),
                            selection.verifiedGuildName
                        )
                    },
                    enabled = !syncing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("guild_follow_verified_btn")
                ) {
                    if (syncing) {
                        CircularProgressIndicator(
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Following guild…")
                    } else {
                        Icon(Icons.Filled.Groups, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Follow ${selection.verifiedGuildName}")
                    }
                }
            } else {
                Text(
                    text = if (activeCharacterName != null) {
                        "No verified guild for $activeCharacterName"
                    } else {
                        "No guild selected"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (followedGuilds.isNotEmpty()) {
                        "Choose a followed guild below, or search for another Forever guild."
                    } else {
                        "Search for a Forever guild below to cache its roster and plan crafts together."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (followedGuilds.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.testTag("guild_choose_followed_section")
                ) {
                    Text(
                        text = "Choose a followed guild",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                    followedGuilds.forEach { followed ->
                        Surface(
                            onClick = { onSelectManualGuild(followed.guildKey) },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .testTag("guild_choose_option_${followed.slug}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Groups,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = followed.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    val countText = followed.latest?.let { "${it.memberCount} members" } ?: "Saved"
                                    Text(
                                        text = "${followed.region.code} · $countText",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Filled.ChevronRight,
                                    contentDescription = "Select ${followed.name}",
                                    tint = MaterialTheme.maruColors.mutedText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
            GuildInlineSearchSection(
                uiState = uiState,
                searchRegion = searchRegion,
                onSelectRegion = onSelectRegion,
                searchInput = searchInput,
                onSearchInputChange = onSearchInputChange,
                onSearchGuilds = onSearchGuilds,
                onFollowGuild = onFollowGuild
            )

            OutlinedButton(
                onClick = onOpenArmory,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("guild_open_armory_btn")
            ) {
                Text("Open Armory & Roster")
            }
        }
    }
}

@Composable
private fun GuildInlineSearchSection(
    uiState: MaruUiState,
    searchRegion: WowRegion,
    onSelectRegion: (WowRegion) -> Unit,
    searchInput: String,
    onSearchInputChange: (String) -> Unit,
    onSearchGuilds: () -> Unit,
    onFollowGuild: (WowRegion, String, String?) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Find your guild",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WowRegion.entries.forEach { reg ->
                FilterChip(
                    selected = searchRegion == reg,
                    onClick = { onSelectRegion(reg) },
                    label = { Text(reg.code) },
                    modifier = Modifier.testTag("guild_inline_region_${reg.code.lowercase()}")
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = searchInput,
                onValueChange = onSearchInputChange,
                placeholder = { Text("Guild name (e.g. Ironbound Vanguard)") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("guild_inline_search_input")
            )
            Button(
                onClick = onSearchGuilds,
                enabled = searchInput.trim().length >= 2 && !uiState.isSearchingGuilds,
                modifier = Modifier
                    .height(54.dp)
                    .testTag("guild_inline_search_button")
            ) {
                if (uiState.isSearchingGuilds) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                } else {
                    Text("Find your guild")
                }
            }
        }
        uiState.guildSearchError?.let { err ->
            Text(
                text = err,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        if (uiState.guildSearchHasRun && uiState.guildSearchError == null) {
            if (uiState.guildSearchResults.isEmpty()) {
                Text(
                    text = "No ${uiState.guildSearchRegion.code} guilds matched \"${uiState.guildSearchQuery}\".",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    uiState.guildSearchResults.take(6).forEach { candidate ->
                        val key = GuildLedger.guildKey(candidate.region, candidate.slug)
                        val alreadyFollowing = uiState.followedGuilds.any { it.guildKey == key }
                        val syncing = uiState.syncingGuildKey == key
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("guild_inline_result_${candidate.slug}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = candidate.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    val meta = buildList {
                                        add(candidate.region.code)
                                        candidate.faction?.let { add(it.label) }
                                        candidate.ruleset?.let { add(it.apiName) }
                                    }.joinToString(" · ")
                                    Text(
                                        text = meta,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Button(
                                    onClick = { onFollowGuild(candidate.region, candidate.slug, candidate.name) },
                                    enabled = !syncing
                                ) {
                                    Text(if (alreadyFollowing) "Sync" else "Follow")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GuildRosterMemberRow(
    resolved: ResolvedGuildMember,
    isPaired: Boolean,
    isOwnedAlt: Boolean = false,
    isUnavailableInLastRefresh: Boolean = false,
    nowMs: Long = System.currentTimeMillis(),
    onClick: () -> Unit
) {
    val member = resolved.member
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() <= 0.5f
    val memberClass = member.wowClass
    val classBorderColor = memberClass?.let { wowClassBorderAccent(it, isDarkSurface) }
    val dotColor = classBorderColor ?: MaterialTheme.maruColors.mutedText
    val ownerBadgeText = resolved.owner?.label ?: when {
        resolved.isOwnActiveCharacter -> "Active"
        isOwnedAlt -> "Alt"
        else -> null
    }
    val cachedAge = if (resolved.hasProfileData && (isUnavailableInLastRefresh || resolved.isProfileStale(nowMs))) {
        resolved.cachedAgeLabel(nowMs)
    } else null

    val accessibilityLabel = buildList {
        add(member.name)
        ownerBadgeText?.let { add(it) }
        if (isPaired) add("paired partner")
        add(member.displayLevel)
        add(resolved.compactSpecAndRoleLine)
        resolved.roleProvenanceLabel?.let { add(it) }
        cachedAge?.let { add(it) }
        add("Inspect read-only profile")
    }.joinToString(", ")

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (resolved.isOwnActiveCharacter || isPaired) 1.25.dp else 1.dp,
            color = if (resolved.isOwnActiveCharacter || isPaired) {
                (classBorderColor ?: MaterialTheme.colorScheme.primary).copy(alpha = 0.62f)
            } else {
                MaterialTheme.maruColors.cardBorder
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = accessibilityLabel
            }
            .testTag("guild_roster_member_${member.normalizedSlug}")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (memberClass != null) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, dotColor, CircleShape)
                ) {
                    Image(
                        painter = painterResource(MaruMascotResolver.portraitDrawableRes(memberClass)),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = member.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold
                        )
                        com.example.ui.components.GuildRankIcon(
                            rankId = member.rankId,
                            rankName = member.rankName,
                            iconSize = 15.dp,
                            modifier = Modifier.testTag("guild_member_rank_icon_${member.normalizedSlug}")
                        )
                    }
                    if (memberClass != null) {
                        val (tagBg, tagFg, tagBorder) = wowClassTagColors(memberClass, isDarkSurface)
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = tagBg,
                            border = BorderStroke(0.75.dp, tagBorder),
                            modifier = Modifier.testTag("guild_member_class_tag_${member.normalizedSlug}")
                        ) {
                            Text(
                                text = memberClass.displayName,
                                style = MaterialTheme.typography.labelSmall,
                                color = tagFg,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                    ownerBadgeText?.let { badge ->
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (resolved.owner == GuildMemberOwner.FRIEND) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.primaryContainer
                            }
                        ) {
                            Text(
                                text = badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (resolved.owner == GuildMemberOwner.FRIEND) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                    if (isPaired) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer
                        ) {
                            Text(
                                text = "Paired",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    val primaryMemberRole = resolved.localUsualRole ?: resolved.sourceRole ?: resolved.inferredRole
                    primaryMemberRole?.let { memberRole ->
                        com.example.ui.components.GuildRoleIcon(
                            role = memberRole,
                            iconSize = 14.dp,
                            modifier = Modifier.testTag("guild_member_role_icon_${member.normalizedSlug}")
                        )
                    }
                    Text(
                        text = resolved.compactSpecAndRoleLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    when {
                        member.isOnline == true -> {
                            com.example.ui.components.OnlinePresenceIndicator(
                                zoneName = member.zoneName,
                                modifier = Modifier.testTag("guild_member_online_${member.normalizedSlug}")
                            )
                        }
                        member.lastSeenEpochMs != null -> {
                            com.example.ui.components.OfflineAgeIndicator(
                                compactAge = com.example.domain.formatCompactAge(member.lastSeenEpochMs, nowMs),
                                modifier = Modifier.testTag("guild_member_offline_${member.normalizedSlug}")
                            )
                        }
                    }
                }
                val metaCaption = buildList {
                    resolved.roleProvenanceLabel?.let { add(it) }
                    if (resolved.professions.isNotEmpty()) {
                        add(
                            resolved.professions.take(2).joinToString(", ") { prof ->
                                "${prof.name} ${GuildPlanning.formatProfessionSkill(prof.skillPoints, prof.maxSkillPoints)}"
                            }
                        )
                    } else if (!member.hasPublicArmoryProfile) {
                        add("Roster only")
                    }
                    cachedAge?.let { add(it) }
                }.joinToString(" · ")
                if (metaCaption.isNotBlank()) {
                    Text(
                        text = metaCaption,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isUnavailableInLastRefresh && cachedAge != null) {
                            MaterialTheme.maruColors.volatilityAmber
                        } else {
                            MaterialTheme.maruColors.mutedText
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("guild_member_meta_${member.normalizedSlug}")
                    )
                }
            }
            Text(
                text = member.displayLevel,
                style = MaterialTheme.typography.labelMedium,
                fontFamily = maruTabularFontFamily(),
                fontWeight = FontWeight.SemiBold,
                color = if (member.hasVerifiedLevel) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.maruColors.mutedText
                }
            )
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.maruColors.mutedText,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

internal fun guildObservationStatusItemIndex(
    hasSyncError: Boolean,
    hasPairedMember: Boolean,
    hasLatestLevelUp: Boolean
): Int {
    var index = 1 // 0: guild_header
    if (hasSyncError) index++
    if (hasPairedMember) index++
    if (hasLatestLevelUp) index++
    return index
}

