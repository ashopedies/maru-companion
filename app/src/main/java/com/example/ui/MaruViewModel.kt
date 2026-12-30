package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.advisor.AdvisorRemoteClient
import com.example.advisor.AskMaruContextBuilder
import com.example.advisor.AskMaruCredentialStore
import com.example.advisor.AskMaruFocusContext
import com.example.advisor.AskMaruKnowledgeSummary
import com.example.advisor.AskMaruSessionKey
import com.example.advisor.AskMaruSettingsStore
import com.example.advisor.GeminiAdvisorClient
import com.example.advisor.InMemoryAskMaruCredentialStore
import com.example.advisor.InMemoryAskMaruSettingsStore
import com.example.data.CompanionReflectionTopic
import com.example.data.AhLedgerMarket
import com.example.data.ArmoryCharacterSearchResult
import com.example.data.ArmoryFetchResult
import com.example.data.ArmoryGuildSearchResult
import com.example.data.AuctionUpgradeScan
import com.example.data.CampfireMemory
import com.example.data.CloudBackupAndMigrationManager
import com.example.data.FollowedGuildRecord
import com.example.data.ForeverArmoryLinkClient
import com.example.data.ForeverArmorySearchAndGuildClient
import com.example.data.GuildChronicleObservationSource
import com.example.data.GuildFetchResult
import com.example.data.GuildLedger
import com.example.data.GuildMemberOwner
import com.example.data.GuildPlanningRole
import com.example.data.GuildRosterMemberSnapshot
import com.example.data.InMemoryPersonalStore
import com.example.data.MarketFetchBundle
import com.example.data.MarketPriceSource
import com.example.data.MarketRefreshOutcome
import com.example.data.SavedVariablesDocumentReader
import com.example.data.SavedVariablesImportResult
import com.example.data.SavedVariablesImportRouter
import com.example.data.MaruRepository
import com.example.data.MaterialVerdictObservation
import com.example.data.PersonalLocalState
import com.example.data.PersonalStore
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SavedArmoryProfileRecord
import com.example.data.UpgradeScanResult
import com.example.data.WowheadReagentLookupClient
import com.example.data.effectiveRosterMainId
import com.example.data.filterCampfireGearFinds
import com.example.data.local.InMemoryMarketHistoryStore
import com.example.data.local.MarketHistoryStore
import com.example.data.matchingScoreProfile
import com.example.data.orderRosterCharacters
import com.example.data.scoreCatalogAhGearOffers
import com.example.domain.CatalogItem
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CraftGoldOpportunity
import com.example.domain.FarmGoldOpportunity
import com.example.domain.FightStyle
import com.example.domain.ForeverCatalog
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.GearUpgradeBrowser
import com.example.domain.ItemPriceHistoryRecord
import com.example.domain.MakeGoldEngine
import com.example.domain.MakeGoldFilterState
import com.example.domain.MarketAlertEngine
import com.example.domain.MarketAlertSensitivity
import com.example.domain.MarketItemSnapshot
import com.example.domain.MarketPriceSourceId
import com.example.domain.MaruFontChoice
import com.example.domain.PriceHistoryPeriod
import com.example.domain.ProactiveSynthesizer
import com.example.domain.ResetTimerInfo
import com.example.domain.SimConfig
import com.example.domain.SimEngine
import com.example.domain.SimProfileDoc
import com.example.domain.SimResult
import com.example.domain.UpgradeActivity
import com.example.domain.UpgradeCandidateResult
import com.example.domain.UserPreferences
import com.example.domain.WatchSourceKind
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.marketHistoryKey
import com.example.domain.professionKey
import com.example.ui.controllers.ArmoryCharacterController
import com.example.ui.controllers.AskMaruController
import com.example.ui.controllers.BackupTransferController
import com.example.ui.controllers.CampfireController
import com.example.ui.controllers.GearSimController
import com.example.ui.controllers.GoldController
import com.example.ui.controllers.GuildController
import com.example.ui.controllers.LocalWorkspaceState
import com.example.ui.controllers.MarketAndNewsState
import com.example.ui.controllers.PersonalComputedBundle
import com.example.ui.controllers.PersonalGoldAndSimInputs
import com.example.ui.controllers.SyncedWorkspaceBundle
import com.example.ui.controllers.defaultSimPreset
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

