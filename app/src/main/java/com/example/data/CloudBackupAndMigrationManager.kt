package com.example.data

import com.example.data.local.LocalWorkspaceRepository
import com.example.data.local.LocalWorkspaceSnapshot
import com.example.domain.ForeverCharacter
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import kotlinx.coroutines.CancellationException

data class CloudUserSnapshot(
    val preferences: UserPreferences? = null,
    val characters: List<ForeverCharacter> = emptyList(),
    val simProfiles: List<SimProfileDoc> = emptyList(),
    val documentVersions: Map<String, Map<String, Any>> = emptyMap()
)

data class CloudMergeReport(
    val importedCharacters: Int = 0,
    val importedSimProfiles: Int = 0,
    val adoptedPreferences: Boolean = false,
    val keptNewerLocalCount: Int = 0
) {
    val totalImported: Int
        get() = importedCharacters + importedSimProfiles
}

data class CloudBackupResult(
    val backedUpCharacters: Int = 0,
    val backedUpSimProfiles: Int = 0,
    val mergedFromCloud: CloudMergeReport = CloudMergeReport(),
    val completedAtEpochMs: Long = 0L
)

/**
 * Narrow interface for cloud backup/restore/migration operations against Firestore
 * (and fakes in unit tests). Never deletes cloud records or signs the user out.
 */
interface CloudSyncBackend {
    suspend fun fetchCloudSnapshot(uid: String): CloudUserSnapshot
    suspend fun uploadLocalBackup(uid: String, snapshot: LocalWorkspaceSnapshot, baseline: CloudUserSnapshot): CloudBackupResult
}

/**
 * Coordinates safe, repeat-idempotent cloud-to-local migration for already signed-in users
 * and optional user-initiated Google backup/restore from Settings.
 */
class CloudBackupAndMigrationManager(
    private val localRepository: LocalWorkspaceRepository,
    private val cloudBackend: CloudSyncBackend,
    private val personalStore: PersonalStore,
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {
    /**
     * Copies available Firestore records into the local Room workspace without overwriting
     * newer local edits, without creating duplicates, without deleting cloud records, and
     * without signing the user out. If offline or cloud fetch fails, records [uid] as pending
     * so migration retries cleanly once connectivity returns.
     */
    suspend fun migrateFromCloudIfSignedIn(uid: String): Result<CloudMergeReport> {
        if (uid.isBlank()) return Result.success(CloudMergeReport())
        return try {
            val cloudSnapshot = cloudBackend.fetchCloudSnapshot(uid)
            val report = localRepository.mergeCloudSnapshotIntoLocal(cloudSnapshot)
            val now = clockMillis()
            personalStore.updateCloudBackupMetadata {
                it.copy(
                    lastMigrationEpochMs = now,
                    lastMigratedUid = uid,
                    pendingMigrationUid = null
                )
            }
            Result.success(report)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            personalStore.updateCloudBackupMetadata {
                it.copy(pendingMigrationUid = uid)
            }
            Result.failure(e)
        }
    }

    /**
     * Performs a real cloud backup: first merges any newer cloud records into local safely
     * (so nothing on another device is clobbered), then uploads the local workspace snapshot
     * to the user's Firestore collections.
     */
    suspend fun backupLocalToCloud(uid: String): Result<CloudBackupResult> {
        if (uid.isBlank()) {
            return Result.failure(IllegalStateException("Sign in with Google first to back up."))
        }
        return try {
            val cloud = cloudBackend.fetchCloudSnapshot(uid)
            val mergeReport = localRepository.mergeCloudSnapshotIntoLocal(cloud)

            val localSnapshot = localRepository.exportLocalSnapshot()
            val uploaded = cloudBackend.uploadLocalBackup(uid, localSnapshot, cloud)
            val now = clockMillis()
            personalStore.updateCloudBackupMetadata {
                it.copy(
                    lastBackupEpochMs = now,
                    lastMigrationEpochMs = it.lastMigrationEpochMs ?: now,
                    lastMigratedUid = uid,
                    pendingMigrationUid = null
                )
            }
            Result.success(
                uploaded.copy(
                    mergedFromCloud = mergeReport,
                    completedAtEpochMs = now
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Explicit user-triggered restore from Settings. Uses the same non-destructive,
     * deduplicating merge rules so newer local edits are preserved.
     */
    suspend fun restoreFromCloud(uid: String): Result<CloudMergeReport> =
        migrateFromCloudIfSignedIn(uid)
}
