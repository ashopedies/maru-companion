package com.example.ui.controllers

import com.example.data.CloudBackupAndMigrationManager
import com.example.data.MaruRepository
import com.example.data.MaruTransferBundle
import com.example.data.PersonalStore
import com.example.data.PhoneTransferCodec
import com.example.data.TransferPreferences
import com.example.data.TransferWorkspaceMergeResult
import com.example.data.local.LocalWorkspaceRepository
import com.example.data.remapPersonalStateCharacterIds
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.ui.MaruUiState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal class BackupTransferController(
    private val scope: CoroutineScope,
    private val repository: MaruRepository,
    private val personalStore: PersonalStore,
    private val cloudBackupManager: CloudBackupAndMigrationManager?,
    initialSignedInUid: String?,
    private val clockMillis: () -> Long,
    private val localState: MutableStateFlow<LocalWorkspaceState>,
    private val localActiveCharOverride: MutableStateFlow<String?>,
    private val uiStateProvider: () -> MaruUiState,
    private val onMarketHistoryImported: (suspend (WowRegion, WowRuleset, WowFaction) -> Unit)? = null
) {
    val cloudBackupUiFlow = MutableStateFlow(
        CloudBackupUiState(signedInGoogleUid = initialSignedInUid?.takeIf { it.isNotBlank() })
    )

    fun onConnectivityRegained() {
        val manager = cloudBackupManager ?: return
        val pendingUid = personalStore.state.value.cloudBackup.pendingMigrationUid
            ?.takeIf { it.isNotBlank() }
            ?: return
        runCloudMigration(pendingUid, userInitiated = false, managerOverride = manager)
    }

    fun onGoogleSignedInForBackup(uid: String) {
        val cleanUid = uid.trim()
        if (cleanUid.isBlank()) return
        cloudBackupUiFlow.update {
            it.copy(signedInGoogleUid = cleanUid, error = null)
        }
        backupNowToCloud(uidOverride = cleanUid)
    }

    fun backupNowToCloud(uidOverride: String? = null) {
        val manager = cloudBackupManager
        val uid = (uidOverride ?: cloudBackupUiFlow.value.signedInGoogleUid)?.trim()
        if (manager == null || uid.isNullOrBlank()) {
            cloudBackupUiFlow.update {
                it.copy(error = "Sign in with Google to back up your workspace.")
            }
            return
        }
        scope.launch {
            cloudBackupUiFlow.update { it.copy(isBusy = true, status = null, error = null) }
            manager.backupLocalToCloud(uid)
                .onSuccess { result ->
                    val summary = "Backed up ${result.backedUpCharacters} hero${if (result.backedUpCharacters == 1) "" else "es"}."
                    cloudBackupUiFlow.update {
                        it.copy(isBusy = false, status = summary, error = null)
                    }
                    localState.update { it.copy(statusMessage = summary) }
                }
                .onFailure { err ->
                    cloudBackupUiFlow.update {
                        it.copy(
                            isBusy = false,
                            error = err.localizedMessage ?: "Cloud backup failed while offline. Your local data is safe."
                        )
                    }
                }
        }
    }

    fun restoreFromGoogle() {
        val uid = cloudBackupUiFlow.value.signedInGoogleUid?.trim()
        if (uid.isNullOrBlank()) {
            cloudBackupUiFlow.update { it.copy(error = "Sign in with Google first to restore.") }
            return
        }
        runCloudMigration(uid, userInitiated = true)
    }

    fun disconnectGoogleBackup(onAfterDisconnect: (suspend () -> Unit)? = null) {
        scope.launch {
            runCatching { onAfterDisconnect?.invoke() }
            cloudBackupUiFlow.update {
                CloudBackupUiState(
                    signedInGoogleUid = null,
                    isBusy = false,
                    status = "Disconnected Google backup. Local and cloud data were kept.",
                    error = null
                )
            }
        }
    }

    fun runCloudMigration(
        uid: String,
        userInitiated: Boolean,
        managerOverride: CloudBackupAndMigrationManager? = cloudBackupManager
    ) {
        val manager = managerOverride ?: return
        scope.launch {
            if (userInitiated) {
                cloudBackupUiFlow.update { it.copy(isBusy = true, status = null, error = null) }
            }
            manager.migrateFromCloudIfSignedIn(uid)
                .onSuccess { report ->
                    val msg = if (report.totalImported > 0) {
                        "Restored ${report.importedCharacters} hero${if (report.importedCharacters == 1) "" else "es"} from Google."
                    } else {
                        "Your local workspace is already up to date with Google."
                    }
                    cloudBackupUiFlow.update {
                        it.copy(
                            isBusy = false,
                            status = if (userInitiated || report.totalImported > 0) msg else it.status,
                            error = null
                        )
                    }
                    if (userInitiated) {
                        localState.update { it.copy(statusMessage = msg) }
                    }
                }
                .onFailure { err ->
                    if (userInitiated) {
                        cloudBackupUiFlow.update {
                            it.copy(
                                isBusy = false,
                                error = err.localizedMessage ?: "Could not reach Google backup. Local workspace remains available."
                            )
                        }
                    }
                }
        }
    }

    suspend fun buildPhoneTransferBundleJson(): Result<String> = runCatching {
        val now = clockMillis()
        val personal = personalStore.state.value
        val bundle = if (repository is LocalWorkspaceRepository) {
            val snap = repository.exportLocalSnapshot()
            val marketHistory = repository.exportMarketHistory()
            val tPrefs = snap.preferences?.let {
                TransferPreferences(
                    defaultRegion = it.defaultRegion,
                    defaultRuleset = it.defaultRuleset,
                    defaultFaction = it.defaultFaction,
                    activeCharacterId = it.activeCharacterId,
                    updatedAtEpochMs = it.updatedAtEpochMs
                )
            }
            MaruTransferBundle(
                schemaVersion = PhoneTransferCodec.CURRENT_SCHEMA_VERSION,
                exportedAtEpochMs = now,
                preferences = tPrefs,
                characters = snap.characters,
                simProfiles = snap.simProfiles,
                personalState = personal,
                marketHistory = marketHistory
            )
        } else {
            val current = uiStateProvider()
            val tPrefs = TransferPreferences(
                defaultRegion = current.region.code,
                defaultRuleset = current.ruleset.apiName,
                defaultFaction = current.faction.name,
                activeCharacterId = current.activeCharacter?.id,
                updatedAtEpochMs = now
            )
            MaruTransferBundle(
                schemaVersion = PhoneTransferCodec.CURRENT_SCHEMA_VERSION,
                exportedAtEpochMs = now,
                preferences = tPrefs,
                characters = current.characters,
                simProfiles = current.simProfiles,
                personalState = personal
            )
        }
        PhoneTransferCodec.encodeBundle(bundle)
    }

    fun recordPhoneTransferExportResult(fileName: String?, errorMessage: String?) {
        if (!errorMessage.isNullOrBlank()) {
            cloudBackupUiFlow.update {
                it.copy(isTransferBusy = false, transferStatus = null, transferError = errorMessage)
            }
            return
        }
        val state = uiStateProvider()
        val heroCount = state.characters.size
        val guildCount = state.followedGuilds.size
        val label = fileName?.takeIf { it.isNotBlank() }?.let { " to $it" }.orEmpty()
        val msg = "Exported $heroCount hero${if (heroCount == 1) "" else "es"}" +
            (if (guildCount > 0) ", $guildCount guild${if (guildCount == 1) "" else "s"}" else "") +
            ", and settings$label."
        cloudBackupUiFlow.update {
            it.copy(isTransferBusy = false, transferStatus = msg, transferError = null)
        }
        localState.update { it.copy(statusMessage = msg) }
    }

    fun setPhoneTransferError(message: String) {
        cloudBackupUiFlow.update {
            it.copy(isTransferBusy = false, transferStatus = null, transferError = message)
        }
    }

    fun importPhoneTransferBundleJson(rawJson: String) {
        scope.launch {
            importPhoneTransferBundleJsonSuspend(rawJson)
        }
    }

    suspend fun importPhoneTransferBundleJsonSuspend(rawJson: String): Result<String> {
        cloudBackupUiFlow.update {
            it.copy(isTransferBusy = true, transferStatus = null, transferError = null)
        }
        val decoded = PhoneTransferCodec.decodeBundle(rawJson)
        val bundle = decoded.getOrElse { err ->
            val msg = err.localizedMessage ?: "Could not read transfer file."
            cloudBackupUiFlow.update {
                it.copy(isTransferBusy = false, transferStatus = null, transferError = msg)
            }
            return Result.failure(err)
        }

        return runCatching {
            val beforePersonal = personalStore.state.value
            val currentState = uiStateProvider()
            val hadNoCharacters = currentState.characters.isEmpty()

            val workspaceResult: TransferWorkspaceMergeResult = if (repository is LocalWorkspaceRepository) {
                repository.mergeTransferBundleIntoLocal(bundle)
            } else {
                var addedChars = 0
                val existingChars = currentState.characters.toMutableList()
                bundle.characters.forEach { inc ->
                    val alreadyExists = existingChars.any { cur ->
                        cur.id == inc.id || (
                            cur.region == inc.region &&
                                cur.ruleset == inc.ruleset &&
                                cur.faction == inc.faction &&
                                cur.name.trim().equals(inc.name.trim(), ignoreCase = true)
                            )
                    }
                    if (!alreadyExists) {
                        repository.saveCharacter(inc)
                        existingChars += inc
                        addedChars += 1
                    }
                }
                var adoptedPrefs = false
                bundle.preferences?.let { p ->
                    if (hadNoCharacters) {
                        repository.ensureOrUpdatePreferences(
                            region = WowRegion.fromCode(p.defaultRegion),
                            ruleset = WowRuleset.fromApiName(p.defaultRuleset),
                            faction = WowFaction.fromRaw(p.defaultFaction),
                            activeCharacterId = p.activeCharacterId
                        )
                        adoptedPrefs = true
                    }
                }
                TransferWorkspaceMergeResult(
                    addedCharacters = addedChars,
                    adoptedPreferences = adoptedPrefs
                )
            }

            // Strictly idempotent personal state merge — remap character IDs if a hero matched an
            // existing local record under a different ID, and never trigger CampfireMemory.observe()
            // or GuildLedger.recordSync(), so zero false accomplishments or milestones are created.
            val remappedPersonal = remapPersonalStateCharacterIds(
                bundle.personalState,
                workspaceResult.remappedCharacterIds
            )
            personalStore.mergeTransferPersonalState(
                remappedPersonal,
                bundle.personalPresence,
                nowMs = clockMillis()
            )
            val afterPersonal = personalStore.state.value

            val preferredActiveRaw = bundle.preferences?.activeCharacterId?.takeIf { it.isNotBlank() }
                ?: remappedPersonal.mainCharacterId?.takeIf { it.isNotBlank() }
                ?: bundle.characters.firstOrNull()?.id
            val preferredActive = preferredActiveRaw?.let { workspaceResult.remappedCharacterIds[it] ?: it }
            if (hadNoCharacters && preferredActive != null) {
                localActiveCharOverride.value = preferredActive
            }

            if (workspaceResult.addedMarketObservations > 0 || workspaceResult.upsertedMarketLatestQuotes > 0) {
                val targetRegion = bundle.preferences?.let { WowRegion.fromCode(it.defaultRegion) } ?: currentState.region
                val targetRuleset = bundle.preferences?.let { WowRuleset.fromApiName(it.defaultRuleset) } ?: currentState.ruleset
                val targetFaction = bundle.preferences?.let { WowFaction.fromRaw(it.defaultFaction) } ?: currentState.faction
                runCatching { onMarketHistoryImported?.invoke(targetRegion, targetRuleset, targetFaction) }
            }

            val personalChanged = beforePersonal != afterPersonal
            val unresolvedRelinkCount = afterPersonal.unresolvedLuaRelinkHints().size
            val msg = if (workspaceResult.totalChanged == 0 && !personalChanged) {
                if (unresolvedRelinkCount > 0) {
                    "Already up to date — 0 duplicates added.\n" +
                        "$unresolvedRelinkCount linked addon file${if (unresolvedRelinkCount == 1) "" else "s"} need${if (unresolvedRelinkCount == 1) "s" else ""} reconnecting."
                } else {
                    "Already up to date — 0 duplicates added."
                }
            } else {
                val headerParts = mutableListOf<String>()
                val charCount = workspaceResult.addedCharacters + workspaceResult.updatedCharacters
                if (charCount > 0) headerParts += "$charCount hero${if (charCount == 1) "" else "es"}"
                val newGuilds = (afterPersonal.followedGuilds.keys - beforePersonal.followedGuilds.keys).size
                if (newGuilds > 0) headerParts += "$newGuilds guild${if (newGuilds == 1) "" else "s"}"
                val headline = if (headerParts.isEmpty()) {
                    "Restored settings and history from transfer file."
                } else {
                    "Restored ${headerParts.joinToString(", ")} from transfer file."
                }

                val details = mutableListOf<String>()
                val addedGuildHistory = (afterPersonal.guildChronicle.totalEventCount - beforePersonal.guildChronicle.totalEventCount).coerceAtLeast(0)
                if (addedGuildHistory > 0) {
                    details += "$addedGuildHistory guild history ${if (addedGuildHistory == 1) "entry" else "entries"}"
                }
                val addedMemories = (afterPersonal.sketchbookMemories.size - beforePersonal.sketchbookMemories.size).coerceAtLeast(0)
                if (addedMemories > 0) {
                    details += "$addedMemories Sketchbook ${if (addedMemories == 1) "memory" else "memories"}"
                }
                val addedKeepsakes = (afterPersonal.hearthKeepsakes.size - beforePersonal.hearthKeepsakes.size).coerceAtLeast(0)
                if (addedKeepsakes > 0) {
                    details += "$addedKeepsakes Hearth keepsake${if (addedKeepsakes == 1) "" else "s"}"
                }
                val attuneChains = afterPersonal.attunePackage?.chainCount ?: 0
                if (attuneChains > 0 && afterPersonal.attunePackage != beforePersonal.attunePackage) {
                    details += "$attuneChains Attune chain${if (attuneChains == 1) "" else "s"}"
                }
                if (workspaceResult.addedMarketObservations > 0) {
                    val days = bundle.marketHistory.distinctDayCount()
                    details += if (days > 0) {
                        "$days day${if (days == 1) "" else "s"} of price history"
                    } else {
                        "${workspaceResult.addedMarketObservations} price observation${if (workspaceResult.addedMarketObservations == 1) "" else "s"}"
                    }
                }
                if (unresolvedRelinkCount > 0) {
                    details += "$unresolvedRelinkCount linked addon file${if (unresolvedRelinkCount == 1) "" else "s"} need${if (unresolvedRelinkCount == 1) "s" else ""} reconnecting"
                }

                if (details.isEmpty()) headline else "$headline\n${details.joinToString(" • ")}"
            }

            cloudBackupUiFlow.update {
                it.copy(isTransferBusy = false, transferStatus = msg, transferError = null)
            }
            localState.update { it.copy(statusMessage = msg) }
            msg
        }.onFailure { err ->
            val msg = err.localizedMessage ?: "Transfer import failed. Existing local data was kept."
            cloudBackupUiFlow.update {
                it.copy(isTransferBusy = false, transferStatus = null, transferError = msg)
            }
        }
    }
}