class MaruViewModel(
    private val repository: MaruRepository,
    private val marketClient: SaddlebagAndNewsClient,
    private val currentUserId: String = "local",
    private val personalStore: PersonalStore = InMemoryPersonalStore(),
    private val armoryLinkClient: ForeverArmoryLinkClient = ForeverArmoryLinkClient(),
    private val armorySearchAndGuildClient: ForeverArmorySearchAndGuildClient = ForeverArmorySearchAndGuildClient(),
    private val cloudBackupManager: CloudBackupAndMigrationManager? = null,
    initialSignedInUid: String? = null,
    private val simulateFn: (
        ForeverCharacter,
        SimConfig,
        Map<Int, MarketItemSnapshot>,
        GearSlot?,
        CatalogItem?
    ) -> SimResult = { char, cfg, market, slot, item -> SimEngine.simulate(char, cfg, market, slot, item) },
    private val clockMillis: () -> Long = System::currentTimeMillis,
    private val tickIntervalMs: Long = 30_000L,
    private val autoFetchOnInit: Boolean = false,
    private val ledger: AhLedgerMarket? = null,
    private val priceSource: MarketPriceSource? = null,
    private val marketLoader: (suspend (WowRegion, WowRuleset, WowFaction, Boolean) -> MarketFetchBundle)? = null,
    private val upgradeScanner: AuctionUpgradeScan? = null,
    private val upgradeScanRunner: (suspend (ForeverCharacter, SimConfig, Boolean, SavedArmoryProfileRecord?, CharacterPlayIntent) -> UpgradeScanResult?)? = null,
    private val characterSearcher: (suspend (WowRegion, String) -> ArmoryCharacterSearchResult)? = null,
    private val guildSearcher: (suspend (WowRegion, String) -> ArmoryGuildSearchResult)? = null,
    private val guildFetcher: (suspend (WowRegion, String, String?) -> GuildFetchResult)? = null,
    private val guildProfileFetcher: (suspend (String) -> ArmoryFetchResult)? = null,
    private val marketHistoryStore: MarketHistoryStore = InMemoryMarketHistoryStore(),
    private val wowheadReagentLookupClient: WowheadReagentLookupClient = WowheadReagentLookupClient(),
    private val savedVariablesReader: SavedVariablesDocumentReader? = null,
    private val savedVariablesParser: (String) -> SavedVariablesImportResult = SavedVariablesImportRouter::parse,
    private val enableAutoItemIconLookup: Boolean = false,
    private val computationContext: CoroutineContext = EmptyCoroutineContext,
    private val ioContext: CoroutineContext = EmptyCoroutineContext,
    private val askMaruSettingsStore: AskMaruSettingsStore = InMemoryAskMaruSettingsStore(),
    private val askMaruCredentialStore: AskMaruCredentialStore = InMemoryAskMaruCredentialStore(),
    private val advisorClient: AdvisorRemoteClient = GeminiAdvisorClient(),
    private val isOnlineProvider: () -> Boolean = { true }
) : ViewModel() {

    internal fun currentClockMillis(): Long = clockMillis()

    private val activePriceSource: MarketPriceSource? = priceSource ?: ledger
    private val defaultMarketSourceId: MarketPriceSourceId =
        priceSource?.sourceId ?: ledger?.sourceId ?: MarketPriceSourceId.AHLEDGER

    private val askMaruController: AskMaruController = AskMaruController(
        scope = viewModelScope,
        settingsStore = askMaruSettingsStore,
        credentialStore = askMaruCredentialStore,
        remoteClient = advisorClient,
        clockMillis = clockMillis,
        isOnlineProvider = isOnlineProvider
    )

    private val localState = MutableStateFlow(LocalWorkspaceState())
    private val localActiveCharOverride = MutableStateFlow<String?>(null)
    private val firestoreError = MutableStateFlow<String?>(null)
    private val settingsSheetOpenFlow = MutableStateFlow(false)
    private val previousAppOpenEpochMs: Long? = personalStore.state.value.lastAppOpenEpochMs

    init {
        // Before any state is built, so the first frame already knows whether this is a new visit.
        personalStore.resumeMaruVisit(clockMillis())
    }
    private var lastAutoFetchedPool: Triple<WowRegion, WowRuleset, WowFaction>? = null
    internal var personalDomainEvalCount: Int = 0
        private set

    private val preferencesFlow: StateFlow<UserPreferences?> = repository.observePreferences(currentUserId)
        .unwrapRepositoryErrors()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val charactersFlow: StateFlow<List<ForeverCharacter>> = repository.observeCharacters(currentUserId)
        .unwrapRepositoryErrors()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val simProfilesFlow: StateFlow<List<SimProfileDoc>> = repository.observeSimProfiles(currentUserId)
        .unwrapRepositoryErrors()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val savedArmoryProfilesFlow: Flow<Triple<SavedArmoryProfileRecord?, Map<String, SavedArmoryProfileRecord>, Pair<String?, List<String>>>> =
        personalStore.state
            .map { Triple(it.savedArmoryProfile, it.savedArmoryProfiles, it.mainCharacterId to it.characterOrder) }
            .distinctUntilChanged()

    private val guildController: GuildController = GuildController(
        scope = viewModelScope,
        personalStore = personalStore,
        armoryLinkClient = armoryLinkClient,
        armorySearchAndGuildClient = armorySearchAndGuildClient,
        characterSearcher = characterSearcher,
        guildSearcher = guildSearcher,
        guildFetcher = guildFetcher,
        guildProfileFetcher = guildProfileFetcher,
        clockMillis = clockMillis,
        localState = localState,
        uiStateProvider = { uiState.value },
        onPreviewArmoryUrl = { rawUrl -> previewArmoryUrl(rawUrl) },
        onConfirmSaveArmoryPreview = { confirmSaveArmoryPreview() }
    )

    private val goldController: GoldController = GoldController(
        scope = viewModelScope,
        personalStore = personalStore,
        marketClient = marketClient,
        priceSource = activePriceSource,
        defaultMarketSourceId = defaultMarketSourceId,
        marketLoader = marketLoader,
        marketHistoryStore = marketHistoryStore,
        wowheadReagentLookupClient = wowheadReagentLookupClient,
        clockMillis = clockMillis,
        localState = localState,
        preferencesFlow = preferencesFlow,
        uiStateProvider = { uiState.value },
        onObserveHeroProfessionsAndBank = { hero, entries, ownedMaterials, nowMs ->
            observeHeroProfessionsAndBankInternal(hero, entries, ownedMaterials, nowMs)
        },
        onPropagateVerifiedGuildProfessions = { hero, entries, observedMs, source ->
            guildController.propagateOwnCharacterProfessions(hero, entries, observedMs, source)
        },
        onBeforeProgressChange = { beginProgressChangeInternal() },
        onAfterProgressChange = { endProgressChangeInternal() },
        savedVariablesReader = savedVariablesReader,
        savedVariablesParser = savedVariablesParser,
        enableAutoItemIconLookup = enableAutoItemIconLookup,
        computationContext = computationContext,
        ioContext = ioContext
    )

    private val gearSimController: GearSimController = GearSimController(
        scope = viewModelScope,
        personalStore = personalStore,
        upgradeScanner = upgradeScanner,
        upgradeScanRunner = upgradeScanRunner,
        clockMillis = clockMillis,
        localState = localState,
        uiStateProvider = { uiState.value },
        onResolveMissingItemIcons = if (enableAutoItemIconLookup) {
            { itemIds -> goldController.resolveMissingItemIcons(itemIds) }
        } else {
            {}
        },
        onAhMarketRefreshedFromGear = { region, ruleset, faction, observedMs ->
            goldController.recordAhMarketFreshnessSuccess(
                region = region,
                ruleset = ruleset,
                faction = faction,
                observedAtEpochMs = observedMs,
                syncedAtEpochMs = clockMillis()
            )
            goldController.hydrateCachedMarketForPool(
                region = region,
                ruleset = ruleset,
                faction = faction,
                forceReloadDisk = true
            )
        },
        savedMarketItemNames = { region, ruleset, faction ->
            goldController.awaitSavedMarketItemNames(region, ruleset, faction)
        }
    )

    private val campfireController: CampfireController = CampfireController(
        scope = viewModelScope,
        repository = repository,
        personalStore = personalStore,
        armoryLinkClient = armoryLinkClient,
        priceSource = activePriceSource,
        marketLoader = marketLoader,
        clockMillis = clockMillis,
        localState = localState,
        uiStateProvider = { uiState.value },
        goldController = goldController,
        gearSimController = gearSimController,
        guildController = guildController,
        computationContext = computationContext,
        ioContext = ioContext
    )

    private val armoryCharacterController: ArmoryCharacterController = ArmoryCharacterController(
        scope = viewModelScope,
        repository = repository,
        personalStore = personalStore,
        armoryLinkClient = armoryLinkClient,
        autoFetchOnInit = autoFetchOnInit,
        clockMillis = clockMillis,
        localState = localState,
        localActiveCharOverride = localActiveCharOverride,
        uiStateProvider = { uiState.value },
        marketItemsProvider = { goldController.marketAndNews.value.items },
        onSyncRetrievedArmoryProfessions = { characterId, preview ->
            campfireController.syncRetrievedArmoryProfessions(characterId, preview)
        },
        onPropagateGuildMemberArmoryLevel = { region, slug, preview, observedMs ->
            guildController.propagateGuildMemberArmoryLevel(
                region = region,
                characterSlug = slug,
                preview = preview,
                observedAtEpochMs = observedMs,
                source = GuildChronicleObservationSource.ARMORY_PROFILE
            )
        },
        onCharacterMarketChanged = { selected ->
            goldController.onCharacterMarketChanged(selected)
        },
        onMarketPoolChanged = { region, ruleset, faction ->
            goldController.onMarketPoolChanged(region, ruleset, faction)
        },
        onRefreshMarketAndNews = { region, ruleset, faction ->
            goldController.refreshMarketAndNews(region, ruleset, faction)
        },
        onRefreshInspectedItemHistoryIfOpen = { region, ruleset, faction ->
            goldController.refreshInspectedItemHistoryIfOpen(region, ruleset, faction)
        },
        computationContext = computationContext
    )

    private val backupTransferController: BackupTransferController = BackupTransferController(
        scope = viewModelScope,
        repository = repository,
        personalStore = personalStore,
        cloudBackupManager = cloudBackupManager,
        initialSignedInUid = initialSignedInUid,
        clockMillis = clockMillis,
        localState = localState,
        localActiveCharOverride = localActiveCharOverride,
        uiStateProvider = { uiState.value },
        onMarketHistoryImported = { region, ruleset, faction ->
            goldController.refreshMarketHistoryWindow(region, ruleset, faction)
        }
    )

    private fun beginProgressChangeInternal() = campfireController.beginProgressChange()

    private fun endProgressChangeInternal() = campfireController.endProgressChange()

    private fun observeHeroProfessionsAndBankInternal(
        hero: ForeverCharacter,
        entries: List<CharacterProfessionEntry>,
        ownedMaterials: Map<Int, Int>,
        nowMs: Long
    ) {
        campfireController.observeHeroProfessionsAndBank(hero, entries, ownedMaterials, nowMs)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val resetTimers: StateFlow<List<ResetTimerInfo>> = combine(
        personalStore.state.map { it.appearance.showResetTimers }.distinctUntilChanged(),
        preferencesFlow.map { WowRegion.fromCode(it?.defaultRegion) }.distinctUntilChanged()
    ) { showTimers, region -> showTimers to region }
        .flatMapLatest { (showTimers, region) ->
            if (!showTimers) {
                flowOf(emptyList())
            } else {
                flow {
                    emit(marketClient.computeResetTimers(region, clockMillis()))
                    if (tickIntervalMs in 1L until Long.MAX_VALUE) {
                        while (true) {
                            delay(tickIntervalMs)
                            emit(marketClient.computeResetTimers(region, clockMillis()))
                        }
                    }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val resolvedPoolFlow: Flow<Triple<WowRegion, WowRuleset, WowFaction>?> =
        combine(preferencesFlow, savedArmoryProfilesFlow) { prefs, savedPair ->
            val known = savedPair.second.values.firstOrNull { it.cachedCharacter != null }?.cachedCharacter
                ?: savedPair.first?.cachedCharacter
            val region = WowRegion.entries.find { it.code.equals(prefs?.defaultRegion, true) }
            val ruleset = WowRuleset.entries.find {
                it.apiName.equals(prefs?.defaultRuleset, true) || it.name.equals(prefs?.defaultRuleset, true)
            }
            val faction = WowFaction.entries.find { it.name.equals(prefs?.defaultFaction, true) }
            if (region != null && ruleset != null && faction != null) Triple(region, ruleset, faction)
            else if (prefs == null && known != null) Triple(known.region, known.ruleset, known.faction) else null
        }.distinctUntilChanged()

    private val autoFetchSideEffectFlow: Flow<Unit> = if (autoFetchOnInit) {
        resolvedPoolFlow.onEach { pool ->
            if (pool != null && pool != lastAutoFetchedPool) {
                lastAutoFetchedPool = pool
                goldController.refreshMarketAndNews(pool.first, pool.second, pool.third)
            }
        }.map {}
    } else {
        // Offline-first startup and pool switching: hydrate saved local disk/Room market caches only,
        // never triggering automatic external network refreshes.
        resolvedPoolFlow.onEach { pool ->
            if (pool != null && pool != lastAutoFetchedPool) {
                lastAutoFetchedPool = pool
                goldController.hydrateCachedMarketForPool(pool.first, pool.second, pool.third)
            }
        }.map {}
    }

    private fun <T> Flow<T>.alsoKeepActive(vararg sideFlows: Flow<*>): Flow<T> = channelFlow {
        val jobs = sideFlows.map { side -> launch { side.collect {} } }
        try {
            collect { send(it) }
        } finally {
            jobs.forEach { it.cancel() }
        }
    }

    private data class AskMaruKnowledgeCacheEntry(
        val key: List<Any?>,
        val summary: AskMaruKnowledgeSummary
    )

    @Volatile
    private var lastAskMaruKnowledgeCache: AskMaruKnowledgeCacheEntry? = null

    private fun resolveAskMaruSessionKey(
        prefs: UserPreferences?,
        characters: List<ForeverCharacter>,
        savedBundle: Triple<SavedArmoryProfileRecord?, Map<String, SavedArmoryProfileRecord>, Pair<String?, List<String>>>,
        activeOverride: String?
    ): AskMaruSessionKey {
        val (legacySavedArmory, savedArmoryMap, rosterOrderMeta) = savedBundle
        val (pinnedMainId, savedOrder) = rosterOrderMeta
        val fallbackSavedChar = savedArmoryMap.values.firstOrNull { it.cachedCharacter != null }?.cachedCharacter
            ?: legacySavedArmory?.cachedCharacter
        val region = prefs?.let { WowRegion.fromCode(it.defaultRegion) } ?: fallbackSavedChar?.region ?: WowRegion.EU
        val ruleset = prefs?.let { WowRuleset.fromApiName(it.defaultRuleset) } ?: fallbackSavedChar?.ruleset ?: WowRuleset.Normal
        val faction = prefs?.let { WowFaction.fromRaw(it.defaultFaction) } ?: fallbackSavedChar?.faction ?: WowFaction.HORDE
        val existingIds = characters.map { it.id }.toSet()
        val cachedExtras = (savedArmoryMap.values + listOfNotNull(legacySavedArmory))
            .mapNotNull { it.cachedCharacter }
            .distinctBy { it.id }
            .filter { it.id.isNotBlank() && it.id !in existingIds }
        val effectiveCharacters = orderRosterCharacters(
            characters = characters + cachedExtras,
            mainCharacterId = pinnedMainId,
            characterOrder = savedOrder
        )
        val chosenCharId = activeOverride ?: prefs?.activeCharacterId
        val activeChar = effectiveCharacters.firstOrNull { it.id == chosenCharId }
            ?: effectiveCharacters.firstOrNull()
        return AskMaruSessionKey(
            characterId = activeChar?.id ?: AskMaruSessionKey.NO_CHARACTER_ID,
            regionCode = region.name,
            rulesetName = ruleset.name,
            factionName = faction.name
        )
    }

    // Lifecycle-aware Ask Maru session sync: stays completely idle when Ask Maru is disabled
    // and shuts down automatically when uiState has no external subscribers (WhileSubscribed(5000)).
    // Never depends on uiState or knowledgeSummary, avoiding circular re-emissions.
    @OptIn(ExperimentalCoroutinesApi::class)
    private val askMaruSessionSyncSideFlow: Flow<Unit> =
        askMaruController.state
            .map { it.isEnabled }
            .distinctUntilChanged()
            .flatMapLatest { enabled ->
                if (!enabled) {
                    emptyFlow()
                } else {
                    combine(
                        preferencesFlow,
                        charactersFlow,
                        savedArmoryProfilesFlow,
                        localActiveCharOverride
                    ) { prefs, chars, savedBundle, activeOverride ->
                        resolveAskMaruSessionKey(prefs, chars, savedBundle, activeOverride)
                    }
                        .distinctUntilChanged()
                        .onEach { nextKey ->
                            askMaruController.onSessionKeyChanged(nextKey)
                        }
                        .map {}
                }
            }

    private val syncedWorkspaceFlow = combine(
        preferencesFlow,
        charactersFlow.onEach { guildController.clearOwnedGuildPairings(it) },
        simProfilesFlow,
        localActiveCharOverride
    ) { prefs, chars, sims, activeOverride ->
        SyncedWorkspaceBundle(prefs, chars, sims, activeOverride)
    }

    private data class WorkspaceDomainLocalInputs(
        val characterConfigs: Map<String, SimConfig>,
        val selectedProfession: String,
        val profFromSkill: Int,
        val profToSkill: Int
    )

    private data class MarketDomainInputs(
        val pool: Triple<WowRegion, WowRuleset, WowFaction>?,
        val items: Map<Int, MarketItemSnapshot>
    )

    private val workspaceDomainLocalInputsFlow: Flow<WorkspaceDomainLocalInputs> = localState
        .map {
            WorkspaceDomainLocalInputs(
                characterConfigs = it.characterConfigs,
                selectedProfession = it.selectedProfession,
                profFromSkill = it.profFromSkill,
                profToSkill = it.profToSkill
            )
        }
        .distinctUntilChanged()

    private val marketDomainInputsFlow: Flow<MarketDomainInputs> = goldController.marketAndNews
        .map { MarketDomainInputs(pool = it.pool, items = it.items) }
        .distinctUntilChanged()

    // Expensive workspace computation excludes resetTimers, UI-only localState fields (tabs,
    // snackbars, sync step labels, open sheets), and market isRefreshing toggles so navigation and
    // scan progress updates never re-run SimEngine.simulate or MakeGoldEngine.
    private val workspaceStateFlow: Flow<MaruUiState> = combine(
        syncedWorkspaceFlow,
        savedArmoryProfilesFlow,
        workspaceDomainLocalInputsFlow,
        marketDomainInputsFlow
    ) { workspaceData, savedArmoryTriple, local, received ->
        val (legacySavedArmory, savedArmoryMap, rosterOrderMeta) = savedArmoryTriple
        val (pinnedMainId, savedOrder) = rosterOrderMeta
        val fallbackSavedChar = savedArmoryMap.values.firstOrNull { it.cachedCharacter != null }?.cachedCharacter
            ?: legacySavedArmory?.cachedCharacter
        val region = workspaceData.prefs?.let { WowRegion.fromCode(it.defaultRegion) } ?: fallbackSavedChar?.region ?: WowRegion.EU
        val ruleset = workspaceData.prefs?.let { WowRuleset.fromApiName(it.defaultRuleset) } ?: fallbackSavedChar?.ruleset ?: WowRuleset.Normal
        val faction = workspaceData.prefs?.let { WowFaction.fromRaw(it.defaultFaction) } ?: fallbackSavedChar?.faction ?: WowFaction.HORDE

        val marketItems = if (received.pool == null || received.pool == Triple(region, ruleset, faction)) {
            received.items
        } else {
            emptyMap()
        }

        // Include offline Armory cached characters when repository does not yet hold them
        val existingIds = workspaceData.characters.map { it.id }.toSet()
        val cachedExtras = (savedArmoryMap.values + listOfNotNull(legacySavedArmory))
            .mapNotNull { it.cachedCharacter }
            .distinctBy { it.id }
            .filter { it.id.isNotBlank() && it.id !in existingIds }
        val unorderedCharacters = workspaceData.characters + cachedExtras
        val effectiveCharacters = orderRosterCharacters(
            characters = unorderedCharacters,
            mainCharacterId = pinnedMainId,
            characterOrder = savedOrder
        )
        val effectiveMainId = effectiveRosterMainId(
            characters = effectiveCharacters,
            mainCharacterId = pinnedMainId,
            characterOrder = savedOrder
        )

        val chosenCharId = workspaceData.activeOverride ?: workspaceData.prefs?.activeCharacterId
        val activeChar = effectiveCharacters.firstOrNull { it.id == chosenCharId }
            ?: effectiveCharacters.firstOrNull()

        val config = local.characterConfigs[activeChar?.id] ?: defaultSimPreset(activeChar != null && activeChar.level < 60)

        val simResult = activeChar?.let { char ->
            simulateFn(char, config, marketItems, null, null)
        }

        val craftMargins = ProactiveSynthesizer.computeCraftVsBuyMargins(
            marketMap = marketItems,
            region = region,
            ruleset = ruleset
        )
        val profCost = ProactiveSynthesizer.computeProfessionCost(
            professionName = local.selectedProfession,
            fromSkill = local.profFromSkill,
            toSkill = local.profToSkill,
            marketMap = marketItems,
            region = region,
            ruleset = ruleset
        )

        MaruUiState(
            region = region,
            ruleset = ruleset,
            faction = faction,
            characters = effectiveCharacters,
            activeCharacter = activeChar,
            mainCharacterId = effectiveMainId,
            simProfiles = workspaceData.simProfiles,
            simConfig = config,
            simResult = simResult,
            downrankRows = emptyList(),
            marketItems = marketItems,
            craftVsBuyMargins = craftMargins,
            selectedProfession = local.selectedProfession,
            profFromSkill = local.profFromSkill,
            profToSkill = local.profToSkill,
            professionCost = profCost,
            resetTimers = emptyList(),
            savedArmoryProfile = null
        )
    }.flowOn(computationContext)

    // Heavy domain computation (Make Gold + downrank table) runs only when workspace/market/
    // professions/armory/play-intent inputs actually change — NOT on filter, sheet, or appearance toggles.
    private val personalDomainFlow: Flow<PersonalComputedBundle> = combine(
        workspaceStateFlow,
        MakeGoldEngine.catalogVersionFlow,
        personalStore.state.map {
            PersonalGoldAndSimInputs(
                professionProfiles = it.professionProfiles,
                cachedFarmDrops = it.cachedFarmDrops,
                wowheadReagentLookups = it.wowheadReagentLookups,
                levelingSelections = it.levelingSelections,
                savedArmoryProfile = it.savedArmoryProfile,
                savedArmoryProfiles = it.savedArmoryProfiles,
                playIntents = it.playIntents
            )
        }.distinctUntilChanged()
    ) { workspace, _, inputs ->
        personalDomainEvalCount += 1
        val activeChar = workspace.activeCharacter
        val activeProfile = activeChar?.let { inputs.professionProfiles[it.id] }
        val farmOpps = MakeGoldEngine.evaluateFarms(
            character = activeChar,
            profile = activeProfile,
            marketMap = workspace.marketItems,
            region = workspace.region,
            ruleset = workspace.ruleset,
            cachedDropObservations = inputs.cachedFarmDrops
        )
        val craftOpps = MakeGoldEngine.evaluateCrafts(
            character = activeChar,
            profile = activeProfile,
            marketMap = if (activeChar != null && activeChar.region == workspace.region && activeChar.ruleset == workspace.ruleset &&
                activeChar.faction == workspace.faction
            ) workspace.marketItems else emptyMap(),
            region = workspace.region,
            ruleset = workspace.ruleset,
            specs = MakeGoldEngine.craftSpecs(),
            nowMs = clockMillis()
        )
        val eligibleCrafts = craftOpps.filter { activeProfile?.hasProfession(it.spec.profession) == true }
        val selected = activeChar?.let { inputs.levelingSelections[it.id] }
        val allowedRoutes = ForeverCatalog.professionRoutes.filter {
            activeProfile?.hasProfession(it.name) == true &&
                (selected == null || professionKey(it.name) in selected)
        }
        val route = allowedRoutes.find { it.name == workspace.selectedProfession } ?: allowedRoutes.firstOrNull()
        val cost = route?.let {
            if (it.name == workspace.selectedProfession) workspace.professionCost
            else ProactiveSynthesizer.computeProfessionCost(
                it.name,
                workspace.profFromSkill,
                workspace.profToSkill,
                workspace.marketItems,
                workspace.region,
                workspace.ruleset
            )
        }
        val activeSavedArmory = PersonalLocalState(
            savedArmoryProfile = inputs.savedArmoryProfile,
            savedArmoryProfiles = inputs.savedArmoryProfiles
        ).armoryProfileFor(activeChar)
        val activeIntent = activeChar?.id?.let { inputs.playIntents[it] } ?: CharacterPlayIntent.AUTO
        val simResultOverride = if (activeChar != null && activeIntent != CharacterPlayIntent.AUTO) {
            SimEngine.simulate(
                character = activeChar,
                config = workspace.simConfig,
                marketMap = workspace.marketItems,
                whatIfSlot = null,
                whatIfItem = null,
                intent = activeIntent
            )
        } else {
            null
        }
        val resolvedDownrankRows = if (activeChar != null) {
            val gearStats = SimEngine.aggregateStats(
                activeChar,
                workspace.simConfig.copy(buffFlags = emptySet()),
                null,
                null,
                intent = activeIntent
            )
            val reported = activeSavedArmory?.takeIf {
                matchingScoreProfile(activeChar, it) != null
            }?.reportedStats
            val effectiveStats = gearStats.copy(
                healingPower = maxOf(gearStats.healingPower, reported?.healingPower?.toDouble() ?: 0.0),
                spellPower = maxOf(gearStats.spellPower, reported?.spellPower?.toDouble() ?: 0.0)
            )
            SimEngine.computeDownrankTable(activeChar, effectiveStats, intent = activeIntent)
        } else emptyList()
        PersonalComputedBundle(
            workspace = workspace,
            selectedProfession = route?.name.orEmpty(),
            professionCost = cost,
            activePlayIntent = activeIntent,
            simResultOverride = simResultOverride,
            downrankRows = resolvedDownrankRows,
            activeSavedArmory = activeSavedArmory,
            activeProfile = activeProfile,
            levelingSelection = selected,
            farmOpps = farmOpps,
            eligibleCrafts = eligibleCrafts
        )
    }.flowOn(computationContext)

    private data class UiOverlayMeta(
        val local: LocalWorkspaceState,
        val market: MarketAndNewsState,
        val repoError: String?,
        val settingsOpen: Boolean,
        val backupUi: com.example.ui.controllers.CloudBackupUiState
    )

    // Lightweight UI overlay layer (tabs, sync steps, Make Gold filter, Settings sheet, Appearance,
    // market status metadata, Cloud Backup UI) sits downstream of personalDomainFlow so UI toggles
    // and scan progress steps never re-run MakeGoldEngine or SimEngine.
    private val personalLayerFlow: Flow<MaruUiState> = combine(
        personalDomainFlow,
        personalStore.state,
        goldController.makeGoldFilterFlow,
        combine(
            localState,
            goldController.marketAndNews,
            firestoreError,
            settingsSheetOpenFlow,
            backupTransferController.cloudBackupUiFlow
        ) { local, market, repoError, settingsOpen, backupUi ->
            UiOverlayMeta(local, market, repoError, settingsOpen, backupUi)
        }
    ) { computed, personal, goldFilter, overlay ->
        val local = overlay.local
        val repoError = overlay.repoError
        val settingsOpen = overlay.settingsOpen
        val backupUi = overlay.backupUi
        val workspace = computed.workspace
        val market = if (overlay.market.pool == null ||
            overlay.market.pool == Triple(workspace.region, workspace.ruleset, workspace.faction)
        ) {
            overlay.market
        } else {
            MarketAndNewsState()
        }
        val followedGuildList = personal.followedGuilds.values.toList()
        val savedArmoryMap = personal.savedArmoryProfiles
        val reconciledCharacters = workspace.characters.map { char ->
            val recLevel = GuildLedger.reconcileCharacterLevel(char, followedGuildList, savedArmoryMap)
            if (recLevel != char.level) char.copy(level = recLevel) else char
        }
        val activeChar = reconciledCharacters.firstOrNull { it.id == workspace.activeCharacter?.id }
            ?: reconciledCharacters.firstOrNull()
        val activeProfile = computed.activeProfile
        val ignoredFinds = personal.ignoredFindsFor(activeChar?.id)
        workspace.copy(
            selectedTab = local.selectedTab,
            characters = reconciledCharacters,
            activeCharacter = activeChar,
            marketSourceSummary = market.sourceSummary,
            marketLastSyncedMs = market.lastSyncedMs,
            marketLastCheckedAtMs = market.lastCheckedAtMs,
            isLiveMarketApi = market.isLiveApi,
            isRefreshingMarket = market.isRefreshing,
            marketDiagnostics = market.diagnostics,
            armoryPreview = local.armoryPreview,
            isPreviewingArmoryUrl = local.isPreviewingArmoryUrl,
            armoryPreviewError = local.armoryPreviewError,
            armoryPreviewErrorUrl = local.armoryPreviewErrorUrl,
            syncKey = activeChar?.let { CampfireMemory.key(it) }?.takeIf { it in local.syncingKeys },
            syncingKeys = local.syncingKeys,
            activeSyncStep = activeChar?.let { local.syncStepByKey[CampfireMemory.key(it)] },
            isRefreshingSavedArmory = local.isRefreshingSavedArmory,
            armoryRefreshError = local.armoryRefreshError,
            quickPriceSheetOpen = local.quickPriceSheetOpen,
            inspectingMarketItemId = local.inspectingMarketItemId,
            pendingCraftJump = local.pendingCraftJump,
            isSyncingLinkedLuaFiles = local.isSyncingLinkedLuaFiles,
            linkedLuaSyncSummary = local.linkedLuaSyncSummary,
            pendingAttuneImport = local.pendingAttuneImport,
            attuneImportState = local.attuneImportState,
            attuneImportStatus = (local.attuneImportState as? AttuneImportState.Success)?.summary,
            attuneImportError = local.attuneImportError
                ?: (local.attuneImportState as? AttuneImportState.Error)?.message,
            isImportingAttuneZip = local.isImportingAttuneZip ||
                local.attuneImportState is AttuneImportState.Importing,
            statusMessage = local.statusMessage,
            errorBanner = local.errorBanner ?: repoError,
            selectedProfession = computed.selectedProfession,
            professionCost = computed.professionCost,
            activePlayIntent = computed.activePlayIntent,
            simResult = computed.simResultOverride ?: workspace.simResult,
            downrankRows = computed.downrankRows,
            enchantReminders = personal.enchantReminders,
            ignoreRareTrinketsRingsRelicsForUpgradePrompts = personal.ignoreRareTrinketsRingsRelicsForUpgradePrompts,
            levelingSelection = computed.levelingSelection,
            settingsSheetOpen = settingsOpen,
            sessionSummary = activeChar?.let { char ->
                val sum = personal.syncs[CampfireMemory.key(char)]
                if (sum?.gear != null && char.level > sum.gear!!.level) {
                    sum.copy(gear = sum.gear!!.copy(level = char.level))
                } else {
                    sum
                }
            },
            campfireMemory = activeChar?.let { char ->
                val mem = personal.campfire[CampfireMemory.key(char)]
                if (mem != null && char.level > mem.latest.level) {
                    mem.copy(latest = mem.latest.copy(level = char.level))
                } else {
                    mem
                }
            },
            campfireMemoriesByKey = personal.campfire,
            appearance = personal.appearance,
            savedArmoryProfile = computed.activeSavedArmory?.let { saved ->
                if (activeChar != null && saved.cachedCharacter != null && activeChar.level > saved.cachedCharacter!!.level) {
                    saved.copy(cachedCharacter = saved.cachedCharacter!!.copy(level = activeChar.level))
                } else {
                    saved
                }
            },
            activeProfessionProfile = activeProfile,
            makeGoldFilter = goldFilter?.takeIf {
                it.first == goldController.goldScope(activeChar?.id, activeProfile)
            }?.second ?: MakeGoldFilterState(),
            farmGoldOpportunities = computed.farmOpps,
            craftGoldOpportunities = computed.eligibleCrafts,
            wowheadReagentLookups = personal.wowheadReagentLookups,
            pinnedGoldPlans = personal.pinnedPlans.filter { it.characterId == activeChar?.id || it.characterId == null },
            ignoredFindItemIds = ignoredFinds,
            materialVerdictMemory = personal.materialVerdictMemory,
            characterHearthBaselines = personal.characterHearthBaselines,
            sketchbookMemories = personal.sketchbookMemories,
            hearthKeepsakes = personal.hearthKeepsakes,
            equipmentTenure = personal.equipmentTenure,
            acknowledgedArrivalKeys = personal.acknowledgedArrivalKeys,
            lastSeenGuildEventKey = personal.lastSeenGuildEventKey,
            lastAppOpenEpochMs = personal.lastAppOpenEpochMs,
            previousSessionOpenEpochMs = previousAppOpenEpochMs,
            hearthVisitDays = personal.hearthVisitDays,
            maruGreetingHistory = personal.maruGreetingHistory,
            followedGuilds = personal.followedGuilds.values
                .sortedWith(compareBy<FollowedGuildRecord> { it.followedAtEpochMs }.thenBy { it.name.lowercase() }),
            guildChronicle = personal.guildChronicle,
            savedArmoryProfiles = personal.savedArmoryProfiles.mapValues { (id, rec) ->
                val matchedChar = workspace.characters.find { it.id == id }
                if (matchedChar != null && rec.cachedCharacter != null && matchedChar.level > rec.cachedCharacter!!.level) {
                    rec.copy(cachedCharacter = rec.cachedCharacter!!.copy(level = matchedChar.level))
                } else {
                    rec
                }
            },
            allProfessionProfiles = personal.professionProfiles,
            guildMemberPlanningNotes = personal.guildMemberPlanningNotes,
            guildPairings = personal.guildPairings,
            cachedGuildMemberProfiles = personal.cachedGuildMemberProfiles,
            signedInGoogleUid = backupUi.signedInGoogleUid,
            cloudBackupMetadata = personal.cloudBackup,
            isCloudBackupBusy = backupUi.isBusy,
            cloudBackupStatus = backupUi.status,
            cloudBackupError = backupUi.error,
            isPhoneTransferBusy = backupUi.isTransferBusy,
            phoneTransferStatus = backupUi.transferStatus,
            phoneTransferError = backupUi.transferError,
            linkedLuaFiles = personal.linkedLuaFiles,
            unresolvedLuaRelinkHints = personal.unresolvedLuaRelinkHints(),
            activeSyndicatorSnapshot = activeChar?.id?.let { personal.syndicatorSnapshots[it] },
            journalatorStatsSnapshot = personal.journalatorStatsSnapshot,
            attuneSnapshot = personal.attuneSnapshot,
            attunePackage = personal.attunePackage,
            skippedAttuneChainIds = personal.skippedAttuneChainsFor(activeChar?.id),
            marketRadarPrefs = personal.marketRadar,
            watchedItems = personal.watchedItems,
            poisePackage = personal.poisePackage,
            activePoiseSelection = personal.poiseSelectionFor(activeChar?.id),
            sourceFreshness = personal.sourceFreshness
        )
    }

    private data class AuxMarketMeta(
        val historyRevision: Long,
        val inspectedHistory: ItemPriceHistoryRecord?,
        val historyWindow: Pair<String, Map<Int, ItemPriceHistoryRecord>>,
        val greetingSession: com.example.ui.controllers.CampfireGreetingSessionState,
        val linkedLuaModifiedByUri: Map<String, Long>
    )

    val uiState: StateFlow<MaruUiState> = combine(
        personalLayerFlow,
        gearSimController.ahUpgradeScanFlow,
        guildController.armorySearchAndGuildFlow,
        combine(
            goldController.marketHistoryRevisionFlow,
            goldController.inspectedItemHistoryFlow,
            goldController.marketHistoryWindowFlow,
            campfireController.campfireGreetingSessionFlow,
            goldController.linkedLuaSourceModifiedMsFlow
        ) { rev, hist, histWindow, greetingSession, luaMod ->
            AuxMarketMeta(rev, hist, histWindow, greetingSession, luaMod)
        },
        askMaruController.state
    ) { state, scanState, guildUi, auxMeta, askMaruState ->
        val histRevision = auxMeta.historyRevision
        val inspectedHistory = auxMeta.inspectedHistory
        val greetingSession = auxMeta.greetingSession
        val activeMarketSourceId = goldController.currentMarketSourceId()
        val activeMarketKey = marketHistoryKey(state.region, state.ruleset, state.faction, activeMarketSourceId)
        val historyByItem = if (auxMeta.historyWindow.first == activeMarketKey) {
            auxMeta.historyWindow.second
        } else {
            emptyMap()
        }
        val (radarSummary, watchStatuses) = MarketAlertEngine.evaluateWatched(
            watchedItems = state.watchedItems,
            marketItems = state.marketItems,
            historyByItemId = historyByItem,
            craftOpportunities = state.craftGoldOpportunities,
            craftMargins = state.craftVsBuyMargins,
            preferences = state.marketRadarPrefs,
            nowMs = clockMillis(),
            activeSourceId = activeMarketSourceId
        )
        val activeChar = state.activeCharacter
        val scoringProfileKey = activeChar?.let {
            gearSimController.scoringProfileKeyFor(
                character = it,
                config = state.simConfig,
                intent = state.activePlayIntent,
                savedArmoryProfile = state.savedArmoryProfile,
                poisePackage = state.poisePackage,
                poiseSelection = state.activePoiseSelection
            )
        }
        val scanKey = activeChar?.let {
            gearSimController.upgradeScanKey(
                character = it,
                config = state.simConfig,
                intent = state.activePlayIntent,
                savedArmoryProfile = state.savedArmoryProfile,
                poisePackage = state.poisePackage,
                poiseSelection = state.activePoiseSelection
            )
        }
        val fullScan = scanKey?.let { scanState.scansByKey[it] }
        val priorCharacterFullScan = if (fullScan == null && activeChar != null) {
            scanState.lastScanByCharId[activeChar.id]?.takeIf { (priorKey, _) ->
                priorKey.contains("|${CampfireMemory.key(activeChar)}|")
            }?.second
        } else null
        val savedAhRestoreKey = if (activeChar != null && scanKey != null) {
            gearSimController.savedScanRestoreKey(activeChar, scanKey, scanState)
        } else null
        val isScanningActive = scanKey != null && scanState.scanningKey == scanKey
        val hasNoFullScan = fullScan == null && priorCharacterFullScan == null
        // The few catalog items are a last resort, not a stand-in while the full list is on its way.
        val fallbackScan = if (hasNoFullScan && savedAhRestoreKey == null && activeChar != null && state.marketItems.isNotEmpty()) {
            scoreCatalogAhGearOffers(
                character = activeChar,
                config = state.simConfig,
                saved = state.savedArmoryProfile,
                intent = state.activePlayIntent,
                marketItems = state.marketItems,
                observedFallbackMs = state.marketLastSyncedMs,
                poisePackage = state.poisePackage,
                poiseSelection = state.activePoiseSelection
            )
        } else null
        val effectiveScan = (fullScan ?: priorCharacterFullScan ?: fallbackScan)?.let { scan ->
            enrichSuffixScanReferencePrices(
                scan = scan,
                marketItems = state.marketItems,
                historyByItem = historyByItem,
                nowMs = clockMillis()
            )
        }
        val finds = filterCampfireGearFinds(
            scan = effectiveScan,
            ignoredItemIds = state.ignoredFindItemIds,
            marketItems = state.marketItems,
            characterLevel = activeChar?.level
        )
        val rawIndex = activeChar?.let { scanState.findIndexByCharId[it.id] } ?: 0
        val clampedIndex = if (finds.isEmpty()) 0 else rawIndex.mod(finds.size)
        val manualGuildKey = guildUi.manualGuildSelectionByCharacterId[activeChar?.id ?: "_none_"]
        val activeGuildSelection = GuildLedger.resolveActiveGuildSelection(
            activeCharacter = activeChar,
            savedArmoryProfile = state.savedArmoryProfile,
            followedGuilds = state.followedGuilds,
            fallbackRegion = state.region,
            manualSelectedGuildKey = manualGuildKey
        )
        val scopedGuildKey = activeGuildSelection.resolvedGuild?.guildKey
            ?: activeGuildSelection.verifiedGuildKey
        val scopedProgress = scopedGuildKey?.let { guildUi.guildRefreshByKey[it] }
        val baseProjectedState = state.copy(
            ahUpgradeScan = effectiveScan,
            isAhUpgradeScanFromFullIndex = fullScan != null || priorCharacterFullScan != null,
            isAhUpgradeKnownItemsOnly = fallbackScan != null,
            isRestoringAhUpgrades = hasNoFullScan && savedAhRestoreKey != null && !isScanningActive,
            hasSavedAhRestoreFailed = activeChar != null && scanKey != null &&
                gearSimController.hasSavedScanRestoreFailed(activeChar, scanKey, scanState),
            savedAhRestoreKey = savedAhRestoreKey,
            hasExactGearScanForCurrentScoring = fullScan != null,
            currentGearScoringProfileKey = scoringProfileKey,
            isScanningAhUpgrades = isScanningActive,
            ahUpgradeScanError = scanKey?.let { scanState.errorByKey[it] },
            pendingPoiseImport = scanState.pendingPoiseImport,
            poiseImportState = scanState.poiseImportState,
            poiseImportStatus = (scanState.poiseImportState as? PoiseImportState.Success)?.summary,
            poiseImportError = scanState.poiseImportError
                ?: (scanState.poiseImportState as? PoiseImportState.Error)?.message,
            isImportingPoiseZip = scanState.isImportingPoiseZip ||
                scanState.poiseImportState is PoiseImportState.Importing,
            campfireGearFinds = finds,
            activeCampfireFindIndex = clampedIndex,
            latestNewAhUpgradeMs = activeChar?.let { scanState.latestNewUpgradeMsByCharId[it.id] },
            armorySearchRegion = guildUi.armorySearchRegion,
            armorySearchQuery = guildUi.armorySearchQuery,
            armorySearchResults = guildUi.armorySearchResults,
            isSearchingArmoryCharacters = guildUi.isSearchingArmoryCharacters,
            armorySearchError = guildUi.armorySearchError,
            armorySearchHasRun = guildUi.armorySearchHasRun,
            guildSearchRegion = guildUi.guildSearchRegion,
            guildSearchQuery = guildUi.guildSearchQuery,
            guildSearchResults = guildUi.guildSearchResults,
            isSearchingGuilds = guildUi.isSearchingGuilds,
            guildSearchError = guildUi.guildSearchError,
            guildSearchHasRun = guildUi.guildSearchHasRun,
            syncingGuildKey = guildUi.syncingGuildKeys.firstOrNull { it == scopedGuildKey }
                ?: guildUi.syncingGuildKeys.firstOrNull(),
            guildSyncError = scopedProgress?.syncError ?: guildUi.fallbackGuildSyncError,
            isRefreshingGuildProfiles = scopedProgress?.isRefreshing == true,
            guildProfileRefreshStatus = scopedProgress?.statusSummary,
            guildRefreshByKey = guildUi.guildRefreshByKey,
            inspectedGuildmate = guildUi.inspectedGuildmate,
            selectedManualGuildKey = manualGuildKey,
            inspectedItemHistory = inspectedHistory?.takeIf {
                it.itemId == state.inspectingMarketItemId && it.marketKey == activeMarketKey
            },
            marketHistoriesByItemId = historyByItem,
            marketHistoryRevision = histRevision,
            marketRadarSummary = radarSummary,
            watchStatuses = watchStatuses,
            marketSourceId = activePriceSource?.sourceId
                ?: state.marketDiagnostics?.endpointLabel?.let { MarketPriceSourceId.fromSourceLabel(it) }
                ?: MarketPriceSourceId.UMBRAL,
            marketNextUpdateAtMs = activePriceSource?.nextRefreshAllowedAtMs(
                state.region,
                state.ruleset,
                state.faction
            ),
            deliberateQuietSyncToken = activeChar?.let { greetingSession.deliberateQuietSyncTokenByKey[CampfireMemory.key(it)] },
            pinnedCampfireGreeting = activeChar?.let { greetingSession.pinnedByKey[CampfireMemory.key(it)] },
            linkedLuaSourceModifiedMsByUri = auxMeta.linkedLuaModifiedByUri
        )
        val effectiveAskMaruState = if (!askMaruState.isEnabled) {
            if (askMaruState.knowledgeSummary != null ||
                askMaruState.activeReflection != null ||
                askMaruState.activeDream != null ||
                askMaruState.isDreamSending
            ) {
                askMaruState.copy(
                    knowledgeSummary = null,
                    activeReflection = null,
                    activeDream = null,
                    isDreamSending = false
                )
            } else {
                askMaruState
            }
        } else {
            val nextSessionKey = AskMaruSessionKey(
                characterId = activeChar?.id ?: AskMaruSessionKey.NO_CHARACTER_ID,
                regionCode = baseProjectedState.region.name,
                rulesetName = baseProjectedState.ruleset.name,
                factionName = baseProjectedState.faction.name
            )
            val knowledgeKey = listOf<Any?>(
                nextSessionKey.storageKey,
                activeChar?.level,
                activeChar?.spec,
                activeChar?.equippedItems?.size,
                baseProjectedState.marketItems.size,
                baseProjectedState.marketLastSyncedMs,
                effectiveScan?.observed,
                effectiveScan?.offers?.size,
                baseProjectedState.craftGoldOpportunities.size,
                baseProjectedState.activeProfessionProfile?.professions?.size,
                baseProjectedState.farmGoldOpportunities.size,
                baseProjectedState.activeSyndicatorSnapshot?.syncedAtMs,
                baseProjectedState.activeSyndicatorSnapshot?.distinctItemCount,
                baseProjectedState.journalatorStatsSnapshot?.syncedAtMs,
                baseProjectedState.journalatorStatsSnapshot?.totalUnitsSold,
                baseProjectedState.sketchbookMemories.size,
                baseProjectedState.hearthKeepsakes.size,
                baseProjectedState.equipmentTenure.size,
                baseProjectedState.guildChronicle.guilds.values.sumOf { it.events.size },
                activeGuildSelection.verifiedGuildKey,
                askMaruState.includeMemoryContext
            )
            val cached = lastAskMaruKnowledgeCache
            val knowledgeSummary = if (cached != null && cached.key == knowledgeKey) {
                cached.summary
            } else {
                AskMaruContextBuilder.buildKnowledgeSummary(
                    uiState = baseProjectedState,
                    includeMemoryContext = askMaruState.includeMemoryContext,
                    nowMs = clockMillis()
                ).also { built ->
                    lastAskMaruKnowledgeCache = AskMaruKnowledgeCacheEntry(knowledgeKey, built)
                }
            }
            val sessionChanged = askMaruState.activeSessionKey != null && askMaruState.activeSessionKey != nextSessionKey
            askMaruState.copy(
                activeSessionKey = nextSessionKey,
                messages = if (sessionChanged) {
                    askMaruController.messagesForSession(nextSessionKey)
                } else {
                    askMaruState.messages
                },
                activeReflection = if (sessionChanged) {
                    askMaruController.reflectionForSession(nextSessionKey)
                } else {
                    askMaruState.activeReflection
                },
                activeDream = if (sessionChanged) null else askMaruState.activeDream,
                focusContext = if (sessionChanged) null else askMaruState.focusContext,
                isSending = if (sessionChanged) false else askMaruState.isSending,
                isDreamSending = if (sessionChanged) false else askMaruState.isDreamSending,
                knowledgeSummary = knowledgeSummary
            )
        }
        baseProjectedState.copy(askMaru = effectiveAskMaruState)
    }
        .flowOn(computationContext)
        .alsoKeepActive(resetTimers, autoFetchSideEffectFlow, askMaruSessionSyncSideFlow)
        .onEach { gearSimController.restoreSavedUpgradesIfNeeded(it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = run {
                val snap = personalStore.state.value
                val cachedChars = (snap.savedArmoryProfiles.values + listOfNotNull(snap.savedArmoryProfile))
                    .mapNotNull { it.cachedCharacter }
                    .distinctBy { it.id }
                    .filter { it.id.isNotBlank() }
                val orderedInitial = orderRosterCharacters(
                    characters = cachedChars,
                    mainCharacterId = snap.mainCharacterId,
                    characterOrder = snap.characterOrder
                )
                val initialActive = orderedInitial.firstOrNull()
                MaruUiState(
                    region = initialActive?.region ?: WowRegion.EU,
                    ruleset = initialActive?.ruleset ?: WowRuleset.Normal,
                    faction = initialActive?.faction ?: WowFaction.HORDE,
                    characters = orderedInitial,
                    activeCharacter = initialActive,
                    mainCharacterId = effectiveRosterMainId(
                        characters = orderedInitial,
                        mainCharacterId = snap.mainCharacterId,
                        characterOrder = snap.characterOrder
                    ),
                    savedArmoryProfile = snap.armoryProfileFor(initialActive),
                    savedArmoryProfiles = snap.savedArmoryProfiles,
                    allProfessionProfiles = snap.professionProfiles,
                    appearance = snap.appearance,
                    pinnedGoldPlans = snap.pinnedPlans,
                    followedGuilds = snap.followedGuilds.values
                        .sortedWith(compareBy<FollowedGuildRecord> { it.followedAtEpochMs }.thenBy { it.name.lowercase() }),
                    guildChronicle = snap.guildChronicle,
                    guildMemberPlanningNotes = snap.guildMemberPlanningNotes,
                    guildPairings = snap.guildPairings,
                    cachedGuildMemberProfiles = snap.cachedGuildMemberProfiles,
                    characterHearthBaselines = snap.characterHearthBaselines,
                    sketchbookMemories = snap.sketchbookMemories,
                    hearthKeepsakes = snap.hearthKeepsakes,
                    equipmentTenure = snap.equipmentTenure,
                    acknowledgedArrivalKeys = snap.acknowledgedArrivalKeys,
                    lastSeenGuildEventKey = snap.lastSeenGuildEventKey,
                    lastAppOpenEpochMs = snap.lastAppOpenEpochMs,
                    previousSessionOpenEpochMs = previousAppOpenEpochMs,
                    hearthVisitDays = snap.hearthVisitDays,
                    maruGreetingHistory = snap.maruGreetingHistory,
                    signedInGoogleUid = initialSignedInUid?.takeIf { it.isNotBlank() },
                    cloudBackupMetadata = snap.cloudBackup,
                    linkedLuaFiles = snap.linkedLuaFiles,
                    unresolvedLuaRelinkHints = snap.unresolvedLuaRelinkHints(),
                    journalatorStatsSnapshot = snap.journalatorStatsSnapshot,
                    attuneSnapshot = snap.attuneSnapshot,
                    attunePackage = snap.attunePackage,
                    marketRadarPrefs = snap.marketRadar,
                    watchedItems = snap.watchedItems,
                    poisePackage = snap.poisePackage,
                    sourceFreshness = snap.sourceFreshness,
                    askMaru = askMaruController.state.value
                )
            }
        )

    init {
        viewModelScope.launch(ioContext) {
            personalStore.markAppOpened(clockMillis())
        }
        val existingUid = initialSignedInUid?.takeIf { it.isNotBlank() }
        if (existingUid != null && cloudBackupManager != null) {
            backupTransferController.runCloudMigration(existingUid, userInitiated = false)
        }
    }

    fun probeLinkedLuaModifiedTimestamps() = goldController.probeLinkedLuaModifiedTimestamps()

    // -------------------------------------------------------------------------
    // Navigation, Appearance & Settings
    // -------------------------------------------------------------------------

    fun selectTab(tab: MaruTab) {
        localState.update { it.copy(selectedTab = tab) }
        if (tab == MaruTab.GUILD) {
            guildController.markActiveGuildEventSeen()
        }
    }

    fun selectTabByRoute(route: String?) {
        selectTab(MaruTab.fromRouteOrDefault(route))
    }

    fun clearStatusMessage() {
        localState.update { it.copy(statusMessage = null, errorBanner = null) }
        firestoreError.value = null
    }

    fun openSettingsSheet(open: Boolean) {
        settingsSheetOpenFlow.value = open
    }

    fun setUseClassColor(enabled: Boolean) {
        personalStore.updateAppearance { it.copy(useClassColor = enabled) }
    }

    fun setMatchMaruClassLook(enabled: Boolean) {
        personalStore.updateAppearance { it.copy(matchMaruClassLook = enabled) }
    }

    fun setDarkTheme(dark: Boolean) {
        personalStore.updateAppearance { it.copy(darkTheme = dark) }
    }

    fun setShowResetTimers(enabled: Boolean) {
        personalStore.updateAppearance { it.copy(showResetTimers = enabled) }
    }

    fun setAppFontChoice(fontChoice: MaruFontChoice) {
        personalStore.updateAppearance { it.copy(fontChoice = fontChoice) }
    }

    // -------------------------------------------------------------------------
    // Campfire & Hearth Delegation
    // -------------------------------------------------------------------------

    fun pinCampfireGreeting(pin: CampfirePinnedGreeting) =
        campfireController.pinCampfireGreeting(pin)

    fun recordMaruGreetingVisible(pin: CampfirePinnedGreeting, epochMs: Long = clockMillis()) =
        campfireController.recordMaruGreetingVisible(pin, epochMs)

    fun recordMaruPresentation(shown: com.example.data.MaruPresentationRecord) =
        campfireController.recordMaruPresentation(shown)

    fun resumeMaruVisit() {
        campfireController.resumeMaruVisit()
        // Lua files usually change while the player is in the game. Looks at file dates only.
        probeLinkedLuaModifiedTimestamps()
    }

    fun pauseMaruVisit() = campfireController.pauseMaruVisit()

    fun acknowledgeHearthArrival(arrivalKey: String) =
        campfireController.acknowledgeHearthArrival(arrivalKey)

    fun syncAndCompare() {
        campfireController.syncAndCompare()
    }

    // -------------------------------------------------------------------------
    // Gold, Market, Auctions & Professions Delegation
    // -------------------------------------------------------------------------

    fun openQuickPriceSheet(open: Boolean) = goldController.openQuickPriceSheet(open)

    fun inspectMarketItem(itemId: Int?) = goldController.inspectMarketItem(itemId)

    fun setMarketAlertSensitivity(sensitivity: MarketAlertSensitivity) =
        goldController.setMarketAlertSensitivity(sensitivity)

    fun toggleWatchItem(
        itemId: Int,
        itemName: String? = null,
        sourceKind: WatchSourceKind = WatchSourceKind.MARKET,
        sourceNote: String? = null
    ) = goldController.toggleWatchItem(itemId, itemName, sourceKind, sourceNote)

    fun togglePinnedMarketAlertItem(itemId: Int) =
        goldController.togglePinnedMarketAlertItem(itemId)

    fun snoozeMarketAlertItem(
        itemId: Int,
        durationMs: Long = MarketAlertEngine.DEFAULT_SNOOZE_DURATION_MS
    ) = goldController.snoozeMarketAlertItem(itemId, durationMs)

    fun clearMarketAlertSnoozes() = goldController.clearMarketAlertSnoozes()

    suspend fun loadItemPriceHistory(
        itemId: Int,
        region: WowRegion = uiState.value.region,
        ruleset: WowRuleset = uiState.value.ruleset,
        faction: WowFaction = uiState.value.faction
    ): ItemPriceHistoryRecord? = goldController.loadItemPriceHistory(itemId, region, ruleset, faction)

    fun updateMakeGoldFilter(transform: (MakeGoldFilterState) -> MakeGoldFilterState) =
        goldController.updateMakeGoldFilter(transform)

    fun saveCharacterProfessions(
        characterId: String,
        professions: List<CharacterProfessionEntry>,
        knownRecipeIds: Set<Int>,
        ownedMaterials: Map<Int, Int>
    ) = goldController.saveCharacterProfessions(characterId, professions, knownRecipeIds, ownedMaterials)

    fun saveCharacterMaterials(
        characterId: String,
        ownedMaterials: Map<Int, Int>,
        presentMaterialIds: Set<Int>
    ) = goldController.saveCharacterMaterials(characterId, ownedMaterials, presentMaterialIds)

    fun importSavedVariablesLua(rawLua: String): Result<String> =
        goldController.importSavedVariablesLua(rawLua)

    fun linkAndSyncLuaUris(uriStrings: List<String>) =
        goldController.linkAndSyncLuaUris(uriStrings)

    suspend fun linkAndSyncLuaUrisSuspend(uriStrings: List<String>): Result<String> =
        goldController.linkAndSyncLuaUrisSuspend(uriStrings)

    fun syncAllLinkedLuaFiles(silent: Boolean = false) =
        goldController.syncAllLinkedLuaFiles(silent = silent)

    suspend fun syncAllLinkedLuaFilesSuspend(silent: Boolean = false): Result<String> =
        goldController.syncAllLinkedLuaFilesSuspend(silent = silent)

    fun removeLinkedLuaFile(uriString: String) =
        goldController.removeLinkedLuaFile(uriString)

    fun resolveUnknownScannedMaterials(ownedMaterials: Map<Int, Int>) =
        goldController.resolveUnknownScannedMaterials(ownedMaterials)

    fun setRecipeKnown(characterId: String, recipeFinishedItemId: Int, known: Boolean) =
        goldController.setRecipeKnown(characterId, recipeFinishedItemId, known)

    fun recordMaterialVerdicts(observations: Map<String, MaterialVerdictObservation>) =
        goldController.recordMaterialVerdicts(observations)

    fun pinFarmOpportunity(opp: FarmGoldOpportunity) = goldController.pinFarmOpportunity(opp)

    fun pinCraftOpportunity(opp: CraftGoldOpportunity) = goldController.pinCraftOpportunity(opp)

    fun unpinGoldPlan(planId: String) = goldController.unpinGoldPlan(planId)

    fun openWatchFromCampfire(itemId: Int? = null) =
        goldController.openWatchFromCampfire(itemId)

    fun openCraftFromCampfire(recipeId: Int, recipeName: String, isTransmute: Boolean) =
        goldController.openCraftFromCampfire(recipeId, recipeName, isTransmute)

    internal fun mergeMarketItems(
        existing: Map<Int, MarketItemSnapshot>,
        incoming: Map<Int, MarketItemSnapshot>,
        markRetainedStale: Boolean = false
    ): Map<Int, MarketItemSnapshot> = goldController.mergeMarketItems(existing, incoming, markRetainedStale)

    fun refreshMarketAndNews(
        region: WowRegion = uiState.value.region,
        ruleset: WowRuleset = uiState.value.ruleset,
        faction: WowFaction = uiState.value.faction
    ) {
        goldController.refreshMarketAndNews(region, ruleset, faction)
    }

    fun setLevelingProfession(characterId: String, name: String, enabled: Boolean) =
        goldController.setLevelingProfession(characterId, name, enabled)

    fun selectProfessionAndRange(profession: String, fromSkill: Int, toSkill: Int) =
        goldController.selectProfessionAndRange(profession, fromSkill, toSkill)

    // -------------------------------------------------------------------------
    // Gear, Sim & AH Upgrade Scan Delegation
    // -------------------------------------------------------------------------

    fun scanAhUpgrades(refresh: Boolean) = gearSimController.scanAhUpgrades(refresh)

    fun advanceCampfireFind() = gearSimController.advanceCampfireFind()

    fun ignoreCampfireFind(itemId: Int) = gearSimController.ignoreCampfireFind(itemId)

    fun clearIgnoredCampfireFinds() = gearSimController.clearIgnoredCampfireFinds()

    fun setPlayIntent(characterId: String, intent: CharacterPlayIntent) =
        gearSimController.setPlayIntent(characterId, intent)

    fun setLeveling(leveling: Boolean) = gearSimController.setLeveling(leveling)

    fun updateUpgradeFilters(activity: UpgradeActivity, dungeon: String?, gold: Int) =
        gearSimController.updateUpgradeFilters(activity, dungeon, gold)

    fun updateSimConfig(
        fightStyle: FightStyle = uiState.value.simConfig.fightStyle,
        bossLevelDelta: Int = uiState.value.simConfig.bossLevelDelta,
        fightDurationSec: Int = uiState.value.simConfig.fightDurationSec,
        toggleBuffFlag: String? = null
    ) = gearSimController.updateSimConfig(fightStyle, bossLevelDelta, fightDurationSec, toggleBuffFlag)

    fun setEnchantReminders(enabled: Boolean) = gearSimController.setEnchantReminders(enabled)

    fun setIgnoreRareTrinketsRingsRelicsForUpgradePrompts(enabled: Boolean) =
        gearSimController.setIgnoreRareTrinketsRingsRelicsForUpgradePrompts(enabled)

    fun beginPoiseZipImport(message: String = "Importing Poise ZIP…") =
        gearSimController.beginPoiseZipImport(message)

    fun previewPoiseZipImport(zipBytes: ByteArray, sourceFileName: String) =
        gearSimController.previewPoiseZipImport(zipBytes, sourceFileName)

    fun confirmPendingPoiseImport() = gearSimController.confirmPendingPoiseImport()

    fun dismissPendingPoiseImport() = gearSimController.dismissPendingPoiseImport()

    fun clearPoiseImportError() = gearSimController.clearPoiseImportError()

    fun clearPoiseImportStatus() = gearSimController.clearPoiseImportStatus()

    fun setPoiseImportError(message: String) = gearSimController.setPoiseImportError(message)

    fun setUsePoiseWeights(characterId: String, enabled: Boolean) =
        gearSimController.setUsePoiseWeights(characterId, enabled)

    fun setPoiseScaleKey(characterId: String, scaleKey: String?) =
        gearSimController.setPoiseScaleKey(characterId, scaleKey)

    fun beginAttuneZipImport(message: String = "Importing Attune ZIP…") =
        goldController.beginAttuneZipImport(message)

    fun previewAttuneZipImport(zipBytes: ByteArray, sourceFileName: String) =
        goldController.previewAttuneZipImport(zipBytes, sourceFileName)

    fun confirmPendingAttuneImport() = goldController.confirmPendingAttuneImport()

    fun dismissPendingAttuneImport() = goldController.dismissPendingAttuneImport()

    fun setAttuneImportError(message: String) = goldController.setAttuneImportError(message)

    fun clearAttuneImportError() = goldController.clearAttuneImportError()

    fun clearAttuneImportStatus() = goldController.clearAttuneImportStatus()

    fun skipAttuneChain(chainId: String) {
        val activeId = uiState.value.activeCharacter?.id ?: return
        personalStore.skipAttuneChain(activeId, chainId)
    }

    fun unskipAttuneChain(chainId: String) {
        val activeId = uiState.value.activeCharacter?.id ?: return
        personalStore.unskipAttuneChain(activeId, chainId)
    }

    fun clearSkippedAttuneChains() {
        val activeId = uiState.value.activeCharacter?.id ?: return
        personalStore.clearSkippedAttuneChains(activeId)
    }

    // -------------------------------------------------------------------------
    // Armory & Character Roster Delegation
    // -------------------------------------------------------------------------

    fun previewArmoryUrl(rawUrl: String) = armoryCharacterController.previewArmoryUrl(rawUrl)

    fun confirmArmoryMarket(rawUrl: String) = armoryCharacterController.confirmArmoryMarket(rawUrl)

    fun confirmSaveArmoryPreview() = armoryCharacterController.confirmSaveArmoryPreview()

    fun saveArmoryLinkOnly(rawUrl: String): Result<Unit> = armoryCharacterController.saveArmoryLinkOnly(rawUrl)

    fun dismissArmoryPreview() = armoryCharacterController.dismissArmoryPreview()

    fun refreshSavedArmoryProfile() = armoryCharacterController.refreshSavedArmoryProfile()

    fun createLocalCharacter(name: String, wowClass: WowClass, level: Int, spec: String) =
        armoryCharacterController.createLocalCharacter(name, wowClass, level, spec)

    fun updateRegionRulesetFaction(
        region: WowRegion = uiState.value.region,
        ruleset: WowRuleset = uiState.value.ruleset,
        faction: WowFaction = uiState.value.faction
    ) = armoryCharacterController.updateRegionRulesetFaction(region, ruleset, faction)

    fun selectCharacter(characterId: String) = armoryCharacterController.selectCharacter(characterId)

    fun importCharacterFromText(rawText: String) = armoryCharacterController.importCharacterFromText(rawText)

    fun setMainCharacter(characterId: String) = armoryCharacterController.setMainCharacter(characterId)

    fun deleteCharacter(characterId: String) {
        armoryCharacterController.deleteCharacter(characterId)
        askMaruController.onCharacterDeleted(characterId)
    }

    // -------------------------------------------------------------------------
    // Ask Maru Delegation (Strictly User-Initiated Network Calls)
    // -------------------------------------------------------------------------

    fun setAskMaruEnabled(enabled: Boolean) {
        if (!enabled) {
            lastAskMaruKnowledgeCache = null
        }
        askMaruController.setEnabled(enabled, currentUiState = if (enabled) uiState.value else null)
    }

    fun saveAskMaruApiKey(rawKey: String): Result<Unit> =
        askMaruController.saveApiKey(rawKey)

    fun removeAskMaruApiKey() = askMaruController.removeApiKey()

    fun setAskMaruModel(modelId: String) = askMaruController.setModel(modelId)

    fun setAskMaruDailyLimit(limit: Int) = askMaruController.setDailyLimit(limit)

    fun setAskMaruIncludeMemory(include: Boolean) =
        askMaruController.setIncludeMemoryContext(include, currentUiState = uiState.value)

    fun testAskMaruConnection() = askMaruController.testConnection()

    fun clearAskMaruConnectionStatus() = askMaruController.clearConnectionStatus()

    fun requestCompanionReflection(
        topic: CompanionReflectionTopic,
        prompt: String,
        localFallbackHeadline: String,
        localFallbackSummary: String,
        focus: AskMaruFocusContext? = null
    ) {
        askMaruController.requestCompanionReflection(
            uiState = uiState.value,
            topic = topic,
            prompt = prompt,
            localFallbackHeadline = localFallbackHeadline,
            localFallbackSummary = localFallbackSummary,
            focus = focus
        )
    }

    fun dismissCompanionReflection() = askMaruController.dismissCompanionReflection()

    fun requestMaruDream(isAsleep: Boolean) {
        askMaruController.requestMaruDream(uiState = uiState.value, isAsleep = isAsleep)
    }

    fun stopMaruDream() = askMaruController.stopMaruDream()

    fun dismissMaruDream() = askMaruController.dismissMaruDream()

    fun stopAskMaruRequest() = askMaruController.stopActiveRequest()

    fun clearAllAskMaruConversations() = askMaruController.clearAllSessions()

    fun requestOpenAskMaruSettings() {
        askMaruController.requestOpenSettings()
        settingsSheetOpenFlow.value = true
    }

    fun consumeOpenAskMaruSettingsRequest() {
        askMaruController.consumeOpenSettingsRequest()
    }

    override fun onCleared() {
        askMaruController.cancelAll()
        super.onCleared()
    }

    // -------------------------------------------------------------------------
    // Guild & Armory Search Delegation
    // -------------------------------------------------------------------------

    fun markGuildEventSeen(eventKey: String) = guildController.markGuildEventSeen(eventKey)

    fun searchArmoryCharacters(region: WowRegion, query: String) =
        guildController.searchArmoryCharacters(region, query)

    fun clearArmoryCharacterSearch() = guildController.clearArmoryCharacterSearch()

    fun searchArmoryGuilds(region: WowRegion, query: String) =
        guildController.searchArmoryGuilds(region, query)

    fun followAndSyncGuild(region: WowRegion, guildSlugOrName: String, fallbackName: String? = null) =
        guildController.followAndSyncGuild(region, guildSlugOrName, fallbackName)

    fun syncFollowedGuild(guildKey: String) = guildController.syncFollowedGuild(guildKey)

    fun selectManualGuild(guildKey: String?) = guildController.selectManualGuild(guildKey)

    fun unfollowGuild(guildKey: String) = guildController.unfollowGuild(guildKey)

    fun setGuildMemberPlanningNote(
        region: WowRegion,
        characterSlug: String,
        owner: GuildMemberOwner?,
        usualRole: GuildPlanningRole?,
        secondaryRole: GuildPlanningRole?
    ) = guildController.setGuildMemberPlanningNote(region, characterSlug, owner, usualRole, secondaryRole)

    fun setGuildPairing(
        guildKey: String,
        activeCharacterId: String,
        partnerMemberSlug: String?,
        nextPlayNote: String
    ) = guildController.setGuildPairing(guildKey, activeCharacterId, partnerMemberSlug, nextPlayNote)

    fun refreshRosterDetails(
        guildKey: String,
        forceRosterRefresh: Boolean = true,
        forceAllProfiles: Boolean = false
    ) = guildController.refreshRosterDetails(guildKey, forceRosterRefresh, forceAllProfiles)

    fun refreshGuildMemberProfiles(guildKey: String, forceAll: Boolean = false) =
        guildController.refreshGuildMemberProfiles(guildKey, forceAll)

    fun inspectGuildmate(member: GuildRosterMemberSnapshot, guildName: String, region: WowRegion) =
        guildController.inspectGuildmate(member, guildName, region)

    fun dismissGuildmateInspection() = guildController.dismissGuildmateInspection()

    fun addInspectedGuildmateAsCharacter() = guildController.addInspectedGuildmateAsCharacter()

    // -------------------------------------------------------------------------
    // Cloud Backup & Phone Transfer Delegation
    // -------------------------------------------------------------------------

    fun onConnectivityRegained() {
        backupTransferController.onConnectivityRegained()
        val market = goldController.marketAndNews.value
        if (autoFetchOnInit &&
            !market.isLiveApi &&
            !market.isRefreshing &&
            market.diagnostics?.outcome == MarketRefreshOutcome.NETWORK_FAILURE
        ) {
            val pool = market.pool ?: uiState.value.let { Triple(it.region, it.ruleset, it.faction) }
            goldController.refreshMarketAndNews(pool.first, pool.second, pool.third)
        }
    }

    fun onGoogleSignedInForBackup(uid: String) = backupTransferController.onGoogleSignedInForBackup(uid)

    fun backupNowToCloud(uidOverride: String? = null) = backupTransferController.backupNowToCloud(uidOverride)

    fun restoreFromGoogle() = backupTransferController.restoreFromGoogle()

    fun disconnectGoogleBackup(onAfterDisconnect: (suspend () -> Unit)? = null) =
        backupTransferController.disconnectGoogleBackup(onAfterDisconnect)

    suspend fun buildPhoneTransferBundleJson(): Result<String> =
        backupTransferController.buildPhoneTransferBundleJson()

    fun recordPhoneTransferExportResult(fileName: String?, errorMessage: String?) =
        backupTransferController.recordPhoneTransferExportResult(fileName, errorMessage)

    fun setPhoneTransferError(message: String) = backupTransferController.setPhoneTransferError(message)

    fun importPhoneTransferBundleJson(rawJson: String) =
        backupTransferController.importPhoneTransferBundleJson(rawJson)

    suspend fun importPhoneTransferBundleJsonSuspend(rawJson: String): Result<String> =
        backupTransferController.importPhoneTransferBundleJsonSuspend(rawJson)

    private fun enrichSuffixScanReferencePrices(
        scan: UpgradeScanResult,
        marketItems: Map<Int, MarketItemSnapshot>,
        historyByItem: Map<Int, ItemPriceHistoryRecord>,
        nowMs: Long
    ): UpgradeScanResult {
        val cutoffMs = (nowMs - PriceHistoryPeriod.ONE_WEEK.windowMs).coerceAtLeast(0L)
        fun enrichOffer(offer: UpgradeCandidateResult): UpgradeCandidateResult {
            if (!GearUpgradeBrowser.isRandomSuffixOffer(offer)) return offer
            val snap = marketItems[offer.item.itemId]
            val marketCopper = offer.baseMarketCopper?.takeIf { it > 0L }
                ?: snap?.marketValueCopper?.takeIf { it > 0L }
            val avg7dCopper = offer.baseAvg7dCopper?.takeIf { it > 0L }
                ?: snap?.marketAvg7dCopper?.takeIf { it > 0L }
            val medianCopper = offer.baseMedianCopper?.takeIf { it > 0L }
                ?: snap?.marketMedianCopper?.takeIf { it > 0L }
                ?: historyByItem[offer.item.itemId]
                    ?.observations
                    ?.asSequence()
                    ?.filter { it.observedAtEpochMs >= cutoffMs && it.unitPriceCopper > 0L }
                    ?.map { it.unitPriceCopper }
                    ?.sorted()
                    ?.toList()
                    ?.takeIf { it.size >= 2 }
                    ?.let { MarketAlertEngine.medianCopper(it).takeIf { m -> m > 0L } }
            if (marketCopper == offer.baseMarketCopper &&
                medianCopper == offer.baseMedianCopper &&
                avg7dCopper == offer.baseAvg7dCopper
            ) {
                return offer
            }
            return offer.copy(
                baseMarketCopper = marketCopper,
                baseMedianCopper = medianCopper,
                baseAvg7dCopper = avg7dCopper
            )
        }
        return scan.copy(
            offers = scan.offers.map(::enrichOffer),
            allRankedOffers = scan.allRankedOffers.map(::enrichOffer),
            unverifiedOffers = scan.unverifiedOffers.map(::enrichOffer)
        )
    }

    // -------------------------------------------------------------------------
    // Repository Error Unwrapping
    // -------------------------------------------------------------------------

    private fun <T> Flow<T>.unwrapRepositoryErrors(): Flow<T> = catch { e ->
        val firestoreException = generateSequence(e) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreException != null) {
            firestoreError.value = "Sync paused: ${firestoreException.code.name}. Local data remains available."
        } else if (e is CancellationException) {
            throw e
        } else {
            firestoreError.value = e.localizedMessage ?: "Storage interrupted."
        }
    }
}
