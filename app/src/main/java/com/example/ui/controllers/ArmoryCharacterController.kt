package com.example.ui.controllers

import com.example.data.ArmoryFetchResult
import com.example.data.ArmoryProfilePreview
import com.example.data.CampfireMemory
import com.example.data.CampfireSync
import com.example.data.ForeverArmoryLinkClient
import com.example.data.GuildLedger
import com.example.data.HearthCompanion
import com.example.data.MaruRepository
import com.example.data.PersonalStore
import com.example.data.SavedArmoryProfileRecord
import com.example.data.isPartialEquipmentSnapshot
import com.example.data.parseOfficialForeverArmoryUrl
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.DataFreshnessPolicy
import com.example.domain.ForeverCharacter
import com.example.domain.FreshnessSource
import com.example.domain.ImportExportCodec
import com.example.domain.MarketItemSnapshot
import com.example.domain.PersistedSourceFreshness
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

internal class ArmoryCharacterController(
    private val scope: CoroutineScope,
    private val repository: MaruRepository,
    private val personalStore: PersonalStore,
    private val armoryLinkClient: ForeverArmoryLinkClient,
    private val autoFetchOnInit: Boolean,
    private val clockMillis: () -> Long,
    private val localState: MutableStateFlow<LocalWorkspaceState>,
    private val localActiveCharOverride: MutableStateFlow<String?>,
    private val uiStateProvider: () -> MaruUiState,
    private val marketItemsProvider: () -> Map<Int, MarketItemSnapshot>,
    private val onSyncRetrievedArmoryProfessions: (String, ArmoryProfilePreview) -> Unit,
    private val onPropagateGuildMemberArmoryLevel: suspend (WowRegion, String, ArmoryProfilePreview, Long) -> Unit,
    private val onCharacterMarketChanged: (ForeverCharacter) -> Unit,
    private val onMarketPoolChanged: (WowRegion, WowRuleset, WowFaction) -> Unit,
    private val onRefreshMarketAndNews: (WowRegion, WowRuleset, WowFaction) -> Unit,
    private val onRefreshInspectedItemHistoryIfOpen: suspend (WowRegion, WowRuleset, WowFaction) -> Unit,
    private val computationContext: CoroutineContext = EmptyCoroutineContext
) {
    private var latestPreviewRequest = 0

    /** An Armory error belongs to the character it was shown for. */
    private fun LocalWorkspaceState.withoutArmoryErrors() = copy(
        armoryPreviewError = null,
        armoryPreviewErrorUrl = null,
        armoryRefreshError = null
    )

    fun previewArmoryUrl(rawUrl: String) = requestArmoryPreview(rawUrl, null)

    fun confirmArmoryMarket(rawUrl: String) {
        val state = uiStateProvider()
        requestArmoryPreview(rawUrl, state.ruleset to state.faction)
    }

    private fun requestArmoryPreview(rawUrl: String, confirmed: Pair<WowRuleset, WowFaction>?) {
        val request = ++latestPreviewRequest
        val launchedActiveId = uiStateProvider().activeCharacter?.id
        scope.launch {
            localState.update {
                it.copy(
                    isPreviewingArmoryUrl = true,
                    armoryPreview = null,
                    armoryPreviewError = null,
                    armoryPreviewErrorUrl = null,
                    errorBanner = null
                )
            }
            val parsedUrl = parseOfficialForeverArmoryUrl(rawUrl)
            val matchingExisting = parsedUrl?.let { parsed ->
                personalStore.state.value.savedArmoryProfiles.values.firstOrNull {
                    it.armoryUrl.equals(parsed.canonicalUrl, ignoreCase = true)
                }?.cachedCharacter
            } ?: personalStore.state.value.armoryProfileFor(uiStateProvider().activeCharacter)?.cachedCharacter
                ?.takeIf { cached ->
                    parsedUrl != null &&
                        cached.region == parsedUrl.region &&
                        cached.name.lowercase().replace(" ", "-") == parsedUrl.characterSlug.lowercase()
                }
            when (val result = armoryLinkClient.fetchCharacterPreview(rawUrl, matchingExisting, confirmed)) {
                is ArmoryFetchResult.Success -> {
                    localState.update {
                        it.copy(
                            isPreviewingArmoryUrl = false,
                            armoryPreview = result.preview,
                            armoryPreviewError = null,
                            armoryPreviewErrorUrl = null
                        )
                    }
                }
                is ArmoryFetchResult.Failure -> {
                    if (request != latestPreviewRequest) return@launch
                    if (uiStateProvider().activeCharacter?.id != launchedActiveId) {
                        localState.update { it.copy(isPreviewingArmoryUrl = false) }
                        return@launch
                    }
                    localState.update {
                        it.copy(
                            isPreviewingArmoryUrl = false,
                            armoryPreview = null,
                            armoryPreviewError = result.userMessage,
                            armoryPreviewErrorUrl = result.canonicalUrl
                        )
                    }
                }
            }
        }
    }

    fun confirmSaveArmoryPreview() {
        val preview = localState.value.armoryPreview ?: return
        scope.launch {
            val personal = personalStore.state.value
            val matchingByUrl = personal.savedArmoryProfiles.values.firstOrNull {
                it.armoryUrl.equals(preview.armoryUrl, ignoreCase = true)
            }
            val currentCharacters = uiStateProvider().characters
            val matchingRosterChar = currentCharacters.firstOrNull { existing ->
                (preview.character.id.isNotBlank() && existing.id == preview.character.id) ||
                    (existing.region == preview.character.region &&
                        existing.ruleset == preview.character.ruleset &&
                        existing.faction == preview.character.faction &&
                        existing.name.equals(preview.character.name, ignoreCase = true))
            }
            val targetId = preview.character.id.takeIf { it.isNotBlank() }
                ?: matchingRosterChar?.id
                ?: matchingByUrl?.characterId
            val charToSave = if (!targetId.isNullOrBlank()) {
                preview.character.copy(id = targetId)
            } else {
                preview.character
            }
            val existingProfile = targetId?.let { personal.savedArmoryProfiles[it] } ?: matchingByUrl
            val existingImportMs = existingProfile?.lastSuccessfulImportMs ?: 0L
            if (existingImportMs > 0L && preview.fetchedAtEpochMs < existingImportMs) {
                localState.update {
                    it.copy(
                        armoryPreview = null,
                        statusMessage = "Kept newer saved snapshot for ${charToSave.name}."
                    )
                }
                return@launch
            }
            val existingOrder = currentCharacters.map { it.id }
            repository.saveCharacter(charToSave).onSuccess { savedId ->
                val savedChar = charToSave.copy(id = savedId)
                personalStore.appendCharacterOrder(savedId, existingOrder = existingOrder)
                localActiveCharOverride.value = savedId
                repository.ensureOrUpdatePreferences(
                    region = savedChar.region,
                    ruleset = savedChar.ruleset,
                    faction = savedChar.faction,
                    activeCharacterId = savedId
                )
                personalStore.saveVerifiedEnglishItemNames(preview.canonicalEnglishItemNames)
                personalStore.saveArmoryProfile(
                    SavedArmoryProfileRecord(
                        armoryUrl = preview.armoryUrl,
                        locale = preview.locale,
                        characterId = savedId,
                        cachedCharacter = savedChar,
                        localizedClassName = preview.localizedClassName,
                        raceName = preview.raceName,
                        guildName = preview.guildName,
                        professions = preview.professions,
                        reportedStats = preview.reportedStats,
                        talentTrees = preview.talentTrees,
                        missingFields = preview.missingFields,
                        blizzardLastUpdatedIso = preview.blizzardLastUpdatedIso,
                        lastSuccessfulImportMs = preview.fetchedAtEpochMs
                    )
                )
                val nowMs = clockMillis()
                personalStore.recordSourceFreshness(
                    PersistedSourceFreshness(
                        scopeKey = DataFreshnessPolicy.armoryScopeKey(savedId),
                        sourceId = FreshnessSource.CHARACTER_ARMORY.id,
                        lastSyncedAtMs = nowMs,
                        dataObservedAtMs = preview.fetchedAtEpochMs.takeIf { it > 0L } ?: nowMs
                    )
                )
                onSyncRetrievedArmoryProfessions(savedId, preview)
                val importedSlug = GuildLedger.extractCharacterSlug(
                    rawUrl = preview.armoryUrl,
                    fallbackName = savedChar.name,
                    region = savedChar.region
                )
                onPropagateGuildMemberArmoryLevel(
                    savedChar.region,
                    importedSlug,
                    preview,
                    preview.fetchedAtEpochMs.takeIf { it > 0L } ?: nowMs
                )
                localState.update {
                    it.copy(
                        armoryPreview = null,
                        armoryPreviewError = null,
                        armoryPreviewErrorUrl = null,
                        armoryRefreshError = null,
                        statusMessage = "Saved ${savedChar.name} from official Armory."
                    )
                }
            }.onFailure { err ->
                localState.update { it.copy(errorBanner = err.message ?: "Could not save Armory character.") }
            }
        }
    }

    fun saveArmoryLinkOnly(rawUrl: String): Result<Unit> {
        val parsed = parseOfficialForeverArmoryUrl(rawUrl)
            ?: return Result.failure(
                IllegalArgumentException("Enter a valid official WoW: Forever Armory character link.")
            )
        personalStore.saveArmoryProfile(
            SavedArmoryProfileRecord(
                armoryUrl = parsed.canonicalUrl,
                locale = parsed.locale,
                characterId = null,
                cachedCharacter = null,
                lastSuccessfulImportMs = null
            )
        )
        localState.update {
            it.copy(
                armoryPreview = null,
                armoryPreviewError = null,
                armoryPreviewErrorUrl = null,
                armoryRefreshError = null,
                statusMessage = "Saved official Armory link (profile not imported)."
            )
        }
        return Result.success(Unit)
    }

    fun dismissArmoryPreview() {
        localState.update {
            it.copy(
                armoryPreview = null,
                armoryPreviewError = null,
                armoryPreviewErrorUrl = null
            )
        }
    }

    fun refreshSavedArmoryProfile() {
        if (localState.value.isRefreshingSavedArmory) return
        val activeChar = uiStateProvider().activeCharacter
        val launchedActiveId = activeChar?.id
        val saved = personalStore.state.value.armoryProfileFor(activeChar) ?: return
        // A late error must not appear under another character.
        fun LocalWorkspaceState.withRefreshError(message: String) = copy(
            isRefreshingSavedArmory = false,
            armoryRefreshError = if (uiStateProvider().activeCharacter?.id == launchedActiveId) message else armoryRefreshError
        )
        localState.update {
            it.copy(isRefreshingSavedArmory = true, armoryRefreshError = null)
        }
        scope.launch {
            when (val result = armoryLinkClient.fetchCharacterPreview(saved.armoryUrl, saved.cachedCharacter)) {
                is ArmoryFetchResult.Success -> {
                    val preview = result.preview
                    val existingImportMs = saved.lastSuccessfulImportMs ?: 0L
                    if (existingImportMs > 0L && preview.fetchedAtEpochMs < existingImportMs) {
                        localState.update {
                            it.copy(
                                isRefreshingSavedArmory = false,
                                armoryRefreshError = null,
                                statusMessage = "Kept newer saved Armory snapshot."
                            )
                        }
                        return@launch
                    }
                    val old = saved.cachedCharacter
                    val incoming = preview.character
                    if (old != null && isPartialEquipmentSnapshot(old, incoming)) {
                        localState.update {
                            it.withRefreshError("Blizzard returned an incomplete equipment snapshot. Kept your previous gear baseline.")
                        }
                        return@launch
                    }
                    if (old != null && (old.faction != incoming.faction || old.region != incoming.region || old.ruleset != incoming.ruleset)) {
                        localState.update {
                            it.copy(
                                isRefreshingSavedArmory = false,
                                armoryPreview = preview,
                                statusMessage = "Market changed to ${incoming.region.code} ${incoming.ruleset.apiName} ${incoming.faction.label}. Confirm preview to switch."
                            )
                        }
                        return@launch
                    }
                    val targetChar = if (!saved.characterId.isNullOrBlank()) {
                        preview.character.copy(id = saved.characterId)
                    } else {
                        preview.character
                    }
                    personalStore.saveVerifiedEnglishItemNames(preview.canonicalEnglishItemNames)
                    repository.saveCharacter(targetChar).onSuccess { savedId ->
                        val savedChar = targetChar.copy(id = savedId)
                        val stillViewingSameChar = launchedActiveId == null ||
                            uiStateProvider().activeCharacter?.id == launchedActiveId ||
                            uiStateProvider().activeCharacter?.id == savedId
                        if (stillViewingSameChar) {
                            localActiveCharOverride.value = savedId
                            repository.ensureOrUpdatePreferences(
                                region = savedChar.region,
                                ruleset = savedChar.ruleset,
                                faction = savedChar.faction,
                                activeCharacterId = savedId
                            )
                        }
                        val updatedRecord = SavedArmoryProfileRecord(
                            armoryUrl = preview.armoryUrl,
                            locale = preview.locale,
                            characterId = savedId,
                            cachedCharacter = savedChar,
                            localizedClassName = preview.localizedClassName,
                            raceName = preview.raceName,
                            guildName = preview.guildName,
                            professions = preview.professions,
                            reportedStats = preview.reportedStats,
                            talentTrees = preview.talentTrees,
                            missingFields = preview.missingFields,
                            blizzardLastUpdatedIso = preview.blizzardLastUpdatedIso,
                            lastSuccessfulImportMs = preview.fetchedAtEpochMs
                        )
                        // Read the last trusted snapshot before saving: saveArmoryProfile makes the new one "latest",
                        // and comparing the new snapshot with itself would lose every change it contains.
                        val refreshKey = CampfireMemory.key(savedChar)
                        val stateBeforeSave = personalStore.state.value
                        val syncBeforeSave = stateBeforeSave.syncs[refreshKey]?.takeIf { it.gear != null }
                        val campfireBeforeSave = stateBeforeSave.campfire[refreshKey]
                        val priorBaseline = syncBeforeSave?.gear ?: campfireBeforeSave?.latest ?: old
                        val priorBaselineObservedMs = syncBeforeSave?.gearObserved?.takeIf { it > 0L }
                            ?: campfireBeforeSave?.observed?.takeIf { it > 0L }
                            ?: existingImportMs
                        personalStore.saveArmoryProfile(updatedRecord)
                        val refreshedNowMs = clockMillis()
                        personalStore.recordSourceFreshness(
                            PersistedSourceFreshness(
                                scopeKey = DataFreshnessPolicy.armoryScopeKey(savedId),
                                sourceId = FreshnessSource.CHARACTER_ARMORY.id,
                                lastSyncedAtMs = refreshedNowMs,
                                dataObservedAtMs = preview.fetchedAtEpochMs.takeIf { it > 0L } ?: refreshedNowMs
                            )
                        )
                        val hasCompleteEquipment = savedChar.equippedItems.any { it.itemId > 0 } &&
                            preview.missingFields.none { it.contains("Equipment", ignoreCase = true) }
                        val observedMs = preview.fetchedAtEpochMs.takeIf { it > 0L } ?: refreshedNowMs
                        val isPartialRefresh = priorBaseline != null &&
                            (isPartialEquipmentSnapshot(priorBaseline, savedChar) || savedChar.level < priorBaseline.level)
                        val tenureResult = if (hasCompleteEquipment && !isPartialRefresh) {
                            com.example.data.EquipmentTenureTracker.observeSnapshot(
                                existing = personalStore.state.value.equipmentTenure,
                                hero = savedChar,
                                previousHero = priorBaseline,
                                observedAtEpochMs = observedMs,
                                marketItems = marketItemsProvider(),
                                isPartialSnapshot = false,
                                missingFields = preview.missingFields,
                                isInitialBaseline = priorBaseline == null,
                                previousObservedAtEpochMs = priorBaselineObservedMs,
                                sketchbookMemories = personalStore.state.value.sketchbookMemories,
                                sourceUpdatedAtEpochMs = DataFreshnessPolicy.parseIsoTimestampMillis(preview.blizzardLastUpdatedIso)
                            ).also { res ->
                                personalStore.saveEquipmentTenureRecords(res.updatedRecords)
                            }
                        } else null
                        if (priorBaseline != null && hasCompleteEquipment && !isPartialRefresh) {
                            withContext(computationContext) {
                                val deltaMemory = CampfireMemory(savedChar, priorBaseline, observedMs, preview.armoryUrl)
                                val isSpecSwap = deltaMemory.isSpecSwap
                                val resolvedDelta = deltaMemory.mentionWorthyGearChanges()
                                val unpairedArrivals = tenureResult?.unpairedArrivals.orEmpty()
                                val savedSpec = com.example.data.EquipmentTenureRules.normalizeSpec(savedChar.spec)
                                if (resolvedDelta.isNotEmpty() || deltaMemory.levelGain != null || unpairedArrivals.isNotEmpty()) {
                                    val refreshConfig = uiStateProvider().simConfig.let { cfg ->
                                        val leveling = cfg.levelingMode ?: (cfg.leveling || savedChar.level < 60)
                                        cfg.copy(leveling = leveling, levelingMode = leveling, bossLevelDelta = if (leveling) 0 else 3)
                                    }
                                    val personalNow = personalStore.state.value
                                    val refreshIntent = personalNow.playIntents[savedChar.id]
                                        ?: CharacterPlayIntent.AUTO
                                    val retiredByItemId = tenureResult?.newlyRetiredLongServing
                                        ?.associateBy { it.itemId }
                                        .orEmpty()
                                    val (gearMems, gearKeepsakes) = HearthCompanion.recordMemoryFromGearDelta(
                                        gearMemory = deltaMemory,
                                        config = refreshConfig,
                                        intent = refreshIntent,
                                        savedProfile = updatedRecord,
                                        marketItems = marketItemsProvider(),
                                        poisePackage = personalNow.poisePackage,
                                        poiseSelection = personalNow.poiseSelectionFor(savedChar.id),
                                        retiredLongServingByItemId = retiredByItemId,
                                        unpairedArrivals = unpairedArrivals
                                    )
                                    personalStore.recordSketchbookMemories(gearMems)
                                    personalStore.recordHearthKeepsakes(gearKeepsakes)
                                    val prevSync = personalStore.state.value.syncs[refreshKey]
                                    personalStore.saveCampfireSync(
                                        refreshKey,
                                        (prevSync ?: CampfireSync()).copy(
                                            gear = savedChar,
                                            previousGear = if (isSpecSwap) null else priorBaseline,
                                            gearObserved = observedMs,
                                            checked = maxOf(prevSync?.checked ?: 0L, observedMs),
                                            startedAt = observedMs,
                                            spec = savedSpec
                                        )
                                    )
                                } else if (isSpecSwap) {
                                    val prevSync = personalStore.state.value.syncs[refreshKey]
                                    val clearGearAlert = prevSync?.destinationKind == com.example.data.CampfireDestinationKind.VIEW_GEAR
                                    personalStore.saveCampfireSync(
                                        refreshKey,
                                        (prevSync ?: CampfireSync()).copy(
                                            gear = savedChar,
                                            previousGear = null,
                                            gearObserved = observedMs,
                                            checked = maxOf(prevSync?.checked ?: 0L, observedMs),
                                            startedAt = observedMs,
                                            spec = savedSpec,
                                            hasNewResult = if (clearGearAlert) false else prevSync?.hasNewResult ?: false,
                                            destinationKind = if (clearGearAlert) com.example.data.CampfireDestinationKind.NONE else prevSync?.destinationKind ?: com.example.data.CampfireDestinationKind.NONE,
                                            destinationSlot = if (clearGearAlert) null else prevSync?.destinationSlot,
                                            reactionLine = if (clearGearAlert) null else prevSync?.reactionLine
                                        )
                                    )
                                }
                            }
                        }
                        onSyncRetrievedArmoryProfessions(savedId, preview)
                        val importedSlug = GuildLedger.extractCharacterSlug(
                            rawUrl = preview.armoryUrl,
                            fallbackName = savedChar.name,
                            region = savedChar.region
                        )
                        onPropagateGuildMemberArmoryLevel(
                            savedChar.region,
                            importedSlug,
                            preview,
                            preview.fetchedAtEpochMs.takeIf { it > 0L } ?: clockMillis()
                        )
                        localState.update {
                            it.copy(
                                isRefreshingSavedArmory = false,
                                armoryRefreshError = null,
                                statusMessage = if (stillViewingSameChar) {
                                    "Refreshed ${savedChar.name} from official Armory."
                                } else {
                                    "Refreshed ${savedChar.name} in the background."
                                }
                            )
                        }
                    }.onFailure { err ->
                        localState.update {
                            it.withRefreshError(err.message ?: "Could not save refreshed profile.")
                        }
                    }
                }
                is ArmoryFetchResult.Failure -> {
                    // Preserve previous good snapshot and original lastSuccessfulImportMs untouched.
                    localState.update {
                        it.withRefreshError(result.userMessage)
                    }
                }
            }
        }
    }

    fun createLocalCharacter(
        name: String,
        wowClass: WowClass,
        level: Int,
        spec: String
    ) {
        val cleanName = name.trim().take(32)
        if (cleanName.isBlank()) {
            localState.update { it.copy(errorBanner = "Enter a character name.") }
            return
        }
        val state = uiStateProvider()
        val character = ForeverCharacter(
            id = "",
            name = cleanName,
            region = state.region,
            ruleset = state.ruleset,
            faction = state.faction,
            wowClass = wowClass,
            spec = spec.trim().ifBlank { "Adventurer" },
            level = level.coerceIn(1, 60),
            averageItemLevel = 0,
            sourceType = CharacterSourceType.WOWSIMS_IMPORT,
            equippedItems = emptyList(),
            baseStats = CharacterStats(),
            updatedAtEpochMs = clockMillis()
        )
        val existingOrder = state.characters.map { it.id }
        scope.launch {
            repository.saveCharacter(character).onSuccess { savedId ->
                personalStore.appendCharacterOrder(savedId, existingOrder = existingOrder)
                localActiveCharOverride.value = savedId
                repository.ensureOrUpdatePreferences(
                    region = state.region,
                    ruleset = state.ruleset,
                    faction = state.faction,
                    activeCharacterId = savedId
                )
                localState.update {
                    it.withoutArmoryErrors().copy(
                        statusMessage = "Saved $cleanName to your local workspace."
                    )
                }
            }.onFailure { err ->
                localState.update { it.copy(errorBanner = err.message ?: "Could not save character.") }
            }
        }
    }

    fun updateRegionRulesetFaction(
        region: WowRegion = uiStateProvider().region,
        ruleset: WowRuleset = uiStateProvider().ruleset,
        faction: WowFaction = uiStateProvider().faction
    ) {
        val activeId = uiStateProvider().activeCharacter?.id
        scope.launch {
            repository.ensureOrUpdatePreferences(region, ruleset, faction, activeId).onFailure { error ->
                localState.update { it.copy(errorBanner = error.message ?: "Could not save market.") }
                return@launch
            }
            onMarketPoolChanged(region, ruleset, faction)
            if (autoFetchOnInit) onRefreshMarketAndNews(region, ruleset, faction)
            onRefreshInspectedItemHistoryIfOpen(region, ruleset, faction)
            localState.update {
                it.copy(statusMessage = "Switched to ${region.code} ${ruleset.apiName} (${faction.label})")
            }
        }
    }

    fun selectCharacter(characterId: String) {
        val state = uiStateProvider()
        val selected = state.characters.firstOrNull { it.id == characterId } ?: return
        // Do not cancel an in-flight Campfire sync for another character; each character writes
        // exclusively to its own Armory/Campfire record.
        val previousActive = state.activeCharacter
        val marketChanged = previousActive != null &&
            Triple(previousActive.region, previousActive.ruleset, previousActive.faction) !=
            Triple(selected.region, selected.ruleset, selected.faction)
        if (marketChanged) {
            onCharacterMarketChanged(selected)
        }
        localActiveCharOverride.value = characterId
        if (previousActive?.id != characterId) localState.update { it.withoutArmoryErrors() }
        scope.launch {
            repository.ensureOrUpdatePreferences(
                region = selected.region,
                ruleset = selected.ruleset,
                faction = selected.faction,
                activeCharacterId = characterId
            )
            onRefreshInspectedItemHistoryIfOpen(selected.region, selected.ruleset, selected.faction)
        }
    }

    fun importCharacterFromText(rawText: String) {
        val current = uiStateProvider()
        val parsed = ImportExportCodec.parseCharacterImport(
            rawText = rawText,
            defaultRegion = current.region,
            defaultRuleset = current.ruleset,
            defaultFaction = current.faction
        )
        parsed.onSuccess { character ->
            val existingOrder = current.characters.map { it.id }
            scope.launch {
                repository.saveCharacter(character).onSuccess { savedId ->
                    personalStore.appendCharacterOrder(savedId, existingOrder = existingOrder)
                    localActiveCharOverride.value = savedId
                    repository.ensureOrUpdatePreferences(
                        region = character.region,
                        ruleset = character.ruleset,
                        faction = character.faction,
                        activeCharacterId = savedId
                    )
                    localState.update {
                        it.withoutArmoryErrors().copy(
                            statusMessage = "Imported ${character.name} (${character.sourceType.label}) to device."
                        )
                    }
                }.onFailure { err ->
                    localState.update { it.copy(errorBanner = err.message) }
                }
            }
        }.onFailure { err ->
            localState.update { it.copy(errorBanner = err.message ?: "Import failed.") }
        }
    }

    fun setMainCharacter(characterId: String) {
        val currentChars = uiStateProvider().characters
        val target = currentChars.firstOrNull { it.id == characterId } ?: return
        personalStore.setMainCharacter(characterId, existingOrder = currentChars.map { it.id })
        localState.update { it.copy(statusMessage = "${target.name} is now your main character.") }
    }

    fun deleteCharacter(characterId: String) {
        val wasActive = uiStateProvider().activeCharacter?.id == characterId
        scope.launch {
            repository.deleteCharacter(characterId).onSuccess {
                if (localActiveCharOverride.value == characterId) {
                    localActiveCharOverride.value = null
                }
                personalStore.removeArmoryProfile(characterId)
                personalStore.removeCharacterFromOrder(characterId)
                localState.update {
                    (if (wasActive) it.withoutArmoryErrors() else it)
                        .copy(statusMessage = "Removed character from local roster.")
                }
            }.onFailure { err ->
                localState.update { it.copy(errorBanner = err.message) }
            }
        }
    }
}
