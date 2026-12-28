package com.example.data

import com.example.domain.AppearanceSettings
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterProfessionEntry
import com.example.domain.CharacterProfessionProfile
import com.example.domain.CharacterSourceType
import com.example.domain.CharacterStats
import com.example.domain.EquippedSlotItem
import com.example.domain.FarmRunLog
import com.example.domain.FightStyle
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.GoldPlanKind
import com.example.domain.ItemRarity
import com.example.domain.MarketAlertSensitivity
import com.example.domain.MarketRadarPreferences
import com.example.domain.PinnedGoldPlan
import com.example.domain.SimProfileDoc
import com.example.domain.WatchedItemRecord
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.WowRuleset
import com.google.firebase.Timestamp
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class TransferPreferences(
    val defaultRegion: String,
    val defaultRuleset: String,
    val defaultFaction: String,
    val activeCharacterId: String?,
    val updatedAtEpochMs: Long
)

data class TransferMarketObservation(
    val marketKey: String,
    val itemId: Int,
    val priceMeasure: String,
    val observedAtEpochMs: Long,
    val snapshotKey: String,
    val unitPriceCopper: Long,
    val listedQuantity: Int? = null
)

data class TransferMarketLatestQuote(
    val marketKey: String,
    val itemId: Int,
    val priceMeasure: String,
    val marketLabel: String,
    val observedAtEpochMs: Long,
    val snapshotKey: String,
    val unitPriceCopper: Long,
    val listedQuantity: Int? = null
)

data class TransferMarketHistory(
    val observations: List<TransferMarketObservation> = emptyList(),
    val latestQuotes: List<TransferMarketLatestQuote> = emptyList()
) {
    val isEmpty: Boolean
        get() = observations.isEmpty() && latestQuotes.isEmpty()

    /** Distinct UTC calendar days covered by historical observations, for transfer feedback. */
    fun distinctDayCount(): Int = observations
        .asSequence()
        .filter { it.observedAtEpochMs > 0L }
        .map { it.observedAtEpochMs / 86_400_000L }
        .distinct()
        .count()
}

data class MaruTransferBundle(
    val schemaVersion: Int = PhoneTransferCodec.CURRENT_SCHEMA_VERSION,
    val exportedAtEpochMs: Long,
    val preferences: TransferPreferences?,
    val characters: List<ForeverCharacter>,
    val simProfiles: List<SimProfileDoc>,
    val personalState: PersonalLocalState,
    val marketHistory: TransferMarketHistory = TransferMarketHistory(),
    val personalPresence: TransferPersonalPresence = TransferPersonalPresence()
)

data class TransferWorkspaceMergeResult(
    val addedCharacters: Int = 0,
    val updatedCharacters: Int = 0,
    val addedSimProfiles: Int = 0,
    val updatedSimProfiles: Int = 0,
    val adoptedPreferences: Boolean = false,
    val addedMarketObservations: Int = 0,
    val upsertedMarketLatestQuotes: Int = 0,
    val remappedCharacterIds: Map<String, String> = emptyMap()
) {
    val totalChanged: Int
        get() = addedCharacters + updatedCharacters + addedSimProfiles + updatedSimProfiles +
            (if (adoptedPreferences) 1 else 0) + addedMarketObservations + upsertedMarketLatestQuotes
}

/**
 * Account-free, offline-safe JSON codec for moving a full Maru workspace between phones
 * via Android's system file picker (SAF).
 *
 * Schema history (strictly backward-compatible on decode):
 * - v1: Core workspace, characters, sim profiles, guilds, Campfire/Hearth history, professions, appearance.
 * - v2: Unified watched items, Market Radar preferences, Hearth keepsakes, Sketchbook memories, greeting history.
 * - v3: Complete addon snapshot/package transfer (Attune snapshot + parsed definition package,
 *       Poise package + per-character selections, Syndicator, Journalator), material verdict history,
 *       device-free SavedVariables relink hints (never URIs), and compact Room auction price history.
 * - v4: Permanent Guild Chronicle history (kept separate from temporary guild activity feeds and
 *       personal Sketchbook memories).
 *
 * Never exports credentials, Google/Firebase UIDs, Android SAF URIs, filesystem paths, raw Lua,
 * raw addon ZIPs, or regenerable network/item caches.
 */
object PhoneTransferCodec {
    const val FORMAT_ID = "maru_phone_transfer"
    const val CURRENT_SCHEMA_VERSION = 4
    const val MAX_IMPORT_BYTES = 32 * 1024 * 1024 // 32 MB safety cap

