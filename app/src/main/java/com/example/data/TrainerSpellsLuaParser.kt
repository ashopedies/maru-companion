package com.example.data

import com.example.domain.CharacterProfessionEntry
import com.example.domain.ForeverCharacter
import com.example.domain.ScannedProfessionRecipes
import com.example.domain.ScannedRecipeReagent
import com.example.domain.ScannedTradeSkillRecipe
import com.example.domain.WowClass
import com.example.domain.professionKey
import java.util.Locale

data class TrainerSpellMetadata(
    val spellId: Int,
    val name: String? = null,
    val profession: String? = null,
    val craftedItemId: Int? = null,
    val requiredSkill: Int? = null,
    val minMade: Int = 1,
    val maxMade: Int = 1,
    val reagents: List<ScannedRecipeReagent> = emptyList()
)

data class TrainerSpellsProfessionRecord(
    val profession: String,
    val skillLevel: Int = 0,
    val maxSkillLevel: Int = 0,
    val learnedSpellIds: Set<Int> = emptySet(),
    val unlearnedSpellIds: Set<Int> = emptySet()
)

data class TrainerSpellsCharacterRecord(
    val key: String,
    val name: String,
    val realm: String?,
    val realmVariants: Set<String> = realm?.let { setOf(it) } ?: emptySet(),
    val sourceKeys: Set<String> = emptySet(),
    val classToken: String? = null,
    val wowClass: WowClass? = SavedVariablesIdentity.parseClassOrNull(classToken),
    val updatedAtEpochSec: Long = 0L,
    val professions: Map<String, TrainerSpellsProfessionRecord> = emptyMap()
) {
    val totalLearnedRecipes: Int
        get() = professions.values.sumOf { it.learnedSpellIds.size }

    fun toProfessionEntries(): List<CharacterProfessionEntry> =
        professions.values.map { rec ->
            CharacterProfessionEntry(
                name = rec.profession,
                skillLevel = rec.skillLevel.coerceIn(1, 300)
            )
        }

    fun toScannedProfessionRecipes(
        spellMetadataById: Map<Int, TrainerSpellMetadata> = emptyMap()
    ): Map<String, ScannedProfessionRecipes> = professions.mapValues { (_, rec) ->
        val learnedEntries = rec.learnedSpellIds.sorted().map { spellId ->
            val meta = spellMetadataById[spellId]
            ScannedTradeSkillRecipe(
                name = meta?.name?.takeIf { it.isNotBlank() } ?: "Spell #$spellId",
                learned = true,
                difficulty = "easy",
                craftedItemId = meta?.craftedItemId ?: 0,
                minMade = meta?.minMade ?: 1,
                maxMade = meta?.maxMade ?: 1,
                reagents = meta?.reagents.orEmpty()
            )
        }
        val unlearnedEntries = rec.unlearnedSpellIds.sorted().map { spellId ->
            val meta = spellMetadataById[spellId]
            ScannedTradeSkillRecipe(
                name = meta?.name?.takeIf { it.isNotBlank() } ?: "Spell #$spellId",
                learned = false,
                difficulty = "unknown",
                craftedItemId = meta?.craftedItemId ?: 0,
                minMade = meta?.minMade ?: 1,
                maxMade = meta?.maxMade ?: 1,
                reagents = meta?.reagents.orEmpty()
            )
        }
        val allEntries = learnedEntries + unlearnedEntries
        ScannedProfessionRecipes(
            profession = rec.profession,
            skill = rec.skillLevel.coerceIn(0, 300),
            maxSkill = rec.maxSkillLevel.coerceIn(0, 300),
            scannedAtEpochSec = updatedAtEpochSec,
            learnedCount = learnedEntries.size,
            unlearnedCount = unlearnedEntries.size,
            entries = allEntries
        )
    }

    fun knownCraftedItemIds(
        spellMetadataById: Map<Int, TrainerSpellMetadata> = emptyMap()
    ): Set<Int> = professions.values
        .flatMap { it.learnedSpellIds }
        .mapNotNull { spellId -> spellMetadataById[spellId]?.craftedItemId?.takeIf { it > 0 } }
        .toSet()
}

