package com.example.domain

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object ImportExportCodec {

    /**
     * Auto-detects and parses either:
     * 1) WoWSims Forever JSON export string, OR
     * 2) SimulationCraft (/simc) key=value export string (used by Timesaver.gg / SimC addon).
     */
    fun parseCharacterImport(
        rawText: String,
        defaultRegion: WowRegion,
        defaultRuleset: WowRuleset,
        defaultFaction: WowFaction
    ): Result<ForeverCharacter> {
        val trimmed = rawText.trim()
        if (trimmed.isBlank()) {
            return Result.failure(IllegalArgumentException("Paste a /simc string or WoWSims JSON export first."))
        }
        return if (trimmed.startsWith("{")) {
            parseWoWSimsJson(trimmed, defaultRegion, defaultRuleset, defaultFaction)
        } else {
            parseSimcString(trimmed, defaultRegion, defaultRuleset, defaultFaction)
        }
    }

    private fun parseWoWSimsJson(
        rawJson: String,
        defaultRegion: WowRegion,
        defaultRuleset: WowRuleset,
        defaultFaction: WowFaction
    ): Result<ForeverCharacter> = runCatching {
        val root = JSONObject(rawJson)
        val playerObj = root.optJSONObject("player") ?: root
        val name = playerObj.optString("name").ifBlank { "ImportedHero" }.take(38)
        val rawClass = playerObj.optString("class")
            .ifBlank { playerObj.optString("classs") }
            .replace("Class", "", ignoreCase = true)
        val wowClass = WowClass.fromRaw(rawClass)
        val spec = playerObj.optString("spec").ifBlank { wowClass.specs.first() }.take(36)
        val level = playerObj.optInt("level", 60).coerceIn(1, 60)
        val faction = WowFaction.fromRaw(playerObj.optString("faction").ifBlank { defaultFaction.name })
        val talents = playerObj.optString("talentsString").ifBlank { null }?.take(180)

        val gearObj = playerObj.optJSONObject("equipment") ?: root.optJSONObject("equipment")
        val itemsArray = gearObj?.optJSONArray("items") ?: playerObj.optJSONArray("items") ?: JSONArray()
        val slotsOrder = GearSlot.entries
        val equipped = mutableListOf<EquippedSlotItem>()
        for (i in 0 until itemsArray.length()) {
            val itemObj = itemsArray.optJSONObject(i) ?: continue
            val itemId = itemObj.optInt("id", 0)
            if (itemId <= 0) continue
            val slot = slotsOrder.getOrNull(i) ?: continue
            val catalogHit = ForeverCatalog.gearCatalog.firstOrNull { it.itemId == itemId }
            val enchantId = itemObj.optInt("enchant", 0)
            val enchantName = ForeverCatalog.enchantsCatalog.firstOrNull { it.id == enchantId }?.name
                ?: itemObj.optString("enchantName").ifBlank { null }
            equipped += EquippedSlotItem(
                slot = slot,
                itemId = itemId,
                name = catalogHit?.name ?: itemObj.optString("name").ifBlank { "Item #$itemId" },
                itemLevel = catalogHit?.itemLevel ?: itemObj.optInt("ilvl", level),
                rarity = catalogHit?.rarity ?: ItemRarity.RARE,
                enchantName = enchantName,
                stats = catalogHit?.stats ?: inferFallbackStats(wowClass, level, slot)
            )
        }

        val avgIlvl = if (equipped.isNotEmpty()) equipped.map { it.itemLevel }.average().toInt() else level
        ForeverCharacter(
            id = "char_${UUID.randomUUID().toString().take(8)}",
            name = name,
            region = defaultRegion,
            ruleset = defaultRuleset,
            faction = faction,
            wowClass = wowClass,
            spec = spec,
            level = level,
            averageItemLevel = avgIlvl,
            sourceType = CharacterSourceType.WOWSIMS_IMPORT,
            talentsSummary = talents,
            equippedItems = equipped
        )
    }

    private fun parseSimcString(
        rawSimc: String,
        defaultRegion: WowRegion,
        defaultRuleset: WowRuleset,
        defaultFaction: WowFaction
    ): Result<ForeverCharacter> = runCatching {
        val lines = rawSimc.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
        var name = "SimcHero"
        var wowClass = WowClass.WARRIOR
        var spec = "Fury"
        var level = 60
        var region = defaultRegion
        val equipped = mutableListOf<EquippedSlotItem>()

        val simcSlotMap = mapOf(
            "head" to GearSlot.HEAD,
            "neck" to GearSlot.NECK,
            "shoulder" to GearSlot.SHOULDERS,
            "shoulders" to GearSlot.SHOULDERS,
            "back" to GearSlot.BACK,
            "chest" to GearSlot.CHEST,
            "wrist" to GearSlot.WRIST,
            "hands" to GearSlot.HANDS,
            "waist" to GearSlot.WAIST,
            "legs" to GearSlot.LEGS,
            "feet" to GearSlot.FEET,
            "finger1" to GearSlot.FINGER1,
            "finger2" to GearSlot.FINGER2,
            "trinket1" to GearSlot.TRINKET1,
            "trinket2" to GearSlot.TRINKET2,
            "main_hand" to GearSlot.MAIN_HAND,
            "off_hand" to GearSlot.OFF_HAND,
            "ranged" to GearSlot.RANGED
        )

        for (line in lines) {
            val eqIdx = line.indexOf('=')
            if (eqIdx <= 0) continue
            val key = line.substring(0, eqIdx).trim().lowercase()
            val value = line.substring(eqIdx + 1).trim().removeSurrounding("\"")

            when {
                WowClass.entries.any { it.name.equals(key, ignoreCase = true) } -> {
                    wowClass = WowClass.fromRaw(key)
                    name = value.ifBlank { name }.take(38)
                    spec = wowClass.specs.first()
                }
                key == "level" -> level = value.toIntOrNull()?.coerceIn(1, 60) ?: level
                key == "spec" -> spec = value.replaceFirstChar { it.uppercase() }.take(36)
                key == "region" -> region = WowRegion.fromCode(value)
                simcSlotMap.containsKey(key) -> {
                    val slot = simcSlotMap.getValue(key)
                    val parts = value.split(",")
                    val idPart = parts.firstOrNull { it.startsWith("id=") }?.substringAfter("id=")?.toIntOrNull() ?: 0
                    val enchantId = parts.firstOrNull { it.startsWith("enchant_id=") }?.substringAfter("enchant_id=")?.toIntOrNull()
                    val rawItemName = parts.firstOrNull()?.takeIf { !it.contains("=") }
                        ?.replace("_", " ")
                        ?.split(" ")
                        ?.joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }
                    val catalogHit = ForeverCatalog.gearCatalog.firstOrNull { it.itemId == idPart }
                    val enchantName = enchantId?.let { eid ->
                        ForeverCatalog.enchantsCatalog.firstOrNull { it.id == eid }?.name ?: "Enchant #$eid"
                    }
                    equipped += EquippedSlotItem(
                        slot = slot,
                        itemId = if (idPart > 0) idPart else (10000 + slot.ordinal),
                        name = catalogHit?.name ?: rawItemName ?: "${slot.label} Piece",
                        itemLevel = catalogHit?.itemLevel ?: level,
                        rarity = catalogHit?.rarity ?: ItemRarity.RARE,
                        enchantName = enchantName,
                        stats = catalogHit?.stats ?: inferFallbackStats(wowClass, level, slot)
                    )
                }
            }
        }

        if (equipped.isEmpty() && lines.none { it.contains("=") }) {
            throw IllegalArgumentException("Could not recognize /simc or WoWSims format.")
        }

        val avgIlvl = if (equipped.isNotEmpty()) equipped.map { it.itemLevel }.average().toInt() else level
        ForeverCharacter(
            id = "char_${UUID.randomUUID().toString().take(8)}",
            name = name,
            region = region,
            ruleset = defaultRuleset,
            faction = defaultFaction,
            wowClass = wowClass,
            spec = spec,
            level = level,
            averageItemLevel = avgIlvl,
            sourceType = CharacterSourceType.SIMC_IMPORT,
            equippedItems = equipped
        )
    }

    fun exportToWoWSimsJson(character: ForeverCharacter): String {
        val itemsArr = JSONArray()
        val bySlot = character.equippedItems.associateBy { it.slot }
        GearSlot.entries.forEach { slot ->
            val item = bySlot[slot]
            if (item != null) {
                itemsArr.put(
                    JSONObject().apply {
                        put("id", item.itemId)
                        put("name", item.name)
                        if (!item.enchantName.isNullOrBlank()) put("enchantName", item.enchantName)
                    }
                )
            } else {
                itemsArr.put(JSONObject())
            }
        }
        return JSONObject().apply {
            put("player", JSONObject().apply {
                put("name", character.name)
                put("class", character.wowClass.displayName)
                put("spec", character.spec)
                put("level", character.level)
                put("faction", character.faction.name)
                put("equipment", JSONObject().apply { put("items", itemsArr) })
            })
        }.toString(2)
    }

    fun sampleSimcPreset(): String = """
        warrior="Marublade"
        level=60
        spec=fury
        region=eu
        head=mask_of_the_unforgiven,id=13404
        shoulder=truestrike_shoulders,id=12927
        back=stoneskin_gargoyle_cape,id=13397
        chest=savage_gladiator_chain,id=11726,enchant_id=20025
        hands=devilsaur_gauntlets,id=15063
        legs=devilsaur_leggings,id=15062
        finger1=blackstone_ring,id=17713
        trinket1=hand_of_justice,id=11815
        main_hand=thrash_blade,id=17705,enchant_id=20034
    """.trimIndent()

    private fun inferFallbackStats(wowClass: WowClass, level: Int, slot: GearSlot): CharacterStats {
        val factor = (level / 60.0).coerceIn(0.3, 1.0)
        return when {
            wowClass in setOf(WowClass.MAGE, WowClass.WARLOCK) ->
                CharacterStats(intellect = 10.0 * factor, stamina = 8.0 * factor, spellPower = 14.0 * factor)
            wowClass in setOf(WowClass.PRIEST, WowClass.PALADIN, WowClass.SHAMAN) ->
                CharacterStats(intellect = 9.0 * factor, spirit = 8.0 * factor, healingPower = 18.0 * factor)
            else -> CharacterStats(
                strength = 10.0 * factor,
                agility = 9.0 * factor,
                stamina = 9.0 * factor,
                weaponDps = if (slot == GearSlot.MAIN_HAND) 36.0 * factor else 0.0
            )
        }
    }
}
