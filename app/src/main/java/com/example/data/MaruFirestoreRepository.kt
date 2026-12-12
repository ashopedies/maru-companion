package com.example.data

import android.content.Context
import com.example.R
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.SavedCharacterDoc
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.example.data.local.LocalWorkspaceSnapshot
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

interface MaruRepository {
    fun observePreferences(userId: String): Flow<UserPreferences?>
    fun observeCharacters(userId: String): Flow<List<ForeverCharacter>>
    fun observeSimProfiles(userId: String): Flow<List<SimProfileDoc>>

    suspend fun ensureOrUpdatePreferences(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        activeCharacterId: String?
    ): Result<Unit>

    suspend fun saveCharacter(character: ForeverCharacter): Result<String>
    suspend fun deleteCharacter(characterId: String): Result<Unit>

    suspend fun saveSimProfile(
        characterId: String,
        label: String,
        fightStyle: FightStyle,
        fightDurationSec: Int,
        buffFlags: List<String>,
        simulatedDps: Double,
        overrideSlot: String? = null,
        overrideItemId: Int? = null
    ): Result<Unit>
}

class MaruFirestoreRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) : MaruRepository, CloudSyncBackend {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
    }

    override fun observePreferences(userId: String): Flow<UserPreferences?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserPreferences::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    handleStreamError(error, OperationType.GET, path, userId)
                    throw error
                }
        )
    }

    override fun observeCharacters(userId: String): Flow<List<ForeverCharacter>> = flow {
        val path = "users/$userId/characters"
        emitAll(
            db.collection("users").document(userId).collection("characters")
                .snapshots()
                .map { snap ->
                    snap.toObjects(SavedCharacterDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
                        .map { it.toDomain() }
                }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    override fun observeSimProfiles(userId: String): Flow<List<SimProfileDoc>> = flow {
        val path = "users/$userId/simProfiles"
        emitAll(
            db.collection("users").document(userId).collection("simProfiles")
                .snapshots()
                .map { snap ->
                    snap.toObjects(SimProfileDoc::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.updatedAt?.seconds ?: 0L }
                }
                .catch { error ->
                    handleStreamError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    override suspend fun ensureOrUpdatePreferences(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        activeCharacterId: String?
    ): Result<Unit> {
        var path = "users/unauthenticated"
        return try {
            val uid = requireUserId()
            val ref = db.collection("users").document(uid)
            path = ref.path
            val existing = ref.get().await()
            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "defaultRegion" to region.code,
                    "defaultRuleset" to ruleset.apiName,
                    "defaultFaction" to faction.name,
                    "activeCharacterId" to activeCharacterId?.take(128),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                ref.set(payload).await()
            } else {
                val updates = mutableMapOf<String, Any>(
                    "defaultRegion" to region.code,
                    "defaultRuleset" to ruleset.apiName,
                    "defaultFaction" to faction.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                if (activeCharacterId != null) {
                    updates["activeCharacterId"] = activeCharacterId.take(128)
                }
                ref.update(updates).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun saveCharacter(character: ForeverCharacter): Result<String> {
        var path = "users/unauthenticated/characters"
        return try {
            val uid = requireUserId()
            val sanitizedId = sanitizeDocId(character.id.ifBlank {
                "char_${character.region.code.lowercase()}_${character.name.lowercase()}"
            })
            val ref = db.collection("users").document(uid).collection("characters").document(sanitizedId)
            path = ref.path
            val existing = ref.get().await()

            val slotsPayload = character.equippedItems.take(18).map { it.toFirestoreMap() }
            val statsPayload = character.baseStats.toFirestoreMap()

            if (!existing.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "name" to character.name.trim().take(40).ifBlank { "Hero" },
                    "region" to character.region.code,
                    "ruleset" to character.ruleset.apiName,
                    "faction" to character.faction.name,
                    "wowClass" to character.wowClass.name,
                    "spec" to character.spec.trim().take(40).ifBlank { character.wowClass.specs.first() },
                    "level" to character.level.coerceIn(1, 60),
                    "averageItemLevel" to character.averageItemLevel.coerceIn(0, 150),
                    "sourceType" to character.sourceType.name,
                    "renderUrl" to character.renderUrl?.take(500),
                    "talentsSummary" to character.talentsSummary?.take(200),
                    "equippedSlots" to slotsPayload,
                    "baseStats" to statsPayload,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                ref.set(payload).await()
            } else {
                val updates = mapOf(
                    "name" to character.name.trim().take(40).ifBlank { "Hero" },
                    "region" to character.region.code,
                    "ruleset" to character.ruleset.apiName,
                    "faction" to character.faction.name,
                    "wowClass" to character.wowClass.name,
                    "spec" to character.spec.trim().take(40).ifBlank { character.wowClass.specs.first() },
                    "level" to character.level.coerceIn(1, 60),
                    "averageItemLevel" to character.averageItemLevel.coerceIn(0, 150),
                    "sourceType" to character.sourceType.name,
                    "renderUrl" to character.renderUrl?.take(500),
                    "talentsSummary" to character.talentsSummary?.take(200),
                    "equippedSlots" to slotsPayload,
                    "baseStats" to statsPayload,
                    "updatedAt" to FieldValue.serverTimestamp()
                ).filterValues { it != null } as Map<String, Any>
                ref.update(updates).await()
            }
            Result.success(sanitizedId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    override suspend fun deleteCharacter(characterId: String): Result<Unit> {
        var path = "users/unauthenticated/characters/$characterId"
        return try {
            val uid = requireUserId()
            val safeId = sanitizeDocId(characterId)
            val ref = db.collection("users").document(uid).collection("characters").document(safeId)
            path = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    override suspend fun saveSimProfile(
        characterId: String,
        label: String,
        fightStyle: FightStyle,
        fightDurationSec: Int,
        buffFlags: List<String>,
        simulatedDps: Double,
        overrideSlot: String?,
        overrideItemId: Int?
    ): Result<Unit> {
        var path = "users/unauthenticated/simProfiles"
        return try {
            val uid = requireUserId()
            val safeCharId = sanitizeDocId(characterId)
            val docId = sanitizeDocId("sim_${safeCharId}_${System.currentTimeMillis()}")
            val ref = db.collection("users").document(uid).collection("simProfiles").document(docId)
            path = ref.path
            val payload = mapOf(
                "userId" to uid,
                "characterId" to safeCharId,
                "label" to label.trim().take(60).ifBlank { "Saved Sim" },
                "fightStyle" to fightStyle.name,
                "fightDurationSec" to fightDurationSec.coerceIn(30, 900),
                "buffFlags" to buffFlags.take(16),
                "lastSimulatedDps" to simulatedDps.coerceIn(0.0, 50000.0),
                "overrideSlot" to overrideSlot?.take(32),
                "overrideItemId" to overrideItemId?.coerceAtLeast(0),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            ref.set(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    override suspend fun fetchCloudSnapshot(uid: String): CloudUserSnapshot {
        val currentUid = auth.currentUser?.uid
        if (currentUid == null || currentUid != uid) {
            throw IllegalStateException("Google account is not signed in for cloud sync.")
        }
        val userDoc = db.collection("users").document(uid)
        val prefsSnap = userDoc.get(Source.SERVER).await()
        val prefs = if (prefsSnap.exists()) {
            prefsSnap.toObject(UserPreferences::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        } else null

        val charsSnap = userDoc.collection("characters").get(Source.SERVER).await()
        val characters = charsSnap.toObjects(
            SavedCharacterDoc::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        ).map { it.toDomain() }

        val simsSnap = userDoc.collection("simProfiles").get(Source.SERVER).await()
        val simProfiles = simsSnap.toObjects(
            SimProfileDoc::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
        )

        val versions = (listOf(prefsSnap) + charsSnap.documents + simsSnap.documents)
            .mapNotNull { doc -> doc.data?.let { doc.reference.path to it } }.toMap()
        return CloudUserSnapshot(
            documentVersions = versions,
            preferences = prefs,
            characters = characters,
            simProfiles = simProfiles
        )
    }

    override suspend fun uploadLocalBackup(
        uid: String,
        snapshot: LocalWorkspaceSnapshot,
        baseline: CloudUserSnapshot
    ): CloudBackupResult {
        check(auth.currentUser?.uid == uid && uid.isNotBlank())
        val root = db.collection("users").document(uid)

        suspend fun save(ref: com.google.firebase.firestore.DocumentReference, fields: Map<String, Any>) {
            db.runTransaction { transaction ->
                val current = transaction.get(ref)
                requireBackupBaseline(current.data, baseline.documentVersions[ref.path])
                if (current.exists()) transaction.update(ref, fields)
                else transaction.set(ref, fields + ("createdAt" to FieldValue.serverTimestamp()))
                true
            }.await()
        }

        snapshot.preferences?.let { prefs ->
            val fields = mutableMapOf<String, Any>("userId" to uid, "defaultRegion" to prefs.defaultRegion,
                "defaultRuleset" to prefs.defaultRuleset, "defaultFaction" to prefs.defaultFaction,
                "updatedAt" to FieldValue.serverTimestamp())
            prefs.activeCharacterId?.let { fields["activeCharacterId"] = it }
            save(root, fields)
        }
        val uploadedCharacterIds = mutableSetOf<String>()
        snapshot.characters.forEach { character ->
            val id = sanitizeDocId(character.id)
            val characterFields = mapOf(
                "userId" to uid,
                "name" to character.name.trim().take(40).ifBlank { "Hero" },
                "region" to character.region.code,
                "ruleset" to character.ruleset.apiName,
                "faction" to character.faction.name,
                "wowClass" to character.wowClass.name,
                "spec" to character.spec.trim().take(40).ifBlank { character.wowClass.specs.first() },
                "level" to character.level.coerceIn(1, 60),
                "averageItemLevel" to character.averageItemLevel.coerceIn(0, 150),
                "sourceType" to character.sourceType.name,
                "renderUrl" to character.renderUrl?.take(500),
                "talentsSummary" to character.talentsSummary?.take(200),
                "equippedSlots" to character.equippedItems.take(18).map { it.toFirestoreMap() },
                "baseStats" to character.baseStats.toFirestoreMap(),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            save(root.collection("characters").document(id), characterFields)
            uploadedCharacterIds += id
        }

        var uploadedSims = 0
        snapshot.simProfiles.forEach { sim ->
            val safeCharId = sanitizeDocId(sim.characterId)
            if (safeCharId !in uploadedCharacterIds) return@forEach
            val safeStyle = FightStyle.fromRaw(sim.fightStyle).name
            val safeLabel = sim.label.trim().take(60).ifBlank { "Saved Sim" }
            val safeDuration = sim.fightDurationSec.toInt().coerceIn(30, 900)
            val safeDps = sim.lastSimulatedDps.coerceIn(0.0, 50_000.0)
            val simFields = mapOf(
                "userId" to uid,
                "characterId" to safeCharId,
                "label" to safeLabel,
                "fightStyle" to safeStyle,
                "fightDurationSec" to safeDuration,
                "buffFlags" to sim.buffFlags.take(16),
                "lastSimulatedDps" to safeDps,
                "overrideSlot" to sim.overrideSlot?.take(32),
                "overrideItemId" to sim.overrideItemId?.coerceAtLeast(0L),
                "updatedAt" to FieldValue.serverTimestamp()
            ).filterValues { it != null } as Map<String, Any>
            save(root.collection("simProfiles").document(sanitizeDocId(sim.id)), simFields)
            uploadedSims++
        }
        return CloudBackupResult(uploadedCharacterIds.size, uploadedSims,
            completedAtEpochMs = System.currentTimeMillis())
    }

    private fun handleStreamError(
        error: Throwable,
        op: OperationType,
        path: String,
        uid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(exceptionToLog, op, path)
        }
    }

    private fun sanitizeDocId(raw: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
        return cleaned.ifBlank { "doc_${System.currentTimeMillis()}" }
    }
}


internal fun requireBackupBaseline(current: Map<String, Any>?, expected: Map<String, Any>?) {
    check(current == expected) { "Cloud data changed during backup. Tap Back up now to retry." }
}