    fun suggestedFileName(nowEpochMs: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }
        return "maru-transfer-${fmt.format(Date(nowEpochMs))}.json"
    }

    fun encodeBundle(bundle: MaruTransferBundle): String {
        val root = JSONObject()
            .put("format", FORMAT_ID)
            .put("schemaVersion", bundle.schemaVersion)
            .put("exportedAtEpochMs", bundle.exportedAtEpochMs)
            .put("preferences", bundle.preferences?.let(::encodePreferences) ?: JSONObject.NULL)
            .put("characters", JSONArray().apply { bundle.characters.forEach { put(encodeCharacter(it)) } })
            .put("simProfiles", JSONArray().apply { bundle.simProfiles.forEach { put(encodeSimProfile(it)) } })
            .put("personalState", encodePersonalState(bundle.personalState))
        if (!bundle.marketHistory.isEmpty) {
            root.put("marketHistory", encodeMarketHistory(bundle.marketHistory))
        }
        val encoded = root.toString()
        val byteCount = encoded.toByteArray(Charsets.UTF_8).size
        require(byteCount <= MAX_IMPORT_BYTES) {
            "Transfer backup is too large (${byteCount / (1024 * 1024)} MB, limit ${MAX_IMPORT_BYTES / (1024 * 1024)} MB)."
        }
        return encoded
    }

    fun decodeBundle(rawJson: String): Result<MaruTransferBundle> = runCatching {
        val trimmed = rawJson.trim()
        require(trimmed.isNotBlank()) { "Transfer file is empty." }
        require(trimmed.toByteArray(Charsets.UTF_8).size <= MAX_IMPORT_BYTES) {
            "Transfer file is too large to import safely."
        }

        val root = try {
            JSONObject(trimmed)
        } catch (e: Exception) {
            throw IllegalArgumentException("Not a valid JSON transfer file.")
        }

        val format = root.optString("format", "")
        require(format == FORMAT_ID) {
            "This file is not a Maru transfer file."
        }
        val schemaVersion = root.optInt("schemaVersion", 0)
        require(schemaVersion in 1..CURRENT_SCHEMA_VERSION) {
            "Unsupported Maru transfer version ($schemaVersion). Update Maru before restoring."
        }

        val exportedAt = root.optLong("exportedAtEpochMs", 0L).coerceAtLeast(0L)
        val prefs = root.optJSONObject("preferences")?.let(::decodePreferences)

        val characters = mutableListOf<ForeverCharacter>()
        root.optJSONArray("characters")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { characters += decodeCharacter(it) }
            }
        }

        val simProfiles = mutableListOf<SimProfileDoc>()
        root.optJSONArray("simProfiles")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { simProfiles += decodeSimProfile(it) }
            }
        }

        // Legacy "watchlist" arrays in older v1/v2 backup payloads are intentionally ignored.
        val personalObj = root.optJSONObject("personalState")
        val (personal, presence) = if (personalObj != null) {
            decodePersonalStateWithPresence(personalObj)
        } else {
            PersonalLocalState() to TransferPersonalPresence(
                enchantReminders = false,
                ignoreRareTrinketsRingsRelics = false,
                appearanceUseClassColor = false,
                appearanceMatchMaruClassLook = false,
                appearanceDarkTheme = false,
                appearanceShowResetTimers = false,
                appearanceFontChoice = false,
                marketRadarSensitivity = false
            )
        }
        val marketHistory = decodeMarketHistory(root.optJSONObject("marketHistory"))

        MaruTransferBundle(
            schemaVersion = schemaVersion,
            exportedAtEpochMs = exportedAt,
            preferences = prefs,
            characters = characters,
            simProfiles = simProfiles,
            personalState = personal,
            marketHistory = marketHistory,
            personalPresence = presence
        )
    }

    private fun encodePreferences(p: TransferPreferences): JSONObject = JSONObject()
        .put("defaultRegion", p.defaultRegion)
        .put("defaultRuleset", p.defaultRuleset)
        .put("defaultFaction", p.defaultFaction)
        .put("activeCharacterId", p.activeCharacterId ?: JSONObject.NULL)
        .put("updatedAtEpochMs", p.updatedAtEpochMs)

    private fun decodePreferences(obj: JSONObject): TransferPreferences = TransferPreferences(
        defaultRegion = WowRegion.fromCode(obj.optString("defaultRegion")).code,
        defaultRuleset = WowRuleset.fromApiName(obj.optString("defaultRuleset")).apiName,
        defaultFaction = WowFaction.fromRaw(obj.optString("defaultFaction")).name,
        activeCharacterId = optNullableString(obj, "activeCharacterId"),
        updatedAtEpochMs = obj.optLong("updatedAtEpochMs", 0L).coerceAtLeast(0L)
    )

    private fun encodeSimProfile(sim: SimProfileDoc): JSONObject = JSONObject()
        .put("id", sim.id)
        .put("characterId", sim.characterId)
        .put("label", sim.label)
        .put("fightStyle", sim.fightStyle)
        .put("fightDurationSec", sim.fightDurationSec)
        .put("buffFlags", JSONArray(sim.buffFlags))
        .put("lastSimulatedDps", sim.lastSimulatedDps)
        .put("overrideSlot", sim.overrideSlot ?: JSONObject.NULL)
        .put("overrideItemId", sim.overrideItemId ?: JSONObject.NULL)
        .put("updatedAtEpochMs", sim.updatedAt?.toDate()?.time ?: 0L)

    private fun decodeSimProfile(obj: JSONObject): SimProfileDoc {
        val tsMs = obj.optLong("updatedAtEpochMs", 0L).coerceAtLeast(0L)
        val ts = if (tsMs > 0L) Timestamp(Date(tsMs)) else null
        val flags = mutableListOf<String>()
        obj.optJSONArray("buffFlags")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let { flags += it }
            }
        }
        return SimProfileDoc(
            id = obj.optString("id"),
            userId = "local",
            characterId = obj.optString("characterId"),
            label = obj.optString("label", "Saved Sim"),
            fightStyle = FightStyle.fromRaw(obj.optString("fightStyle")).name,
            fightDurationSec = obj.optLong("fightDurationSec", 180L).coerceIn(30L, 900L),
            buffFlags = flags,
            lastSimulatedDps = obj.optDouble("lastSimulatedDps", 0.0).coerceIn(0.0, 50_000.0),
            overrideSlot = optNullableString(obj, "overrideSlot"),
            overrideItemId = if (obj.isNull("overrideItemId")) null else obj.optLong("overrideItemId", 0L).takeIf { it > 0L },
            createdAt = ts,
            updatedAt = ts
        )
    }

    private fun encodePersonalState(state: PersonalLocalState): JSONObject {
        val appearanceObj = JSONObject()
            .put("useClassColor", state.appearance.useClassColor)
            .put("matchMaruClassLook", state.appearance.matchMaruClassLook)
            .put("darkTheme", state.appearance.darkTheme)
            .put("showResetTimers", state.appearance.showResetTimers)
            .put("fontChoice", state.appearance.fontChoice.storageKey)

        val intentsObj = JSONObject()
        state.playIntents.forEach { (charId, intent) ->
            intentsObj.put(charId, intent.name)
        }

        val ignoresObj = JSONObject()
        state.ignoredFindItemIds.forEach { (charId, ids) ->
            if (ids.isNotEmpty()) ignoresObj.put(charId, JSONArray(ids.sorted()))
        }

        val skippedAttuneObj = JSONObject()
        state.skippedAttuneChainIds.forEach { (charId, ids) ->
            if (ids.isNotEmpty()) skippedAttuneObj.put(charId, JSONArray(ids.sorted()))
        }

        val levelingObj = JSONObject()
        state.levelingSelections.forEach { (charId, set) ->
            levelingObj.put(charId, JSONArray(set.sorted()))
        }

        val guildsObj = JSONObject()
        state.followedGuilds.forEach { (key, record) ->
            guildsObj.put(key, encodeFollowedGuildRecord(record))
        }

        val guildNotesObj = JSONObject()
        state.guildMemberPlanningNotes.forEach { (key, note) ->
            guildNotesObj.put(key, encodeGuildMemberPlanningNoteJson(note))
        }

        val guildPairingsObj = JSONObject()
        state.guildPairings.forEach { (key, pairing) ->
            guildPairingsObj.put(key, encodeGuildCharacterPairingJson(pairing))
        }

        val cachedGuildProfilesObj = JSONObject()
        state.cachedGuildMemberProfiles.forEach { (key, profile) ->
            cachedGuildProfilesObj.put(key, encodeCachedGuildMemberProfileJson(profile))
        }

        val campfireObj = JSONObject()
        state.campfire.forEach { (key, mem) ->
            campfireObj.put(
                key,
                JSONObject()
                    .put("latest", encodeCharacter(mem.latest))
                    .put("previous", mem.previous?.let(::encodeCharacter) ?: JSONObject.NULL)
                    .put("observed", mem.observed)
                    .put("armoryUrl", mem.armoryUrl ?: JSONObject.NULL)
                    .put("spec", EquipmentTenureRules.normalizeSpec(mem.spec))
                    .put("previousSpec", EquipmentTenureRules.normalizeSpec(mem.previousSpec))
            )
        }

        val syncsObj = JSONObject()
        state.syncs.forEach { (key, sync) ->
            syncsObj.put(key, encodeCampfireSyncJson(sync, ::encodeCharacter))
        }

        val armoryProfilesObj = JSONObject()
        state.savedArmoryProfiles.forEach { (key, record) ->
            armoryProfilesObj.put(key, encodeSavedArmoryProfile(record))
        }

        val profsArr = JSONArray()
        state.professionProfiles.values.forEach { p ->
            val presentIds = p.presentMaterialIds
                .filter { it > 0 && (p.ownedMaterials[it] ?: 0) <= 0 }
                .sorted()
            profsArr.put(
                JSONObject()
                    .put("characterId", p.characterId)
                    .put("professions", JSONArray().apply {
                        p.professions.forEach { e ->
                            put(JSONObject().put("name", e.name).put("skill", e.skillLevel))
                        }
                    })
                    .put("knownRecipeIds", JSONArray(p.knownRecipeIds.sorted()))
                    .put("ownedMaterials", JSONObject().apply {
                        p.ownedMaterials.forEach { (itemId, qty) ->
                            if (qty > 0) put(itemId.toString(), qty)
                        }
                    })
                    .apply {
                        if (presentIds.isNotEmpty()) put("presentMaterialIds", JSONArray(presentIds))
                    }
                    .put("scannedRecipes", encodeScannedRecipesJson(p.scannedRecipes))
            )
        }

        val pinsArr = JSONArray()
        state.pinnedPlans.forEach { p ->
            pinsArr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("characterId", p.characterId ?: JSONObject.NULL)
                    .put("characterName", p.characterName)
                    .put("kind", p.kind.name)
                    .put("title", p.title)
                    .put("subtitle", p.subtitle)
                    .put("targetItemId", p.targetItemId)
                    .put("region", p.region.code)
                    .put("ruleset", p.ruleset.apiName)
                    .put("summaryLine", p.summaryLine)
                    .put("calculationBreakdown", p.calculationBreakdown)
                    .put("sourceLabel", p.sourceLabel)
                    .put("observedAtEpochMs", p.observedAtEpochMs ?: JSONObject.NULL)
                    .put("pinnedAtEpochMs", p.pinnedAtEpochMs)
            )
        }

        val logsArr = JSONArray()
        state.farmRunLogs.forEach { log ->
            logsArr.put(
                JSONObject()
                    .put("id", log.id)
                    .put("farmId", log.farmId)
                    .put("characterId", log.characterId)
                    .put("durationMinutes", log.durationMinutes)
                    .put("drops", JSONObject().apply {
                        log.drops.forEach { (itemId, count) ->
                            if (count > 0) put(itemId.toString(), count)
                        }
                    })
                    .put("recordedAtEpochMs", log.recordedAtEpochMs)
            )
        }

        val baselinesObj = JSONObject()
        state.characterHearthBaselines.forEach { (key, b) ->
            baselinesObj.put(key, encodeCharacterHearthBaselineJson(b))
        }

        val sketchbookArr = JSONArray()
        state.sketchbookMemories.forEach { m ->
            sketchbookArr.put(encodeSketchbookMemoryJson(m))
        }

        val keepsakesObj = JSONObject()
        state.hearthKeepsakes.forEach { (key, ks) ->
            keepsakesObj.put(key, encodeHearthKeepsakeJson(ks))
        }

        val watchedArr = JSONArray()
        state.watchedItems.forEach { record ->
            watchedArr.put(encodeWatchedItemJson(record))
        }

        val snoozesObj = JSONObject()
        state.marketRadar.snoozedUntilByItemId.forEach { (itemId, untilMs) ->
            if (itemId > 0 && untilMs > 0L) snoozesObj.put(itemId.toString(), untilMs)
        }
        val marketRadarObj = JSONObject()
            .put("sensitivity", state.marketRadar.sensitivity.storageKey)
            .put("pinnedItemIds", JSONArray(state.marketRadar.pinnedItemIds.sorted()))
            .put("snoozedUntilByItemId", snoozesObj)

        val relinkHints = state.luaRelinkHintsForExport()

        return JSONObject()
            .put("enchantReminders", state.enchantReminders)
            .put(
                "ignoreRareTrinketsRingsRelicsForUpgradePrompts",
                state.ignoreRareTrinketsRingsRelicsForUpgradePrompts
            )
            .put("appearance", appearanceObj)
            .put("mainCharacterId", state.mainCharacterId ?: JSONObject.NULL)
            .put("characterOrder", JSONArray(state.characterOrder))
            .put("playIntents", intentsObj)
            .put("ignoredFindItemIds", ignoresObj)
            .put("skippedAttuneChainIds", skippedAttuneObj)
            .put("levelingSelections", levelingObj)
            .put("followedGuilds", guildsObj)
            .put("guildMemberPlanningNotes", guildNotesObj)
            .put("guildPairings", guildPairingsObj)
            .put("cachedGuildMemberProfiles", cachedGuildProfilesObj)
            .put("campfire", campfireObj)
            .put("syncs", syncsObj)
            .put("savedArmoryProfiles", armoryProfilesObj)
            .put("professionProfiles", profsArr)
            .put("pinnedPlans", pinsArr)
            .put("watchedItems", watchedArr)
            .put("marketRadar", marketRadarObj)
            .put("farmRunLogs", logsArr)
            .put("characterHearthBaselines", baselinesObj)
            .put("sketchbookMemories", sketchbookArr)
            .put("hearthKeepsakes", keepsakesObj)
            .put("acknowledgedArrivalKeys", JSONArray(state.acknowledgedArrivalKeys.toList()))
            .put("lastSeenGuildEventKey", state.lastSeenGuildEventKey ?: JSONObject.NULL)
            .put("lastAppOpenEpochMs", state.lastAppOpenEpochMs ?: JSONObject.NULL)
            .put("hearthVisitDays", JSONArray(state.hearthVisitDays.sorted()))
            .put("maruGreetingHistory", encodeMaruGreetingMemoryJson(state.maruGreetingHistory))
            .apply {
                if (state.equipmentTenure.isNotEmpty()) {
                    put("equipmentTenure", JSONObject(encodeEquipmentTenureMapJson(state.equipmentTenure)))
                }
                if (state.materialVerdictMemory.isNotEmpty()) {
                    put("materialVerdictMemory", JSONObject(encodeMaterialVerdictMemory(state.materialVerdictMemory)))
                }
                if (state.syndicatorSnapshots.isNotEmpty()) {
                    put("syndicatorSnapshots", JSONObject(encodeSyndicatorSnapshotsJson(state.syndicatorSnapshots)))
                }
                state.journalatorStatsSnapshot?.let {
                    put("journalatorStatsSnapshot", JSONObject(encodeJournalatorStatsSnapshotJson(it)))
                }
                state.attuneSnapshot?.let {
                    put("attuneSnapshot", JSONObject(encodeAttuneSnapshotJson(it)))
                }
                state.attunePackage?.let {
                    put("attunePackage", JSONObject(encodeAttunePackageJson(it)))
                }
                state.poisePackage?.let {
                    put("poisePackage", JSONObject(encodePoisePackageJson(it)))
                }
                if (state.poiseSelectionsByCharId.isNotEmpty()) {
                    put("poiseSelectionsByCharId", JSONObject(encodePoiseSelectionsJson(state.poiseSelectionsByCharId)))
                }
                if (relinkHints.isNotEmpty()) {
                    put("linkedLuaRelinkHints", JSONArray(encodeLuaRelinkHintsJson(relinkHints)))
                }
                if (state.guildChronicle.guilds.isNotEmpty()) {
                    put("guildChronicle", encodeGuildChronicleStateJson(state.guildChronicle))
                }
            }
    }

    private fun decodePersonalStateWithPresence(obj: JSONObject): Pair<PersonalLocalState, TransferPersonalPresence> {
        val appObj = obj.optJSONObject("appearance")
        val appearance = AppearanceSettings(
            useClassColor = appObj?.optBoolean("useClassColor", false) ?: false,
            matchMaruClassLook = appObj?.optBoolean("matchMaruClassLook", false) ?: false,
            darkTheme = appObj?.optBoolean("darkTheme", true) ?: true,
            showResetTimers = appObj?.optBoolean("showResetTimers", true) ?: true,
            fontChoice = com.example.domain.MaruFontChoice.fromStorageKey(appObj?.let { optNullableString(it, "fontChoice") })
        )
        val radarObj = obj.optJSONObject("marketRadar")
        val presence = TransferPersonalPresence(
            enchantReminders = obj.has("enchantReminders") && !obj.isNull("enchantReminders"),
            ignoreRareTrinketsRingsRelics = obj.has("ignoreRareTrinketsRingsRelicsForUpgradePrompts") &&
                !obj.isNull("ignoreRareTrinketsRingsRelicsForUpgradePrompts"),
            appearanceUseClassColor = appObj != null && appObj.has("useClassColor") && !appObj.isNull("useClassColor"),
            appearanceMatchMaruClassLook = appObj != null && appObj.has("matchMaruClassLook") && !appObj.isNull("matchMaruClassLook"),
            appearanceDarkTheme = appObj != null && appObj.has("darkTheme") && !appObj.isNull("darkTheme"),
            appearanceShowResetTimers = appObj != null && appObj.has("showResetTimers") && !appObj.isNull("showResetTimers"),
            appearanceFontChoice = appObj != null && appObj.has("fontChoice") && !appObj.isNull("fontChoice"),
            marketRadarSensitivity = radarObj != null && radarObj.has("sensitivity") && !radarObj.isNull("sensitivity")
        )

        val order = mutableListOf<String>()
        obj.optJSONArray("characterOrder")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let { order += it }
            }
        }

        val playIntents = mutableMapOf<String, CharacterPlayIntent>()
        obj.optJSONObject("playIntents")?.let { mapObj ->
            mapObj.keys().forEach { charId ->
                val raw = mapObj.optString(charId)
                val parsed = runCatching { CharacterPlayIntent.valueOf(raw) }.getOrNull()
                if (charId.isNotBlank() && parsed != null) {
                    playIntents[charId] = parsed
                }
            }
        }

        val ignores = mutableMapOf<String, Set<Int>>()
        obj.optJSONObject("ignoredFindItemIds")?.let { mapObj ->
            mapObj.keys().forEach { charId ->
                val arr = mapObj.optJSONArray(charId) ?: return@forEach
                val ids = (0 until arr.length()).mapNotNull { idx -> arr.optInt(idx, 0).takeIf { it > 0 } }.toSet()
                if (charId.isNotBlank() && ids.isNotEmpty()) ignores[charId] = ids
            }
        }

        val skippedAttuneChains = mutableMapOf<String, Set<String>>()
        obj.optJSONObject("skippedAttuneChainIds")?.let { mapObj ->
            mapObj.keys().forEach { charId ->
                val arr = mapObj.optJSONArray(charId) ?: return@forEach
                val ids = (0 until arr.length()).mapNotNull { idx -> arr.optString(idx).trim().takeIf { it.isNotEmpty() } }.toSet()
                if (charId.isNotBlank() && ids.isNotEmpty()) skippedAttuneChains[charId] = ids
            }
        }

        val leveling = mutableMapOf<String, Set<String>>()
        obj.optJSONObject("levelingSelections")?.let { mapObj ->
            mapObj.keys().forEach { charId ->
                val arr = mapObj.optJSONArray(charId) ?: return@forEach
                val names = (0 until arr.length()).mapNotNull { idx -> arr.optString(idx).takeIf { it.isNotBlank() } }.toSet()
                if (charId.isNotBlank()) leveling[charId] = names
            }
        }

        val guilds = mutableMapOf<String, FollowedGuildRecord>()
        obj.optJSONObject("followedGuilds")?.let { mapObj ->
            mapObj.keys().forEach { key ->
                val rec = decodeFollowedGuildRecordJson(mapObj.optJSONObject(key)) ?: return@forEach
                guilds[rec.guildKey] = rec
            }
        }

        val guildNotes = mutableMapOf<String, GuildMemberPlanningNote>()
        obj.optJSONObject("guildMemberPlanningNotes")?.let { mapObj ->
            mapObj.keys().forEach { key ->
                val note = decodeGuildMemberPlanningNoteJson(mapObj.optJSONObject(key)) ?: return@forEach
                guildNotes[note.memberKey] = note
            }
        }

        val guildPairings = mutableMapOf<String, GuildCharacterPairing>()
        obj.optJSONObject("guildPairings")?.let { mapObj ->
            mapObj.keys().forEach { key ->
                val pairing = decodeGuildCharacterPairingJson(mapObj.optJSONObject(key)) ?: return@forEach
                guildPairings[GuildPlanning.pairingKey(pairing.guildKey, pairing.activeCharacterId)] = pairing
            }
        }

        val cachedGuildProfiles = mutableMapOf<String, CachedGuildMemberProfile>()
        obj.optJSONObject("cachedGuildMemberProfiles")?.let { mapObj ->
            mapObj.keys().forEach { key ->
                val profile = decodeCachedGuildMemberProfileJson(mapObj.optJSONObject(key)) ?: return@forEach
                cachedGuildProfiles[profile.memberKey] = profile
            }
        }

        val campfire = mutableMapOf<String, CampfireMemory>()
        obj.optJSONObject("campfire")?.let { mapObj ->
            mapObj.keys().forEach { key ->
                val memObj = mapObj.optJSONObject(key) ?: return@forEach
                val latestObj = memObj.optJSONObject("latest") ?: return@forEach
                val latest = decodeCharacter(latestObj)
                val previous = memObj.optJSONObject("previous")?.let(::decodeCharacter)
                val spec = if (memObj.has("spec") && !memObj.isNull("spec")) {
                    EquipmentTenureRules.normalizeSpec(memObj.optString("spec"))
                } else {
                    EquipmentTenureRules.normalizeSpec(latest.spec)
                }
                val previousSpec = if (memObj.has("previousSpec") && !memObj.isNull("previousSpec")) {
                    EquipmentTenureRules.normalizeSpec(memObj.optString("previousSpec"))
                } else {
                    EquipmentTenureRules.normalizeSpec(previous?.spec)
                }
                campfire[key] = CampfireMemory(
                    latest = latest,
                    previous = previous,
                    observed = memObj.optLong("observed", 0L),
                    armoryUrl = optNullableString(memObj, "armoryUrl"),
                    spec = spec,
                    previousSpec = previousSpec
                )
            }
        }

        val syncs = mutableMapOf<String, CampfireSync>()
        obj.optJSONObject("syncs")?.let { mapObj ->
            mapObj.keys().forEach { key ->
                val syncObj = mapObj.optJSONObject(key) ?: return@forEach
                syncs[key] = decodeCampfireSyncJson(syncObj, ::decodeCharacter)
            }
        }

        val armoryProfiles = mutableMapOf<String, SavedArmoryProfileRecord>()
        obj.optJSONObject("savedArmoryProfiles")?.let { mapObj ->
            mapObj.keys().forEach { key ->
                val rec = mapObj.optJSONObject(key)?.let(::decodeSavedArmoryProfile) ?: return@forEach
                armoryProfiles[key] = rec
            }
        }

        val profs = mutableMapOf<String, CharacterProfessionProfile>()
        obj.optJSONArray("professionProfiles")?.let { arr ->
            for (i in 0 until arr.length()) {
                val pObj = arr.optJSONObject(i) ?: continue
                val charId = pObj.optString("characterId").takeIf { it.isNotBlank() } ?: continue
                val entries = mutableListOf<CharacterProfessionEntry>()
                pObj.optJSONArray("professions")?.let { pArr ->
                    for (j in 0 until pArr.length()) {
                        val eObj = pArr.optJSONObject(j) ?: continue
                        val name = eObj.optString("name").takeIf { it.isNotBlank() } ?: continue
                        entries += CharacterProfessionEntry(name, eObj.optInt("skill", 1).coerceIn(1, 300))
                    }
                }
                val recipes = mutableSetOf<Int>()
                pObj.optJSONArray("knownRecipeIds")?.let { rArr ->
                    for (j in 0 until rArr.length()) {
                        rArr.optInt(j, 0).takeIf { it > 0 }?.let { recipes += it }
                    }
                }
                val owned = mutableMapOf<Int, Int>()
                val present = mutableSetOf<Int>()
                val oObj = pObj.optJSONObject("ownedMaterials")
                if (oObj != null) {
                    oObj.keys().forEach { k ->
                        val id = k.toIntOrNull()?.takeIf { it > 0 } ?: return@forEach
                        val rawVal = oObj.opt(k)
                        if (rawVal is Boolean) {
                            if (rawVal) present += id
                        } else {
                            val qty = oObj.optInt(k, 0)
                            if (qty > 0) owned[id] = qty
                        }
                    }
                } else {
                    pObj.optJSONArray("ownedMaterials")?.let { legacyArr ->
                        for (j in 0 until legacyArr.length()) {
                            legacyArr.optInt(j, 0).takeIf { it > 0 }?.let { present += it }
                        }
                    }
                }
                listOf("presentMaterialIds", "markedMaterialIds", "markedMaterials").forEach { key ->
                    pObj.optJSONArray(key)?.let { pArr ->
                        for (j in 0 until pArr.length()) {
                            pArr.optInt(j, 0).takeIf { it > 0 && it !in owned }?.let { present += it }
                        }
                    }
                }
                val scanned = decodeScannedRecipesJson(pObj.optJSONObject("scannedRecipes"))
                profs[charId] = CharacterProfessionProfile(charId, entries, recipes, owned, scanned, present - owned.keys)
            }
        }

        val pins = mutableListOf<PinnedGoldPlan>()
        obj.optJSONArray("pinnedPlans")?.let { arr ->
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                pins += PinnedGoldPlan(
                    id = p.optString("id"),
                    characterId = optNullableString(p, "characterId"),
                    characterName = p.optString("characterName", "Any Hero"),
                    kind = runCatching { GoldPlanKind.valueOf(p.optString("kind")) }.getOrDefault(GoldPlanKind.FARM),
                    title = p.optString("title"),
                    subtitle = p.optString("subtitle"),
                    targetItemId = p.optInt("targetItemId", 0),
                    region = WowRegion.fromCode(p.optString("region")),
                    ruleset = WowRuleset.fromApiName(p.optString("ruleset")),
                    summaryLine = p.optString("summaryLine"),
                    calculationBreakdown = p.optString("calculationBreakdown"),
                    sourceLabel = p.optString("sourceLabel"),
                    observedAtEpochMs = if (p.isNull("observedAtEpochMs")) null else p.optLong("observedAtEpochMs"),
                    pinnedAtEpochMs = p.optLong("pinnedAtEpochMs", 0L)
                )
            }
        }

        val logs = mutableListOf<FarmRunLog>()
        obj.optJSONArray("farmRunLogs")?.let { arr ->
            for (i in 0 until arr.length()) {
                val l = arr.optJSONObject(i) ?: continue
                val drops = mutableMapOf<Int, Int>()
                l.optJSONObject("drops")?.let { dObj ->
                    dObj.keys().forEach { k ->
                        val id = k.toIntOrNull() ?: return@forEach
                        val qty = dObj.optInt(k, 0)
                        if (qty > 0) drops[id] = qty
                    }
                }
                logs += FarmRunLog(
                    id = l.optString("id"),
                    farmId = l.optString("farmId"),
                    characterId = l.optString("characterId"),
                    durationMinutes = l.optInt("durationMinutes", 30).coerceAtLeast(1),
                    drops = drops,
                    recordedAtEpochMs = l.optLong("recordedAtEpochMs", 0L)
                )
            }
        }

        val baselines = mutableMapOf<String, CharacterHearthBaseline>()
        obj.optJSONObject("characterHearthBaselines")?.let { mapObj ->
            mapObj.keys().forEach { key ->
                val bObj = mapObj.optJSONObject(key) ?: return@forEach
                val b = decodeCharacterHearthBaselineJson(bObj)
                if (b.characterKey.isNotBlank()) baselines[b.characterKey] = b
            }
        }

        val sketchbook = mutableListOf<SketchbookMemoryRecord>()
        obj.optJSONArray("sketchbookMemories")?.let { arr ->
            for (i in 0 until arr.length()) {
                val mObj = arr.optJSONObject(i) ?: continue
                val mem = decodeSketchbookMemoryJson(mObj)
                if (mem.id.isNotBlank()) sketchbook += mem
            }
        }

        val keepsakes = mutableMapOf<String, HearthKeepsakeRecord>()
        obj.optJSONObject("hearthKeepsakes")?.let { mapObj ->
            mapObj.keys().forEach { key ->
                val ksObj = mapObj.optJSONObject(key) ?: return@forEach
                val ks = decodeHearthKeepsakeJson(ksObj) ?: return@forEach
                if (ks.id.isNotBlank()) keepsakes[ks.id] = ks
            }
        }

        val ackKeys = mutableSetOf<String>()
        obj.optJSONArray("acknowledgedArrivalKeys")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let { ackKeys += it }
            }
        }

        val lastOpen = if (obj.isNull("lastAppOpenEpochMs")) null else obj.optLong("lastAppOpenEpochMs", 0L).takeIf { it > 0L }
        val visitDays = mutableSetOf<String>()
        obj.optJSONArray("hearthVisitDays")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let { visitDays += it }
            }
        }
        val greetingHistory = decodeMaruGreetingMemoryJson(obj.optJSONObject("maruGreetingHistory"))

        val decodedRadar = obj.optJSONObject("marketRadar")?.let { rObj ->
            val radarPins = mutableSetOf<Int>()
            rObj.optJSONArray("pinnedItemIds")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optInt(i, 0).takeIf { it > 0 }?.let { radarPins += it }
                }
            }
            val snoozes = mutableMapOf<Int, Long>()
            rObj.optJSONObject("snoozedUntilByItemId")?.let { sObj ->
                sObj.keys().forEach { key ->
                    val id = key.toIntOrNull()?.takeIf { it > 0 } ?: return@forEach
                    val until = sObj.optLong(key, 0L)
                    if (until > 0L) snoozes[id] = until
                }
            }
            MarketRadarPreferences(
                sensitivity = MarketAlertSensitivity.fromStorageKey(optNullableString(rObj, "sensitivity")),
                pinnedItemIds = radarPins,
                snoozedUntilByItemId = snoozes
            )
        } ?: MarketRadarPreferences()

        val decodedWatched = mutableListOf<WatchedItemRecord>()
        obj.optJSONArray("watchedItems")?.let { arr ->
            for (i in 0 until arr.length()) {
                val wObj = arr.optJSONObject(i) ?: continue
                decodeWatchedItemJson(wObj)?.let { decodedWatched += it }
            }
        }
        val resolvedWatched = if (decodedWatched.isNotEmpty() || obj.has("watchedItems")) {
            decodedWatched.distinctBy { it.itemId }
        } else {
            migrateLegacyPinsToWatchedItems(
                existingWatched = emptyList(),
                legacyPinnedPlans = pins,
                legacyRadarPinnedIds = decodedRadar.pinnedItemIds
            )
        }
        val resolvedRadar = decodedRadar.copy(pinnedItemIds = resolvedWatched.map { it.itemId }.toSet())

        val materialVerdictMemory = obj.optJSONObject("materialVerdictMemory")
            ?.let { decodeMaterialVerdictMemory(it.toString()) }
            .orEmpty()
        val syndicatorSnapshots = obj.optJSONObject("syndicatorSnapshots")
            ?.let { decodeSyndicatorSnapshotsJson(it.toString()) }
            .orEmpty()
        val journalatorStatsSnapshot = obj.optJSONObject("journalatorStatsSnapshot")
            ?.let { decodeJournalatorStatsSnapshotJson(it.toString()) }
        val attuneSnapshot = obj.optJSONObject("attuneSnapshot")
            ?.let { decodeAttuneSnapshotJson(it.toString()) }
        val attunePackage = obj.optJSONObject("attunePackage")
            ?.let { decodeAttunePackageJson(it.toString()) }
        val poisePackage = obj.optJSONObject("poisePackage")
            ?.let { decodePoisePackageJson(it.toString()) }
        val poiseSelections = obj.optJSONObject("poiseSelectionsByCharId")
            ?.let { decodePoiseSelectionsJson(it.toString()) }
            .orEmpty()
        val equipmentTenure = obj.optJSONObject("equipmentTenure")
            ?.let { decodeEquipmentTenureMapJson(it.toString()) }
            .orEmpty()
        val relinkHints = decodeLuaRelinkHintsArray(obj.optJSONArray("linkedLuaRelinkHints"))
        val guildChronicle = decodeGuildChronicleStateJson(obj.optJSONObject("guildChronicle"))

        val state = PersonalLocalState(
            enchantReminders = obj.optBoolean("enchantReminders", true),
            ignoreRareTrinketsRingsRelicsForUpgradePrompts = obj.optBoolean(
                "ignoreRareTrinketsRingsRelicsForUpgradePrompts",
                true
            ),
            appearance = appearance,
            mainCharacterId = optNullableString(obj, "mainCharacterId"),
            characterOrder = order.distinct(),
            playIntents = playIntents,
            ignoredFindItemIds = ignores,
            skippedAttuneChainIds = skippedAttuneChains,
            levelingSelections = leveling,
            followedGuilds = guilds,
            guildChronicle = guildChronicle,
            guildMemberPlanningNotes = guildNotes,
            guildPairings = guildPairings,
            cachedGuildMemberProfiles = cachedGuildProfiles,
            materialVerdictMemory = materialVerdictMemory,
            characterHearthBaselines = baselines,
            sketchbookMemories = sketchbook,
            hearthKeepsakes = keepsakes,
            equipmentTenure = equipmentTenure,
            acknowledgedArrivalKeys = ackKeys,
            lastSeenGuildEventKey = optNullableString(obj, "lastSeenGuildEventKey"),
            lastAppOpenEpochMs = lastOpen,
            hearthVisitDays = visitDays,
            maruGreetingHistory = greetingHistory,
            campfire = campfire,
            syncs = syncs,
            savedArmoryProfiles = armoryProfiles,
            savedArmoryProfile = armoryProfiles.values.maxByOrNull { it.lastSuccessfulImportMs ?: 0L },
            professionProfiles = profs,
            pinnedPlans = pins,
            farmRunLogs = logs,
            marketRadar = resolvedRadar,
            watchedItems = resolvedWatched,
            syndicatorSnapshots = syndicatorSnapshots,
            journalatorStatsSnapshot = journalatorStatsSnapshot,
            attuneSnapshot = attuneSnapshot,
            attunePackage = attunePackage,
            poisePackage = poisePackage,
            poiseSelectionsByCharId = poiseSelections,
            linkedLuaRelinkHints = relinkHints
        )
        return state to presence
    }

    private fun encodeMarketHistory(history: TransferMarketHistory): JSONObject {
        val seriesArr = JSONArray()
        history.observations
            .groupBy { it.marketKey to it.priceMeasure }
            .forEach { (groupKey, rows) ->
                val (marketKey, priceMeasure) = groupKey
                if (marketKey.isBlank() || priceMeasure.isBlank()) return@forEach
                val snapIndex = LinkedHashMap<String, Int>()
                val snapsArr = JSONArray()
                val byItem = JSONObject()
                rows.groupBy { it.itemId }
                    .toSortedMap()
                    .forEach { (itemId, itemRows) ->
                        if (itemId <= 0) return@forEach
                        val itemArr = JSONArray()
                        itemRows.sortedBy { it.observedAtEpochMs }.forEach { row ->
                            if (row.observedAtEpochMs <= 0L || row.unitPriceCopper <= 0L || row.snapshotKey.isBlank()) {
                                return@forEach
                            }
                            val sIdx = snapIndex.getOrPut(row.snapshotKey) {
                                snapsArr.put(row.snapshotKey)
                                snapIndex.size
                            }
                            itemArr.put(
                                JSONArray()
                                    .put(row.observedAtEpochMs)
                                    .put(sIdx)
                                    .put(row.unitPriceCopper)
                                    .put(row.listedQuantity ?: -1)
                            )
                        }
                        if (itemArr.length() > 0) {
                            byItem.put(itemId.toString(), itemArr)
                        }
                    }
                if (byItem.length() > 0) {
                    seriesArr.put(
                        JSONObject()
                            .put("m", marketKey)
                            .put("p", priceMeasure)
                            .put("s", snapsArr)
                            .put("o", byItem)
                    )
                }
            }

        val latestArr = JSONArray()
        history.latestQuotes
            .groupBy { Triple(it.marketKey, it.priceMeasure, it.marketLabel) }
            .forEach { (groupKey, quotes) ->
                val (marketKey, priceMeasure, marketLabel) = groupKey
                if (marketKey.isBlank() || priceMeasure.isBlank()) return@forEach
                val snapIndex = LinkedHashMap<String, Int>()
                val snapsArr = JSONArray()
                val quotesArr = JSONArray()
                quotes.sortedBy { it.itemId }.forEach { q ->
                    if (q.itemId <= 0 || q.observedAtEpochMs <= 0L || q.unitPriceCopper <= 0L || q.snapshotKey.isBlank()) {
                        return@forEach
                    }
                    val sIdx = snapIndex.getOrPut(q.snapshotKey) {
                        snapsArr.put(q.snapshotKey)
                        snapIndex.size
                    }
                    quotesArr.put(
                        JSONArray()
                            .put(q.itemId)
                            .put(q.observedAtEpochMs)
                            .put(sIdx)
                            .put(q.unitPriceCopper)
                            .put(q.listedQuantity ?: -1)
                    )
                }
                if (quotesArr.length() > 0) {
                    latestArr.put(
                        JSONObject()
                            .put("m", marketKey)
                            .put("l", marketLabel)
                            .put("p", priceMeasure)
                            .put("s", snapsArr)
                            .put("q", quotesArr)
                    )
                }
            }

        return JSONObject()
            .put("series", seriesArr)
            .put("latest", latestArr)
    }

    private fun decodeMarketHistory(obj: JSONObject?): TransferMarketHistory {
        if (obj == null) return TransferMarketHistory()
        val observations = mutableListOf<TransferMarketObservation>()
        obj.optJSONArray("series")?.let { seriesArr ->
            for (i in 0 until seriesArr.length()) {
                val sObj = seriesArr.optJSONObject(i) ?: continue
                val marketKey = sObj.optString("m").trim().takeIf { it.isNotEmpty() } ?: continue
                val priceMeasure = sObj.optString("p").trim().takeIf { it.isNotEmpty() } ?: continue
                val snapsArr = sObj.optJSONArray("s") ?: continue
                val snaps = ArrayList<String>(snapsArr.length())
                for (j in 0 until snapsArr.length()) {
                    snaps += snapsArr.optString(j).trim()
                }
                val byItem = sObj.optJSONObject("o") ?: continue
                byItem.keys().forEach { itemKey ->
                    val itemId = itemKey.toIntOrNull()?.takeIf { it > 0 } ?: return@forEach
                    val points = byItem.optJSONArray(itemKey) ?: return@forEach
                    for (k in 0 until points.length()) {
                        val pt = points.optJSONArray(k) ?: continue
                        if (pt.length() < 3) continue
                        val observedAt = pt.optLong(0, 0L)
                        val snapIdx = pt.optInt(1, -1)
                        val price = pt.optLong(2, 0L)
                        val qtyRaw = if (pt.length() >= 4 && !pt.isNull(3)) pt.optInt(3, -1) else -1
                        val snapKey = snaps.getOrNull(snapIdx)?.takeIf { it.isNotEmpty() } ?: continue
                        if (observedAt <= 0L || price <= 0L) continue
                        observations += TransferMarketObservation(
                            marketKey = marketKey,
                            itemId = itemId,
                            priceMeasure = priceMeasure,
                            observedAtEpochMs = observedAt,
                            snapshotKey = snapKey,
                            unitPriceCopper = price,
                            listedQuantity = qtyRaw.takeIf { it >= 0 }
                        )
                    }
                }
            }
        }

        val latestQuotes = mutableListOf<TransferMarketLatestQuote>()
        obj.optJSONArray("latest")?.let { latestArr ->
            for (i in 0 until latestArr.length()) {
                val lObj = latestArr.optJSONObject(i) ?: continue
                val marketKey = lObj.optString("m").trim().takeIf { it.isNotEmpty() } ?: continue
                val marketLabel = lObj.optString("l").trim().ifEmpty { marketKey }
                val priceMeasure = lObj.optString("p").trim().takeIf { it.isNotEmpty() } ?: continue
                val snapsArr = lObj.optJSONArray("s") ?: continue
                val snaps = ArrayList<String>(snapsArr.length())
                for (j in 0 until snapsArr.length()) {
                    snaps += snapsArr.optString(j).trim()
                }
                val quotesArr = lObj.optJSONArray("q") ?: continue
                for (k in 0 until quotesArr.length()) {
                    val q = quotesArr.optJSONArray(k) ?: continue
                    if (q.length() < 4) continue
                    val itemId = q.optInt(0, 0)
                    val observedAt = q.optLong(1, 0L)
                    val snapIdx = q.optInt(2, -1)
                    val price = q.optLong(3, 0L)
                    val qtyRaw = if (q.length() >= 5 && !q.isNull(4)) q.optInt(4, -1) else -1
                    val snapKey = snaps.getOrNull(snapIdx)?.takeIf { it.isNotEmpty() } ?: continue
                    if (itemId <= 0 || observedAt <= 0L || price <= 0L) continue
                    latestQuotes += TransferMarketLatestQuote(
                        marketKey = marketKey,
                        itemId = itemId,
                        priceMeasure = priceMeasure,
                        marketLabel = marketLabel,
                        observedAtEpochMs = observedAt,
                        snapshotKey = snapKey,
                        unitPriceCopper = price,
                        listedQuantity = qtyRaw.takeIf { it >= 0 }
                    )
                }
            }
        }

        return TransferMarketHistory(
            observations = observations,
            latestQuotes = latestQuotes
        )
    }

    private fun encodeSavedArmoryProfile(record: SavedArmoryProfileRecord): JSONObject {
        val profsArr = JSONArray()
        record.professions.forEach { p ->
            profsArr.put(
                JSONObject()
                    .put("name", p.name)
                    .put("skillPoints", p.skillPoints)
                    .put("maxSkillPoints", p.maxSkillPoints)
                    .put("isPrimary", p.isPrimary)
            )
        }
        val stats = record.reportedStats
        val reportedStatsObj = JSONObject()
            .put("health", stats.health ?: JSONObject.NULL)
            .put("mana", stats.mana ?: JSONObject.NULL)
            .put("itemLevel", stats.itemLevel ?: JSONObject.NULL)
            .put("strength", stats.strength ?: JSONObject.NULL)
            .put("agility", stats.agility ?: JSONObject.NULL)
            .put("intellect", stats.intellect ?: JSONObject.NULL)
            .put("stamina", stats.stamina ?: JSONObject.NULL)
            .put("spirit", stats.spirit ?: JSONObject.NULL)
            .put("critPct", stats.critPct ?: JSONObject.NULL)
            .put("hastePct", stats.hastePct ?: JSONObject.NULL)
            .put("hitPct", stats.hitPct ?: JSONObject.NULL)
            .put("attackPower", stats.attackPower ?: JSONObject.NULL)
            .put("attackDps", stats.attackDps ?: JSONObject.NULL)
            .put("spellPower", stats.spellPower ?: JSONObject.NULL)
            .put("healingPower", stats.healingPower ?: JSONObject.NULL)
            .put("manaRegen", stats.manaRegen ?: JSONObject.NULL)
            .put("armor", stats.armor ?: JSONObject.NULL)
            .put("dodgePct", stats.dodgePct ?: JSONObject.NULL)
            .put("parryPct", stats.parryPct ?: JSONObject.NULL)
            .put("blockPct", stats.blockPct ?: JSONObject.NULL)

        return JSONObject()
            .put("armoryUrl", record.armoryUrl)
            .put("locale", record.locale)
            .put("characterId", record.characterId ?: JSONObject.NULL)
            .put("cachedCharacter", record.cachedCharacter?.let(::encodeCharacter) ?: JSONObject.NULL)
            .put("localizedClassName", record.localizedClassName ?: JSONObject.NULL)
            .put("raceName", record.raceName ?: JSONObject.NULL)
            .put("guildName", record.guildName ?: JSONObject.NULL)
            .put("professions", profsArr)
            .put("reportedStats", reportedStatsObj)
            .put("talentTrees", JSONArray().apply {
                record.talentTrees.forEach { tree ->
                    put(
                        JSONObject().put("id", tree.id).put("name", tree.name).put("spentPoints", tree.spent)
                            .put("talents", JSONArray().apply {
                                tree.talents.forEach { t ->
                                    put(JSONObject().put("id", t.id).put("name", t.name).put("rank", t.rank))
                                }
                            })
                    )
                }
            })
            .put("missingFields", JSONArray(record.missingFields))
            .put("blizzardLastUpdatedIso", record.blizzardLastUpdatedIso ?: JSONObject.NULL)
            .put("lastSuccessfulImportMs", record.lastSuccessfulImportMs ?: JSONObject.NULL)
    }

    private fun decodeSavedArmoryProfile(obj: JSONObject): SavedArmoryProfileRecord? {
        val url = optNullableString(obj, "armoryUrl") ?: return null
        val profs = mutableListOf<ArmoryProfessionSnapshot>()
        obj.optJSONArray("professions")?.let { arr ->
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val name = optNullableString(p, "name") ?: continue
                profs += ArmoryProfessionSnapshot(
                    name = name,
                    skillPoints = p.optInt("skillPoints", 0),
                    maxSkillPoints = p.optInt("maxSkillPoints", 300),
                    isPrimary = p.optBoolean("isPrimary", true)
                )
            }
        }
        val missing = mutableListOf<String>()
        obj.optJSONArray("missingFields")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let { missing += it }
            }
        }
        val statsObj = obj.optJSONObject("reportedStats")
        fun optNullableInt(o: JSONObject?, k: String): Int? =
            if (o == null || !o.has(k) || o.isNull(k)) null else o.optInt(k)
        fun optNullableDouble(o: JSONObject?, k: String): Double? =
            if (o == null || !o.has(k) || o.isNull(k)) null else o.optDouble(k).takeIf { !it.isNaN() }

        return SavedArmoryProfileRecord(
            armoryUrl = url,
            locale = obj.optString("locale", "en-us"),
            characterId = optNullableString(obj, "characterId"),
            cachedCharacter = obj.optJSONObject("cachedCharacter")?.let(::decodeCharacter),
            localizedClassName = optNullableString(obj, "localizedClassName"),
            raceName = optNullableString(obj, "raceName"),
            guildName = optNullableString(obj, "guildName"),
            professions = profs,
            reportedStats = ArmoryReportedStats(
                health = optNullableInt(statsObj, "health"),
                mana = optNullableInt(statsObj, "mana"),
                itemLevel = optNullableInt(statsObj, "itemLevel"),
                strength = optNullableInt(statsObj, "strength"),
                agility = optNullableInt(statsObj, "agility"),
                intellect = optNullableInt(statsObj, "intellect"),
                stamina = optNullableInt(statsObj, "stamina"),
                spirit = optNullableInt(statsObj, "spirit"),
                critPct = optNullableDouble(statsObj, "critPct"),
                hastePct = optNullableDouble(statsObj, "hastePct"),
                hitPct = optNullableDouble(statsObj, "hitPct"),
                attackPower = optNullableInt(statsObj, "attackPower"),
                attackDps = optNullableDouble(statsObj, "attackDps"),
                spellPower = optNullableInt(statsObj, "spellPower"),
                healingPower = optNullableInt(statsObj, "healingPower"),
                manaRegen = optNullableInt(statsObj, "manaRegen"),
                armor = optNullableInt(statsObj, "armor"),
                dodgePct = optNullableDouble(statsObj, "dodgePct"),
                parryPct = optNullableDouble(statsObj, "parryPct"),
                blockPct = optNullableDouble(statsObj, "blockPct")
            ),
            talentTrees = readArmoryTalents(obj.optJSONArray("talentTrees")),
            missingFields = missing,
            blizzardLastUpdatedIso = optNullableString(obj, "blizzardLastUpdatedIso"),
            lastSuccessfulImportMs = if (obj.isNull("lastSuccessfulImportMs")) null else obj.optLong("lastSuccessfulImportMs", 0L).takeIf { it > 0L }
        )
    }

    private fun encodeCharacter(c: ForeverCharacter): JSONObject = JSONObject()
        .put("id", c.id)
        .put("name", c.name)
        .put("region", c.region.code)
        .put("ruleset", c.ruleset.apiName)
        .put("faction", c.faction.name)
        .put("wowClass", c.wowClass.name)
        .put("spec", c.spec)
        .put("level", c.level)
        .put("averageItemLevel", c.averageItemLevel)
        .put("sourceType", c.sourceType.name)
        .put("renderUrl", c.renderUrl ?: JSONObject.NULL)
        .put("talentsSummary", c.talentsSummary ?: JSONObject.NULL)
        .put("equippedItems", JSONArray().apply {
            c.equippedItems.forEach { item ->
                put(
                    JSONObject()
                        .put("slot", item.slot.name)
                        .put("itemId", item.itemId)
                        .put("name", item.name)
                        .put("itemLevel", item.itemLevel)
                        .put("rarity", item.rarity.name)
                        .put("enchantName", item.enchantName ?: JSONObject.NULL)
                        .put("stats", encodeStats(item.stats))
                        .put("weaponSpeedSec", item.weaponSpeedSec?.takeIf { it > 0.0 } ?: JSONObject.NULL)
                        .put("iconName", item.iconName ?: JSONObject.NULL)
                )
            }
        })
        .put("baseStats", encodeStats(c.baseStats))
        .put("updatedAtEpochMs", c.updatedAtEpochMs)

    private fun decodeCharacter(obj: JSONObject): ForeverCharacter {
        val gear = mutableListOf<EquippedSlotItem>()
        obj.optJSONArray("equippedItems")?.let { arr ->
            for (i in 0 until arr.length()) {
                val g = arr.optJSONObject(i) ?: continue
                gear += EquippedSlotItem(
                    slot = GearSlot.fromRaw(g.optString("slot")),
                    itemId = g.optInt("itemId", 0),
                    name = g.optString("name"),
                    itemLevel = g.optInt("itemLevel", 0),
                    rarity = ItemRarity.fromRaw(g.optString("rarity")),
                    enchantName = optNullableString(g, "enchantName"),
                    stats = decodeStats(g.optJSONObject("stats")),
                    weaponSpeedSec = if (!g.has("weaponSpeedSec") || g.isNull("weaponSpeedSec")) {
                        null
                    } else {
                        g.optDouble("weaponSpeedSec", 0.0).takeIf { !it.isNaN() && it > 0.0 }
                    },
                    iconName = com.example.domain.WowIconResolver.normalizeIconName(optNullableString(g, "iconName"))
                )
            }
        }
        return ForeverCharacter(
            id = obj.optString("id"),
            name = obj.optString("name"),
            region = WowRegion.fromCode(obj.optString("region")),
            ruleset = WowRuleset.fromApiName(obj.optString("ruleset")),
            faction = WowFaction.fromRaw(obj.optString("faction")),
            wowClass = WowClass.fromRaw(obj.optString("wowClass")),
            spec = obj.optString("spec"),
            level = obj.optInt("level", 60).coerceIn(1, 60),
            averageItemLevel = obj.optInt("averageItemLevel", 0).coerceAtLeast(0),
            sourceType = CharacterSourceType.fromRaw(obj.optString("sourceType")),
            renderUrl = optNullableString(obj, "renderUrl"),
            talentsSummary = optNullableString(obj, "talentsSummary"),
            equippedItems = gear,
            baseStats = decodeStats(obj.optJSONObject("baseStats")),
            updatedAtEpochMs = obj.optLong("updatedAtEpochMs", 0L)
        )
    }

    private fun encodeStats(s: CharacterStats): JSONObject = JSONObject()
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

    private fun decodeStats(obj: JSONObject?): CharacterStats {
        if (obj == null) return CharacterStats()
        return CharacterStats(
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
    }

    private fun optNullableString(obj: JSONObject, key: String): String? =
        if (!obj.has(key) || obj.isNull(key)) null else obj.optString(key).takeIf { it.isNotBlank() && it != "null" }
}
