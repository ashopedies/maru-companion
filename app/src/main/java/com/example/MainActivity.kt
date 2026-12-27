package com.example

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.advisor.AndroidKeystoreCredentialStore
import com.example.advisor.AskMaruFocusContext
import com.example.advisor.AskMaruIntent
import com.example.advisor.GeminiAdvisorClient
import com.example.advisor.SharedPreferencesAskMaruSettingsStore
import com.example.data.CloudBackupAndMigrationManager
import com.example.data.ForeverArmoryLinkClient
import com.example.data.MaruFirestoreRepository
import com.example.data.SaddlebagAndNewsClient
import com.example.data.SharedPreferencesPersonalStore
import com.example.data.local.LocalWorkspaceRepository
import com.example.data.local.MaruLocalDatabase
import com.example.data.AttuneZipImporter
import com.example.data.PhoneTransferCodec
import com.example.data.PoiseZipImporter
import com.example.domain.PoisePackageDiff
import com.example.domain.PoiseScaleDiffKind
import com.example.domain.ResetTimerInfo
import com.example.domain.WowItemIconCatalog
import com.example.domain.formatDurationCountdown
import com.example.ui.MaruTab
import com.example.ui.MaruUiState
import com.example.ui.MaruViewModel
import com.example.ui.components.LocalMaruMascot
import com.example.ui.components.LocalVerifiedItemIcons
import com.example.ui.components.MaruMascotContext
import com.example.ui.components.buildVerifiedItemIconRegistry
import com.example.ui.components.rememberForegroundResumeTick
import com.example.ui.components.MaruMascotResolver
import com.example.ui.components.MaruMascotScene
import com.example.ui.components.QuickPriceCheckSheet
import com.example.ui.components.SettingsBottomSheet
import com.example.ui.screens.ArmoryScreen
import com.example.ui.screens.CampfireScreen
import com.example.ui.screens.GuildScreen
import com.example.ui.screens.MakeGoldScreen
import com.example.ui.screens.SimScreen
import com.example.ui.signOutUser
import com.example.ui.theme.MaruTheme
import com.example.ui.theme.maruColors
import com.example.ui.theme.wowClassBorderAccent
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            MaruTheme {
                MaruRootApp()
            }
        }
    }
}

@Composable
private fun MaruRootApp() {
    val context = LocalContext.current
    val appContext = context.applicationContext

    // Local-first startup: open directly into the usable personal workspace with zero account gate.
    // If an existing user is already signed in to Firebase, copy cloud records safely in the background.
    val vm: MaruViewModel = viewModel(
        key = "maru_local_workspace",
        factory = viewModelFactory {
            initializer {
                val localDb = MaruLocalDatabase.getInstance(appContext)
                val localRepo = LocalWorkspaceRepository(localDb.maruLocalDao())
                val personalStore = SharedPreferencesPersonalStore(appContext)
                val backupManager = runCatching {
                    val cloudBackend = MaruFirestoreRepository(appContext)
                    CloudBackupAndMigrationManager(
                        localRepository = localRepo,
                        cloudBackend = cloudBackend,
                        personalStore = personalStore
                    )
                }.getOrNull()
                val existingUid = runCatching { Firebase.auth.currentUser?.uid }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }

                val sharedAhLedger = com.example.data.AhLedgerMarket(appContext)
                val askMaruSettings = SharedPreferencesAskMaruSettingsStore(appContext)
                val askMaruCredentials = AndroidKeystoreCredentialStore(appContext)
                val isOnlineCheck: () -> Boolean = {
                    val cm = runCatching {
                        appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    }.getOrNull()
                    val network = cm?.activeNetwork
                    val caps = network?.let { cm.getNetworkCapabilities(it) }
                    caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                }
                MaruViewModel(
                    repository = localRepo,
                    marketClient = SaddlebagAndNewsClient(),
                    ledger = sharedAhLedger,
                    currentUserId = "local",
                    personalStore = personalStore,
                    armoryLinkClient = ForeverArmoryLinkClient(),
                    cloudBackupManager = backupManager,
                    initialSignedInUid = existingUid,
                    autoFetchOnInit = false,
                    upgradeScanner = com.example.data.AuctionUpgradeScan(appContext, sharedAhLedger),
                    marketHistoryStore = com.example.data.local.RoomMarketHistoryStore(localDb.maruLocalDao()),
                    savedVariablesReader = com.example.data.ContentResolverSavedVariablesReader(appContext),
                    enableAutoItemIconLookup = true,
                    computationContext = kotlinx.coroutines.Dispatchers.Default,
                    ioContext = kotlinx.coroutines.Dispatchers.IO,
                    askMaruSettingsStore = askMaruSettings,
                    askMaruCredentialStore = askMaruCredentials,
                    advisorClient = GeminiAdvisorClient(),
                    isOnlineProvider = isOnlineCheck
                )
            }
        }
    )

    // Warm canonical English item names, crowdsourced Forever drop rates, and verified item icon catalog on Dispatchers.IO without blocking startup.
    LaunchedEffect(appContext) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            com.example.domain.ItemDisplayResolver.warmFromUpgradeDb(appContext)
            com.example.domain.MakeGoldEngine.ensureForeverDropRatesLoaded(appContext.assets)
            WowItemIconCatalog.ensureLoaded(appContext.assets)
        }
    }

    // Retry any pending cloud-to-local migration automatically when connectivity returns.
    DisposableEffect(appContext, vm) {
        val cm = runCatching {
            appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        }.getOrNull()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                vm.onConnectivityRegained()
            }
        }
        val registered = if (cm != null) {
            runCatching {
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                cm.registerNetworkCallback(request, callback)
                true
            }.getOrDefault(false)
        } else {
            false
        }
        onDispose {
            if (registered && cm != null) {
                runCatching { cm.unregisterNetworkCallback(callback) }
            }
        }
    }

    MaruCompanionShell(viewModel = vm)
}

