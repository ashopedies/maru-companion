package com.example.ui.controllers

import com.example.data.AuctionUpgradeScan
import com.example.data.CampfireMemory
import com.example.data.PersonalStore
import com.example.data.PoiseProfileSnapshot
import com.example.data.SavedArmoryProfileRecord
import com.example.data.UpgradeScanResult
import com.example.data.poiseWeightsFingerprintFor
import com.example.data.scoreCatalogAhGearOffers
import com.example.data.talentFingerprintOf
import com.example.domain.CharacterPlayIntent
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearScore
import com.example.domain.MarketItemSnapshot
import com.example.domain.SimConfig
import com.example.domain.UpgradeActivity
import com.example.ui.MaruUiState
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
    private val uiStateProvider: () -> MaruUiState
) {
    val ahUpgradeScanFlow = MutableStateFlow(AhUpgradeScanState())
    private var upgradeScanJob: Job? = null

    fun upgradeScanKey(
        character: ForeverCharacter,
        config: SimConfig,
        intent: CharacterPlayIntent,
        savedArmoryProfile: SavedArmoryProfileRecord? = null,
        poiseSnapshot: PoiseProfileSnapshot? = null
    ): String = listOf(
        "v${AuctionUpgradeScan.CLASSIFICATION_VERSION}",
        (upgradeScanner?.databaseLastModifiedMillis() ?: 0L).toString(),
        CampfireMemory.key(character),
        character.level.toString(),
        GearScore.scoringProfileKey(
            hero = character,
            config = config,
            intent = intent,
            talentFingerprintOverride = talentFingerprintOf(savedArmoryProfile),
            poiseWeightsFingerprint = poiseWeightsFingerprintFor(character, poiseSnapshot)
        ),
        character.equippedItems.joinToString(",") { "${it.slot.name}:${it.itemId}" }
    ).joinToString("|")

    fun recordPostSyncAhUpgradeOffers(
        syncHero: ForeverCharacter,
        config: SimConfig,
        intent: CharacterPlayIntent,
        marketItems: Map<Int, MarketItemSnapshot>,
        lastSyncedEpochMs: Long
    ) {
        if (marketItems.isEmpty()) return
        val scoredAfterSync = scoreCatalogAhGearOffers(
            character = syncHero,
            config = config,
            saved = personalStore.state.value.armoryProfileFor(syncHero),
            intent = intent,
            marketItems = marketItems,
            observedFallbackMs = lastSyncedEpochMs,
            poiseSnapshot = if (personalStore.state.value.usePoiseWeights) {
                personalStore.state.value.poiseSnapshots[syncHero.id]
            } else {
                null
            }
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

    fun scanAhUpgrades(refresh: Boolean) {
        val state = uiStateProvider()
        val activeChar = state.activeCharacter ?: return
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
                    observedItemNames = observedNames,
                    poiseSnapshot = state.effectivePoiseSnapshot
                )
            }
            defaultRunner
        }

        val key = upgradeScanKey(
            activeChar,
            state.simConfig,
            state.activePlayIntent,
            state.savedArmoryProfile,
            state.effectivePoiseSnapshot
        )
        if (!refresh && ahUpgradeScanFlow.value.scansByKey.containsKey(key)) return
        upgradeScanJob?.cancel()
        upgradeScanJob = scope.launch {
            ahUpgradeScanFlow.update {
                it.copy(scanningKey = key, errorByKey = it.errorByKey - key)
            }
            try {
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
                    state.activePoiseSnapshot
                )
                ahUpgradeScanFlow.update { current ->
                    val nextScans = if (result != null) current.scansByKey + (resolvedKey to result) else current.scansByKey
                    val nextIds = result?.takeIf { !it.refreshFailed }?.offers?.map { it.item.itemId }?.toSet()
                    val prevIds = current.lastUpgradeItemIdsByCharId[activeChar.id]
                    val foundNewUpgrade = refresh && nextIds != null && prevIds != null && (nextIds - prevIds).isNotEmpty()
                    val nextLastIds = if (nextIds != null) {
                        current.lastUpgradeItemIdsByCharId + (activeChar.id to nextIds)
                    } else {
                        current.lastUpgradeItemIdsByCharId
                    }
                    val nextNewUpgradeMs = if (foundNewUpgrade) {
                        val observedAt = result.observed.takeIf { it > 0L } ?: clockMillis()
                        current.latestNewUpgradeMsByCharId + (activeChar.id to observedAt)
                    } else {
                        current.latestNewUpgradeMsByCharId
                    }
                    current.copy(
                        scansByKey = nextScans,
                        scanningKey = if (current.scanningKey == key) null else current.scanningKey,
                        errorByKey = current.errorByKey - key - resolvedKey,
                        lastUpgradeItemIdsByCharId = nextLastIds,
                        latestNewUpgradeMsByCharId = nextNewUpgradeMs
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val resolvedKey = upgradeScanKey(
                    activeChar,
                    state.simConfig,
                    state.activePlayIntent,
                    state.savedArmoryProfile,
                    state.activePoiseSnapshot
                )
                ahUpgradeScanFlow.update { current ->
                    current.copy(
                        scanningKey = if (current.scanningKey == key) null else current.scanningKey,
                        errorByKey = if (refresh) {
                            current.errorByKey + (resolvedKey to (e.localizedMessage ?: "Scan unavailable"))
                        } else {
                            current.errorByKey
                        }
                    )
                }
            }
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
        val hero = uiStateProvider().characters.firstOrNull { it.id == characterId } ?: return
        val key = CampfireMemory.key(hero)
        val existingSync = personalStore.state.value.syncs[key] ?: return
        val config = localState.value.characterConfigs[characterId] ?: defaultSimPreset(hero.level < 60)
        val saved = personalStore.state.value.armoryProfileFor(hero)
        val nextProfileKey = GearScore.scoringProfileKey(
            hero = hero,
            config = config,
            intent = intent,
            talentFingerprintOverride = talentFingerprintOf(saved)
        )
        if (existingSync.scoringProfileKey != nextProfileKey) {
            personalStore.saveCampfireSync(
                key,
                existingSync.copy(scoringProfileKey = nextProfileKey)
            )
        }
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

    fun setUsePoiseWeights(enabled: Boolean) =
        personalStore.setUsePoiseWeights(enabled)
}
