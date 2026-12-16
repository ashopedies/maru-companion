package com.example.data

import com.example.domain.CharacterProfessionEntry
import com.example.domain.ForeverCharacter
import com.example.domain.ScannedProfessionRecipes
import com.example.domain.ScannedRecipeReagent
import com.example.domain.ScannedTradeSkillRecipe
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import com.example.domain.professionKey

data class MaruBridgeCharacterScan(
    val key: String,
    val name: String,
    val realm: String?,
    val region: WowRegion?,
    val faction: WowFaction?,
    val updatedAtEpochSec: Long,
    val recipesByProfession: Map<String, ScannedProfessionRecipes>,
    val professions: List<CharacterProfessionEntry> = emptyList(),
    val ownedMaterials: Map<Int, Int> = emptyMap(),
    val presentMaterialIds: Set<Int> = emptySet()
) {
    val totalRecipes: Int
        get() = recipesByProfession.values.sumOf { it.entries.size }

    val knownRecipeIds: Set<Int>
        get() = recipesByProfession.values
            .flatMap { it.entries }
            .filter { it.learned && it.craftedItemId > 0 }
            .map { it.craftedItemId }
            .toSet()
}

data class MaruBridgeParseResult(
    val rootTableName: String?,
    val characters: List<MaruBridgeCharacterScan>
) {
    fun bestMatchFor(character: ForeverCharacter?): MaruBridgeCharacterScan? {
        if (characters.isEmpty()) return null
        if (character == null) return characters.firstOrNull()
        val targetName = character.name.substringBefore('-').trim()
        val exactRegion = characters.firstOrNull { scan ->
            scan.name.substringBefore('-').trim().equals(targetName, ignoreCase = true) &&
                (scan.region == null || scan.region == character.region)
        }
        if (exactRegion != null) return exactRegion
        val nameOnly = characters.firstOrNull { scan ->
            scan.name.substringBefore('-').trim().equals(targetName, ignoreCase = true)
        }
        return nameOnly ?: characters.singleOrNull()
    }
}

object MaruBridgeLuaParser {

    fun parse(luaSource: String): MaruBridgeParseResult {
        if (luaSource.isBlank()) return MaruBridgeParseResult(rootTableName = null, characters = emptyList())
        val assignments = LuaTableReader(luaSource).parseTopLevelAssignments()
        if (assignments.isEmpty()) return MaruBridgeParseResult(rootTableName = null, characters = emptyList())

        val preferredKey = assignments.keys.firstOrNull { it == "MaruBridgeDB" }
            ?: assignments.keys.firstOrNull { it.contains("MaruBridge", ignoreCase = true) }
            ?: assignments.keys.first()
        val rootTable = assignments[preferredKey] as? LuaValue.Table
            ?: return MaruBridgeParseResult(rootTableName = preferredKey, characters = emptyList())

        val characters = mutableListOf<MaruBridgeCharacterScan>()
        for ((rawKey, rawCharVal) in rootTable.entries()) {
            val charTable = rawCharVal as? LuaValue.Table ?: continue
            val charKey = rawKey.toString()
            val name = charTable.string("name")?.takeIf { it.isNotBlank() }
                ?: charKey.substringBefore('-').takeIf { it.isNotBlank() }
                ?: continue
            val realm = charTable.string("realm")?.takeIf { it.isNotBlank() }
                ?: charKey.substringAfter('-', "").takeIf { it.isNotBlank() }
            val region = charTable.string("region")?.let { rawReg ->
                when (rawReg.trim().uppercase()) {
                    "EU" -> WowRegion.EU
                    "US" -> WowRegion.US
                    else -> null
                }
            }
            val faction = charTable.string("faction")?.let { rawFaction ->
                when {
                    rawFaction.equals("Alliance", ignoreCase = true) -> WowFaction.ALLIANCE
                    rawFaction.equals("Horde", ignoreCase = true) -> WowFaction.HORDE
                    else -> null
                }
            }
            val updatedAt = charTable.long("updatedAt") ?: 0L

            val recipesByProf = linkedMapOf<String, ScannedProfessionRecipes>()
            val recipesTable = charTable.table("recipes")
            if (recipesTable != null) {
                for ((profKeyRaw, profVal) in recipesTable.entries()) {
                    val profTable = profVal as? LuaValue.Table ?: continue
                    val profName = profKeyRaw.toString().trim().takeIf { it.isNotBlank() } ?: continue
                    val parsedProf = parseProfessionRecipes(profName, profTable)
                    recipesByProf[profName] = parsedProf
                }
            }

            val explicitProfessions = parseExplicitProfessions(charTable.table("professions"))
            val derivedProfessions = recipesByProf.values.map { scan ->
                CharacterProfessionEntry(
                    name = scan.profession,
                    skillLevel = scan.skill.coerceIn(1, 300)
                )
            }
            val mergedProfessions = (explicitProfessions + derivedProfessions)
                .associateBy { professionKey(it.name) }
                .values
                .toList()

            val (materials, presentMaterials) = parseMaterials(
                table = charTable.table("materials") ?: charTable.table("items"),
                presentTable = charTable.table("presentMaterials")
            )

            characters += MaruBridgeCharacterScan(
                key = charKey,
                name = name,
                realm = realm,
                region = region,
                faction = faction,
                updatedAtEpochSec = updatedAt,
                recipesByProfession = recipesByProf,
                professions = mergedProfessions,
                ownedMaterials = materials,
                presentMaterialIds = presentMaterials - materials.keys
            )
        }

        return MaruBridgeParseResult(
            rootTableName = preferredKey,
            characters = characters
        )
    }

