package com.example.ui.controllers

import com.example.data.ArmoryCharacterSearchResult
import com.example.data.ArmoryFetchFailureReason
import com.example.data.ArmoryFetchResult
import com.example.data.ArmoryGuildSearchResult
import com.example.data.ArmoryProfessionSnapshot
import com.example.data.ArmoryProfilePreview
import com.example.data.CachedGuildMemberProfile
import com.example.data.ForeverArmoryLinkClient
import com.example.data.ForeverArmorySearchAndGuildClient
import com.example.data.GuildCharacterPairing
import com.example.data.GuildChronicle
import com.example.data.GuildChronicleObservationSource
import com.example.data.GuildFetchResult
import com.example.data.GuildLedger
import com.example.data.GuildMemberOwner
import com.example.data.GuildMemberPlanningNote
import com.example.data.GuildPlanning
import com.example.data.GuildPlanningRole
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.PersonalStore
import com.example.domain.CharacterProfessionEntry
import com.example.domain.DataFreshnessPolicy
import com.example.domain.ForeverCharacter
import com.example.domain.FreshnessSource
import com.example.domain.PersistedSourceFreshness
import com.example.domain.WowRegion
import com.example.ui.GuildRosterRefreshProgress
import com.example.ui.GuildmateInspectionState
import com.example.ui.MaruUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.util.Locale

internal data class CampfireGuildSyncResult(
    val attempted: Boolean,
    val failed: Boolean,
    val changed: Boolean
)