data class TrainerSpellsParseResult(
    val characters: List<TrainerSpellsCharacterRecord> = emptyList(),
    val spellMetadataById: Map<Int, TrainerSpellMetadata> = emptyMap()
) {
    /**
     * Exact normalized character lookup (never substring/prefix matching).
     * `"Drug"` never collides with `"Drug Freeyth"`; `"Wita"` never collides with `"Wita Pargur"`.
     */
    fun characterFor(hero: ForeverCharacter): TrainerSpellsCharacterRecord? =
        characters.firstOrNull { entry ->
            SavedVariablesIdentity.matchesExactCharacter(
                entryName = entry.name,
                targetName = hero.name,
                entryClass = entry.wowClass,
                targetClass = hero.wowClass
            )
        }

    fun characterNamed(
        name: String,
        wowClass: WowClass? = null
    ): TrainerSpellsCharacterRecord? = characters.firstOrNull { entry ->
        SavedVariablesIdentity.matchesExactCharacter(
            entryName = entry.name,
            targetName = name,
            entryClass = entry.wowClass,
            targetClass = wowClass
        )
    }
}

/**
 * Parser for WoW: Forever **TrainerSpells** SavedVariables (`TrainerSpells_Global`,
 * `TrainerSpells_Data`, and `TrainerSpells_ProfessionData`).
 *
 * Safely merges realm-string variants for the same character (for example `"Drug Freeyth-Freeyth"`,
 * `"Drug Freeyth-CAMWOWEU5Realm7PvE"`, and `"Drug Freeyth-CAMWOW EU5 Realm 7 PvE"`) without letting
 * an empty/unscanned `professions = {}` entry clobber populated profession skill/recipe data, while
 * strictly isolating distinct characters (`"Drug"` != `"Drug Freeyth"`).
 */
object TrainerSpellsLuaParser {

    fun parse(luaSource: String): TrainerSpellsParseResult {
        if (luaSource.isBlank()) return TrainerSpellsParseResult()
        val assignments = LuaTableReader(luaSource).parseTopLevelAssignments()
        return parseAssignments(assignments)
    }

    internal fun parseAssignments(assignments: Map<String, LuaValue>): TrainerSpellsParseResult {
        val globalRoot = assignments["TrainerSpells_Global"] as? LuaValue.Table
        val dataRoot = assignments["TrainerSpells_Data"] as? LuaValue.Table
        val profDataRoot = assignments["TrainerSpells_ProfessionData"] as? LuaValue.Table
        if (globalRoot == null && dataRoot == null && profDataRoot == null) {
            return TrainerSpellsParseResult()
        }

        val metadata = linkedMapOf<Int, TrainerSpellMetadata>()
        if (profDataRoot != null) {
            parseProfessionDataMetadata(profDataRoot, metadata)
        }
        if (dataRoot != null) {
            parseDataMetadata(dataRoot, metadata)
        }

        val mergedCharacters = mutableListOf<TrainerSpellsCharacterRecord>()
        val charsTable = globalRoot?.table("characters")
            ?: globalRoot?.table("Characters")
            ?: dataRoot?.table("characters")
            ?: dataRoot?.table("Characters")

        if (charsTable != null) {
            for ((rawKey, rawVal) in charsTable.entries()) {
                val charTable = rawVal as? LuaValue.Table ?: continue
                val parsed = parseSingleCharacter(rawKey.toString(), charTable) ?: continue
                mergeCharacterVariant(mergedCharacters, parsed)
            }
        }

        return TrainerSpellsParseResult(
            characters = mergedCharacters.toList(),
            spellMetadataById = metadata.toMap()
        )
    }