    private fun parseProfessionRecipes(
        profName: String,
        table: LuaValue.Table
    ): ScannedProfessionRecipes {
        val skill = table.int("skill") ?: 0
        val maxSkill = table.int("maxSkill") ?: 0
        val scannedAt = table.long("scannedAt") ?: 0L
        val rawEntries = table.table("entries")
        val entries = mutableListOf<ScannedTradeSkillRecipe>()
        if (rawEntries != null) {
            for (itemVal in rawEntries.arrayValues()) {
                val entryTable = itemVal as? LuaValue.Table ?: continue
                val recipeName = entryTable.string("name")?.trim().orEmpty()
                if (recipeName.isBlank()) continue
                val difficulty = entryTable.string("difficulty")?.trim()?.lowercase().orEmpty()
                    .ifBlank { if (entryTable.bool("learned") == true) "easy" else "unavailable" }
                val learned = entryTable.bool("learned")
                    ?: (difficulty in setOf("optimal", "medium", "easy", "trivial"))
                val craftedItemId = entryTable.int("craftedItemId")?.coerceAtLeast(0) ?: 0
                val minMade = (entryTable.int("minMade") ?: 1).coerceAtLeast(1)
                val maxMade = (entryTable.int("maxMade") ?: minMade).coerceAtLeast(minMade)
                val reagents = mutableListOf<ScannedRecipeReagent>()
                val reagentsTable = entryTable.table("reagents")
                if (reagentsTable != null) {
                    for (rVal in reagentsTable.arrayValues()) {
                        val rTable = rVal as? LuaValue.Table ?: continue
                        val rId = rTable.int("id")?.coerceAtLeast(0) ?: 0
                        val rName = rTable.string("name")?.trim().orEmpty()
                        val rCount = (rTable.int("count") ?: 1).coerceAtLeast(1)
                        if (rId > 0 || rName.isNotBlank()) {
                            reagents += ScannedRecipeReagent(
                                id = rId,
                                name = rName,
                                count = rCount
                            )
                        }
                    }
                }
                entries += ScannedTradeSkillRecipe(
                    name = recipeName,
                    learned = learned,
                    difficulty = difficulty,
                    craftedItemId = craftedItemId,
                    minMade = minMade,
                    maxMade = maxMade,
                    reagents = reagents
                )
            }
        }
        val learnedCount = table.int("learnedCount") ?: entries.count { it.learned }
        val unlearnedCount = table.int("unlearnedCount") ?: entries.count { !it.learned }
        return ScannedProfessionRecipes(
            profession = profName,
            skill = skill,
            maxSkill = maxSkill,
            scannedAtEpochSec = scannedAt,
            learnedCount = learnedCount,
            unlearnedCount = unlearnedCount,
            entries = entries
        )
    }

    private fun parseExplicitProfessions(table: LuaValue.Table?): List<CharacterProfessionEntry> {
        if (table == null) return emptyList()
        val out = mutableListOf<CharacterProfessionEntry>()
        for ((k, v) in table.entries()) {
            when (v) {
                is LuaValue.Num -> {
                    val name = k.toString().trim()
                    if (name.isNotBlank()) {
                        out += CharacterProfessionEntry(name, v.value.toInt().coerceIn(1, 300))
                    }
                }
                is LuaValue.Table -> {
                    val name = v.string("name")?.takeIf { it.isNotBlank() } ?: k.toString().takeIf { it.isNotBlank() }
                    val skill = v.int("skill") ?: v.int("skillLevel") ?: 1
                    if (!name.isNullOrBlank()) {
                        out += CharacterProfessionEntry(name, skill.coerceIn(1, 300))
                    }
                }
                else -> Unit
            }
        }
        return out
    }

    private fun parseMaterials(
        table: LuaValue.Table?,
        presentTable: LuaValue.Table? = null
    ): Pair<Map<Int, Int>, Set<Int>> {
        val exact = linkedMapOf<Int, Int>()
        val present = linkedSetOf<Int>()
        if (table != null) {
            for ((k, v) in table.entries()) {
                val keyId = when (k) {
                    is LuaKey.NumKey -> k.value.toInt()
                    is LuaKey.StrKey -> k.value.toIntOrNull() ?: 0
                }
                when (v) {
                    is LuaValue.Num -> {
                        if (keyId > 0 && v.value.toInt() > 0) {
                            exact[keyId] = v.value.toInt()
                        } else if (v.value.toInt() > 0) {
                            present += v.value.toInt()
                        }
                    }
                    is LuaValue.Bool -> {
                        if (v.value && keyId > 0) {
                            present += keyId
                        }
                    }
                    else -> Unit
                }
            }
        }
        if (presentTable != null) {
            for ((k, v) in presentTable.entries()) {
                val keyId = when (k) {
                    is LuaKey.NumKey -> k.value.toInt()
                    is LuaKey.StrKey -> k.value.toIntOrNull() ?: 0
                }
                when (v) {
                    is LuaValue.Bool -> if (v.value && keyId > 0) present += keyId
                    is LuaValue.Num -> {
                        val id = if (keyId > 0 && v.value.toInt() == 1) keyId else v.value.toInt()
                        if (id > 0) present += id
                    }
                    else -> Unit
                }
            }
        }
        return exact to (present - exact.keys)
    }
}
