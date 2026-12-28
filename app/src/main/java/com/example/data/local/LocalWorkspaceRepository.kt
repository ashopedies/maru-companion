package com.example.data.local

import com.example.data.CloudMergeReport
import com.example.data.CloudUserSnapshot
import com.example.data.MaruRepository
import com.example.data.MaruTransferBundle
import com.example.data.TransferMarketHistory
import com.example.data.TransferMarketLatestQuote
import com.example.data.TransferMarketObservation
import com.example.data.TransferWorkspaceMergeResult
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemRarity
import com.example.domain.SimProfileDoc
import com.example.domain.UserPreferences
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.example.domain.isUmbralHistoryKey
import com.google.firebase.Timestamp
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.Date

data class LocalWorkspaceSnapshot(
    val preferences: LocalPreferencesEntity?,
    val characters: List<ForeverCharacter>,
    val simProfiles: List<SimProfileDoc>
)

/**
 * Local-first durable Room-backed repository for characters, preferences, and sim profiles.
 * Works identically offline (airplane mode) and online without requiring Firebase Authentication.
 */
class LocalWorkspaceRepository(
    private val dao: MaruLocalDao,
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) : MaruRepository {

    override fun observePreferences(userId: String): Flow<UserPreferences?> =
        dao.observePreferences().map { it?.toDomain() }

    override fun observeCharacters(userId: String): Flow<List<ForeverCharacter>> =
        dao.observeCharacters().map { rows -> rows.map { it.toDomain() } }

    override fun observeSimProfiles(userId: String): Flow<List<SimProfileDoc>> =
        dao.observeSimProfiles().map { rows -> rows.map { it.toDomain() } }

    override suspend fun ensureOrUpdatePreferences(
        region: WowRegion,
        ruleset: WowRuleset,
        faction: WowFaction,
        activeCharacterId: String?
    ): Result<Unit> = runCatching {
        val existing = dao.getPreferences()
        val now = clockMillis()
        dao.upsertPreferences(
            LocalPreferencesEntity(
                id = LocalPreferencesEntity.SINGLETON_ID,
                defaultRegion = region.code,
                defaultRuleset = ruleset.apiName,
                defaultFaction = faction.name,
                activeCharacterId = activeCharacterId ?: existing?.activeCharacterId,
                updatedAtEpochMs = now
            )
        )
    }

    override suspend fun saveCharacter(character: ForeverCharacter): Result<String> = runCatching {
        val now = clockMillis()
        val safeId = sanitizeDocId(
            character.id.ifBlank {
                "char_${character.region.code.lowercase()}_${character.name.lowercase()}"
            }
        )
        val normalized = character.copy(
            id = safeId,
            name = character.name.trim().take(40).ifBlank { "Hero" },
            spec = character.spec.trim().take(40).ifBlank { character.wowClass.specs.first() },
            level = character.level.coerceIn(1, 60),
            averageItemLevel = character.averageItemLevel.coerceIn(0, 150),
            updatedAtEpochMs = now
        )
        dao.upsertCharacter(normalized.toEntity())
        safeId
    }

    override suspend fun deleteCharacter(characterId: String): Result<Unit> = runCatching {
        dao.deleteCharacter(sanitizeDocId(characterId))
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
    ): Result<Unit> = runCatching {
        val now = clockMillis()
        val safeCharId = sanitizeDocId(characterId)
        val docId = sanitizeDocId("sim_${safeCharId}_$now")
        dao.upsertSimProfile(
            LocalSimProfileEntity(
                id = docId,
                characterId = safeCharId,
                label = label.trim().take(60).ifBlank { "Saved Sim" },
                fightStyle = fightStyle.name,
                fightDurationSec = fightDurationSec.coerceIn(30, 900),
                buffFlagsJson = encodeStringList(buffFlags.take(16)),
                lastSimulatedDps = simulatedDps.coerceIn(0.0, 50_000.0),
                overrideSlot = overrideSlot?.take(32),
                overrideItemId = overrideItemId?.coerceAtLeast(0)?.toLong(),
                updatedAtEpochMs = now
            )
        )
    }

    suspend fun exportLocalSnapshot(): LocalWorkspaceSnapshot = LocalWorkspaceSnapshot(
        preferences = dao.getPreferences(),
        characters = dao.getAllCharacters().map { it.toDomain() },
        simProfiles = dao.getAllSimProfiles().map { it.toDomain() }
    )

    /**
     * Merges a read-only cloud snapshot into the local Room workspace:
     * - Copies missing cloud records into local storage.
     * - Never overwrites newer local edits (`cloudUpdatedAt > localUpdatedAt` required to overwrite).
     * - Deduplicates characters/simProfiles by canonical ID.
     * - Strictly idempotent when run repeatedly.
     */
    suspend fun mergeCloudSnapshotIntoLocal(cloud: CloudUserSnapshot): CloudMergeReport {
        var importedCharacters = 0
        var importedSimProfiles = 0
        var keptNewerLocalCount = 0
        var adoptedPreferences = false

        // 1. Preferences: adopt cloud preferences only if local hasn't been touched yet or cloud is newer.
        cloud.preferences?.let { cloudPrefs ->
            val cloudTs = cloudPrefs.updatedAt?.toDate()?.time ?: 1L
            val localPrefs = dao.getPreferences()
            when {
                localPrefs == null || localPrefs.updatedAtEpochMs == 0L || cloudTs > localPrefs.updatedAtEpochMs -> {
                    dao.upsertPreferences(
                        LocalPreferencesEntity(
                            id = LocalPreferencesEntity.SINGLETON_ID,
                            defaultRegion = WowRegion.fromCode(cloudPrefs.defaultRegion).code,
                            defaultRuleset = WowRuleset.fromApiName(cloudPrefs.defaultRuleset).apiName,
                            defaultFaction = WowFaction.fromRaw(cloudPrefs.defaultFaction).name,
                            activeCharacterId = cloudPrefs.activeCharacterId ?: localPrefs?.activeCharacterId,
                            updatedAtEpochMs = cloudTs
                        )
                    )
                    adoptedPreferences = true
                }
                localPrefs.activeCharacterId == null && !cloudPrefs.activeCharacterId.isNullOrBlank() -> {
                    dao.upsertPreferences(localPrefs.copy(activeCharacterId = cloudPrefs.activeCharacterId))
                }
                else -> Unit
            }
        }

        // 2. Characters: merge by canonical ID; newer local edit wins.
        cloud.characters.forEach { cloudChar ->
            val safeId = sanitizeDocId(
                cloudChar.id.ifBlank {
                    "char_${cloudChar.region.code.lowercase()}_${cloudChar.name.lowercase()}"
                }
            )
            val cloudTs = cloudChar.updatedAtEpochMs.coerceAtLeast(1L)
            val local = dao.getCharacterById(safeId)
            if (local == null) {
                dao.upsertCharacter(cloudChar.copy(id = safeId, updatedAtEpochMs = cloudTs).toEntity())
                importedCharacters += 1
            } else if (cloudTs > local.updatedAtEpochMs) {
                dao.upsertCharacter(cloudChar.copy(id = safeId, updatedAtEpochMs = cloudTs).toEntity())
                importedCharacters += 1
            } else if (local.updatedAtEpochMs > cloudTs) {
                keptNewerLocalCount += 1
            }
        }

        // 3. Sim profiles: merge by canonical ID; newer local edit wins.
        cloud.simProfiles.forEach { cloudSim ->
            val safeId = sanitizeDocId(cloudSim.id.ifBlank { return@forEach })
            val cloudTs = (cloudSim.updatedAt?.toDate()?.time ?: 1L).coerceAtLeast(1L)
            val local = dao.getSimProfileById(safeId)
            val entity = LocalSimProfileEntity(
                id = safeId,
                characterId = sanitizeDocId(cloudSim.characterId),
                label = cloudSim.label.trim().take(60).ifBlank { "Saved Sim" },
                fightStyle = FightStyle.fromRaw(cloudSim.fightStyle).name,
                fightDurationSec = cloudSim.fightDurationSec.toInt().coerceIn(30, 900),
                buffFlagsJson = encodeStringList(cloudSim.buffFlags.take(16)),
                lastSimulatedDps = cloudSim.lastSimulatedDps.coerceIn(0.0, 50_000.0),
                overrideSlot = cloudSim.overrideSlot?.take(32),
                overrideItemId = cloudSim.overrideItemId?.coerceAtLeast(0L),
                updatedAtEpochMs = cloudTs
            )
            if (local == null) {
                dao.upsertSimProfile(entity)
                importedSimProfiles += 1
            } else if (cloudTs > local.updatedAtEpochMs) {
                dao.upsertSimProfile(entity)
                importedSimProfiles += 1
            } else if (local.updatedAtEpochMs > cloudTs) {
                keptNewerLocalCount += 1
            }
        }

        return CloudMergeReport(
            importedCharacters = importedCharacters,
            importedSimProfiles = importedSimProfiles,
            adoptedPreferences = adoptedPreferences,
            keptNewerLocalCount = keptNewerLocalCount
        )
    }

    /**
     * Exports all Room-persisted auction price observations and latest quotes for phone transfer,
     * preserving original observation timestamps and market separation.
     */
    suspend fun exportMarketHistory(): TransferMarketHistory {
        val observations = mutableListOf<TransferMarketObservation>()
        var afterRowId = 0L
        while (true) {
            val page = dao.getMarketObservationsPage(afterRowId = afterRowId, limit = 2_000)
            if (page.isEmpty()) break
            page.forEach { row ->
                if (row.itemId > 0 &&
                    row.observedAtEpochMs > 0L &&
                    row.unitPriceCopper > 0L &&
                    row.snapshotKey.isNotBlank() &&
                    !isUmbralHistoryKey(row.marketKey)
                ) {
                    observations += TransferMarketObservation(
                        marketKey = row.marketKey,
                        itemId = row.itemId,
                        priceMeasure = row.priceMeasure,
                        observedAtEpochMs = row.observedAtEpochMs,
                        snapshotKey = row.snapshotKey,
                        unitPriceCopper = row.unitPriceCopper,
                        listedQuantity = row.listedQuantity
                    )
                }
            }
            afterRowId = page.last().rowId
            if (page.size < 2_000) break
        }
        val latestQuotes = dao.getAllLatestMarketQuotes()
            .filter {
                it.itemId > 0 &&
                    it.observedAtEpochMs > 0L &&
                    it.unitPriceCopper > 0L &&
                    it.snapshotKey.isNotBlank() &&
                    !isUmbralHistoryKey(it.marketKey)
            }
            .map { q ->
                TransferMarketLatestQuote(
                    marketKey = q.marketKey,
                    itemId = q.itemId,
                    priceMeasure = q.priceMeasure,
                    marketLabel = q.marketLabel,
                    observedAtEpochMs = q.observedAtEpochMs,
                    snapshotKey = q.snapshotKey,
                    unitPriceCopper = q.unitPriceCopper,
                    listedQuantity = q.listedQuantity
                )
            }
        return TransferMarketHistory(
            observations = observations,
            latestQuotes = latestQuotes
        )
    }

    /**
     * Strictly idempotent merge for account-free phone transfer bundles.
     * - Deduplicates characters by canonical ID or by (region, ruleset, faction, class, lowercase name),
     *   never merging characters solely because they share a name.
     * - Returns any incomingId -> localId remappings so personal state stays attached to the same hero.
     * - Preserves original timestamps (characters, sim profiles, and market price history) so
     *   importing the exact same file twice changes zero rows and never makes old prices look fresh.
     */
    suspend fun mergeTransferBundleIntoLocal(bundle: MaruTransferBundle): TransferWorkspaceMergeResult {
        var addedCharacters = 0
        var updatedCharacters = 0
        var addedSimProfiles = 0
        var updatedSimProfiles = 0
        var adoptedPreferences = false
        val remappedCharacterIds = linkedMapOf<String, String>()

        // 1. Characters first so we know any incomingId -> resolvedLocalId remappings
        val existingChars = dao.getAllCharacters().toMutableList()
        bundle.characters.forEach { incChar ->
            val rawIncomingId = incChar.id.trim()
            val safeId = sanitizeDocId(
                rawIncomingId.ifBlank {
                    "char_${incChar.region.code.lowercase()}_${incChar.name.lowercase()}"
                }
            )
            val incTs = incChar.updatedAtEpochMs.coerceAtLeast(1L)
            val byId = existingChars.firstOrNull { it.id == safeId }
            val byNaturalKey = byId ?: existingChars.firstOrNull { local ->
                local.region.equals(incChar.region.code, ignoreCase = true) &&
                    local.ruleset.equals(incChar.ruleset.apiName, ignoreCase = true) &&
                    local.faction.equals(incChar.faction.name, ignoreCase = true) &&
                    local.wowClass.equals(incChar.wowClass.name, ignoreCase = true) &&
                    local.name.trim().equals(incChar.name.trim(), ignoreCase = true)
            }
            val resolvedId = byNaturalKey?.id ?: safeId
            if (rawIncomingId.isNotBlank() && rawIncomingId != resolvedId) {
                remappedCharacterIds[rawIncomingId] = resolvedId
            }
            if (safeId != resolvedId) {
                remappedCharacterIds[safeId] = resolvedId
            }
            val normalizedEntity = incChar.copy(
                id = resolvedId,
                name = incChar.name.trim().take(40).ifBlank { "Hero" },
                spec = incChar.spec.trim().take(40).ifBlank { incChar.wowClass.specs.first() },
                level = incChar.level.coerceIn(1, 60),
                averageItemLevel = incChar.averageItemLevel.coerceIn(0, 150),
                updatedAtEpochMs = incTs
            ).toEntity()

            if (byNaturalKey == null) {
                dao.upsertCharacter(normalizedEntity)
                existingChars += normalizedEntity
                addedCharacters += 1
            } else if (incTs > byNaturalKey.updatedAtEpochMs) {
                dao.upsertCharacter(normalizedEntity)
                existingChars.removeAll { it.id == resolvedId }
                existingChars += normalizedEntity
                updatedCharacters += 1
            }
        }

        // 2. Preferences (remapping activeCharacterId if its hero matched an existing local ID)
        bundle.preferences?.let { incPrefs ->
            val incTs = incPrefs.updatedAtEpochMs.coerceAtLeast(1L)
            val mappedActiveId = incPrefs.activeCharacterId?.let { remappedCharacterIds[it] ?: it }
            val localPrefs = dao.getPreferences()
            val shouldAdopt = localPrefs == null ||
                localPrefs.updatedAtEpochMs == 0L ||
                incTs > localPrefs.updatedAtEpochMs
            if (shouldAdopt) {
                val targetEntity = LocalPreferencesEntity(
                    id = LocalPreferencesEntity.SINGLETON_ID,
                    defaultRegion = WowRegion.fromCode(incPrefs.defaultRegion).code,
                    defaultRuleset = WowRuleset.fromApiName(incPrefs.defaultRuleset).apiName,
                    defaultFaction = WowFaction.fromRaw(incPrefs.defaultFaction).name,
                    activeCharacterId = mappedActiveId ?: localPrefs?.activeCharacterId,
                    updatedAtEpochMs = incTs
                )
                if (localPrefs != targetEntity) {
                    dao.upsertPreferences(targetEntity)
                    adoptedPreferences = true
                }
            } else if (localPrefs.activeCharacterId == null && !mappedActiveId.isNullOrBlank()) {
                dao.upsertPreferences(localPrefs.copy(activeCharacterId = mappedActiveId))
                adoptedPreferences = true
            }
        }

        // 3. Sim profiles: deduplicate by canonical ID, remapping characterId if needed
        bundle.simProfiles.forEach { incSim ->
            val safeId = sanitizeDocId(incSim.id.ifBlank { return@forEach })
            val incTs = (incSim.updatedAt?.toDate()?.time ?: 1L).coerceAtLeast(1L)
            val local = dao.getSimProfileById(safeId)
            val mappedCharId = remappedCharacterIds[incSim.characterId]
                ?: remappedCharacterIds[sanitizeDocId(incSim.characterId)]
                ?: sanitizeDocId(incSim.characterId)
            val entity = LocalSimProfileEntity(
                id = safeId,
                characterId = mappedCharId,
                label = incSim.label.trim().take(60).ifBlank { "Saved Sim" },
                fightStyle = FightStyle.fromRaw(incSim.fightStyle).name,
                fightDurationSec = incSim.fightDurationSec.toInt().coerceIn(30, 900),
                buffFlagsJson = encodeStringList(incSim.buffFlags.take(16)),
                lastSimulatedDps = incSim.lastSimulatedDps.coerceIn(0.0, 50_000.0),
                overrideSlot = incSim.overrideSlot?.take(32),
                overrideItemId = incSim.overrideItemId?.coerceAtLeast(0L),
                updatedAtEpochMs = incTs
            )
            if (local == null) {
                dao.upsertSimProfile(entity)
                addedSimProfiles += 1
            } else if (incTs > local.updatedAtEpochMs) {
                dao.upsertSimProfile(entity)
                updatedSimProfiles += 1
            }
        }

        // 4. Market price history: atomic, idempotent, preserves original timestamps & market isolation
        var addedMarketObservations = 0
        var upsertedMarketLatestQuotes = 0
        if (!bundle.marketHistory.isEmpty) {
            val maxAllowedTs = maxOf(clockMillis(), bundle.exportedAtEpochMs) + 5L * 60L * 1000L
            val obsEntities = bundle.marketHistory.observations.mapNotNull { obs ->
                if (obs.itemId <= 0 || obs.unitPriceCopper <= 0L || obs.observedAtEpochMs <= 0L ||
                    obs.observedAtEpochMs > maxAllowedTs ||
                    obs.marketKey.isBlank() || obs.priceMeasure.isBlank() || obs.snapshotKey.isBlank()
                ) {
                    null
                } else {
                    MarketPriceObservationEntity(
                        marketKey = obs.marketKey,
                        itemId = obs.itemId,
                        priceMeasure = obs.priceMeasure,
                        observedAtEpochMs = obs.observedAtEpochMs,
                        snapshotKey = obs.snapshotKey,
                        unitPriceCopper = obs.unitPriceCopper,
                        listedQuantity = obs.listedQuantity
                    )
                }
            }
            val latestEntities = bundle.marketHistory.latestQuotes.mapNotNull { q ->
                if (q.itemId <= 0 || q.unitPriceCopper <= 0L || q.observedAtEpochMs <= 0L ||
                    q.observedAtEpochMs > maxAllowedTs ||
                    q.marketKey.isBlank() || q.priceMeasure.isBlank() || q.snapshotKey.isBlank()
                ) {
                    null
                } else {
                    MarketLatestQuoteEntity(
                        marketKey = q.marketKey,
                        itemId = q.itemId,
                        priceMeasure = q.priceMeasure,
                        marketLabel = q.marketLabel.ifBlank { q.marketKey },
                        observedAtEpochMs = q.observedAtEpochMs,
                        snapshotKey = q.snapshotKey,
                        unitPriceCopper = q.unitPriceCopper,
                        listedQuantity = q.listedQuantity
                    )
                }
            }
            if (obsEntities.isNotEmpty() || latestEntities.isNotEmpty()) {
                val (addedObs, upsertedLatest) = dao.mergeTransferredMarketHistoryTransaction(
                    observations = obsEntities,
                    latestQuotes = latestEntities
                )
                addedMarketObservations = addedObs
                upsertedMarketLatestQuotes = upsertedLatest
            }
        }

        return TransferWorkspaceMergeResult(
            addedCharacters = addedCharacters,
            updatedCharacters = updatedCharacters,
            addedSimProfiles = addedSimProfiles,
            updatedSimProfiles = updatedSimProfiles,
            adoptedPreferences = adoptedPreferences,
            addedMarketObservations = addedMarketObservations,
            upsertedMarketLatestQuotes = upsertedMarketLatestQuotes,
            remappedCharacterIds = remappedCharacterIds
        )
    }

    private fun LocalPreferencesEntity.toDomain(): UserPreferences = UserPreferences(
        id = id,
        userId = "local",
        defaultRegion = defaultRegion,
        defaultRuleset = defaultRuleset,
        defaultFaction = defaultFaction,
        activeCharacterId = activeCharacterId,
        createdAt = updatedAtEpochMs.toTimestampOrNull(),
        updatedAt = updatedAtEpochMs.toTimestampOrNull()
    )

    private fun LocalCharacterEntity.toDomain(): ForeverCharacter = ForeverCharacter(
        id = id,
        name = name,
        region = WowRegion.fromCode(region),
        ruleset = WowRuleset.fromApiName(ruleset),
        faction = WowFaction.fromRaw(faction),
        wowClass = WowClass.fromRaw(wowClass),
        spec = spec,
        level = level.coerceIn(1, 60),
        averageItemLevel = averageItemLevel.coerceAtLeast(0),
        sourceType = CharacterSourceType.fromRaw(sourceType),
        renderUrl = renderUrl,
        talentsSummary = talentsSummary,
        equippedItems = decodeEquippedItems(equippedSlotsJson),
        baseStats = decodeCharacterStats(baseStatsJson),
        updatedAtEpochMs = updatedAtEpochMs
    )

    private fun ForeverCharacter.toEntity(): LocalCharacterEntity = LocalCharacterEntity(
        id = id,
        name = name,
        region = region.code,
        ruleset = ruleset.apiName,
        faction = faction.name,
        wowClass = wowClass.name,
        spec = spec,
        level = level.coerceIn(1, 60),
        averageItemLevel = averageItemLevel.coerceIn(0, 150),
        sourceType = sourceType.name,
        renderUrl = renderUrl?.take(500),
        talentsSummary = talentsSummary?.take(200),
        equippedSlotsJson = encodeEquippedItems(equippedItems.take(18)),
        baseStatsJson = encodeCharacterStats(baseStats).toString(),
        updatedAtEpochMs = updatedAtEpochMs
    )

    private fun LocalSimProfileEntity.toDomain(): SimProfileDoc = SimProfileDoc(
        id = id,
        userId = "local",
        characterId = characterId,
        label = label,
        fightStyle = fightStyle,
        fightDurationSec = fightDurationSec.toLong(),
        buffFlags = decodeStringList(buffFlagsJson),
        lastSimulatedDps = lastSimulatedDps,
        overrideSlot = overrideSlot,
        overrideItemId = overrideItemId,
        createdAt = updatedAtEpochMs.toTimestampOrNull(),
        updatedAt = updatedAtEpochMs.toTimestampOrNull()
    )

    private fun Long.toTimestampOrNull(): Timestamp? =
        if (this > 0L) Timestamp(Date(this)) else null

    private fun encodeStringList(values: List<String>): String {
        val arr = JSONArray()
        values.forEach { arr.put(it) }
        return arr.toString()
    }

    private fun decodeStringList(raw: String): List<String> = runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
            }
        }
    }.getOrDefault(emptyList())

    private fun encodeEquippedItems(items: List<EquippedSlotItem>): String {
        val arr = JSONArray()
        items.forEach { item ->
            arr.put(
                JSONObject()
                    .put("slot", item.slot.name)
                    .put("itemId", item.itemId)
                    .put("name", item.name)
                    .put("itemLevel", item.itemLevel)
                    .put("rarity", item.rarity.name)
                    .put("enchantName", item.enchantName ?: JSONObject.NULL)
                    .put("stats", encodeCharacterStats(item.stats))
                    .put("weaponSpeedSec", item.weaponSpeedSec?.takeIf { it > 0.0 } ?: JSONObject.NULL)
                    .put("iconName", item.iconName ?: JSONObject.NULL)
            )
        }
        return arr.toString()
    }

    private fun decodeEquippedItems(raw: String): List<EquippedSlotItem> = runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                add(
                    EquippedSlotItem(
                        slot = GearSlot.fromRaw(obj.optString("slot")),
                        itemId = obj.optInt("itemId", 0),
                        name = obj.optString("name"),
                        itemLevel = obj.optInt("itemLevel", 0),
                        rarity = ItemRarity.fromRaw(obj.optString("rarity")),
                        enchantName = if (obj.isNull("enchantName")) null else obj.optString("enchantName").takeIf { it.isNotBlank() },
                        stats = decodeCharacterStats(obj.optJSONObject("stats")?.toString()),
                        weaponSpeedSec = if (!obj.has("weaponSpeedSec") || obj.isNull("weaponSpeedSec")) {
                            null
                        } else {
                            obj.optDouble("weaponSpeedSec", 0.0).takeIf { !it.isNaN() && it > 0.0 }
                        },
                        iconName = if (obj.isNull("iconName")) null else obj.optString("iconName").takeIf { it.isNotBlank() }
                    )
                )
            }
        }
    }.getOrDefault(emptyList())

    private fun encodeCharacterStats(s: CharacterStats): JSONObject = JSONObject()
        .put("strength", s.strength)
        .put("agility", s.agility)
        .put("stamina", s.stamina)
        .put("intellect", s.intellect)
        .put("spirit", s.spirit)
        .put("attackPower", s.attackPower)
        .put("spellPower", s.spellPower)
        .put("healingPower", s.healingPower)
        .put("hitPct", s.hitPct)
        .put("critPct", s.critPct)
        .put("hastePct", s.hastePct)
        .put("mp5", s.mp5)
        .put("armor", s.armor)
        .put("weaponDps", s.weaponDps)
        .put("defense", s.defense)
        .put("dodgePct", s.dodgePct)
        .put("parryPct", s.parryPct)
        .put("blockPct", s.blockPct)
        .put("blockValue", s.blockValue)

    private fun decodeCharacterStats(raw: String?): CharacterStats {
        if (raw.isNullOrBlank()) return CharacterStats()
        return runCatching {
            val obj = JSONObject(raw)
            CharacterStats(
                strength = obj.optDouble("strength", 0.0),
                agility = obj.optDouble("agility", 0.0),
                stamina = obj.optDouble("stamina", 0.0),
                intellect = obj.optDouble("intellect", 0.0),
                spirit = obj.optDouble("spirit", 0.0),
                attackPower = obj.optDouble("attackPower", 0.0),
                spellPower = obj.optDouble("spellPower", 0.0),
                healingPower = obj.optDouble("healingPower", 0.0),
                hitPct = obj.optDouble("hitPct", 0.0),
                critPct = obj.optDouble("critPct", 0.0),
                hastePct = obj.optDouble("hastePct", 0.0),
                mp5 = obj.optDouble("mp5", 0.0),
                armor = obj.optDouble("armor", 0.0),
                weaponDps = obj.optDouble("weaponDps", 0.0),
                defense = obj.optDouble("defense", 0.0),
                dodgePct = obj.optDouble("dodgePct", 0.0),
                parryPct = obj.optDouble("parryPct", 0.0),
                blockPct = obj.optDouble("blockPct", 0.0),
                blockValue = obj.optDouble("blockValue", 0.0)
            )
        }.getOrDefault(CharacterStats())
    }

    companion object {
        fun sanitizeDocId(raw: String): String {
            val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(120)
            return cleaned.ifBlank { "doc_${System.currentTimeMillis()}" }
        }
    }
}