    private fun parseSingleCharacter(
        rawKey: String,
        charTable: LuaValue.Table
    ): TrainerSpellsCharacterRecord? {
        val (keyName, keyRealm) = SavedVariablesIdentity.splitCharacterRealmKey(rawKey)
        val name = charTable.string("name")?.trim()?.takeIf { it.isNotEmpty() }
            ?: keyName.takeIf { it.isNotBlank() }
            ?: return null
        val realmVariants = linkedSetOf<String>().apply {
            charTable.string("realm")?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            keyRealm?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
        val canonicalRealm = SavedVariablesIdentity.pickCanonicalRealm(name, realmVariants)
        val classToken = SavedVariablesIdentity.normalizeClassToken(
            charTable.string("class") ?: charTable.string("className")
        )
        val wowClass = SavedVariablesIdentity.parseClassOrNull(classToken)
            ?: SavedVariablesIdentity.parseClassIdOrNull(charTable.int("classId"))
        val updatedAt = (charTable.long("updatedAt") ?: charTable.long("lastUpdated") ?: 0L).coerceAtLeast(0L)

        val professions = linkedMapOf<String, TrainerSpellsProfessionRecord>()
        val profTable = charTable.table("professions") ?: charTable.table("Professions")
        if (profTable != null && !profTable.isEmpty()) {
            for ((profKey, profVal) in profTable.entries()) {
                val entryTable = profVal as? LuaValue.Table ?: continue
                val profName = entryTable.string("name")?.trim()?.takeIf { it.isNotEmpty() }
                    ?: profKey.toString().trim().takeIf { it.isNotEmpty() }
                    ?: continue
                val skillLevel = (entryTable.int("skillLevel")
                    ?: entryTable.int("skill")
                    ?: entryTable.int("rank")
                    ?: 0).coerceAtLeast(0)
                val maxSkillLevel = (entryTable.int("maxSkillLevel")
                    ?: entryTable.int("maxSkill")
                    ?: entryTable.int("maxRank")
                    ?: 0).coerceAtLeast(0)
                val parsedSpells = parseRecipeSpells(entryTable.table("recipes") ?: entryTable.table("spells"))
                if (skillLevel == 0 && maxSkillLevel == 0 && parsedSpells.learned.isEmpty() && parsedSpells.unlearned.isEmpty() && entryTable.isEmpty()) {
                    continue
                }
                val pKey = professionKey(profName)
                val existing = professions[pKey]
                professions[pKey] = mergeProfessionRecord(
                    existing = existing,
                    incoming = TrainerSpellsProfessionRecord(
                        profession = profName,
                        skillLevel = skillLevel,
                        maxSkillLevel = maxSkillLevel,
                        learnedSpellIds = parsedSpells.learned,
                        unlearnedSpellIds = parsedSpells.unlearned
                    )
                )
            }
        }

        val identityKey = buildIdentityKey(name, classToken ?: wowClass?.name)
        return TrainerSpellsCharacterRecord(
            key = identityKey,
            name = name,
            realm = canonicalRealm,
            realmVariants = realmVariants,
            sourceKeys = setOf(rawKey),
            classToken = classToken ?: wowClass?.name,
            wowClass = wowClass,
            updatedAtEpochSec = updatedAt,
            professions = professions.values.associateBy { it.profession }
        )
    }

    private data class ParsedRecipeSpells(
        val learned: Set<Int>,
        val unlearned: Set<Int>
    )

    private fun parseRecipeSpells(recipesTable: LuaValue.Table?): ParsedRecipeSpells {
        if (recipesTable == null || recipesTable.isEmpty()) return ParsedRecipeSpells(emptySet(), emptySet())
        val learned = linkedSetOf<Int>()
        val unlearned = linkedSetOf<Int>()
        for ((k, v) in recipesTable.entries()) {
            val keySpellId = k.asIntOrNull()
            when (v) {
                is LuaValue.Bool -> {
                    if (keySpellId != null && keySpellId > 0) {
                        if (v.value) {
                            learned += keySpellId
                        } else {
                            unlearned += keySpellId
                        }
                    }
                }
                is LuaValue.Num -> {
                    val valueInt = v.value.toInt()
                    if (keySpellId != null && keySpellId > 0 && valueInt != 0) {
                        // Distinguish [spellID] = 1 (flag map) vs array entry [1] = 11450 (list of spell IDs).
                        if (valueInt == 1 && keySpellId > 100) {
                            learned += keySpellId
                        } else if (valueInt > 100) {
                            learned += valueInt
                        } else {
                            learned += keySpellId
                        }
                    } else if (valueInt > 0) {
                        learned += valueInt
                    } else if (valueInt == 0 && keySpellId != null && keySpellId > 0) {
                        unlearned += keySpellId
                    }
                }
                is LuaValue.Table -> {
                    val isLearned = v.bool("learned") ?: v.bool("known") ?: true
                    val explicitId = v.int("spellID") ?: v.int("spellId") ?: v.int("id") ?: keySpellId
                    if (explicitId != null && explicitId > 0) {
                        if (isLearned) {
                            learned += explicitId
                        } else {
                            unlearned += explicitId
                        }
                    }
                }
                else -> Unit
            }
        }
        return ParsedRecipeSpells(learned, unlearned - learned)
    }

    private fun mergeCharacterVariant(
        records: MutableList<TrainerSpellsCharacterRecord>,
        incoming: TrainerSpellsCharacterRecord
    ) {
        val normIncomingName = SavedVariablesIdentity.normalizeCharacterName(incoming.name)
        val matchIdx = records.indexOfFirst { existing ->
            if (SavedVariablesIdentity.normalizeCharacterName(existing.name) != normIncomingName) {
                return@indexOfFirst false
            }
            // Same exact normalized name: keep distinct classes strictly isolated; merge realm variants
            // when class matches or either variant lacks class metadata.
            existing.classToken == null ||
                incoming.classToken == null ||
                existing.classToken.equals(incoming.classToken, ignoreCase = true)
        }
        if (matchIdx < 0) {
            records += incoming
            return
        }

        val existing = records[matchIdx]
        val allRealms = existing.realmVariants + incoming.realmVariants
        val bestRealm = SavedVariablesIdentity.pickCanonicalRealm(existing.name, allRealms)
            ?: existing.realm
            ?: incoming.realm
        val resolvedClassToken = existing.classToken ?: incoming.classToken
        val resolvedWowClass = existing.wowClass ?: incoming.wowClass

        // Non-destructive profession merge: an empty professions = {} entry (even with newer updatedAt)
        // NEVER clobbers populated profession skill or recipe data.
        val mergedByKey = linkedMapOf<String, TrainerSpellsProfessionRecord>()
        existing.professions.values.forEach { rec ->
            mergedByKey[professionKey(rec.profession)] = rec
        }
        incoming.professions.values.forEach { rec ->
            val pKey = professionKey(rec.profession)
            mergedByKey[pKey] = mergeProfessionRecord(mergedByKey[pKey], rec)
        }

        records[matchIdx] = TrainerSpellsCharacterRecord(
            key = buildIdentityKey(existing.name, resolvedClassToken),
            name = existing.name,
            realm = bestRealm,
            realmVariants = allRealms,
            sourceKeys = existing.sourceKeys + incoming.sourceKeys,
            classToken = resolvedClassToken,
            wowClass = resolvedWowClass,
            updatedAtEpochSec = maxOf(existing.updatedAtEpochSec, incoming.updatedAtEpochSec),
            professions = mergedByKey.values.associateBy { it.profession }
        )
    }

    private fun mergeProfessionRecord(
        existing: TrainerSpellsProfessionRecord?,
        incoming: TrainerSpellsProfessionRecord
    ): TrainerSpellsProfessionRecord {
        if (existing == null) return incoming
        val learned = existing.learnedSpellIds + incoming.learnedSpellIds
        val unlearned = (existing.unlearnedSpellIds + incoming.unlearnedSpellIds) - learned
        return TrainerSpellsProfessionRecord(
            profession = existing.profession.ifBlank { incoming.profession },
            skillLevel = maxOf(existing.skillLevel, incoming.skillLevel),
            maxSkillLevel = maxOf(existing.maxSkillLevel, incoming.maxSkillLevel),
            learnedSpellIds = learned,
            unlearnedSpellIds = unlearned
        )
    }

    private fun buildIdentityKey(name: String, classToken: String?): String {
        val normName = SavedVariablesIdentity.normalizeCharacterName(name)
        val normClass = SavedVariablesIdentity.normalizeClassToken(classToken).orEmpty().lowercase(Locale.ROOT)
        return if (normClass.isNotEmpty()) "$normName|$normClass" else normName
    }

    private fun parseProfessionDataMetadata(
        profDataRoot: LuaValue.Table,
        out: MutableMap<Int, TrainerSpellMetadata>
    ) {
        for ((topKey, topVal) in profDataRoot.entries()) {
            val topTable = topVal as? LuaValue.Table ?: continue
            val topSpellId = topKey.asIntOrNull()
            if (topSpellId != null && topSpellId > 0) {
                recordSpellMeta(topSpellId, null, topTable, out)
                continue
            }
            val profName = topKey.toString().trim().takeIf { it.isNotEmpty() }
            val recipesNode = topTable.table("recipes") ?: topTable.table("spells") ?: topTable
            for ((rKey, rVal) in recipesNode.entries()) {
                val rTable = rVal as? LuaValue.Table ?: continue
                val spellId = rTable.int("spellID")
                    ?: rTable.int("spellId")
                    ?: rTable.int("id")
                    ?: rKey.asIntOrNull()
                    ?: continue
                if (spellId > 0) {
                    recordSpellMeta(spellId, profName, rTable, out)
                }
            }
        }
    }

    private fun parseDataMetadata(
        dataRoot: LuaValue.Table,
        out: MutableMap<Int, TrainerSpellMetadata>
    ) {
        val candidates = listOfNotNull(
            dataRoot.table("spells"),
            dataRoot.table("recipes"),
            dataRoot.table("spellData")
        )
        if (candidates.isNotEmpty()) {
            for (node in candidates) {
                for ((k, v) in node.entries()) {
                    val t = v as? LuaValue.Table ?: continue
                    val spellId = t.int("spellID")
                        ?: t.int("spellId")
                        ?: t.int("id")
                        ?: k.asIntOrNull()
                        ?: continue
                    if (spellId > 0) {
                        recordSpellMeta(spellId, t.string("profession"), t, out)
                    }
                }
            }
        }
        dataRoot.table("professions")?.let { parseProfessionDataMetadata(it, out) }
        // Also inspect any direct numeric [spellID] = { ... } entries at top level of TrainerSpells_Data.
        for ((k, v) in dataRoot.entries()) {
            val spellId = k.asIntOrNull() ?: continue
            val t = v as? LuaValue.Table ?: continue
            if (spellId > 0) {
                recordSpellMeta(spellId, t.string("profession"), t, out)
            }
        }
    }

    private fun recordSpellMeta(
        spellId: Int,
        fallbackProfession: String?,
        table: LuaValue.Table,
        out: MutableMap<Int, TrainerSpellMetadata>
    ) {
        val name = table.string("name")?.trim()?.takeIf { it.isNotEmpty() }
            ?: table.string("spellName")?.trim()?.takeIf { it.isNotEmpty() }
        val profession = table.string("profession")?.trim()?.takeIf { it.isNotEmpty() }
            ?: fallbackProfession
        val craftedItemId = (table.int("itemID")
            ?: table.int("itemId")
            ?: table.int("craftedItemId")
            ?: table.int("createsItemID"))?.takeIf { it > 0 }
        val requiredSkill = (table.int("skill")
            ?: table.int("requiredSkill")
            ?: table.int("minSkill")
            ?: table.int("orange"))?.takeIf { it > 0 }
        val minMade = (table.int("minMade") ?: table.int("minCount") ?: 1).coerceAtLeast(1)
        val maxMade = (table.int("maxMade") ?: table.int("maxCount") ?: minMade).coerceAtLeast(minMade)
        val reagents = parseReagents(table.table("reagents"))
        if (name == null && craftedItemId == null && requiredSkill == null && profession == null && reagents.isEmpty()) return

        val prev = out[spellId]
        out[spellId] = TrainerSpellMetadata(
            spellId = spellId,
            name = prev?.name ?: name,
            profession = prev?.profession ?: profession,
            craftedItemId = prev?.craftedItemId ?: craftedItemId,
            requiredSkill = prev?.requiredSkill ?: requiredSkill,
            minMade = if (prev != null && prev.minMade > 1) prev.minMade else minMade,
            maxMade = if (prev != null && prev.maxMade > 1) prev.maxMade else maxMade,
            reagents = if (prev != null && prev.reagents.isNotEmpty()) prev.reagents else reagents
        )
    }

    private fun parseReagents(table: LuaValue.Table?): List<ScannedRecipeReagent> {
        if (table == null || table.isEmpty()) return emptyList()
        val list = mutableListOf<ScannedRecipeReagent>()
        for ((_, v) in table.entries()) {
            val t = v as? LuaValue.Table ?: continue
            val id = (t.int("id") ?: t.int("itemID") ?: t.int("itemId"))?.takeIf { it > 0 } ?: continue
            val rName = t.string("name")?.trim().orEmpty()
            val count = (t.int("count") ?: t.int("num") ?: t.int("qty") ?: 1).coerceAtLeast(1)
            list += ScannedRecipeReagent(id = id, name = rName, count = count)
        }
        return list
    }
}
