package com.example.ui.controllers

import com.example.data.AuctionUpgradeScan
import com.example.data.CampfireMemory
import com.example.data.PersonalStore
import com.example.data.PoiseZipImportResult
import com.example.data.PoiseZipImporter
import com.example.data.SavedArmoryProfileRecord
import com.example.data.UpgradeScanResult
import com.example.data.characterHasWandEquipped
import com.example.data.characterIsDualWielding
import com.example.data.scoreCatalogAhGearOffers
import com.example.data.talentFingerprintOf
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterPoiseSelection
import com.example.domain.DataFreshnessPolicy
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.FreshnessSource
import com.example.domain.GearScore
import com.example.domain.MarketItemSnapshot
import com.example.domain.PersistedSourceFreshness
import com.example.domain.PoisePackageDiff
import com.example.domain.PoiseWeightPackage
import com.example.domain.SimConfig
import com.example.domain.UpgradeActivity
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import com.example.ui.PendingPoiseImport
import com.example.ui.PoiseImportState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class GearSimController(
    private val scope: CoroutineScope,
    private val personalStore: PersonalStore,
    private val upgradeScanner: AuctionUpgradeScan?,
    private val upgradeScanRunner: (suspend (ForeverCharacter, SimConfig, Boolean, SavedArmoryProfileRecord?, CharacterPlayIntent) -> UpgradeScanResult?)?,
    private val clockMillis: () -> Long,
    private val localState: MutableStateFlow<LocalWorkspaceState>,
    private val uiStateProvider: () -> MaruUiState,
    private val onResolveMissingItemIcons: (Collection<Int>) -> Unit = {},
    private val onAhMarketRefreshedFromGear: ((WowRegion, WowRuleset, WowFaction, Long) -> Unit)? = null,
    private val savedMarketItemNames: suspend (WowRegion, WowRuleset, WowFaction) -> List<String> = { _, _, _ -> emptyList() }
) {
    val ahUpgradeScanFlow = MutableStateFlow(AhUpgradeScanState())
    private var upgradeScanJob: Job? = null
    private var scanningWasRefresh: Boolean = false

    fun scoringProfileKeyFor(
        character: ForeverCharacter,
        config: SimConfig,
        intent: CharacterPlayIntent,
        savedArmoryProfile: SavedArmoryProfileRecord? = null,
        poisePackage: PoiseWeightPackage? = personalStore.state.value.poisePackage,
        poiseSelection: CharacterPoiseSelection = personalStore.state.value.poiseSelectionFor(character.id)
    ): String = listOf(
        character.level.toString(),
        GearScore.scoringProfileKey(
            hero = character,
            config = config,
            intent = intent,
            talentFingerprintOverride = talentFingerprintOf(savedArmoryProfile),
            poisePackage = poisePackage,
            poiseSelection = poiseSelection,
            hasWandEquipped = characterHasWandEquipped(character),
            dualWielding = characterIsDualWielding(character)
        ),
        character.equippedItems.joinToString(",") { "${it.slot.name}:${it.itemId}" }
    ).joinToString("|")

    fun upgradeScanKey(
        character: ForeverCharacter,
        config: SimConfig,
        intent: CharacterPlayIntent,
        savedArmoryProfile: SavedArmoryProfileRecord? = null,
        poisePackage: PoiseWeightPackage? = personalStore.state.value.poisePackage,
        poiseSelection: CharacterPoiseSelection = personalStore.state.value.poiseSelectionFor(character.id)
    ): String = listOf(
        "v${AuctionUpgradeScan.CLASSIFICATION_VERSION}",
        (upgradeScanner?.databaseLastModifiedMillis() ?: 0L).toString(),
        CampfireMemory.key(character),
        scoringProfileKeyFor(
            character = character,
            config = config,
            intent = intent,
            savedArmoryProfile = savedArmoryProfile,
            poisePackage = poisePackage,
            poiseSelection = poiseSelection
        )
    ).joinToString("|")

    fun recordPostSyncAhUpgradeOffers(
        syncHero: ForeverCharacter,
        config: SimConfig,
        intent: CharacterPlayIntent,
        marketItems: Map<Int, MarketItemSnapshot>,
        lastSyncedEpochMs: Long
    ) {
        if (marketItems.isEmpty()) return
        val personal = personalStore.state.value
        val scoredAfterSync = scoreCatalogAhGearOffers(
            character = syncHero,
            config = config,
            saved = personal.armoryProfileFor(syncHero),
            intent = intent,
            marketItems = marketItems,
            observedFallbackMs = lastSyncedEpochMs,
            poisePackage = personal.poisePackage,
            poiseSelection = personal.poiseSelectionFor(syncHero.id)
        )
        val newOfferIds = scoredAfterSync?.offers?.map { it.item.itemId }?.toSet() ?: return
        ahUpgradeScanFlow.update { current ->
            val prevIds = current.lastUpgradeItemIdsByCharId[syncHero.id]
            val foundNewUpgrade = prevIds != null && (newOfferIds - prevIds).isNotEmpty()
            val nextNewMs = if (foundNewUpgrade) {
                val ts = lastSyncedEpochMs.takeIf { it > 0L } ?: clockMillis()
                current.latestNewUpgradeMsByCharId + (syncHero.id to ts)
            } else {
                current.latestNewUpgradeMsByCharId
            }
            current.copy(
                lastUpgradeItemIdsByCharId = current.lastUpgradeItemIdsByCharId + (syncHero.id to newOfferIds),
                latestNewUpgradeMsByCharId = nextNewMs
            )
        }
    }

    /**
     * Key of the offline rebuild that would bring back the full list for [scanKey], or null when there is
     * nothing to do: the list is current, the item database or listings are missing, or this exact
     * rebuild already failed. Only looks at file metadata.
     */
    fun savedScanRestoreKey(
        character: ForeverCharacter,
        scanKey: String,
        scanState: AhUpgradeScanState
    ): String? {
        val scanner = upgradeScanner ?: return null
        if (!scanner.hasCachedDatabase() || !scanner.hasCachedMarketSnapshot(character)) return null
        val stamp = scanner.savedListingsModifiedMs(character)
        if (scanKey in scanState.scansByKey && scanState.listingsStampByKey[scanKey] == stamp) return null
        return restoreAttemptKey(scanKey, stamp).takeIf { it !in scanState.failedRestoreKeys }
    }

    fun hasSavedScanRestoreFailed(
        character: ForeverCharacter,
        scanKey: String,
        scanState: AhUpgradeScanState
    ): Boolean {
        if (scanState.failedRestoreKeys.isEmpty()) return false
        val stamp = upgradeScanner?.savedListingsModifiedMs(character) ?: 0L
        return restoreAttemptKey(scanKey, stamp) in scanState.failedRestoreKeys
    }

    private fun restoreAttemptKey(scanKey: String, listingsStamp: Long): String = "$scanKey|listings:$listingsStamp"

    private fun isManualRefreshRunning(): Boolean =
        scanningWasRefresh && ahUpgradeScanFlow.value.scanningKey != null

    /**
     * Rebuilds the full list from saved listings when [state] asks for it. Never uses the network and is
     * not news: it leaves check times, the new-upgrade time and history alone.
     */
    fun restoreSavedUpgradesIfNeeded(state: MaruUiState) {
        if (state.savedAhRestoreKey == null) return
        // The state changes again when the refresh ends, which brings us back here if still needed.
        if (isManualRefreshRunning()) return
        startUpgradeScan(state, refresh = false, isRestore = true)
    }

    fun scanAhUpgrades(refresh: Boolean) = startUpgradeScan(uiStateProvider(), refresh, isRestore = false)

    private fun startUpgradeScan(state: MaruUiState, refresh: Boolean, isRestore: Boolean) {
        val activeChar = state.activeCharacter ?: return
        val activePoisePackage = state.poisePackage
        val activePoiseSelection = state.activePoiseSelection
        var savedMarketNames: List<String> = emptyList()
        val runner: suspend (
            ForeverCharacter,
            SimConfig,
            Boolean,
            SavedArmoryProfileRecord?,
            CharacterPlayIntent
        ) -> UpgradeScanResult? = if (upgradeScanRunner != null) {
            upgradeScanRunner
        } else {
            val scanner = upgradeScanner ?: return
            val observedNames = buildList<String> {
                state.marketItems.values.forEach { snap ->
                    if (snap.name.isNotBlank()) add(snap.name)
                }
                state.characters.forEach { hero ->
                    hero.equippedItems.forEach { equipped ->
                        if (equipped.name.isNotBlank()) add(equipped.name)
                    }
                }
                state.activeSyndicatorSnapshot?.observedItemNames?.forEach { name ->
                    if (name.isNotBlank()) add(name)
                }
            }
            val defaultRunner: suspend (
                ForeverCharacter,
                SimConfig,
                Boolean,
                SavedArmoryProfileRecord?,
                CharacterPlayIntent
            ) -> UpgradeScanResult? = { c, cfg, ref, saved, intent ->
                scanner.run(
                    c,
                    cfg,
                    ref,
                    saved,
                    intent,
                    observedItemNames = observedNames + savedMarketNames,
                    poisePackage = activePoisePackage,
                    poiseSelection = activePoiseSelection
                )
            }
            defaultRunner
        }

        val key = upgradeScanKey(
            activeChar,
            state.simConfig,
            state.activePlayIntent,
            state.savedArmoryProfile,
            activePoisePackage,
            activePoiseSelection
        )
        val scoringKey = scoringProfileKeyFor(
            activeChar,
            state.simConfig,
            state.activePlayIntent,
            state.savedArmoryProfile,
            activePoisePackage,
            activePoiseSelection
        )
        val scanStateAtStart = ahUpgradeScanFlow.value
        if (isRestore) {
            // Check again: another screen may have started or finished the same work meanwhile.
            if (savedScanRestoreKey(activeChar, key, scanStateAtStart) == null) return
        } else if (!refresh && scanStateAtStart.scansByKey.containsKey(key)) {
            return
        }
        if (!refresh && scanStateAtStart.restoringKey == key && upgradeScanJob?.isActive == true) return
        // A manual refresh is never cut short by an offline rescore that can run right after it.
        if (!refresh && scanStateAtStart.scanningKey != key && isManualRefreshRunning() &&
            savedScanRestoreKey(activeChar, key, scanStateAtStart) != null
        ) {
            return
        }
        if (!refresh && upgradeScanRunner == null && upgradeScanner != null && !upgradeScanner.hasCachedDatabase()) {
            return
        }
        if (ahUpgradeScanFlow.value.scanningKey == key &&
            upgradeScanJob?.isActive == true &&
            (!refresh || scanningWasRefresh)
        ) {
            return
        }
        upgradeScanJob?.cancel()
        scanningWasRefresh = refresh
        val listingsStampAtStart = upgradeScanner?.savedListingsModifiedMs(activeChar) ?: 0L
        val restoreAttemptKey = restoreAttemptKey(key, listingsStampAtStart)
        ahUpgradeScanFlow.update {
            if (isRestore) {
                it.copy(scanningKey = null, restoringKey = key)
            } else {
                it.copy(scanningKey = key, restoringKey = null, errorByKey = it.errorByKey - key)
            }
        }
        upgradeScanJob = scope.launch {
            try {
                if (isRestore) {
                    savedMarketNames = savedMarketItemNames(state.region, state.ruleset, state.faction)
                }
                val result = runner(
                    activeChar,
                    state.simConfig,
                    refresh,
                    state.savedArmoryProfile,
                    state.activePlayIntent
                )
                val resolvedKey = upgradeScanKey(
                    activeChar,
                    state.simConfig,
                    state.activePlayIntent,
                    state.savedArmoryProfile,
                    activePoisePackage,
                    activePoiseSelection
                )
                val nowMs = clockMillis()
                val dbModMs = upgradeScanner?.databaseLastModifiedMillis()?.takeIf { it > 0L }
                val succeeded = result != null && !result.refreshFailed
                if (succeeded && !isRestore) {
                    val observedMs = result.observed.takeIf { it > 0L } ?: nowMs
                    val gearScopeKey = DataFreshnessPolicy.gearScanScopeKey(
                        activeChar.id,
                        activeChar.region,
                        activeChar.ruleset,
                        activeChar.faction
                    )
                    // Neither rescoring saved listings nor a refresh skipped by the source's cooldown is a
                    // new check of the auction house. After a skip, the last real check still counts.
                    val checkedMs = if (refresh && !result.refreshSkipped) {
                        nowMs
                    } else if (refresh) {
                        val freshness = personalStore.state.value.sourceFreshness
                        val marketScopeKey = DataFreshnessPolicy.ahMarketScopeKey(
                            activeChar.region,
                            activeChar.ruleset,
                            activeChar.faction
                        )
                        listOfNotNull(
                            freshness[gearScopeKey]?.lastSyncedAtMs,
                            freshness[marketScopeKey]?.lastSyncedAtMs
                        ).maxOrNull() ?: observedMs
                    } else {
                        personalStore.state.value.sourceFreshness[gearScopeKey]?.lastSyncedAtMs ?: observedMs
                    }
                    personalStore.recordSourceFreshness(
                        PersistedSourceFreshness(
                            scopeKey = gearScopeKey,
                            sourceId = FreshnessSource.GEAR_AH_UPGRADES.id,
                            lastSyncedAtMs = checkedMs,
                            dataObservedAtMs = observedMs,
                            scoringProfileKey = scoringKey,
                            marketObservedAtMs = observedMs,
                            itemDbModifiedAtMs = dbModMs
                        )
                    )
                    if (refresh) {
                        if (dbModMs != null) {
                            personalStore.recordSourceFreshness(
                                PersistedSourceFreshness(
                                    scopeKey = DataFreshnessPolicy.itemDatabaseScopeKey(),
                                    sourceId = FreshnessSource.ITEM_DATABASE.id,
                                    lastSyncedAtMs = nowMs,
                                    dataObservedAtMs = dbModMs,
                                    itemDbModifiedAtMs = dbModMs
                                )
                            )
                        }
                        if (!result.refreshSkipped) {
                            onAhMarketRefreshedFromGear?.invoke(
                                activeChar.region,
                                activeChar.ruleset,
                                activeChar.faction,
                                observedMs
                            )
                        }
                    }
                }
                val listingsStamp = if (refresh) {
                    upgradeScanner?.savedListingsModifiedMs(activeChar) ?: 0L
                } else {
                    listingsStampAtStart
                }
                ahUpgradeScanFlow.update { current ->
                    val existingForResolved = current.scansByKey[resolvedKey]
                    val shouldStoreScan = result != null && (
                        !result.refreshFailed || existingForResolved == null
                    )
                    val nextScans = if (shouldStoreScan && result != null) {
                        current.scansByKey + (resolvedKey to result)
                    } else {
                        current.scansByKey
                    }
                    val nextLastByChar = if (succeeded && result != null) {
                        current.lastScanByCharId + (activeChar.id to (resolvedKey to result))
                    } else {
                        current.lastScanByCharId
                    }
                    val nextIds = result?.takeIf { !it.refreshFailed }?.offers?.map { it.item.itemId }?.toSet()
                    val prevIds = current.lastUpgradeItemIdsByCharId[activeChar.id]
                    val foundNewUpgrade = refresh && nextIds != null && prevIds != null && (nextIds - prevIds).isNotEmpty()
                    val nextLastIds = if (nextIds != null && !isRestore) {
                        current.lastUpgradeItemIdsByCharId + (activeChar.id to nextIds)
                    } else {
                        current.lastUpgradeItemIdsByCharId
                    }
                    val nextNewUpgradeMs = if (foundNewUpgrade) {
                        val observedAt = result.observed.takeIf { it > 0L } ?: nowMs
                        current.latestNewUpgradeMsByCharId + (activeChar.id to observedAt)
                    } else {
                        current.latestNewUpgradeMsByCharId
                    }
                    val completedPoiseSuccess = current.pendingAppliedPoiseSuccessMessage
                    current.copy(
                        scansByKey = nextScans,
                        listingsStampByKey = if (shouldStoreScan) {
                            current.listingsStampByKey + (resolvedKey to listingsStamp)
                        } else {
                            current.listingsStampByKey
                        },
                        restoringKey = if (current.restoringKey == key) null else current.restoringKey,
                        failedRestoreKeys = if (!refresh && !succeeded) {
                            current.failedRestoreKeys + restoreAttemptKey
                        } else {
                            current.failedRestoreKeys
                        },
                        lastScanByCharId = nextLastByChar,
                        scanningKey = if (current.scanningKey == key) null else current.scanningKey,
                        errorByKey = if (result != null && result.refreshFailed && refresh) {
                            current.errorByKey + (resolvedKey to "Refresh failed · keeping saved scan")
                        } else if (isRestore) {
                            current.errorByKey
                        } else {
                            current.errorByKey - key - resolvedKey
                        },
                        lastUpgradeItemIdsByCharId = nextLastIds,
                        latestNewUpgradeMsByCharId = nextNewUpgradeMs,
                        isImportingPoiseZip = if (completedPoiseSuccess != null) false else current.isImportingPoiseZip,
                        poiseImportState = if (completedPoiseSuccess != null) {
                            PoiseImportState.Success(completedPoiseSuccess)
                        } else {
                            current.poiseImportState
                        },
                        pendingAppliedPoiseSuccessMessage = null
                    )
                }
                if (refresh && succeeded && result != null) {
                    val candidateIds = buildList {
                        result.offers.forEach { add(it.item.itemId) }
                        result.allRankedOffers.forEach { add(it.item.itemId) }
                        result.unverifiedOffers.forEach { add(it.item.itemId) }
                    }
                    if (candidateIds.isNotEmpty()) {
                        onResolveMissingItemIcons(candidateIds)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val resolvedKey = upgradeScanKey(
                    activeChar,
                    state.simConfig,
                    state.activePlayIntent,
                    state.savedArmoryProfile,
                    activePoisePackage,
                    activePoiseSelection
                )
                ahUpgradeScanFlow.update { current ->
                    val completedPoiseSuccess = current.pendingAppliedPoiseSuccessMessage
                    current.copy(
                        scanningKey = if (current.scanningKey == key) null else current.scanningKey,
                        restoringKey = if (current.restoringKey == key) null else current.restoringKey,
                        failedRestoreKeys = if (!refresh) {
                            current.failedRestoreKeys + restoreAttemptKey
                        } else {
                            current.failedRestoreKeys
                        },
                        errorByKey = if (refresh) {
                            current.errorByKey + (resolvedKey to (e.localizedMessage ?: "Scan unavailable"))
                        } else {
                            current.errorByKey
                        },
                        isImportingPoiseZip = if (completedPoiseSuccess != null) false else current.isImportingPoiseZip,
                        poiseImportState = if (completedPoiseSuccess != null) {
                            PoiseImportState.Success(completedPoiseSuccess)
                        } else {
                            current.poiseImportState
                        },
                        pendingAppliedPoiseSuccessMessage = null
                    )
                }
            }
        }
    }

    fun beginPoiseZipImport(message: String = "Importing Poise ZIP…") {
        ahUpgradeScanFlow.update {
            it.copy(
                isImportingPoiseZip = true,
                poiseImportError = null,
                pendingAppliedPoiseSuccessMessage = null,
                poiseImportState = PoiseImportState.Importing(message)
            )
        }
    }

    fun previewPoiseZipImport(zipBytes: ByteArray, sourceFileName: String) {
        ahUpgradeScanFlow.update {
            it.copy(
                isImportingPoiseZip = true,
                poiseImportError = null,
                pendingAppliedPoiseSuccessMessage = null,
                poiseImportState = PoiseImportState.Importing("Parsing Poise scales…")
            )
        }
        val parsed = PoiseZipImporter.importFromBytes(
            zipBytes = zipBytes,
            sourceFileName = sourceFileName,
            importedAtMs = clockMillis()
        )
        when (parsed) {
            is PoiseZipImportResult.Error -> {
                // Keep last working Poise package and selections completely untouched.
                ahUpgradeScanFlow.update {
                    it.copy(
                        isImportingPoiseZip = false,
                        pendingPoiseImport = null,
                        pendingAppliedPoiseSuccessMessage = null,
                        poiseImportError = parsed.message,
                        poiseImportState = PoiseImportState.Error(parsed.message)
                    )
                }
            }
            is PoiseZipImportResult.Success -> {
                val previous = personalStore.state.value.poisePackage
                val diff = PoisePackageDiff.compute(previous, parsed.pkg)
                ahUpgradeScanFlow.update {
                    it.copy(
                        isImportingPoiseZip = false,
                        poiseImportError = null,
                        pendingAppliedPoiseSuccessMessage = null,
                        poiseImportState = PoiseImportState.Idle,
                        pendingPoiseImport = PendingPoiseImport(
                            incomingPackage = parsed.pkg,
                            diff = diff,
                            sourceFileName = sourceFileName
                        )
                    )
                }
            }
        }
    }

    fun confirmPendingPoiseImport() {
        val pending = ahUpgradeScanFlow.value.pendingPoiseImport ?: return
        val incoming = pending.incomingPackage
        val charactersById = uiStateProvider().characters.associateBy { it.id }

        // Save new package locally
        personalStore.savePoisePackage(incoming)

        // Preserve existing per-character selections; if a previously chosen scale key was removed,
        // fall back cleanly to Auto (null) while keeping Poise weights enabled for that character.
        val existingSelections = personalStore.state.value.poiseSelectionsByCharId
        existingSelections.forEach { (charId, sel) ->
            val chosenKey = sel.selectedScaleKey
            if (!chosenKey.isNullOrBlank()) {
                val hero = charactersById[charId]
                val stillExists = if (hero != null) {
                    incoming.findScale(hero.wowClass, chosenKey) != null
                } else {
                    incoming.scalesByClass.values.any { scales ->
                        scales.any { it.key.equals(chosenKey, ignoreCase = true) }
                    }
                }
                if (!stillExists) {
                    personalStore.setCharacterPoiseSelection(
                        charId,
                        sel.copy(selectedScaleKey = null)
                    )
                }
            }
        }

        // Update scoring profile keys on existing sync records without manufacturing gear milestones.
        refreshAllSyncScoringProfileKeys()

        val successSummary = "Imported Poise v${incoming.addonVersion} · Defaults rev ${incoming.defaultsRevision}"
        val activeChar = uiStateProvider().activeCharacter
        val willRecalculate = activeChar != null && (upgradeScanner != null || upgradeScanRunner != null)

        // Invalidate cached AH upgrade scans so Gear and Campfire immediately use the updated weights.
        ahUpgradeScanFlow.update {
            it.copy(
                scansByKey = emptyMap(),
                errorByKey = emptyMap(),
                pendingPoiseImport = null,
                poiseImportError = null,
                isImportingPoiseZip = willRecalculate,
                poiseImportState = if (willRecalculate) {
                    PoiseImportState.Importing("Parsing scales & recalculating…")
                } else {
                    PoiseImportState.Success(successSummary)
                },
                pendingAppliedPoiseSuccessMessage = if (willRecalculate) successSummary else null
            )
        }
        if (willRecalculate) {
            scanAhUpgrades(refresh = false)
        }
    }

    fun dismissPendingPoiseImport() {
        ahUpgradeScanFlow.update {
            it.copy(
                pendingPoiseImport = null,
                isImportingPoiseZip = false,
                pendingAppliedPoiseSuccessMessage = null,
                poiseImportState = if (it.poiseImportState is PoiseImportState.Importing) {
                    PoiseImportState.Idle
                } else {
                    it.poiseImportState
                }
            )
        }
    }

    fun clearPoiseImportError() {
        ahUpgradeScanFlow.update {
            it.copy(
                poiseImportError = null,
                poiseImportState = if (it.poiseImportState is PoiseImportState.Error) {
                    PoiseImportState.Idle
                } else {
                    it.poiseImportState
                }
            )
        }
    }

    fun clearPoiseImportStatus() {
        ahUpgradeScanFlow.update {
            it.copy(
                poiseImportState = if (it.poiseImportState is PoiseImportState.Success) {
                    PoiseImportState.Idle
                } else {
                    it.poiseImportState
                }
            )
        }
    }

    fun setPoiseImportError(message: String) {
        ahUpgradeScanFlow.update {
            it.copy(
                isImportingPoiseZip = false,
                pendingPoiseImport = null,
                pendingAppliedPoiseSuccessMessage = null,
                poiseImportError = message,
                poiseImportState = PoiseImportState.Error(message)
            )
        }
    }

    fun setUsePoiseWeights(characterId: String, enabled: Boolean) {
        if (characterId.isBlank()) return
        val pkg = personalStore.state.value.poisePackage
        val hero = uiStateProvider().characters.firstOrNull { it.id == characterId }
        val hasScalesForClass = pkg != null && (hero == null || pkg.scalesFor(hero.wowClass).isNotEmpty())
        val effectiveEnabled = enabled && hasScalesForClass
        val current = personalStore.state.value.poiseSelectionFor(characterId)
        val updated = current.copy(usePoiseWeights = effectiveEnabled)
        personalStore.setCharacterPoiseSelection(characterId, updated)
        refreshSyncScoringProfileKeyFor(characterId)
        ahUpgradeScanFlow.update { it.copy(scansByKey = emptyMap(), errorByKey = emptyMap()) }
        if (uiStateProvider().activeCharacter?.id == characterId &&
            (upgradeScanner != null || upgradeScanRunner != null)
        ) {
            scanAhUpgrades(refresh = false)
        }
    }

    fun setPoiseScaleKey(characterId: String, scaleKey: String?) {
        if (characterId.isBlank()) return
        val pkg = personalStore.state.value.poisePackage ?: return
        val current = personalStore.state.value.poiseSelectionFor(characterId)
        val cleanKey = scaleKey?.trim()?.takeIf { it.isNotBlank() }
        val updated = current.copy(
            usePoiseWeights = true,
            selectedScaleKey = cleanKey
        )
        // Verify scale key belongs to imported package if explicit
        val hero = uiStateProvider().characters.firstOrNull { it.id == characterId }
        if (cleanKey != null && hero != null && pkg.findScale(hero.wowClass, cleanKey) == null) {
            return
        }
        personalStore.setCharacterPoiseSelection(characterId, updated)
        refreshSyncScoringProfileKeyFor(characterId)
        ahUpgradeScanFlow.update { it.copy(scansByKey = emptyMap(), errorByKey = emptyMap()) }
        if (uiStateProvider().activeCharacter?.id == characterId &&
            (upgradeScanner != null || upgradeScanRunner != null)
        ) {
            scanAhUpgrades(refresh = false)
        }
    }

    private fun refreshAllSyncScoringProfileKeys() {
        uiStateProvider().characters.forEach { hero ->
            refreshSyncScoringProfileKeyFor(hero.id)
        }
    }

    private fun refreshSyncScoringProfileKeyFor(characterId: String) {
        val hero = uiStateProvider().characters.firstOrNull { it.id == characterId } ?: return
        val key = CampfireMemory.key(hero)
        val personal = personalStore.state.value
        val existingSync = personal.syncs[key] ?: return
        val config = localState.value.characterConfigs[characterId] ?: defaultSimPreset(hero.level < 60)
        val saved = personal.armoryProfileFor(hero)
        val intent = personal.playIntentFor(characterId)
        val poiseSelection = personal.poiseSelectionFor(characterId)
        val nextProfileKey = GearScore.scoringProfileKey(
            hero = hero,
            config = config,
            intent = intent,
            talentFingerprintOverride = talentFingerprintOf(saved),
            poisePackage = personal.poisePackage,
            poiseSelection = poiseSelection,
            hasWandEquipped = characterHasWandEquipped(hero),
            dualWielding = characterIsDualWielding(hero)
        )
        if (existingSync.scoringProfileKey != nextProfileKey) {
            personalStore.saveCampfireSync(
                key,
                existingSync.copy(scoringProfileKey = nextProfileKey)
            )
        }
    }

    fun advanceCampfireFind() {
        val state = uiStateProvider()
        val charId = state.activeCharacter?.id ?: return
        val count = state.campfireGearFinds.size
        if (count <= 1) return
        ahUpgradeScanFlow.update { current ->
            val currentIndex = current.findIndexByCharId[charId] ?: 0
            current.copy(
                findIndexByCharId = current.findIndexByCharId + (charId to ((currentIndex + 1) % count))
            )
        }
    }

    fun ignoreCampfireFind(itemId: Int) {
        val state = uiStateProvider()
        val charId = state.activeCharacter?.id ?: return
        if (itemId <= 0) return
        personalStore.ignoreCampfireFind(charId, itemId)
        ahUpgradeScanFlow.update { current ->
            val idx = current.findIndexByCharId[charId] ?: 0
            val remainingCount = (state.campfireGearFinds.count { it.item.itemId != itemId }).coerceAtLeast(1)
            current.copy(
                findIndexByCharId = current.findIndexByCharId + (charId to (idx % remainingCount))
            )
        }
    }

    fun clearIgnoredCampfireFinds() {
        val charId = uiStateProvider().activeCharacter?.id ?: return
        personalStore.clearIgnoredCampfireFinds(charId)
        ahUpgradeScanFlow.update { current ->
            current.copy(findIndexByCharId = current.findIndexByCharId + (charId to 0))
        }
    }

    fun setPlayIntent(characterId: String, intent: CharacterPlayIntent) {
        personalStore.setPlayIntent(characterId, intent)
        // Switching scoring profile on unchanged gear must never manufacture a gear milestone.
        refreshSyncScoringProfileKeyFor(characterId)
    }

    fun setLeveling(leveling: Boolean) {
        val id = uiStateProvider().activeCharacter?.id ?: return
        localState.update { it.copy(characterConfigs = it.characterConfigs + (id to defaultSimPreset(leveling))) }
    }

    fun updateUpgradeFilters(activity: UpgradeActivity, dungeon: String?, gold: Int) {
        val character = uiStateProvider().activeCharacter ?: return
        localState.update { state ->
            val config = state.characterConfigs[character.id] ?: defaultSimPreset(character.level < 60)
            state.copy(
                characterConfigs = state.characterConfigs + (
                    character.id to config.copy(
                        upgradeActivity = activity,
                        dungeon = dungeon,
                        budgetGold = gold.coerceIn(0, 999999)
                    )
                    )
            )
        }
    }

    fun updateSimConfig(
        fightStyle: FightStyle = uiStateProvider().simConfig.fightStyle,
        bossLevelDelta: Int = uiStateProvider().simConfig.bossLevelDelta,
        fightDurationSec: Int = uiStateProvider().simConfig.fightDurationSec,
        toggleBuffFlag: String? = null
    ) {
        val character = uiStateProvider().activeCharacter ?: return
        localState.update { state ->
            val config = state.characterConfigs[character.id] ?: defaultSimPreset(character.level < 60)
            val nextBuffs = if (toggleBuffFlag != null) {
                if (toggleBuffFlag in config.buffFlags) {
                    config.buffFlags - toggleBuffFlag
                } else {
                    config.buffFlags + toggleBuffFlag
                }
            } else {
                config.buffFlags
            }
            state.copy(
                characterConfigs = state.characterConfigs + (
                    character.id to config.copy(
                        fightStyle = fightStyle,
                        bossLevelDelta = bossLevelDelta,
                        fightDurationSec = fightDurationSec,
                        buffFlags = nextBuffs
                    )
                    )
            )
        }
    }

    fun setEnchantReminders(enabled: Boolean) = personalStore.setEnchantReminders(enabled)

    fun setIgnoreRareTrinketsRingsRelicsForUpgradePrompts(enabled: Boolean) =
        personalStore.setIgnoreRareTrinketsRingsRelicsForUpgradePrompts(enabled)
}