internal class GuildController(
    private val scope: CoroutineScope,
    private val personalStore: PersonalStore,
    private val armoryLinkClient: ForeverArmoryLinkClient,
    private val armorySearchAndGuildClient: ForeverArmorySearchAndGuildClient,
    private val characterSearcher: (suspend (WowRegion, String) -> ArmoryCharacterSearchResult)?,
    private val guildSearcher: (suspend (WowRegion, String) -> ArmoryGuildSearchResult)?,
    private val guildFetcher: (suspend (WowRegion, String, String?) -> GuildFetchResult)?,
    private val guildProfileFetcher: (suspend (String) -> ArmoryFetchResult)?,
    private val clockMillis: () -> Long,
    private val localState: MutableStateFlow<LocalWorkspaceState>,
    private val uiStateProvider: () -> MaruUiState,
    private val onPreviewArmoryUrl: (String) -> Unit,
    private val onConfirmSaveArmoryPreview: () -> Unit
) {
    val armorySearchAndGuildFlow = MutableStateFlow(ArmorySearchAndGuildUiState())

    private val guildLevelUpdateMutex = Mutex()
    private val inFlightProfileMutex = Mutex()
    private val inFlightProfileFetches = mutableMapOf<String, Deferred<ArmoryFetchResult>>()

    fun markGuildEventSeen(eventKey: String) {
        if (eventKey.isBlank()) return
        personalStore.markGuildEventSeen(eventKey)
    }

    fun markActiveGuildEventSeen() {
        val state = uiStateProvider()
        val selection = GuildLedger.resolveActiveGuildSelection(
            activeCharacter = state.activeCharacter,
            savedArmoryProfile = state.savedArmoryProfile,
            followedGuilds = state.followedGuilds,
            fallbackRegion = state.region,
            manualSelectedGuildKey = state.selectedManualGuildKey
        )
        val guild = selection.resolvedGuild ?: return
        val eventKey = GuildLedger.latestGuildEventKey(guild, clockMillis()) ?: return
        personalStore.markGuildEventSeen(eventKey)
    }

    fun searchArmoryCharacters(region: WowRegion, query: String) {
        val cleaned = query.trim()
        if (cleaned.length < 2) {
            armorySearchAndGuildFlow.update {
                it.copy(
                    armorySearchRegion = region,
                    armorySearchQuery = cleaned,
                    armorySearchError = "Enter at least 2 characters to search ${region.code} Armory.",
                    armorySearchHasRun = false
                )
            }
            return
        }
        scope.launch {
            armorySearchAndGuildFlow.update {
                it.copy(
                    armorySearchRegion = region,
                    armorySearchQuery = cleaned,
                    isSearchingArmoryCharacters = true,
                    armorySearchError = null
                )
            }
            val result = characterSearcher?.invoke(region, cleaned)
                ?: armorySearchAndGuildClient.searchCharacters(region, cleaned)
            when (result) {
                is ArmoryCharacterSearchResult.Success -> {
                    armorySearchAndGuildFlow.update {
                        it.copy(
                            isSearchingArmoryCharacters = false,
                            armorySearchResults = result.candidates,
                            armorySearchError = null,
                            armorySearchHasRun = true
                        )
                    }
                }
                is ArmoryCharacterSearchResult.Failure -> {
                    armorySearchAndGuildFlow.update {
                        it.copy(
                            isSearchingArmoryCharacters = false,
                            armorySearchResults = emptyList(),
                            armorySearchError = result.userMessage,
                            armorySearchHasRun = true
                        )
                    }
                }
            }
        }
    }

    fun clearArmoryCharacterSearch() {
        armorySearchAndGuildFlow.update {
            it.copy(
                armorySearchQuery = "",
                armorySearchResults = emptyList(),
                armorySearchError = null,
                armorySearchHasRun = false,
                isSearchingArmoryCharacters = false
            )
        }
    }

    fun searchArmoryGuilds(region: WowRegion, query: String) {
        val cleaned = query.trim()
        if (cleaned.length < 2) {
            armorySearchAndGuildFlow.update {
                it.copy(
                    guildSearchRegion = region,
                    guildSearchQuery = cleaned,
                    guildSearchError = "Enter at least 2 characters to search ${region.code} guilds.",
                    guildSearchHasRun = false
                )
            }
            return
        }
        scope.launch {
            armorySearchAndGuildFlow.update {
                it.copy(
                    guildSearchRegion = region,
                    guildSearchQuery = cleaned,
                    isSearchingGuilds = true,
                    guildSearchError = null
                )
            }
            val result = guildSearcher?.invoke(region, cleaned)
                ?: armorySearchAndGuildClient.searchGuilds(region, cleaned)
            when (result) {
                is ArmoryGuildSearchResult.Success -> {
                    armorySearchAndGuildFlow.update {
                        it.copy(
                            isSearchingGuilds = false,
                            guildSearchResults = result.candidates,
                            guildSearchError = null,
                            guildSearchHasRun = true
                        )
                    }
                }
                is ArmoryGuildSearchResult.Failure -> {
                    armorySearchAndGuildFlow.update {
                        it.copy(
                            isSearchingGuilds = false,
                            guildSearchResults = emptyList(),
                            guildSearchError = result.userMessage,
                            guildSearchHasRun = true
                        )
                    }
                }
            }
        }
    }

    suspend fun propagateGuildMemberArmoryLevel(
        region: WowRegion,
        characterSlug: String,
        preview: ArmoryProfilePreview,
        observedAtEpochMs: Long,
        targetGuildKey: String? = null,
        source: GuildChronicleObservationSource = GuildChronicleObservationSource.ARMORY_PROFILE
    ) {
        val verifiedLevel = preview.character.level.takeIf { it in 1..60 }
        if (verifiedLevel == null && preview.professions.isEmpty()) return
        val slug = characterSlug.trim().lowercase(Locale.ROOT)
        if (slug.isBlank()) return
        guildLevelUpdateMutex.withLock {
            val personalNow = personalStore.state.value
            val guilds = personalNow.followedGuilds
            guilds.values.forEach { guild ->
                if (targetGuildKey != null && guild.guildKey != targetGuildKey) return@forEach
                if (!GuildChronicle.isEligibleForGuildAttribution(
                        guild = guild,
                        chronicleRecord = personalNow.guildChronicle.guild(guild.guildKey),
                        characterSlug = slug,
                        region = region,
                        ruleset = preview.character.ruleset,
                        faction = preview.character.faction,
                        observedGuildName = preview.guildName,
                        observedAtEpochMs = observedAtEpochMs
                    )
                ) {
                    return@forEach
                }

                val updatedGuild = if (verifiedLevel != null) {
                    GuildLedger.recordMemberArmoryLevelUpdate(
                        existing = guild,
                        characterSlug = slug,
                        verifiedLevel = verifiedLevel,
                        observedAtEpochMs = observedAtEpochMs,
                        wowClass = preview.character.wowClass,
                        memberName = preview.character.name
                    ).also { updated ->
                        if (updated != guild) {
                            personalStore.saveFollowedGuild(updated)
                        }
                    }
                } else {
                    guild
                }

                personalStore.recordGuildMemberObservation(
                    guild = updatedGuild,
                    characterSlug = slug,
                    characterName = preview.character.name,
                    wowClass = preview.character.wowClass,
                    verifiedLevel = verifiedLevel,
                    professions = preview.professions,
                    observedAtEpochMs = observedAtEpochMs,
                    source = source
                )
            }
        }
    }

    fun propagateOwnCharacterProfessions(
        hero: ForeverCharacter,
        professions: List<CharacterProfessionEntry>,
        observedAtEpochMs: Long,
        source: GuildChronicleObservationSource
    ) {
        val snapshots = professions
            .filter { it.name.isNotBlank() && it.skillLevel > 0 }
            .map { entry ->
                val canon = GuildPlanning.canonicalProfessionName(entry.name)
                ArmoryProfessionSnapshot(
                    name = entry.name,
                    skillPoints = entry.skillLevel,
                    maxSkillPoints = 0,
                    isPrimary = !GuildPlanning.isSecondaryProfession(canon)
                )
            }
        if (snapshots.isEmpty()) return
        val personalNow = personalStore.state.value
        val savedArmory = personalNow.armoryProfileFor(hero)
        val slug = GuildLedger.extractCharacterSlug(
            rawUrl = savedArmory?.armoryUrl,
            fallbackName = hero.name,
            region = hero.region
        ).lowercase(Locale.ROOT)
        if (slug.isBlank()) return

        personalNow.followedGuilds.values.forEach { guild ->
            if (!GuildChronicle.isEligibleForGuildAttribution(
                    guild = guild,
                    chronicleRecord = personalNow.guildChronicle.guild(guild.guildKey),
                    characterSlug = slug,
                    region = hero.region,
                    ruleset = hero.ruleset,
                    faction = hero.faction,
                    observedGuildName = savedArmory?.guildName,
                    observedAtEpochMs = observedAtEpochMs
                )
            ) {
                return@forEach
            }
            personalStore.recordGuildMemberObservation(
                guild = guild,
                characterSlug = slug,
                characterName = hero.name,
                wowClass = hero.wowClass,
                verifiedLevel = null,
                professions = snapshots,
                observedAtEpochMs = observedAtEpochMs,
                source = source
            )
        }
    }

    private suspend fun fetchCanonicalProfileDeduplicated(canonicalUrl: String): ArmoryFetchResult {
        val deferred = inFlightProfileMutex.withLock {
            val existing = inFlightProfileFetches[canonicalUrl]
            if (existing != null && !existing.isCompleted && !existing.isCancelled) {
                existing
            } else {
                scope.async {
                    try {
                        guildProfileFetcher?.invoke(canonicalUrl)
                            ?: armoryLinkClient.fetchCharacterPreview(canonicalUrl)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        ArmoryFetchResult.Failure(
                            reason = ArmoryFetchFailureReason.NETWORK_ERROR,
                            userMessage = "Could not load Armory profile right now.",
                            technicalDetail = "${t::class.java.simpleName}: ${t.message ?: "error"}",
                            canonicalUrl = canonicalUrl
                        )
                    }
                }.also { created ->
                    inFlightProfileFetches[canonicalUrl] = created
                    created.invokeOnCompletion {
                        scope.launch(NonCancellable) {
                            inFlightProfileMutex.withLock {
                                if (inFlightProfileFetches[canonicalUrl] === created) {
                                    inFlightProfileFetches.remove(canonicalUrl)
                                }
                            }
                        }
                    }
                }
            }
        }
        return deferred.await()
    }

    suspend fun syncActiveGuildForCampfire(
        hero: ForeverCharacter,
        effectiveHero: ForeverCharacter,
        onStepStart: () -> Unit
    ): CampfireGuildSyncResult {
        val guildSelection = GuildLedger.resolveActiveGuildSelection(
            activeCharacter = effectiveHero,
            savedArmoryProfile = personalStore.state.value.armoryProfileFor(hero),
            followedGuilds = personalStore.state.value.followedGuilds.values.toList(),
            fallbackRegion = hero.region,
            manualSelectedGuildKey = armorySearchAndGuildFlow.value.manualGuildSelectionByCharacterId[hero.id]
        )
        val targetGuild = guildSelection.resolvedGuild
        if (targetGuild == null || targetGuild.guildKey in armorySearchAndGuildFlow.value.syncingGuildKeys) {
            return CampfireGuildSyncResult(attempted = false, failed = false, changed = false)
        }
        onStepStart()
        armorySearchAndGuildFlow.update { current ->
            current.copy(syncingGuildKeys = current.syncingGuildKeys + targetGuild.guildKey)
        }
        var guildFailed = false
        var guildChanged = false
        try {
            val guildResult = guildFetcher?.invoke(targetGuild.region, targetGuild.slug, targetGuild.name)
                ?: armorySearchAndGuildClient.fetchGuildSnapshot(targetGuild.region, targetGuild.slug, targetGuild.name)
            if (guildResult is GuildFetchResult.Success) {
                val nowGuildMs = clockMillis()
                val snapshot = if (guildResult.snapshot.observedAtEpochMs > 0L) guildResult.snapshot
                else guildResult.snapshot.copy(observedAtEpochMs = nowGuildMs)
                val currentGuild = personalStore.state.value.followedGuilds[targetGuild.guildKey] ?: targetGuild
                val updatedGuild = GuildLedger.recordSync(currentGuild, snapshot)
                val priorKeys = currentGuild.lastMilestones
                    .map { GuildLedger.milestoneEventKey(updatedGuild.guildKey, it) }
                    .toSet()
                guildChanged = updatedGuild.lastMilestones.any {
                    GuildLedger.milestoneEventKey(updatedGuild.guildKey, it) !in priorKeys
                }
                personalStore.saveFollowedGuild(updatedGuild)
                personalStore.recordGuildRosterObservation(
                    snapshot = snapshot,
                    source = GuildChronicleObservationSource.CAMPFIRE_SYNC
                )
                personalStore.recordSourceFreshness(
                    PersistedSourceFreshness(
                        scopeKey = DataFreshnessPolicy.guildScopeKey(updatedGuild.guildKey),
                        sourceId = FreshnessSource.GUILD_ROSTER.id,
                        lastSyncedAtMs = nowGuildMs,
                        dataObservedAtMs = snapshot.observedAtEpochMs.takeIf { it > 0L } ?: nowGuildMs
                    )
                )
            } else {
                guildFailed = true
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            guildFailed = true
            // Keep cached guild baseline without blocking Character or AH sync
        } finally {
            armorySearchAndGuildFlow.update { current ->
                current.copy(syncingGuildKeys = current.syncingGuildKeys - targetGuild.guildKey)
            }
        }
        return CampfireGuildSyncResult(attempted = true, failed = guildFailed, changed = guildChanged)
    }

    fun followAndSyncGuild(region: WowRegion, guildSlugOrName: String, fallbackName: String? = null) =
        syncGuildRoster(region, guildSlugOrName, fallbackName, refreshSmallGuildProfiles = false)

    private fun syncGuildRoster(
        region: WowRegion,
        guildSlugOrName: String,
        fallbackName: String?,
        refreshSmallGuildProfiles: Boolean
    ) {
        val slug = GuildLedger.slugify(guildSlugOrName)
        if (slug.isBlank()) {
            armorySearchAndGuildFlow.update {
                it.copy(fallbackGuildSyncError = "Enter a valid guild name to follow.")
            }
            return
        }
        val key = GuildLedger.guildKey(region, slug)
        if (key in armorySearchAndGuildFlow.value.syncingGuildKeys) return
        armorySearchAndGuildFlow.update { current ->
            val prior = current.guildRefreshByKey[key] ?: GuildRosterRefreshProgress()
            current.copy(
                syncingGuildKeys = current.syncingGuildKeys + key,
                fallbackGuildSyncError = null,
                guildRefreshByKey = current.guildRefreshByKey + (key to prior.copy(syncError = null))
            )
        }
        scope.launch {
            val existing = personalStore.state.value.followedGuilds[key]
            val result = guildFetcher?.invoke(region, slug, fallbackName ?: existing?.name ?: guildSlugOrName)
                ?: armorySearchAndGuildClient.fetchGuildSnapshot(region, slug, fallbackName ?: existing?.name ?: guildSlugOrName)
            when (result) {
                is GuildFetchResult.Success -> {
                    val now = clockMillis()
                    val snapshot = if (result.snapshot.observedAtEpochMs > 0L) result.snapshot
                    else result.snapshot.copy(observedAtEpochMs = now)
                    val latestExisting = personalStore.state.value.followedGuilds[key] ?: existing
                    val updated = GuildLedger.recordSync(latestExisting, snapshot)
                    personalStore.saveFollowedGuild(updated)
                    personalStore.recordGuildRosterObservation(
                        snapshot = snapshot,
                        source = GuildChronicleObservationSource.GUILD_ROSTER
                    )
                    personalStore.recordSourceFreshness(
                        PersistedSourceFreshness(
                            scopeKey = DataFreshnessPolicy.guildScopeKey(updated.guildKey),
                            sourceId = FreshnessSource.GUILD_ROSTER.id,
                            lastSyncedAtMs = now,
                            dataObservedAtMs = snapshot.observedAtEpochMs.takeIf { it > 0L } ?: now
                        )
                    )
                    armorySearchAndGuildFlow.update { current ->
                        val prior = current.guildRefreshByKey[key] ?: GuildRosterRefreshProgress()
                        current.copy(
                            syncingGuildKeys = current.syncingGuildKeys - key,
                            fallbackGuildSyncError = null,
                            guildRefreshByKey = current.guildRefreshByKey + (key to prior.copy(syncError = null))
                        )
                    }
                    val priorEventKeys = latestExisting?.lastMilestones
                        ?.map { GuildLedger.milestoneEventKey(updated.guildKey, it) }
                        ?.toSet()
                        .orEmpty()
                    val newEventCount = updated.lastMilestones.count {
                        GuildLedger.milestoneEventKey(updated.guildKey, it) !in priorEventKeys
                    }
                    val hasNewMilestones = latestExisting != null &&
                        latestExisting.hasBaseline &&
                        newEventCount > 0
                    val message = when {
                        latestExisting == null || !latestExisting.hasBaseline ->
                            "Following ${updated.name} — baseline recorded (${snapshot.memberCount} members)."
                        !hasNewMilestones ->
                            "Synced ${updated.name} — all quiet (0 new milestones)."
                        else ->
                            "Synced ${updated.name} — $newEventCount update(s)."
                    }
                    localState.update { it.copy(statusMessage = message) }
                    if (refreshSmallGuildProfiles && GuildPlanning.isSmallGuild(updated.latest)) {
                        refreshRosterDetails(
                            guildKey = key,
                            forceRosterRefresh = false,
                            profileStaleMs = GuildPlanning.SMALL_GUILD_PROFILE_STALE_MS,
                            isRosterJustSynced = true
                        )
                    }
                }
                is GuildFetchResult.Failure -> {
                    val errMsg = if (existing?.hasBaseline == true) {
                        "${result.userMessage} Keeping your last saved baseline."
                    } else {
                        result.userMessage
                    }
                    armorySearchAndGuildFlow.update { current ->
                        val prior = current.guildRefreshByKey[key] ?: GuildRosterRefreshProgress()
                        current.copy(
                            syncingGuildKeys = current.syncingGuildKeys - key,
                            guildRefreshByKey = current.guildRefreshByKey + (key to prior.copy(syncError = errMsg))
                        )
                    }
                }
            }
        }
    }

    /** The user's "Sync guild" tap: the roster, and in a small guild also the member profiles. */
    fun syncFollowedGuild(guildKey: String) {
        val existing = personalStore.state.value.followedGuilds[guildKey] ?: return
        val isRefreshingProfiles = armorySearchAndGuildFlow.value.guildRefreshByKey[guildKey]?.isRefreshing == true
        if (isRefreshingProfiles && GuildPlanning.isSmallGuild(existing.latest)) return
        syncGuildRoster(existing.region, existing.slug, existing.name, refreshSmallGuildProfiles = true)
    }

    fun selectManualGuild(guildKey: String?) {
        val charScopeKey = uiStateProvider().activeCharacter?.id ?: "_none_"
        armorySearchAndGuildFlow.update { current ->
            val updatedMap = if (guildKey.isNullOrBlank()) {
                current.manualGuildSelectionByCharacterId - charScopeKey
            } else {
                current.manualGuildSelectionByCharacterId + (charScopeKey to guildKey)
            }
            current.copy(
                manualGuildSelectionByCharacterId = updatedMap,
                fallbackGuildSyncError = null
            )
        }
    }

    fun unfollowGuild(guildKey: String) {
        val existing = personalStore.state.value.followedGuilds[guildKey] ?: return
        personalStore.removeFollowedGuild(guildKey)
        armorySearchAndGuildFlow.update { current ->
            current.copy(
                syncingGuildKeys = current.syncingGuildKeys - guildKey,
                guildRefreshByKey = current.guildRefreshByKey - guildKey,
                fallbackGuildSyncError = null,
                manualGuildSelectionByCharacterId = current.manualGuildSelectionByCharacterId.filterValues { it != guildKey }
            )
        }
        localState.update { it.copy(statusMessage = "Unfollowed ${existing.name}.") }
    }

    fun setGuildMemberPlanningNote(
        region: WowRegion,
        characterSlug: String,
        owner: GuildMemberOwner?,
        usualRole: GuildPlanningRole?,
        secondaryRole: GuildPlanningRole?
    ) {
        val key = GuildPlanning.memberKey(region, characterSlug)
        val cleanSecondary = secondaryRole?.takeIf { it != usualRole }
        val note = GuildMemberPlanningNote(
            memberKey = key,
            owner = owner,
            usualRole = usualRole,
            secondaryRole = cleanSecondary,
            updatedAtEpochMs = clockMillis()
        )
        if (note.isEmpty) {
            personalStore.removeGuildMemberPlanningNote(key)
        } else {
            personalStore.saveGuildMemberPlanningNote(note)
        }
    }

    fun setGuildPairing(
        guildKey: String,
        activeCharacterId: String,
        partnerMemberSlug: String?,
        nextPlayNote: String
    ) {
        if (guildKey.isBlank() || activeCharacterId.isBlank()) return
        val cleanPartner = partnerMemberSlug?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
        if (cleanPartner != null) {
            val guild = personalStore.state.value.followedGuilds[guildKey]
            val matchedMember = guild?.latest?.members
                ?.firstOrNull { it.normalizedSlug.equals(cleanPartner, ignoreCase = true) }
            if (GuildPlanning.isOwnedCharacterMatch(
                    memberName = matchedMember?.name,
                    memberSlug = cleanPartner,
                    guildRegion = guild?.region,
                    ownedCharacters = uiStateProvider().characters
                )
            ) {
                return
            }
        }
        val cleanNote = nextPlayNote.trim().take(160)
        val pairing = GuildCharacterPairing(
            guildKey = guildKey,
            activeCharacterId = activeCharacterId,
            partnerMemberSlug = cleanPartner,
            nextPlayNote = cleanNote,
            updatedAtEpochMs = clockMillis()
        )
        val key = GuildPlanning.pairingKey(guildKey, activeCharacterId)
        if (pairing.isEmpty) {
            personalStore.removeGuildCharacterPairing(key)
        } else {
            personalStore.saveGuildCharacterPairing(pairing)
        }
    }

    fun clearOwnedGuildPairings(ownedCharacters: List<ForeverCharacter>) {
        if (ownedCharacters.isEmpty()) return
        val state = personalStore.state.value
        val pairings = state.guildPairings
        if (pairings.isEmpty()) return
        pairings.forEach { (key, pairing) ->
            val partnerSlug = pairing.partnerMemberSlug?.takeIf { it.isNotBlank() } ?: return@forEach
            val guild = state.followedGuilds[pairing.guildKey]
            val matchedMember = guild?.latest?.members
                ?.firstOrNull { it.normalizedSlug.equals(partnerSlug, ignoreCase = true) }
            if (GuildPlanning.isOwnedCharacterMatch(
                    memberName = matchedMember?.name,
                    memberSlug = partnerSlug,
                    guildRegion = guild?.region,
                    ownedCharacters = ownedCharacters
                )
            ) {
                val cleared = pairing.copy(partnerMemberSlug = null)
                if (cleared.isEmpty) {
                    personalStore.removeGuildCharacterPairing(key)
                } else {
                    personalStore.saveGuildCharacterPairing(cleared)
                }
            }
        }
    }

    fun refreshRosterDetails(
        guildKey: String,
        forceRosterRefresh: Boolean = true,
        forceAllProfiles: Boolean = false,
        profileStaleMs: Long = GuildPlanning.PROFILE_STALE_MS,
        isRosterJustSynced: Boolean = false
    ) {
        val initialPersonal = personalStore.state.value
        var guild = initialPersonal.followedGuilds[guildKey] ?: return
        val existingProgress = armorySearchAndGuildFlow.value.guildRefreshByKey[guildKey]
        if (existingProgress?.isRefreshing == true) return

        val nowAtStart = clockMillis()
        val rosterAge = nowAtStart - (guild.lastCheckedAtEpochMs ?: 0L)
        val latestSnapshot = guild.latest
        val shouldRefreshRoster = !isRosterJustSynced && (
            forceRosterRefresh ||
                latestSnapshot == null ||
                latestSnapshot.members.isEmpty() ||
                latestSnapshot.isPartialRoster ||
                rosterAge >= GuildPlanning.PROFILE_STALE_MS
            )

        armorySearchAndGuildFlow.update { current ->
            val progress = GuildRosterRefreshProgress(
                isRefreshing = true,
                isRosterPhase = shouldRefreshRoster,
                checkedCount = 0,
                totalCount = 0,
                statusSummary = if (shouldRefreshRoster) "Refreshing roster…" else "Checking member details…",
                syncError = null,
                unavailableMemberKeys = emptySet()
            )
            current.copy(
                syncingGuildKeys = if (shouldRefreshRoster) current.syncingGuildKeys + guildKey else current.syncingGuildKeys,
                fallbackGuildSyncError = null,
                guildRefreshByKey = current.guildRefreshByKey + (guildKey to progress)
            )
        }

        scope.launch {
            var rosterErrorMsg: String? = null
            if (shouldRefreshRoster) {
                val rosterResult = try {
                    guildFetcher?.invoke(guild.region, guild.slug, guild.name)
                        ?: armorySearchAndGuildClient.fetchGuildSnapshot(guild.region, guild.slug, guild.name)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    GuildFetchResult.Failure(
                        userMessage = "Could not refresh guild roster right now.",
                        technicalDetail = "${t::class.java.simpleName}: ${t.message}"
                    )
                }
                when (rosterResult) {
                    is GuildFetchResult.Success -> {
                        val now = clockMillis()
                        val snapshot = if (rosterResult.snapshot.observedAtEpochMs > 0L) {
                            rosterResult.snapshot
                        } else {
                            rosterResult.snapshot.copy(observedAtEpochMs = now)
                        }
                        val updatedGuild = GuildLedger.recordSync(guild, snapshot)
                        personalStore.saveFollowedGuild(updatedGuild)
                        personalStore.recordGuildRosterObservation(
                            snapshot = snapshot,
                            source = GuildChronicleObservationSource.GUILD_ROSTER
                        )
                        personalStore.recordSourceFreshness(
                            PersistedSourceFreshness(
                                scopeKey = DataFreshnessPolicy.guildScopeKey(updatedGuild.guildKey),
                                sourceId = FreshnessSource.GUILD_ROSTER.id,
                                lastSyncedAtMs = now,
                                dataObservedAtMs = snapshot.observedAtEpochMs.takeIf { it > 0L } ?: now
                            )
                        )
                        guild = updatedGuild
                    }
                    is GuildFetchResult.Failure -> {
                        rosterErrorMsg = if (guild.hasBaseline) {
                            "${rosterResult.userMessage} Keeping your saved roster."
                        } else {
                            rosterResult.userMessage
                        }
                    }
                }
            }

            if (rosterErrorMsg != null) {
                armorySearchAndGuildFlow.update { current ->
                    val prior = current.guildRefreshByKey[guildKey] ?: GuildRosterRefreshProgress()
                    current.copy(
                        syncingGuildKeys = current.syncingGuildKeys - guildKey,
                        guildRefreshByKey = current.guildRefreshByKey + (
                            guildKey to prior.copy(
                                isRefreshing = false,
                                isRosterPhase = false,
                                syncError = rosterErrorMsg,
                                statusSummary = prior.statusSummary?.takeUnless {
                                    it == "Refreshing roster…" || it == "Checking member details…"
                                }
                            )
                            )
                    )
                }
                return@launch
            }

            val personal = personalStore.state.value
            val currentUi = uiStateProvider()
            val activeHero = currentUi.activeCharacter
            val activeSlug = GuildLedger.extractCharacterSlug(
                rawUrl = currentUi.savedArmoryProfile?.armoryUrl,
                fallbackName = activeHero?.name,
                region = activeHero?.region
            ).takeIf { it.isNotBlank() }
            val resolved = GuildPlanning.resolveGuildMembers(
                guild = guild,
                activeCharacterId = activeHero?.id,
                activeCharacterName = activeHero?.name,
                activeCharacterSlug = activeSlug,
                savedArmoryProfiles = personal.savedArmoryProfiles,
                professionProfiles = personal.professionProfiles,
                cachedMemberProfiles = personal.cachedGuildMemberProfiles,
                planningNotes = personal.guildMemberPlanningNotes
            )
            val targets = GuildPlanning.selectMembersNeedingProfileRefresh(
                guild = guild,
                resolvedMembers = resolved,
                nowMs = clockMillis(),
                forceAll = forceAllProfiles,
                staleAfterMs = profileStaleMs
            )

            if (targets.isEmpty()) {
                val missingNoUrl = resolved.count { !it.hasProfileData && !it.member.hasPublicArmoryProfile }
                val msg = if (missingNoUrl > 0) {
                    "All reachable profiles are up to date ($missingNoUrl without a public Armory link)."
                } else {
                    "All reachable profiles are up to date."
                }
                armorySearchAndGuildFlow.update { current ->
                    current.copy(
                        syncingGuildKeys = current.syncingGuildKeys - guildKey,
                        guildRefreshByKey = current.guildRefreshByKey + (
                            guildKey to GuildRosterRefreshProgress(
                                isRefreshing = false,
                                isRosterPhase = false,
                                checkedCount = 0,
                                totalCount = 0,
                                statusSummary = msg,
                                syncError = null,
                                unavailableMemberKeys = emptySet()
                            )
                            )
                    )
                }
                return@launch
            }

            val total = targets.size
            armorySearchAndGuildFlow.update { current ->
                current.copy(
                    syncingGuildKeys = current.syncingGuildKeys - guildKey,
                    guildRefreshByKey = current.guildRefreshByKey + (
                        guildKey to GuildRosterRefreshProgress(
                            isRefreshing = true,
                            isRosterPhase = false,
                            checkedCount = 0,
                            totalCount = total,
                            statusSummary = "Checking 1 of $total…",
                            syncError = null,
                            unavailableMemberKeys = emptySet()
                        )
                        )
                )
            }

            val semaphore = Semaphore(permits = 3)
            val statsMutex = Mutex()
            var checkedCount = 0
            var updatedCount = 0
            var failedCount = 0
            val unavailableKeys = linkedSetOf<String>()

            coroutineScope {
                targets.map { member ->
                    async {
                        semaphore.withPermit {
                            val rawUrl = member.armoryUrl?.takeIf { it.isNotBlank() } ?: return@withPermit
                            val canonicalUrl = GuildLedger.resolveCanonicalCharacterUrl(rawUrl, guild.region) ?: rawUrl
                            val result = fetchCanonicalProfileDeduplicated(canonicalUrl)
                            val memberKey = GuildPlanning.memberKey(guild.region, member.normalizedSlug)

                            when (result) {
                                is ArmoryFetchResult.Success -> {
                                    personalStore.saveVerifiedEnglishItemNames(result.preview.canonicalEnglishItemNames)
                                    val observedAt = clockMillis()
                                    val existingCached = personalStore.state.value.cachedGuildMemberProfiles[memberKey]
                                    val cached = GuildPlanning.toCachedMemberProfile(
                                        member = member,
                                        region = guild.region,
                                        preview = result.preview,
                                        existing = existingCached,
                                        checkedAtEpochMs = observedAt
                                    )
                                    personalStore.saveCachedGuildMemberProfile(cached)
                                    propagateGuildMemberArmoryLevel(
                                        region = guild.region,
                                        characterSlug = member.normalizedSlug,
                                        preview = result.preview,
                                        observedAtEpochMs = result.preview.fetchedAtEpochMs.takeIf { it > 0L } ?: observedAt,
                                        targetGuildKey = guildKey,
                                        source = GuildChronicleObservationSource.GUILD_PROFILE
                                    )
                                    statsMutex.withLock {
                                        checkedCount++
                                        updatedCount++
                                    }
                                }
                                is ArmoryFetchResult.Failure -> {
                                    statsMutex.withLock {
                                        checkedCount++
                                        failedCount++
                                        unavailableKeys += memberKey
                                    }
                                }
                            }

                            val (doneSnapshot, failedSnapshot) = statsMutex.withLock {
                                checkedCount to unavailableKeys.toSet()
                            }
                            armorySearchAndGuildFlow.update { current ->
                                val nextStep = (doneSnapshot + 1).coerceAtMost(total)
                                val label = if (doneSnapshot < total) {
                                    "Checking $nextStep of $total…"
                                } else {
                                    "Checking $total of $total…"
                                }
                                current.copy(
                                    guildRefreshByKey = current.guildRefreshByKey + (
                                        guildKey to GuildRosterRefreshProgress(
                                            isRefreshing = true,
                                            isRosterPhase = false,
                                            checkedCount = doneSnapshot,
                                            totalCount = total,
                                            statusSummary = label,
                                            syncError = null,
                                            unavailableMemberKeys = failedSnapshot
                                        )
                                        )
                                )
                            }
                        }
                    }
                }.awaitAll()
            }

            val summaryParts = mutableListOf<String>()
            when {
                updatedCount > 0 ->
                    summaryParts += "$updatedCount profile${if (updatedCount == 1) "" else "s"} updated"
                failedCount == 0 ->
                    summaryParts += "All reachable profiles up to date"
                else ->
                    summaryParts += "0 profiles updated"
            }
            if (failedCount > 0) {
                summaryParts += "$failedCount unavailable"
            }
            val summary = summaryParts.joinToString(" · ") + "."

            armorySearchAndGuildFlow.update { current ->
                current.copy(
                    guildRefreshByKey = current.guildRefreshByKey + (
                        guildKey to GuildRosterRefreshProgress(
                            isRefreshing = false,
                            isRosterPhase = false,
                            checkedCount = total,
                            totalCount = total,
                            statusSummary = summary,
                            syncError = null,
                            unavailableMemberKeys = unavailableKeys.toSet()
                        )
                        )
                )
            }
        }
    }

    fun refreshGuildMemberProfiles(
        guildKey: String,
        forceAll: Boolean = false
    ) {
        refreshRosterDetails(
            guildKey = guildKey,
            forceRosterRefresh = false,
            forceAllProfiles = forceAll
        )
    }

    fun inspectGuildmate(
        member: GuildRosterMemberSnapshot,
        guildName: String,
        region: WowRegion
    ) {
        val memberKey = GuildPlanning.memberKey(region, member.normalizedSlug)
        val personalSnapshot = personalStore.state.value
        val ownHero = uiStateProvider().characters.firstOrNull {
            GuildPlanning.isOwnedCharacterMatch(member.name, member.normalizedSlug, region, listOf(it))
        }
        // Shown, not stored: the user's own saved Armory and Lua data often knows more than the guild cache.
        fun withOwnData(cached: CachedGuildMemberProfile?): CachedGuildMemberProfile? {
            if (ownHero == null) return cached
            val personal = personalStore.state.value
            val profile = personal.professionProfiles[ownHero.id]
            val saved = personal.armoryProfileFor(ownHero)
            return GuildPlanning.ownCharacterProfile(member, region, ownHero, saved, profile, cached)
        }
        val cachedExisting = withOwnData(personalSnapshot.cachedGuildMemberProfiles[memberKey])
        val matchedGuildObservedAt = personalSnapshot.followedGuilds.values
            .firstOrNull { g ->
                g.region == region && (
                    g.name.equals(guildName, ignoreCase = true) ||
                        g.latest?.members?.any { it.normalizedSlug == member.normalizedSlug } == true
                    )
            }
            ?.let { g -> g.latest?.observedAtEpochMs?.takeIf { it > 0L } ?: g.lastCheckedAtEpochMs ?: 0L }
            ?: 0L
        val canonicalUrl = member.armoryUrl?.takeIf { it.isNotBlank() }?.let { raw ->
            GuildLedger.resolveCanonicalCharacterUrl(raw, region) ?: raw
        }
        if (canonicalUrl == null) {
            armorySearchAndGuildFlow.update {
                it.copy(
                    inspectedGuildmate = GuildmateInspectionState(
                        member = member,
                        guildName = guildName,
                        region = region,
                        isLoading = false,
                        preview = null,
                        cachedProfile = cachedExisting,
                        errorMessage = null,
                        profileUnavailableNote = "Blizzard has not published a public Forever Armory profile for ${member.name} yet (no profile link in the guild roster). " +
                            if (ownHero != null) "Showing your own saved data." else "Showing verified roster details only.",
                        rosterObservedAtMs = matchedGuildObservedAt
                    )
                )
            }
            return
        }

        armorySearchAndGuildFlow.update {
            it.copy(
                inspectedGuildmate = GuildmateInspectionState(
                    member = member,
                    guildName = guildName,
                    region = region,
                    isLoading = true,
                    preview = null,
                    cachedProfile = cachedExisting,
                    errorMessage = null,
                    profileUnavailableNote = null,
                    rosterObservedAtMs = matchedGuildObservedAt
                )
            )
        }
        scope.launch {
            val result = fetchCanonicalProfileDeduplicated(canonicalUrl)
            when (result) {
                is ArmoryFetchResult.Success -> {
                    personalStore.saveVerifiedEnglishItemNames(result.preview.canonicalEnglishItemNames)
                    val observedAt = clockMillis()
                    val previewObservedAt = result.preview.fetchedAtEpochMs.takeIf { it > 0L } ?: observedAt
                    val cached = GuildPlanning.toCachedMemberProfile(
                        member = member,
                        region = region,
                        preview = result.preview,
                        existing = personalStore.state.value.cachedGuildMemberProfiles[memberKey],
                        checkedAtEpochMs = observedAt
                    )
                    personalStore.saveCachedGuildMemberProfile(cached)
                    propagateGuildMemberArmoryLevel(
                        region = region,
                        characterSlug = member.normalizedSlug,
                        preview = result.preview,
                        observedAtEpochMs = previewObservedAt,
                        source = GuildChronicleObservationSource.GUILD_PROFILE
                    )
                    val reconciledLevel = GuildPlanning.reconcileVerifiedLevel(
                        rosterLevel = member.level,
                        rosterObservedAtMs = matchedGuildObservedAt,
                        profileLevel = cached.level,
                        profileObservedAtMs = maxOf(observedAt, previewObservedAt)
                    ) ?: member.level
                    val updatedMember = member.copy(
                        level = reconciledLevel,
                        wowClass = member.wowClass ?: cached.wowClass ?: result.preview.character.wowClass
                    )
                    armorySearchAndGuildFlow.update { state ->
                        if (state.inspectedGuildmate?.member?.normalizedSlug != member.normalizedSlug) state
                        else state.copy(
                            inspectedGuildmate = state.inspectedGuildmate.copy(
                                member = updatedMember,
                                isLoading = false,
                                preview = result.preview,
                                cachedProfile = withOwnData(cached),
                                errorMessage = null,
                                profileUnavailableNote = null
                            )
                        )
                    }
                }
                is ArmoryFetchResult.Failure -> {
                    val friendlyMessage = if (result.technicalDetail.contains("HTTP 500")) {
                        "Blizzard Armory couldn't serve ${member.name}'s public profile right now (HTTP 500). Newly created or low-level characters often don't have a public Armory page yet."
                    } else if (cachedExisting != null) {
                        "${result.userMessage} Showing your last saved profile below."
                    } else {
                        result.userMessage
                    }
                    armorySearchAndGuildFlow.update { state ->
                        if (state.inspectedGuildmate?.member?.normalizedSlug != member.normalizedSlug) state
                        else state.copy(
                            inspectedGuildmate = state.inspectedGuildmate.copy(
                                isLoading = false,
                                preview = null,
                                cachedProfile = cachedExisting,
                                errorMessage = friendlyMessage,
                                profileUnavailableNote = null
                            )
                        )
                    }
                }
            }
        }
    }

    fun dismissGuildmateInspection() {
        armorySearchAndGuildFlow.update { it.copy(inspectedGuildmate = null) }
    }

    fun addInspectedGuildmateAsCharacter() {
        val inspected = armorySearchAndGuildFlow.value.inspectedGuildmate ?: return
        val preview = inspected.preview
        if (preview == null) {
            val url = inspected.member.armoryUrl?.takeIf { it.isNotBlank() }
                ?: GuildLedger.canonicalCharacterUrl(inspected.region, inspected.member.characterSlug)
            armorySearchAndGuildFlow.update { it.copy(inspectedGuildmate = null) }
            onPreviewArmoryUrl(url)
            return
        }
        armorySearchAndGuildFlow.update { it.copy(inspectedGuildmate = null) }
        localState.update { it.copy(armoryPreview = preview, armoryPreviewError = null, armoryPreviewErrorUrl = null) }
        onConfirmSaveArmoryPreview()
    }
}