@Composable
internal fun MaruCompanionShell(viewModel: MaruViewModel) {
    val context = LocalContext.current
    val coroutineScope = androidx.compose.runtime.rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val foregroundResumeTick = rememberForegroundResumeTick()
    val snackbarHostState = remember { SnackbarHostState() }
    var returnTab by rememberSaveable { mutableStateOf(MaruTab.CAMPFIRE) }
    var addAltRequestNonce by rememberSaveable { mutableIntStateOf(0) }
    val linkedLuaFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.linkAndSyncLuaUris(uris.map { it.toString() })
        }
    }

    val exportTransferLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val payload = viewModel.buildPhoneTransferBundleJson()
            payload.onSuccess { json ->
                runCatching {
                    val out = context.contentResolver.openOutputStream(uri, "wt")
                        ?: context.contentResolver.openOutputStream(uri)
                        ?: error("Could not open destination file for writing.")
                    out.use { stream ->
                        stream.write(json.toByteArray(Charsets.UTF_8))
                        stream.flush()
                    }
                    val displayName = runCatching {
                        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { cursor ->
                                if (cursor.moveToFirst()) cursor.getString(0) else null
                            }
                    }.getOrNull()
                    viewModel.recordPhoneTransferExportResult(displayName, null)
                }.onFailure { err ->
                    viewModel.recordPhoneTransferExportResult(
                        fileName = null,
                        errorMessage = err.localizedMessage ?: "Failed to write transfer file."
                    )
                }
            }.onFailure { err ->
                viewModel.recordPhoneTransferExportResult(
                    fileName = null,
                    errorMessage = err.localizedMessage ?: "Failed to build transfer bundle."
                )
            }
        }
    }

    val importTransferLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                val input = context.contentResolver.openInputStream(uri)
                    ?: error("Could not open selected transfer file.")
                val bytes = input.use { stream ->
                    val buffer = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(16 * 1024)
                    var total = 0
                    while (true) {
                        val read = stream.read(chunk)
                        if (read <= 0) break
                        total += read
                        require(total <= PhoneTransferCodec.MAX_IMPORT_BYTES) {
                            "Transfer file is too large to import safely."
                        }
                        buffer.write(chunk, 0, read)
                    }
                    buffer.toByteArray()
                }
                bytes.toString(Charsets.UTF_8)
            }.onSuccess { rawJson ->
                viewModel.importPhoneTransferBundleJson(rawJson)
            }.onFailure { err ->
                viewModel.setPhoneTransferError(
                    err.localizedMessage ?: "Could not read selected file."
                )
            }
        }
    }

    fun readBoundedZipFromUri(uri: android.net.Uri, maxBytes: Int, label: String): Pair<ByteArray, String> {
        val displayName = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull().orEmpty()
        val input = context.contentResolver.openInputStream(uri)
            ?: error("Could not open selected $label ZIP.")
        val bytes = input.use { stream ->
            val buffer = java.io.ByteArrayOutputStream()
            val chunk = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = stream.read(chunk)
                if (read <= 0) break
                total += read
                require(total <= maxBytes) {
                    "Selected ZIP exceeds the ${maxBytes / (1024 * 1024)} MB safety limit."
                }
                buffer.write(chunk, 0, read)
            }
            buffer.toByteArray()
        }
        return bytes to displayName
    }

    val zipPickerMimeTypes = arrayOf(
        "application/zip",
        "application/x-zip-compressed",
        "application/octet-stream",
        "*/*"
    )

    val importPoiseZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        viewModel.beginPoiseZipImport("Importing Poise ZIP…")
        coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                readBoundedZipFromUri(uri, PoiseZipImporter.MAX_ZIP_BYTES, "Poise")
            }.onSuccess { (bytes, displayName) ->
                viewModel.previewPoiseZipImport(bytes, displayName)
            }.onFailure { err ->
                viewModel.setPoiseImportError(
                    err.localizedMessage ?: "Could not read selected Poise ZIP."
                )
            }
        }
    }
    val launchImportPoiseZip = {
        importPoiseZipLauncher.launch(zipPickerMimeTypes)
    }

    val importAttuneZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        viewModel.beginAttuneZipImport("Importing Attune ZIP…")
        coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                readBoundedZipFromUri(uri, AttuneZipImporter.MAX_ZIP_BYTES, "Attune")
            }.onSuccess { (bytes, displayName) ->
                viewModel.previewAttuneZipImport(bytes, displayName)
            }.onFailure { err ->
                viewModel.setAttuneImportError(
                    err.localizedMessage ?: "Could not read selected Attune ZIP."
                )
            }
        }
    }
    val launchImportAttuneZip = {
        importAttuneZipLauncher.launch(zipPickerMimeTypes)
    }
    val openCharacters = {
        if (uiState.selectedTab != MaruTab.ARMORY) returnTab = uiState.selectedTab
        addAltRequestNonce = 0
        viewModel.selectTab(MaruTab.ARMORY)
    }
    val openAddAlt = {
        if (uiState.selectedTab != MaruTab.ARMORY) returnTab = uiState.selectedTab
        viewModel.dismissArmoryPreview()
        addAltRequestNonce += 1
        viewModel.selectTab(MaruTab.ARMORY)
    }
    val campfireListState = rememberLazyListState()
    val makeGoldListState = rememberLazyListState()
    val marketListState = rememberLazyListState()
    val armoryListState = rememberLazyListState()
    val simListState = rememberLazyListState()
    val guildListState = rememberLazyListState()
    val askMaruListState = rememberLazyListState()

    val askMaruShortcutReady = uiState.askMaru.isReadyToChat
    val openAskMaruForItem: ((Int, String, Boolean, Boolean, Boolean) -> Unit)? =
        if (askMaruShortcutReady) {
            { itemId, itemName, isCraft, isFarm, isGearSwap ->
                val intentHint = when {
                    isCraft -> AskMaruIntent.CRAFTING
                    isFarm -> AskMaruIntent.FARMING
                    isGearSwap -> AskMaruIntent.GEAR
                    else -> AskMaruIntent.GOLD_MARKET
                }
                val prompt = when {
                    isCraft -> "Is crafting $itemName worth it right now based on my current snapshot?"
                    isFarm -> "Is farming $itemName a good use of time for my character right now?"
                    isGearSwap -> "Is $itemName worth buying as a gear upgrade for me right now?"
                    else -> "What should I watch out for with $itemName on the market right now?"
                }
                viewModel.inspectMarketItem(null)
                viewModel.openAskMaruWithPrompt(
                    prompt = prompt,
                    focus = AskMaruFocusContext(
                        itemId = itemId,
                        label = itemName,
                        intentHint = intentHint,
                        originLabel = "Item sheet"
                    )
                )
            }
        } else {
            null
        }

    LaunchedEffect(uiState.askMaru.isEnabled) {
        if (!uiState.askMaru.isEnabled && returnTab == MaruTab.ASK_MARU) {
            returnTab = MaruTab.CAMPFIRE
        }
    }
    var guildSearchQuery by rememberSaveable(uiState.activeCharacter?.id, uiState.selectedManualGuildKey) {
        mutableStateOf("")
    }
    var guildNearLevelOnly by rememberSaveable(uiState.activeCharacter?.id, uiState.selectedManualGuildKey) {
        mutableStateOf(false)
    }

    LaunchedEffect(uiState.statusMessage, uiState.errorBanner) {
        val msg = uiState.errorBanner ?: uiState.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.clearStatusMessage()
        }
    }

    // Back button behavior for overlays and secondary tabs
    BackHandler(
        enabled = uiState.settingsSheetOpen ||
            uiState.inspectedGuildmate != null ||
            uiState.inspectingMarketItemId != null ||
            uiState.quickPriceSheetOpen ||
            uiState.selectedTab != MaruTab.CAMPFIRE
    ) {
        when {
            uiState.settingsSheetOpen -> viewModel.openSettingsSheet(false)
            uiState.inspectedGuildmate != null -> viewModel.dismissGuildmateInspection()
            uiState.inspectingMarketItemId != null -> viewModel.inspectMarketItem(null)
            uiState.quickPriceSheetOpen -> viewModel.openQuickPriceSheet(false)
            uiState.selectedTab == MaruTab.ARMORY -> viewModel.selectTab(returnTab)
            uiState.selectedTab != MaruTab.CAMPFIRE -> viewModel.selectTab(MaruTab.CAMPFIRE)
        }
    }

    val mascotContext = MaruMascotContext(
        activeClass = uiState.activeCharacter?.wowClass,
        matchClassLook = uiState.appearance.matchMaruClassLook
    )

    // Lightweight metadata-only check for linked SavedVariables last-modified timestamps when
    // opening Settings or Gold (never reads or parses file contents automatically).
    LaunchedEffect(uiState.settingsSheetOpen, uiState.selectedTab, uiState.linkedLuaFiles.size) {
        if ((uiState.settingsSheetOpen || uiState.selectedTab == MaruTab.MAKE_GOLD) &&
            uiState.linkedLuaFiles.isNotEmpty()
        ) {
            viewModel.probeLinkedLuaModifiedTimestamps()
        }
    }

    val itemIconCatalogVersion by WowItemIconCatalog.catalogVersionFlow.collectAsStateWithLifecycle()
    val verifiedItemIcons by androidx.compose.runtime.produceState(
        initialValue = buildVerifiedItemIconRegistry(
            wowheadLookups = uiState.wowheadReagentLookups,
            equippedItems = uiState.characters.flatMap { it.equippedItems },
            catalogIconsByItemId = WowItemIconCatalog.iconsByItemId(),
            marketItems = emptyMap()
        ),
        keys = arrayOf(
            itemIconCatalogVersion,
            uiState.wowheadReagentLookups,
            uiState.characters,
            uiState.marketItems
        )
    ) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            buildVerifiedItemIconRegistry(
                wowheadLookups = uiState.wowheadReagentLookups,
                equippedItems = uiState.characters.flatMap { it.equippedItems },
                catalogIconsByItemId = WowItemIconCatalog.iconsByItemId(),
                marketItems = uiState.marketItems
            )
        }
    }

    MaruTheme(
        darkTheme = uiState.appearance.darkTheme,
        useClassColor = uiState.appearance.useClassColor,
        activeClass = uiState.activeCharacter?.wowClass,
        fontChoice = uiState.appearance.fontChoice
    ) {
        CompositionLocalProvider(
            LocalMaruMascot provides mascotContext,
            LocalVerifiedItemIcons provides verifiedItemIcons
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            ) {
                val isWideScreen = maxWidth >= 600.dp

                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = {
                        SnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier.navigationBarsPadding()
                        )
                    },
                    bottomBar = {
                        if (!isWideScreen) {
                            MaruBottomBar(
                                selectedTab = uiState.selectedTab,
                                onSelectTab = viewModel::selectTab,
                                askMaruEnabled = uiState.askMaru.isEnabled
                            )
                        }
                    }
                ) { innerPadding ->
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    ) {
                        if (isWideScreen) {
                            MaruSideRail(
                                selectedTab = uiState.selectedTab,
                                onSelectTab = viewModel::selectTab,
                                askMaruEnabled = uiState.askMaru.isEnabled
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .statusBarsPadding()
                        ) {
                            // Persistent Second-Screen Command Bar + 1-Tap Alt Switcher
                            MaruTopCommandBar(
                                uiState = uiState,
                                resetTimersFlow = viewModel.resetTimers,
                                onSelectCharacter = viewModel::selectCharacter,
                                onOpenArmory = openCharacters,
                                onAddAlt = openAddAlt,
                                onOpenSettings = { viewModel.openSettingsSheet(true) },
                                onOpenQuickPriceCheck = { viewModel.openQuickPriceSheet(true) }
                            )

                            // Active Tab Viewport (centered fluid width on tablets)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                Box(
                                    modifier = Modifier
                                        .widthIn(max = 760.dp)
                                        .fillMaxSize()
                                ) {
                                    when (uiState.selectedTab) {
                                        MaruTab.CAMPFIRE -> {
                                            val campfireNowMs = remember(
                                                viewModel,
                                                foregroundResumeTick,
                                                uiState.activeCharacter?.id,
                                                uiState.sessionSummary?.checked,
                                                uiState.sessionSummary?.gearObserved,
                                                uiState.marketLastSyncedMs,
                                                uiState.latestNewAhUpgradeMs,
                                                uiState.followedGuilds,
                                                uiState.lastAppOpenEpochMs
                                            ) { viewModel.currentClockMillis() }
                                            CampfireScreen(
                                                onSync = viewModel::syncAndCompare,
                                                uiState = uiState,
                                                onNavigateTab = { if (it == MaruTab.ARMORY) openCharacters() else viewModel.selectTab(it) },
                                                onOpenGold = { section ->
                                                    viewModel.updateMakeGoldFilter { it.copy(segment = section, searchQuery = "") }
                                                    viewModel.selectTab(MaruTab.MAKE_GOLD)
                                                },
                                                onOpenCraft = viewModel::openCraftFromCampfire,
                                                onOpenWatchItem = viewModel::openWatchFromCampfire,
                                                onPreviewFixInSim = { _, _ -> },
                                                onInspectMarketItem = viewModel::inspectMarketItem,
                                                onOpenQuickPriceCheck = { viewModel.openQuickPriceSheet(true) },
                                                onScanAhUpgrades = viewModel::scanAhUpgrades,
                                                onAdvanceFind = viewModel::advanceCampfireFind,
                                                onIgnoreFind = viewModel::ignoreCampfireFind,
                                                onClearIgnoredFinds = viewModel::clearIgnoredCampfireFinds,
                                                onFollowGuild = viewModel::followAndSyncGuild,
                                                onSyncFollowedGuild = viewModel::syncFollowedGuild,
                                                onInspectGuildmate = viewModel::inspectGuildmate,
                                                onOpenGuild = { viewModel.selectTab(MaruTab.GUILD) },
                                                onMarkGuildEventSeen = viewModel::markGuildEventSeen,
                                                onAcknowledgeArrival = viewModel::acknowledgeHearthArrival,
                                                onPinCampfireGreeting = viewModel::pinCampfireGreeting,
                                                onRecordMaruGreeting = viewModel::recordMaruGreetingVisible,
                                                onLoadItemPriceHistory = viewModel::loadItemPriceHistory,
                                                onLinkLuaFiles = { linkedLuaFilesLauncher.launch(arrayOf("*/*")) },
                                                onImportAttuneZip = launchImportAttuneZip,
                                                onSkipAttuneChain = viewModel::skipAttuneChain,
                                                onRestoreSkippedAttuneChains = viewModel::clearSkippedAttuneChains,
                                                nowMs = campfireNowMs,
                                                listState = campfireListState,
                                                onAskMaru = if (askMaruShortcutReady) {
                                                    { prompt, intentHint ->
                                                        viewModel.openAskMaruWithPrompt(
                                                            prompt = prompt,
                                                            focus = AskMaruFocusContext(
                                                                label = "Campfire",
                                                                intentHint = intentHint,
                                                                originLabel = "Campfire"
                                                            )
                                                        )
                                                    }
                                                } else null
                                            )
                                        }

                                        MaruTab.MAKE_GOLD -> MakeGoldScreen(
                                            uiState = uiState,
                                            listState = makeGoldListState,
                                            marketListState = marketListState,
                                            onUpdateFilter = viewModel::updateMakeGoldFilter,
                                            onRefreshMarket = { viewModel.refreshMarketAndNews() },
                                            onSaveProfessions = viewModel::saveCharacterProfessions,
                                            onSaveMaterialPresence = viewModel::saveCharacterMaterials,
                                            onPinFarm = viewModel::pinFarmOpportunity,
                                            onPinCraft = viewModel::pinCraftOpportunity,
                                            onUnpinPlan = viewModel::unpinGoldPlan,
                                            onInspectMarketItem = viewModel::inspectMarketItem,
                                            onSelectProfessionRange = viewModel::selectProfessionAndRange,
                                            onOpenArmory = openCharacters,
                                            onOpenQuickPriceCheck = { viewModel.openQuickPriceSheet(true) },
                                            onRecordMaterialVerdicts = viewModel::recordMaterialVerdicts,
                                            onToggleKnownRecipe = viewModel::setRecipeKnown,
                                            onLoadItemPriceHistory = viewModel::loadItemPriceHistory,
                                            onPickLinkedLuaFiles = { linkedLuaFilesLauncher.launch(arrayOf("*/*")) },
                                            onSyncAllLinkedLuaFiles = { viewModel.syncAllLinkedLuaFiles() },
                                            onSelectRadarSensitivity = viewModel::setMarketAlertSensitivity,
                                            onTogglePinRadarItem = viewModel::togglePinnedMarketAlertItem,
                                            onToggleWatchItem = viewModel::toggleWatchItem,
                                            onSnoozeRadarItem = { viewModel.snoozeMarketAlertItem(it) },
                                            onClearRadarSnoozes = viewModel::clearMarketAlertSnoozes,
                                            onAskMaruGold = if (askMaruShortcutReady) {
                                                { prompt, intentHint ->
                                                    viewModel.openAskMaruWithPrompt(
                                                        prompt = prompt,
                                                        focus = AskMaruFocusContext(
                                                            label = "Gold & Market",
                                                            intentHint = intentHint,
                                                            originLabel = "Gold"
                                                        )
                                                    )
                                                }
                                            } else null
                                        )

                                        MaruTab.ARMORY -> ArmoryScreen(
                                            uiState = uiState,
                                            onSelectCharacter = viewModel::selectCharacter,
                                            onDeleteCharacter = viewModel::deleteCharacter,
                                            onPreviewArmoryUrl = viewModel::previewArmoryUrl,
                                            onConfirmMarket = viewModel::confirmArmoryMarket,
                                            onConfirmSaveArmoryPreview = viewModel::confirmSaveArmoryPreview,
                                            onSaveArmoryLinkOnly = viewModel::saveArmoryLinkOnly,
                                            onDismissArmoryPreview = viewModel::dismissArmoryPreview,
                                            onRefreshSavedArmory = viewModel::refreshSavedArmoryProfile,
                                            onImportText = viewModel::importCharacterFromText,
                                            onUpdateRegionRulesetFaction = viewModel::updateRegionRulesetFaction,
                                            onOpenSimTab = { viewModel.selectTab(MaruTab.SIM) },
                                            onBack = { viewModel.selectTab(returnTab) },
                                            onCreateLocalCharacter = viewModel::createLocalCharacter,
                                            onSetMainCharacter = viewModel::setMainCharacter,
                                            addAltRequestNonce = addAltRequestNonce,
                                            onConsumeAddAltRequest = { addAltRequestNonce = 0 },
                                            listState = armoryListState,
                                            onInspectReagent = viewModel::inspectMarketItem,
                                            onSearchArmoryCharacters = viewModel::searchArmoryCharacters,
                                            onClearArmorySearch = viewModel::clearArmoryCharacterSearch,
                                            onSearchArmoryGuilds = viewModel::searchArmoryGuilds,
                                            onFollowGuild = viewModel::followAndSyncGuild,
                                            onSyncFollowedGuild = viewModel::syncFollowedGuild,
                                            onUnfollowGuild = viewModel::unfollowGuild,
                                            onLoadItemPriceHistory = viewModel::loadItemPriceHistory
                                        )

                                        MaruTab.SIM -> SimScreen(
                                            uiState = uiState,
                                            onOpenArmory = openCharacters,
                                            onSetLeveling = viewModel::setLeveling,
                                            onSetPlayIntent = { intent ->
                                                uiState.activeCharacter?.let { viewModel.setPlayIntent(it.id, intent) }
                                            },
                                            onScanAhUpgrades = viewModel::scanAhUpgrades,
                                            onLoadItemPriceHistory = viewModel::loadItemPriceHistory,
                                            onToggleWatchItem = { itemId ->
                                                viewModel.toggleWatchItem(
                                                    itemId = itemId,
                                                    sourceKind = com.example.domain.WatchSourceKind.GEAR
                                                )
                                            },
                                            onImportPoiseZip = launchImportPoiseZip,
                                            onSetUsePoiseWeights = { enabled ->
                                                uiState.activeCharacter?.let { viewModel.setUsePoiseWeights(it.id, enabled) }
                                            },
                                            onSetPoiseScaleKey = { scaleKey ->
                                                uiState.activeCharacter?.let { viewModel.setPoiseScaleKey(it.id, scaleKey) }
                                            },
                                            onClearPoiseImportError = viewModel::clearPoiseImportError,
                                            onClearPoiseImportStatus = viewModel::clearPoiseImportStatus,
                                            listState = simListState,
                                            onAskMaruUpgrades = if (askMaruShortcutReady) {
                                                {
                                                    viewModel.openAskMaruWithPrompt(
                                                        prompt = "Which AH gear upgrade should I prioritize first for my character?",
                                                        focus = AskMaruFocusContext(
                                                            label = "Gear Upgrades",
                                                            intentHint = AskMaruIntent.GEAR,
                                                            originLabel = "Gear"
                                                        )
                                                    )
                                                }
                                            } else null,
                                            onAskMaruAboutItem = openAskMaruForItem
                                        )

                                        MaruTab.GUILD -> {
                                            val guildNowMs = remember(
                                                viewModel,
                                                foregroundResumeTick,
                                                uiState.activeCharacter?.id,
                                                uiState.followedGuilds,
                                                uiState.cachedGuildMemberProfiles,
                                                uiState.selectedManualGuildKey
                                            ) { viewModel.currentClockMillis() }
                                            GuildScreen(
                                                uiState = uiState,
                                                searchQuery = guildSearchQuery,
                                                onSearchQueryChange = { guildSearchQuery = it },
                                                nearLevelOnly = guildNearLevelOnly,
                                                onNearLevelOnlyChange = { guildNearLevelOnly = it },
                                                onBack = { viewModel.selectTab(MaruTab.CAMPFIRE) },
                                                onFollowGuild = viewModel::followAndSyncGuild,
                                                onSyncGuild = viewModel::syncFollowedGuild,
                                                onSelectManualGuild = viewModel::selectManualGuild,
                                                onInspectGuildmate = viewModel::inspectGuildmate,
                                                onOpenArmory = openCharacters,
                                                onSetGuildPairing = viewModel::setGuildPairing,
                                                onRefreshGuildProfiles = { guildKey ->
                                                    viewModel.refreshRosterDetails(guildKey)
                                                },
                                                onSearchGuilds = viewModel::searchArmoryGuilds,
                                                onUnfollowGuild = viewModel::unfollowGuild,
                                                onAcknowledgeGuildHallEvent = viewModel::acknowledgeHearthArrival,
                                                listState = guildListState,
                                                nowMs = guildNowMs
                                            )
                                        }

                                        MaruTab.ASK_MARU -> {
                                            if (uiState.askMaru.isEnabled) {
                                                com.example.ui.screens.AskMaruScreen(
                                                    uiState = uiState,
                                                    onDraftChange = viewModel::updateAskMaruDraft,
                                                    onSendMessage = viewModel::sendAskMaruMessage,
                                                    onStopRequest = viewModel::stopAskMaruRequest,
                                                    onRetryMessage = viewModel::retryAskMaruMessage,
                                                    onClearConversation = viewModel::clearAskMaruConversation,
                                                    onClearFocus = viewModel::clearAskMaruFocus,
                                                    onOpenSettings = viewModel::requestOpenAskMaruSettings,
                                                    onInspectMarketItem = viewModel::inspectMarketItem,
                                                    listState = askMaruListState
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

            // 1-Tap Quick Price Check Bottom Sheet
            if (uiState.quickPriceSheetOpen) {
                QuickPriceCheckSheet(
                    marketItems = uiState.marketItems,
                    onSelectItem = { itemId -> viewModel.inspectMarketItem(itemId) },
                    onDismiss = { viewModel.openQuickPriceSheet(false) }
                )
            }

            // Unified Offline Item Sheet (Market, Quick Price, Gold, Crafting & Armory)
            uiState.inspectingMarketItemId?.let { inspectedId ->
                val activeHeroId = uiState.activeCharacter?.id.orEmpty()
                val sheetData = com.example.ui.components.buildUnifiedItemSheetData(
                    itemId = inspectedId,
                    uiState = uiState,
                    onToggleWatch = { id, name, kind, note ->
                        viewModel.toggleWatchItem(
                            itemId = id,
                            itemName = name,
                            sourceKind = kind,
                            sourceNote = note
                        )
                    },
                    onTogglePinCraft = { craftOpp ->
                        viewModel.toggleWatchItem(
                            itemId = craftOpp.spec.finishedItemId,
                            itemName = craftOpp.spec.name,
                            sourceKind = com.example.domain.WatchSourceKind.CRAFT,
                            sourceNote = craftOpp.spec.profession
                        )
                    },
                    onOpenCraft = { craftOpp ->
                        viewModel.openCraftFromCampfire(
                            craftOpp.spec.finishedItemId,
                            craftOpp.spec.name,
                            craftOpp.spec.cooldownMinutes != null
                        )
                    },
                    onFindFarm = { itemName ->
                        viewModel.updateMakeGoldFilter {
                            it.copy(
                                segment = com.example.domain.MakeGoldSegment.MARKET,
                                marketCategory = "Farmable",
                                searchQuery = itemName
                            )
                        }
                        viewModel.selectTab(MaruTab.MAKE_GOLD)
                    },
                    onInspectReagent = viewModel::inspectMarketItem,
                    onOpenDropTable = { farmOpp ->
                        com.example.ui.screens.openDropTableInBrowser(context, farmOpp.dropObservation.sourceReferenceUrl)
                    },
                    onTogglePinFarm = { farmOpp ->
                        viewModel.toggleWatchItem(
                            itemId = farmOpp.spec.primaryItemId,
                            itemName = farmOpp.spec.primaryItemName,
                            sourceKind = com.example.domain.WatchSourceKind.FARM,
                            sourceNote = "${farmOpp.dropObservation.sourceName} · ${farmOpp.dropObservation.zone}"
                        )
                    },
                    onToggleKnownRecipe = activeHeroId.takeIf { it.isNotBlank() }?.let { charId ->
                        { recipeId, known -> viewModel.setRecipeKnown(charId, recipeId, known) }
                    },
                    isOffline = !uiState.isLiveMarketApi && uiState.marketLastSyncedMs > 0L,
                    priceHistory = uiState.inspectedItemHistory,
                    showPriceHistory = true
                )
                com.example.ui.components.MaruItemDetailSheet(
                    data = sheetData,
                    onDismiss = { viewModel.inspectMarketItem(null) },
                    onAskMaruAboutItem = openAskMaruForItem
                )
            }

            // Read-only Guildmate Inspection Sheet (explicit opt-in to add as character + local planning notes)
            uiState.inspectedGuildmate?.let { inspected ->
                val expectedId = "armory_${inspected.region.code.lowercase()}_${inspected.member.normalizedSlug.replace('-', '_')}"
                val alreadySaved = uiState.characters.any { ch ->
                    ch.id.equals(expectedId, ignoreCase = true) ||
                        (ch.name.equals(inspected.member.name, ignoreCase = true) && ch.region == inspected.region)
                }
                val memberKey = com.example.data.GuildPlanning.memberKey(inspected.region, inspected.member.normalizedSlug)
                val note = uiState.guildMemberPlanningNotes[memberKey]
                val activeChar = uiState.activeCharacter
                val guildSelection = com.example.data.GuildLedger.resolveActiveGuildSelection(
                    activeCharacter = activeChar,
                    savedArmoryProfile = uiState.savedArmoryProfile,
                    followedGuilds = uiState.followedGuilds,
                    fallbackRegion = uiState.region,
                    manualSelectedGuildKey = uiState.selectedManualGuildKey
                )
                val resolvedGuildKey = guildSelection.resolvedGuild?.guildKey
                val currentPairing = if (resolvedGuildKey != null && activeChar != null) {
                    uiState.guildPairings[com.example.data.GuildPlanning.pairingKey(resolvedGuildKey, activeChar.id)]
                } else null
                val isPaired = currentPairing?.partnerMemberSlug.equals(inspected.member.normalizedSlug, ignoreCase = true)
                val isSelf = activeChar != null && activeChar.name.equals(inspected.member.name, ignoreCase = true) && activeChar.region == inspected.region

                com.example.ui.components.GuildmateReadOnlySheet(
                    state = inspected,
                    marketItems = uiState.marketItems,
                    alreadySavedAsCharacter = alreadySaved,
                    onAddAsMyCharacter = viewModel::addInspectedGuildmateAsCharacter,
                    onDismiss = viewModel::dismissGuildmateInspection,
                    planningNote = note,
                    activeCharacterName = activeChar?.name,
                    isPairedWithActive = isPaired,
                    isActiveCharacterSelf = isSelf,
                    onUpdatePlanningNote = { owner, usualRole, secondaryRole ->
                        viewModel.setGuildMemberPlanningNote(
                            region = inspected.region,
                            characterSlug = inspected.member.normalizedSlug,
                            owner = owner,
                            usualRole = usualRole,
                            secondaryRole = secondaryRole
                        )
                    },
                    onTogglePairWithActive = if (resolvedGuildKey != null && activeChar != null && !isSelf) {
                        {
                            viewModel.setGuildPairing(
                                guildKey = resolvedGuildKey,
                                activeCharacterId = activeChar.id,
                                partnerMemberSlug = if (isPaired) null else inspected.member.normalizedSlug,
                                nextPlayNote = currentPairing?.nextPlayNote.orEmpty()
                            )
                        }
                    } else null
                )
            }

            // Appearance & Optional Google Backup Settings Sheet
            if (uiState.settingsSheetOpen) {
                val settingsActiveChar = uiState.activeCharacter
                val settingsGuildSelection = com.example.data.GuildLedger.resolveActiveGuildSelection(
                    activeCharacter = settingsActiveChar,
                    savedArmoryProfile = uiState.savedArmoryProfile,
                    followedGuilds = uiState.followedGuilds,
                    fallbackRegion = uiState.region,
                    manualSelectedGuildKey = uiState.selectedManualGuildKey
                )
                val settingsGuild = settingsGuildSelection.resolvedGuild
                val settingsGuildKey = settingsGuild?.guildKey ?: uiState.selectedManualGuildKey ?: uiState.followedGuilds.firstOrNull()?.guildKey
                val settingsActiveSlug = remember(settingsActiveChar?.name) {
                    settingsActiveChar?.name?.let { com.example.data.GuildLedger.slugify(it) }
                }
                val settingsResolvedMembers: List<com.example.data.ResolvedGuildMember> = remember(
                    settingsGuild,
                    settingsActiveChar?.id,
                    settingsActiveChar?.name,
                    settingsActiveSlug,
                    uiState.savedArmoryProfiles,
                    uiState.allProfessionProfiles,
                    uiState.cachedGuildMemberProfiles,
                    uiState.guildMemberPlanningNotes
                ) {
                    settingsGuild?.let { g ->
                        com.example.data.GuildPlanning.resolveGuildMembers(
                            guild = g,
                            activeCharacterId = settingsActiveChar?.id,
                            activeCharacterName = settingsActiveChar?.name,
                            activeCharacterSlug = settingsActiveSlug,
                            savedArmoryProfiles = uiState.savedArmoryProfiles,
                            professionProfiles = uiState.allProfessionProfiles,
                            cachedMemberProfiles = uiState.cachedGuildMemberProfiles,
                            planningNotes = uiState.guildMemberPlanningNotes
                        )
                    }.orEmpty()
                }
                val settingsOwnedSlugs = remember(settingsResolvedMembers, settingsGuild?.region, uiState.characters) {
                    settingsResolvedMembers.filter { resolved ->
                        resolved.isOwnActiveCharacter || com.example.data.GuildPlanning.isOwnedCharacterMatch(
                            memberName = resolved.member.name,
                            memberSlug = resolved.member.normalizedSlug,
                            guildRegion = settingsGuild?.region,
                            ownedCharacters = uiState.characters
                        )
                    }.mapTo(mutableSetOf()) { it.member.normalizedSlug }
                }
                val settingsPairing = if (settingsGuildKey != null && settingsActiveChar != null) {
                    uiState.guildPairings[com.example.data.GuildPlanning.pairingKey(settingsGuildKey, settingsActiveChar.id)]
                } else null
                val settingsPairedMember = remember(settingsPairing, settingsResolvedMembers, settingsOwnedSlugs) {
                    val partnerSlug = settingsPairing?.partnerMemberSlug?.lowercase(java.util.Locale.ROOT)
                    if (partnerSlug != null && partnerSlug !in settingsOwnedSlugs) {
                        settingsResolvedMembers.firstOrNull { it.member.normalizedSlug == partnerSlug }
                    } else null
                }
                val settingsCandidates = remember(settingsResolvedMembers, settingsOwnedSlugs) {
                    settingsResolvedMembers.filterNot {
                        it.isOwnActiveCharacter || it.member.normalizedSlug in settingsOwnedSlugs
                    }
                }

                SettingsBottomSheet(
                    enchantReminders = uiState.enchantReminders,
                    onEnchantReminders = viewModel::setEnchantReminders,
                    ignoreRareTrinketsRingsRelicsForUpgradePrompts = uiState.ignoreRareTrinketsRingsRelicsForUpgradePrompts,
                    onIgnoreRareTrinketsRingsRelicsForUpgradePrompts = viewModel::setIgnoreRareTrinketsRingsRelicsForUpgradePrompts,
                    professionNames = uiState.activeProfessionProfile?.professions.orEmpty().map { it.name },
                    levelingSelection = uiState.levelingSelection,
                    onLevelingProfession = { name, enabled ->
                        uiState.activeCharacter?.let { viewModel.setLevelingProfession(it.id, name, enabled) }
                    },
                    appearance = uiState.appearance,
                    activeClass = uiState.activeCharacter?.wowClass,
                    activeCharacterName = uiState.activeCharacter?.name,
                    activePlayIntent = uiState.activePlayIntent,
                    onSetPlayIntent = { intent ->
                        uiState.activeCharacter?.let { viewModel.setPlayIntent(it.id, intent) }
                    },
                    characters = uiState.characters,
                    mainCharacterId = uiState.mainCharacterId,
                    onSetMainCharacter = viewModel::setMainCharacter,
                    region = uiState.region,
                    ruleset = uiState.ruleset,
                    faction = uiState.faction,
                    onUpdateRegionRulesetFaction = viewModel::updateRegionRulesetFaction,
                    onSetUseClassColor = viewModel::setUseClassColor,
                    onSetMatchMaruLook = viewModel::setMatchMaruClassLook,
                    onSetDarkTheme = viewModel::setDarkTheme,
                    onSetShowResetTimers = viewModel::setShowResetTimers,
                    onSetAppFontChoice = viewModel::setAppFontChoice,
                    onDismiss = { viewModel.openSettingsSheet(false) },
                    signedInGoogleUid = uiState.signedInGoogleUid,
                    cloudBackupMetadata = uiState.cloudBackupMetadata,
                    isCloudBackupBusy = uiState.isCloudBackupBusy,
                    cloudBackupStatus = uiState.cloudBackupStatus,
                    cloudBackupError = uiState.cloudBackupError,
                    onGoogleSignedInForBackup = viewModel::onGoogleSignedInForBackup,
                    onBackUpNow = { viewModel.backupNowToCloud() },
                    onRestoreFromGoogle = viewModel::restoreFromGoogle,
                    onDisconnectGoogleBackup = {
                        viewModel.disconnectGoogleBackup { signOutUser(context) }
                    },
                    isPhoneTransferBusy = uiState.isPhoneTransferBusy,
                    phoneTransferStatus = uiState.phoneTransferStatus,
                    phoneTransferError = uiState.phoneTransferError,
                    onExportTransferFile = {
                        exportTransferLauncher.launch(PhoneTransferCodec.suggestedFileName())
                    },
                    onImportTransferFile = {
                        importTransferLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                    },
                    followedGuilds = uiState.followedGuilds,
                    activeGuildKey = settingsGuildKey,
                    onSelectGuild = viewModel::selectManualGuild,
                    onSearchGuilds = viewModel::searchArmoryGuilds,
                    onFollowGuild = viewModel::followAndSyncGuild,
                    onUnfollowGuild = viewModel::unfollowGuild,
                    activeCharacterId = settingsActiveChar?.id,
                    activePairing = settingsPairing,
                    pairedMember = settingsPairedMember,
                    partnerCandidates = settingsCandidates,
                    onSetGuildPairing = viewModel::setGuildPairing,
                    guildSearchResults = uiState.guildSearchResults,
                    isSearchingGuilds = uiState.isSearchingGuilds,
                    guildSearchError = uiState.guildSearchError,
                    guildSearchHasRun = uiState.guildSearchHasRun,
                    syncingGuildKey = uiState.syncingGuildKey,
                    linkedLuaFiles = uiState.linkedLuaFiles,
                    linkedLuaSourceModifiedMsByUri = uiState.linkedLuaSourceModifiedMsByUri,
                    unresolvedLuaRelinkHints = uiState.unresolvedLuaRelinkHints,
                    isSyncingLinkedLuaFiles = uiState.isSyncingLinkedLuaFiles,
                    linkedLuaSyncSummary = uiState.linkedLuaSyncSummary,
                    onPickLinkedLuaFiles = { linkedLuaFilesLauncher.launch(arrayOf("*/*")) },
                    onSyncAllLinkedLuaFiles = { viewModel.syncAllLinkedLuaFiles() },
                    onRemoveLinkedLuaFile = viewModel::removeLinkedLuaFile,
                    poisePackage = uiState.poisePackage,
                    activePoiseSelection = uiState.activePoiseSelection,
                    poiseImportState = uiState.poiseImportState,
                    poiseImportStatus = uiState.poiseImportStatus,
                    poiseImportError = uiState.poiseImportError,
                    isImportingPoiseZip = uiState.isImportingPoiseZip,
                    onImportPoiseZip = launchImportPoiseZip,
                    onSetUsePoiseWeights = { enabled ->
                        uiState.activeCharacter?.let { viewModel.setUsePoiseWeights(it.id, enabled) }
                    },
                    onSetPoiseScaleKey = { scaleKey ->
                        uiState.activeCharacter?.let { viewModel.setPoiseScaleKey(it.id, scaleKey) }
                    },
                    onClearPoiseImportError = viewModel::clearPoiseImportError,
                    onClearPoiseImportStatus = viewModel::clearPoiseImportStatus,
                    attunePackage = uiState.attunePackage,
                    attuneImportState = uiState.attuneImportState,
                    attuneImportStatus = uiState.attuneImportStatus,
                    attuneImportError = uiState.attuneImportError,
                    isImportingAttuneZip = uiState.isImportingAttuneZip,
                    onImportAttuneZip = launchImportAttuneZip,
                    onClearAttuneImportError = viewModel::clearAttuneImportError,
                    onClearAttuneImportStatus = viewModel::clearAttuneImportStatus,
                    skippedAttuneChainIds = uiState.skippedAttuneChainIds,
                    onRestoreSkippedAttuneChains = viewModel::clearSkippedAttuneChains,
                    askMaruState = uiState.askMaru,
                    onSetAskMaruEnabled = viewModel::setAskMaruEnabled,
                    onSaveAskMaruApiKey = viewModel::saveAskMaruApiKey,
                    onRemoveAskMaruApiKey = viewModel::removeAskMaruApiKey,
                    onSetAskMaruModel = viewModel::setAskMaruModel,
                    onSetAskMaruDailyLimit = viewModel::setAskMaruDailyLimit,
                    onSetAskMaruIncludeMemory = viewModel::setAskMaruIncludeMemory,
                    onTestAskMaruConnection = viewModel::testAskMaruConnection,
                    onClearAllAskMaruConversations = viewModel::clearAllAskMaruConversations,
                    onConsumeOpenAskMaruSettingsRequest = viewModel::consumeOpenAskMaruSettingsRequest
                )
            }

            uiState.pendingPoiseImport?.let { pending ->
                val diff = pending.diff
                val isUpdate = diff.previousVersion != null
                AlertDialog(
                    onDismissRequest = viewModel::dismissPendingPoiseImport,
                    modifier = Modifier.testTag("poise_import_confirm_dialog"),
                    title = {
                        Text(
                            text = if (isUpdate) "Update Poise weights?" else "Import Poise weights?",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = if (isUpdate) {
                                    "Version: v${diff.previousVersion} → v${diff.incomingVersion}\n" +
                                        "Defaults revision: ${diff.previousDefaultsRevision} → ${diff.incomingDefaultsRevision}\n" +
                                        "Scales loaded: ${pending.incomingPackage.totalScaleCount}"
                                } else {
                                    "Version: v${diff.incomingVersion}\n" +
                                        "Defaults revision: ${diff.incomingDefaultsRevision}\n" +
                                        "Scales loaded: ${pending.incomingPackage.totalScaleCount}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (pending.sourceFileName.isNotBlank()) {
                                Text(
                                    text = "File: ${pending.sourceFileName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isUpdate) {
                                HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                                if (diff.changedScales.isEmpty() && !diff.scalingRulesChanged) {
                                    Text(
                                        text = "No scale weight or rule changes detected compared to your current Poise weights.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    if (diff.changedScales.isNotEmpty()) {
                                        Text(
                                            text = "Changed scales (${diff.changedScales.size}):",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        diff.changedScales.take(12).forEach { scaleDiff ->
                                            val kindPrefix = when (scaleDiff.changeKind) {
                                                PoiseScaleDiffKind.ADDED -> "Added"
                                                PoiseScaleDiffKind.UPDATED -> "Updated"
                                                PoiseScaleDiffKind.REMOVED -> "Removed"
                                            }
                                            val detailSummary = buildList {
                                                scaleDiff.weightChanges.take(4).forEach { wc ->
                                                    val oldTxt = wc.previous?.let { PoisePackageDiff.formatWeight(it) } ?: "—"
                                                    val newTxt = wc.incoming?.let { PoisePackageDiff.formatWeight(it) } ?: "—"
                                                    add("${wc.statKey} $oldTxt→$newTxt")
                                                }
                                                if (scaleDiff.weightChanges.size > 4) {
                                                    add("+${scaleDiff.weightChanges.size - 4} more")
                                                }
                                                scaleDiff.talentChanges.take(2).forEach { add(it) }
                                            }.joinToString(", ")
                                            Text(
                                                text = buildString {
                                                    append("• $kindPrefix ${scaleDiff.wowClass.displayName} ${scaleDiff.scaleName}")
                                                    if (detailSummary.isNotBlank()) append(": $detailSummary")
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (diff.changedScales.size > 12) {
                                            Text(
                                                text = "+${diff.changedScales.size - 12} more scale changes",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    if (diff.scalingRuleNotes.isNotEmpty()) {
                                        Text(
                                            text = "Scaling rules:",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        diff.scalingRuleNotes.forEach { note ->
                                            Text(
                                                text = "• $note",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = "Your per-character Poise selections will be kept, and Gear & Campfire AH recommendations will refresh with the new weights.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Text(
                                    text = "Stored locally on this phone. After importing, toggle Poise weights on for any character (Shaman, Priest, or other classes) in Settings or Gear.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = viewModel::confirmPendingPoiseImport,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("poise_import_confirm_apply")
                        ) {
                            Text(if (isUpdate) "Apply update" else "Apply Poise weights")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = viewModel::dismissPendingPoiseImport,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("poise_import_confirm_cancel")
                        ) {
                            Text("Cancel")
                        }
                    }
                )
            }

            uiState.pendingAttuneImport?.let { pending ->
                val diff = pending.diff
                val isUpdate = diff.previousVersion != null
                val incomingPkg = pending.incomingPackage
                val hasDetailedChanges = diff.addedChainNames.isNotEmpty() ||
                    diff.removedChainNames.isNotEmpty() ||
                    diff.chainChanges.isNotEmpty() ||
                    diff.stepChanges.isNotEmpty() ||
                    diff.chainNameChanged ||
                    diff.minLevelChanged
                var showChangeDetails by remember(pending) { mutableStateOf(false) }

                val dialogTitle = when {
                    !isUpdate -> "Import Attune definitions?"
                    diff.isIdenticalReimport -> "Attune is up to date"
                    diff.isSameVersionReimport && diff.hasDefinitionChanges -> "Updated quest information available"
                    else -> "Update Attune definitions?"
                }

                AlertDialog(
                    onDismissRequest = viewModel::dismissPendingAttuneImport,
                    modifier = Modifier.testTag("attune_import_confirm_dialog"),
                    title = {
                        Text(
                            text = dialogTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            when {
                                !isUpdate -> {
                                    val chainSummaryLines = if (incomingPkg.chainCount > 1) {
                                        "Chains: ${incomingPkg.chainCount} dungeons & attunements\n" +
                                            "Verified steps: ${incomingPkg.totalActionableStepCount}"
                                    } else {
                                        "Chain: ${incomingPkg.chain.chainName} (Lv ${incomingPkg.chain.minLevel}+)\n" +
                                            "Verified steps: ${incomingPkg.actionableStepCount}"
                                    }
                                    Text(
                                        text = "Attune ${diff.incomingVersion}\n$chainSummaryLines",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                diff.isIdenticalReimport -> {
                                    Text(
                                        text = "Attune ${diff.incomingVersion} matches your saved definitions. No quest or dungeon changes were found.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                diff.isSameVersionReimport && diff.hasDefinitionChanges -> {
                                    Text(
                                        text = "Attune ${diff.incomingVersion} · ${diff.compactCountsSummary}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }

                                else -> {
                                    Text(
                                        text = "Attune ${diff.previousVersion} → ${diff.incomingVersion}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (diff.hasDefinitionChanges) {
                                            diff.compactCountsSummary
                                        } else {
                                            "No gameplay definition changes detected."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            if (incomingPkg.warnings.isNotEmpty()) {
                                incomingPkg.warnings.forEach { warning ->
                                    Text(
                                        text = "Note: $warning",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.maruColors.volatilityAmber
                                    )
                                }
                            }

                            if ((isUpdate && hasDetailedChanges) ||
                                pending.sourceFileName.isNotBlank() ||
                                incomingPkg.skippedChainBreakdown.isNotEmpty()
                            ) {
                                TextButton(
                                    onClick = { showChangeDetails = !showChangeDetails },
                                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                                    modifier = Modifier
                                        .heightIn(min = 32.dp)
                                        .testTag("attune_import_details_toggle")
                                ) {
                                    Text(
                                        text = if (showChangeDetails) "Hide change details" else "Show change details",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            if (showChangeDetails) {
                                HorizontalDivider(color = MaterialTheme.maruColors.cardBorder)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("attune_import_details_content"),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    if (pending.sourceFileName.isNotBlank()) {
                                        Text(
                                            text = "File: ${pending.sourceFileName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (isUpdate && hasDetailedChanges) {
                                        if (diff.addedChainNames.isNotEmpty()) {
                                            Text(
                                                text = "• Added chains: ${diff.addedChainNames.joinToString(", ")}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (diff.removedChainNames.isNotEmpty()) {
                                            Text(
                                                text = "• Removed chains: ${diff.removedChainNames.joinToString(", ")}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (diff.chainChanges.isNotEmpty()) {
                                            diff.chainChanges.take(12).forEach { chainDiff ->
                                                Text(
                                                    text = "• ${chainDiff.summary}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (diff.chainChanges.size > 12) {
                                                Text(
                                                    text = "+${diff.chainChanges.size - 12} more chain updates",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        } else {
                                            if (diff.chainNameChanged) {
                                                Text(
                                                    text = "• Chain name: ${diff.previousChainName} → ${diff.incomingChainName}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (diff.minLevelChanged) {
                                                Text(
                                                    text = "• Minimum level: Lv ${diff.previousMinLevel} → Lv ${diff.incomingMinLevel}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        if (diff.stepChanges.isNotEmpty()) {
                                            Text(
                                                text = "Changed steps (${diff.stepChanges.size}):",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            diff.stepChanges.take(12).forEach { stepDiff ->
                                                Text(
                                                    text = "• ${stepDiff.summary}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (diff.stepChanges.size > 12) {
                                                Text(
                                                    text = "+${diff.stepChanges.size - 12} more step changes",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                    if (incomingPkg.skippedChainBreakdown.isNotEmpty()) {
                                        incomingPkg.skippedChainBreakdown.take(5).forEach { bucket ->
                                            val samples = if (bucket.sampleChains.isNotEmpty()) {
                                                " (${bucket.sampleChains.joinToString(", ")})"
                                            } else {
                                                ""
                                            }
                                            Text(
                                                text = "• ${bucket.reasonLabel}: ${bucket.count}$samples",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            Text(
                                text = if (isUpdate) {
                                    "Your linked Attune.lua file, character progress, skipped chains, and Campfire memories stay untouched."
                                } else {
                                    "Only the validated chain definitions and addon version are saved on this phone. Your linked Attune.lua progress stays untouched."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isUpdate) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = viewModel::confirmPendingAttuneImport,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("attune_import_confirm_apply")
                        ) {
                            Text(
                                when {
                                    !isUpdate -> "Apply Attune definitions"
                                    diff.isIdenticalReimport -> "Done"
                                    else -> "Apply update"
                                }
                            )
                        }
                    },
                    dismissButton = if (diff.isIdenticalReimport) {
                        null
                    } else {
                        {
                            TextButton(
                                onClick = viewModel::dismissPendingAttuneImport,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("attune_import_confirm_cancel")
                            ) {
                                Text("Cancel")
                            }
                        }
                    }
                )
            }
        }
    }
}

@Composable
internal fun MaruTopCommandBar(
    uiState: MaruUiState,
    onSelectCharacter: (String) -> Unit,
    onOpenArmory: () -> Unit,
    onAddAlt: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenQuickPriceCheck: () -> Unit = {},
    resetTimersFlow: StateFlow<List<ResetTimerInfo>>? = null
) {
    var characterMenuExpanded by remember { mutableStateOf(false) }
    val liveResetTimers = resetTimersFlow?.collectAsStateWithLifecycle()?.value

    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.75.dp, MaterialTheme.maruColors.cardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val fontScale = androidx.compose.ui.platform.LocalDensity.current.fontScale
            val stackActionsBelowBrand = maxWidth < 332.dp || fontScale >= 1.45f
            val nextReset = (liveResetTimers ?: uiState.resetTimers)
                .firstOrNull()
                .takeIf { uiState.appearance.showResetTimers }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                // Row 1: Integrated Shiba-eared "Maru" Expressway addon wordmark on left, Quick Price & Settings on right
                val brandWithEmblem: @Composable (Modifier) -> Unit = { rowModifier ->
                    Row(
                        modifier = rowModifier,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        com.example.ui.components.MaruHeaderBrandLockup(
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                val headerActions: @Composable () -> Unit = {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(0.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(0.dp)
                        ) {
                            IconButton(
                                onClick = onOpenQuickPriceCheck,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("open_quick_price_check_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "Quick price check",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = onOpenSettings,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("open_settings_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Settings,
                                    contentDescription = "Appearance and realm settings",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        if (nextReset != null) {
                            Text(
                                text = "Reset · ${com.example.domain.formatDurationCountdown(nextReset.remainingMillis)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.maruColors.mutedText,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .testTag("top_bar_reset_countdown")
                            )
                        }
                    }
                }

                if (stackActionsBelowBrand) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        brandWithEmblem(Modifier.fillMaxWidth())
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            headerActions()
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        brandWithEmblem(Modifier.weight(1f))
                        headerActions()
                    }
                }

                // Row 2: Single Clearly Labeled Active-Character Selector (houses all alts & Add alt inside)
                val activeChar = uiState.activeCharacter
                val activeIsMain = activeChar != null && uiState.characters.size > 1 && activeChar.id == uiState.mainCharacterId
                val isDarkBarSurface = MaterialTheme.colorScheme.surface.luminance() <= 0.5f
                val switcherBorderColor = activeChar?.wowClass?.let {
                    wowClassBorderAccent(it, isDarkBarSurface).copy(alpha = 0.55f)
                } ?: MaterialTheme.maruColors.cardBorder
                Box(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        onClick = { characterMenuExpanded = true },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                        border = BorderStroke(1.25.dp, switcherBorderColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("top_bar_character_selector")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                        if (activeChar != null) {
                            // Circular class portrait + official class accent ring
                            val activeClassRing = wowClassBorderAccent(activeChar.wowClass, isDarkBarSurface)
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .border(1.5.dp, activeClassRing, CircleShape)
                            ) {
                                Image(
                                    painter = painterResource(
                                        MaruMascotResolver.resolveDrawableRes(
                                            MaruMascotScene.AVATAR,
                                            activeChar.wowClass,
                                            uiState.appearance.matchMaruClassLook
                                        )
                                    ),
                                    contentDescription = "${activeChar.name} portrait",
                                    contentScale = ContentScale.Crop,
                                    alignment = Alignment.TopCenter,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            if (activeIsMain) {
                                Icon(
                                    imageVector = Icons.Filled.Star,
                                    contentDescription = "Main character",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                            Text(
                                text = "${activeChar.name} · Lv ${activeChar.level} ${activeChar.wowClass.displayName}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            val altCount = (uiState.characters.size - 1).coerceAtLeast(0)
                            if (altCount > 0) {
                                Text(
                                    text = "+$altCount",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        } else {
                            Text(
                                text = "Choose or add character",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Icon(
                            imageVector = Icons.Filled.ArrowDropDown,
                            contentDescription = "Switch character or add alt",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                DropdownMenu(
                    expanded = characterMenuExpanded,
                    onDismissRequest = { characterMenuExpanded = false },
                    modifier = Modifier.testTag("top_bar_character_menu")
                ) {
                    uiState.characters.forEach { char ->
                        val isSelected = char.id == activeChar?.id
                        val isMain = uiState.characters.size > 1 && char.id == uiState.mainCharacterId
                        DropdownMenuItem(
                            modifier = Modifier.testTag("alt_pill_${char.id}"),
                            leadingIcon = {
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .border(1.5.dp, char.wowClass.color, CircleShape)
                                ) {
                                    Image(
                                        painter = painterResource(
                                            MaruMascotResolver.resolveDrawableRes(
                                                MaruMascotScene.AVATAR,
                                                char.wowClass,
                                                uiState.appearance.matchMaruClassLook
                                            )
                                        ),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        alignment = Alignment.TopCenter,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            },
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    if (isMain) {
                                        Icon(
                                            imageVector = Icons.Filled.Star,
                                            contentDescription = "Main character",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(13.dp)
                                        )
                                    }
                                    Text(
                                        text = "${char.name} · Lv ${char.level} ${char.wowClass.displayName}",
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            },
                            trailingIcon = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = "Active character",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else null,
                            onClick = {
                                characterMenuExpanded = false
                                if (isSelected) onOpenArmory() else onSelectCharacter(char.id)
                            }
                        )
                    }
                    if (uiState.characters.isNotEmpty()) {
                        HorizontalDivider()
                        DropdownMenuItem(
                            modifier = Modifier.testTag("character_menu_open_armory"),
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Filled.PersonSearch,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            text = { Text("Open Armory & Roster") },
                            onClick = {
                                characterMenuExpanded = false
                                onOpenArmory()
                            }
                        )
                    }
                    DropdownMenuItem(
                        modifier = Modifier.testTag("alt_bar_add_button"),
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        text = {
                            Text(
                                text = "Add alt",
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        onClick = {
                            characterMenuExpanded = false
                            onAddAlt()
                        }
                    )
                }
            }
        }
        }
    }
}

internal fun visiblePrimaryTabs(askMaruEnabled: Boolean): List<MaruTab> = buildList {
    add(MaruTab.CAMPFIRE)
    add(MaruTab.MAKE_GOLD)
    add(MaruTab.SIM)
    add(MaruTab.GUILD)
    if (askMaruEnabled) add(MaruTab.ASK_MARU)
}

internal fun MaruTab.icon(): ImageVector = when (this) {
    MaruTab.CAMPFIRE -> com.example.ui.components.MaruNavIcons.Campfire
    MaruTab.MAKE_GOLD -> com.example.ui.components.MaruNavIcons.Gold
    MaruTab.ARMORY -> Icons.Filled.PersonSearch
    MaruTab.SIM -> com.example.ui.components.MaruNavIcons.Gear
    MaruTab.GUILD -> com.example.ui.components.MaruNavIcons.Guild
    MaruTab.ASK_MARU -> com.example.ui.components.MaruNavIcons.AskMaru
}

internal data class MaruNavSelectionPalette(
    val indicatorColor: Color,
    val selectedIconColor: Color,
    val selectedTextColor: Color,
    val unselectedIconColor: Color,
    val unselectedTextColor: Color
)

/**
 * Class-color-independent, high-luminance-contrast selection palette for both BottomBar and SideRail.
 * Reads distinctly in dark mode, light mode, and grayscale regardless of active character class color.
 */
internal fun maruNavSelectionPalette(isDarkSurface: Boolean): MaruNavSelectionPalette =
    if (isDarkSurface) {
        MaruNavSelectionPalette(
            indicatorColor = Color(0xFFF3E8DA),
            selectedIconColor = Color(0xFF1A1510),
            selectedTextColor = Color(0xFFF7EFE5),
            unselectedIconColor = Color(0xFFA6988A),
            unselectedTextColor = Color(0xFFA6988A)
        )
    } else {
        MaruNavSelectionPalette(
            indicatorColor = Color(0xFF261E17),
            selectedIconColor = Color(0xFFFFFBF5),
            selectedTextColor = Color(0xFF1C1610),
            unselectedIconColor = Color(0xFF6B5F54),
            unselectedTextColor = Color(0xFF6B5F54)
        )
    }

@Composable
private fun MaruNavTabLabel(
    label: String,
    selected: Boolean
) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
internal fun MaruBottomBar(
    selectedTab: MaruTab,
    onSelectTab: (MaruTab) -> Unit,
    askMaruEnabled: Boolean = false
) {
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() <= 0.5f
    val palette = maruNavSelectionPalette(isDarkSurface)
    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val compactAskMaruLabel = configuration.screenWidthDp < 370 || configuration.fontScale >= 1.25f
    val itemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = palette.selectedIconColor,
        selectedTextColor = palette.selectedTextColor,
        indicatorColor = palette.indicatorColor,
        unselectedIconColor = palette.unselectedIconColor,
        unselectedTextColor = palette.unselectedTextColor
    )
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 4.dp
    ) {
        visiblePrimaryTabs(askMaruEnabled).forEach { tab ->
            val isSelected = selectedTab == tab
            val useShortAskMaru = tab == MaruTab.ASK_MARU && compactAskMaruLabel
            val displayLabel = if (useShortAskMaru) "Maru" else tab.label
            val a11yModifier = if (useShortAskMaru) {
                Modifier.semantics { contentDescription = MaruTab.ASK_MARU.label }
            } else {
                Modifier
            }
            NavigationBarItem(
                selected = isSelected,
                onClick = { onSelectTab(tab) },
                icon = { Icon(tab.icon(), contentDescription = null) },
                label = { MaruNavTabLabel(label = displayLabel, selected = isSelected) },
                alwaysShowLabel = true,
                colors = itemColors,
                modifier = Modifier
                    .then(a11yModifier)
                    .testTag("nav_tab_${tab.route}")
            )
        }
    }
}

@Composable
internal fun MaruSideRail(
    selectedTab: MaruTab,
    onSelectTab: (MaruTab) -> Unit,
    askMaruEnabled: Boolean = false
) {
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() <= 0.5f
    val palette = maruNavSelectionPalette(isDarkSurface)
    val itemColors = NavigationRailItemDefaults.colors(
        selectedIconColor = palette.selectedIconColor,
        selectedTextColor = palette.selectedTextColor,
        indicatorColor = palette.indicatorColor,
        unselectedIconColor = palette.unselectedIconColor,
        unselectedTextColor = palette.unselectedTextColor
    )
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Spacer(modifier = Modifier.height(12.dp))
        visiblePrimaryTabs(askMaruEnabled).forEach { tab ->
            val isSelected = selectedTab == tab
            NavigationRailItem(
                selected = isSelected,
                onClick = { onSelectTab(tab) },
                icon = { Icon(tab.icon(), contentDescription = null) },
                label = { MaruNavTabLabel(label = tab.label, selected = isSelected) },
                alwaysShowLabel = true,
                colors = itemColors,
                modifier = Modifier.testTag("rail_tab_${tab.route}")
            )
        }
    }
}
