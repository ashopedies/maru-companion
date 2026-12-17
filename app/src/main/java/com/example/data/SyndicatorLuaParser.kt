package com.example.data

import com.example.domain.ForeverCharacter
import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowRegion
import java.util.Locale

enum class SyndicatorContainerKind {
    BAGS,
    BANK,
    BANK_TAB,
    MAIL,
    EQUIPPED
}

data class SyndicatorItemSlot(
    val itemId: Int,
    val itemCount: Int,
    val container: SyndicatorContainerKind,
    val itemLink: String? = null,
    val itemName: String? = null,
    val slotIndex: Int? = null,
    val bagIndex: Int? = null,
    val tabName: String? = null,
    val enchantId: Int? = null,
    val suffixId: Int? = null,
    val isBound: Boolean = false
)

data class SyndicatorCharacterItemBreakdown(
    val characterKey: String,
    val characterName: String,
    val realm: String?,
    val bags: Int = 0,
    val bank: Int = 0,
    val mail: Int = 0
) {
    val total: Int get() = bags + bank + mail
}

data class SyndicatorAccountMaterialEntry(
    val itemId: Int,
    val itemName: String?,
    val totalCount: Int,
    val byCharacter: Map<String, SyndicatorCharacterItemBreakdown>
)

/**
 * Per-character Syndicator inventory snapshot.
 *
 * [equipped] and [moneyCopper] are strictly scoped to this character. Bag, bank, bank tab, and
 * mail counts are accessible per character here or aggregated account-wide with character
 * attribution via [SyndicatorParseResult.accountMaterialSummary].
 */
data class SyndicatorCharacterInventory(
    val key: String,
    val name: String,
    val realm: String?,
    val realmVariants: Set<String> = realm?.let { setOf(it) } ?: emptySet(),
    val classToken: String? = null,
    val wowClass: WowClass? = SavedVariablesIdentity.parseClassOrNull(classToken),
    val faction: WowFaction? = null,
    val region: WowRegion? = null,
    val moneyCopper: Long = 0L,
    val bags: List<SyndicatorItemSlot> = emptyList(),
    val bank: List<SyndicatorItemSlot> = emptyList(),
    val mail: List<SyndicatorItemSlot> = emptyList(),
    val equipped: List<SyndicatorItemSlot> = emptyList(),
    val fromSummariesFallback: Boolean = false
) {
    val bagCounts: Map<Int, Int>
        get() = aggregateCounts(bags)

    val bankCounts: Map<Int, Int>
        get() = aggregateCounts(bank)

    val mailCounts: Map<Int, Int>
        get() = aggregateCounts(mail)

    /** Combined bags + characterBank + bankTabs + mail counts for this character (excludes equipped gear). */
    val ownedMaterialCounts: Map<Int, Int>
        get() = aggregateCounts(bags + bank + mail)

    /** Observed English item names parsed from WoW: Forever item links across all containers. */
    val observedItemNames: Map<Int, String>
        get() = buildMap {
            (bags + bank + mail + equipped).forEach { slot ->
                val name = slot.itemName?.trim()
                if (slot.itemId > 0 && !name.isNullOrBlank()) {
                    putIfAbsent(slot.itemId, name)
                }
            }
        }

    private fun aggregateCounts(slots: List<SyndicatorItemSlot>): Map<Int, Int> {
        val counts = linkedMapOf<Int, Int>()
        for (slot in slots) {
            if (slot.itemId > 0 && slot.itemCount > 0) {
                counts[slot.itemId] = (counts[slot.itemId] ?: 0) + slot.itemCount
            }
        }
        return counts
    }
}

data class SyndicatorItemStock(
    val bags: Int = 0,
    val bank: Int = 0,
    val mail: Int = 0
) {
    val total: Int get() = bags + bank + mail
}

/**
 * Device-local per-character Syndicator snapshot preserving container stock counts (`bags`,
 * `bank` = characterBank + bankTabs, `mail`) and character gold (`moneyCopper`).
 * Always scoped strictly to a single active character — never cross-alt aggregated.
 */
data class SyndicatorCharacterSnapshot(
    val characterId: String,
    val bagsByItemId: Map<Int, Int> = emptyMap(),
    val bankByItemId: Map<Int, Int> = emptyMap(),
    val mailByItemId: Map<Int, Int> = emptyMap(),
    val moneyCopper: Long = 0L,
    val syncedAtMs: Long = 0L,
    val observedItemNames: List<String> = emptyList()
) {
    fun stockFor(itemId: Int): SyndicatorItemStock? {
        if (itemId <= 0) return null
        val bags = (bagsByItemId[itemId] ?: 0).coerceAtLeast(0)
        val bank = (bankByItemId[itemId] ?: 0).coerceAtLeast(0)
        val mail = (mailByItemId[itemId] ?: 0).coerceAtLeast(0)
        val total = bags + bank + mail
        if (total <= 0) return null
        return SyndicatorItemStock(bags = bags, bank = bank, mail = mail)
    }

    val distinctItemCount: Int
        get() = (bagsByItemId.keys + bankByItemId.keys + mailByItemId.keys)
            .count { id -> (stockFor(id)?.total ?: 0) > 0 }
}

data class SyndicatorParseResult(
    val dataVersion: Int? = null,
    val summariesVersion: Int? = null,
    val characters: List<SyndicatorCharacterInventory> = emptyList()
) {
    /**
     * Exact normalized character lookup (never substring/prefix matching).
     * `"Drug"` never matches `"Drug Freeyth"`; `"Wita"` never matches `"Wita Pargur"`.
     */
    fun characterFor(hero: ForeverCharacter): SyndicatorCharacterInventory? =
        characters.firstOrNull { entry ->
            SavedVariablesIdentity.matchesExactCharacter(
                entryName = entry.name,
                targetName = hero.name,
                entryClass = entry.wowClass,
                targetClass = hero.wowClass,
                entryRegion = entry.region,
                targetRegion = hero.region,
                entryFaction = entry.faction,
                targetFaction = hero.faction
            )
        }

    fun characterNamed(
        name: String,
        wowClass: WowClass? = null,
        realm: String? = null
    ): SyndicatorCharacterInventory? {
        val normRealm = SavedVariablesIdentity.normalizeRealmKey(realm)
        val exactMatches = characters.filter { entry ->
            SavedVariablesIdentity.matchesExactCharacter(
                entryName = entry.name,
                targetName = name,
                entryClass = entry.wowClass,
                targetClass = wowClass
            )
        }
        if (exactMatches.size <= 1 || normRealm.isEmpty()) return exactMatches.firstOrNull()
        return exactMatches.firstOrNull { entry ->
            entry.realmVariants.any { SavedVariablesIdentity.normalizeRealmKey(it) == normRealm }
        } ?: exactMatches.firstOrNull()
    }

    /**
     * Aggregates bag, bank (characterBank + bankTabs), and mail material counts across all parsed
     * characters while preserving per-character attribution. Never mixes equipped gear or gold.
     */
    fun accountMaterialSummary(): Map<Int, SyndicatorAccountMaterialEntry> {
        val itemNames = linkedMapOf<Int, String>()
        val perItem = linkedMapOf<Int, MutableMap<String, SyndicatorCharacterItemBreakdown>>()
        for (char in characters) {
            char.observedItemNames.forEach { (id, name) -> itemNames.putIfAbsent(id, name) }
            val bags = char.bagCounts
            val bank = char.bankCounts
            val mail = char.mailCounts
            val itemIds = linkedSetOf<Int>().apply {
                addAll(bags.keys)
                addAll(bank.keys)
                addAll(mail.keys)
            }
            for (itemId in itemIds) {
                val b = bags[itemId] ?: 0
                val bk = bank[itemId] ?: 0
                val m = mail[itemId] ?: 0
                if (b + bk + m <= 0) continue
                val charMap = perItem.getOrPut(itemId) { linkedMapOf() }
                charMap[char.key] = SyndicatorCharacterItemBreakdown(
                    characterKey = char.key,
                    characterName = char.name,
                    realm = char.realm,
                    bags = b,
                    bank = bk,
                    mail = m
                )
            }
        }
        return perItem.mapValues { (itemId, byChar) ->
            SyndicatorAccountMaterialEntry(
                itemId = itemId,
                itemName = itemNames[itemId],
                totalCount = byChar.values.sumOf { it.total },
                byCharacter = byChar.toMap()
            )
        }
    }
}

/**
 * Parser for WoW: Forever **Syndicator** SavedVariables (`SYNDICATOR_DATA` and optional
 * `SYNDICATOR_SUMMARIES` fallback).
 */
object SyndicatorLuaParser {

    fun parse(luaSource: String): SyndicatorParseResult {
        if (luaSource.isBlank()) return SyndicatorParseResult()
        val assignments = LuaTableReader(luaSource).parseTopLevelAssignments()
        return parseAssignments(assignments)
    }

    internal fun parseAssignments(assignments: Map<String, LuaValue>): SyndicatorParseResult {
        val dataRoot = assignments["SYNDICATOR_DATA"] as? LuaValue.Table
        val summariesRoot = assignments["SYNDICATOR_SUMMARIES"] as? LuaValue.Table
        if (dataRoot == null && summariesRoot == null) return SyndicatorParseResult()

        val merged = linkedMapOf<String, SyndicatorCharacterInventory>()

        val dataChars = dataRoot?.table("Characters") ?: dataRoot?.table("characters")
        if (dataChars != null) {
            for ((rawKey, rawVal) in dataChars.entries()) {
                val charTable = rawVal as? LuaValue.Table ?: continue
                val parsed = parseDataCharacter(rawKey.toString(), charTable) ?: continue
                mergeInto(merged, parsed)
            }
        }

        val summariesChars = summariesRoot?.table("Characters") ?: summariesRoot?.table("characters")
        if (summariesChars != null) {
            val summaryRecords = parseSummariesCharacters(summariesChars)
            for (summary in summaryRecords) {
                val existingKey = findMatchingKey(merged, summary)
                if (existingKey == null) {
                    merged[canonicalKey(summary)] = summary
                } else {
                    val existing = merged.getValue(existingKey)
                    // Only fill containers that SYNDICATOR_DATA omitted; never double-count.
                    merged[existingKey] = existing.copy(
                        realmVariants = existing.realmVariants + summary.realmVariants,
                        realm = SavedVariablesIdentity.pickCanonicalRealm(
                            existing.name,
                            existing.realmVariants + summary.realmVariants
                        ) ?: existing.realm,
                        bags = if (existing.bags.isEmpty()) summary.bags else existing.bags,
                        bank = if (existing.bank.isEmpty()) summary.bank else existing.bank,
                        mail = if (existing.mail.isEmpty()) summary.mail else existing.mail,
                        equipped = if (existing.equipped.isEmpty()) summary.equipped else existing.equipped
                    )
                }
            }
        }

        return SyndicatorParseResult(
            dataVersion = dataRoot?.int("Version") ?: dataRoot?.int("version"),
            summariesVersion = summariesRoot?.int("Version") ?: summariesRoot?.int("version"),
            characters = merged.values.toList()
        )
    }

    private fun parseDataCharacter(
        rawKey: String,
        charTable: LuaValue.Table
    ): SyndicatorCharacterInventory? {
        val details = charTable.table("details")
        val (keyName, keyRealm) = SavedVariablesIdentity.splitCharacterRealmKey(rawKey)
        val charName = details?.string("character")?.trim()?.takeIf { it.isNotEmpty() }
            ?: details?.string("name")?.trim()?.takeIf { it.isNotEmpty() }
            ?: keyName.takeIf { it.isNotBlank() }
            ?: return null

        val realmVariants = linkedSetOf<String>().apply {
            details?.string("realm")?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            details?.string("realmNormalized")?.trim()?.takeIf { it.isNotEmpty() }?.let { add(it) }
            keyRealm?.takeIf { it.isNotBlank() }?.let { add(it) }
        }
        val canonicalRealm = SavedVariablesIdentity.pickCanonicalRealm(charName, realmVariants)
        val classToken = SavedVariablesIdentity.normalizeClassToken(
            details?.string("className") ?: details?.string("class")
        )
        val wowClass = SavedVariablesIdentity.parseClassOrNull(classToken)
            ?: SavedVariablesIdentity.parseClassIdOrNull(details?.int("class"))
        val faction = SavedVariablesIdentity.parseFactionOrNull(details?.string("faction"))
        val region = SavedVariablesIdentity.parseRegionOrNull(details?.string("region"))
        val moneyCopper = (charTable.long("money") ?: 0L).coerceAtLeast(0L)

        val bags = parseNestedContainerSlots(
            containerTable = charTable.table("bags"),
            kind = SyndicatorContainerKind.BAGS
        )
        val charBankSlots = parseNestedContainerSlots(
            containerTable = charTable.table("characterBank") ?: charTable.table("bank"),
            kind = SyndicatorContainerKind.BANK
        )
        val bankTabSlots = parseBankTabSlots(charTable.table("bankTabs"))
        val mailSlots = parseFlatSlotTable(
            slotsTable = charTable.table("mail"),
            kind = SyndicatorContainerKind.MAIL
        )
        val equippedSlots = parseFlatSlotTable(
            slotsTable = charTable.table("equipped"),
            kind = SyndicatorContainerKind.EQUIPPED
        )

        return SyndicatorCharacterInventory(
            key = buildCharacterKey(charName, canonicalRealm, classToken),
            name = charName,
            realm = canonicalRealm,
            realmVariants = realmVariants,
            classToken = classToken ?: wowClass?.name,
            wowClass = wowClass,
            faction = faction,
            region = region,
            moneyCopper = moneyCopper,
            bags = bags,
            bank = charBankSlots + bankTabSlots,
            mail = mailSlots,
            equipped = equippedSlots,
            fromSummariesFallback = false
        )
    }

    private fun parseNestedContainerSlots(
        containerTable: LuaValue.Table?,
        kind: SyndicatorContainerKind
    ): List<SyndicatorItemSlot> {
        if (containerTable == null || containerTable.isEmpty()) return emptyList()
        val out = mutableListOf<SyndicatorItemSlot>()
        for ((bagKey, bagVal) in containerTable.entries()) {
            val bagTable = bagVal as? LuaValue.Table ?: continue
            if (bagTable.isEmpty()) continue
            val bagIdx = bagKey.asIntOrNull()
            // Defensively support either nested bag -> slots OR direct slot entries.
            if (looksLikeItemSlotTable(bagTable)) {
                parseSingleItemSlot(bagTable, kind, slotIndex = bagIdx)?.let { out += it }
                continue
            }
            for ((slotKey, slotVal) in bagTable.entries()) {
                val slotTable = slotVal as? LuaValue.Table ?: continue
                if (slotTable.isEmpty()) continue
                parseSingleItemSlot(
                    slotTable = slotTable,
                    kind = kind,
                    slotIndex = slotKey.asIntOrNull(),
                    bagIndex = bagIdx
                )?.let { out += it }
            }
        }
        return out
    }

    private fun parseBankTabSlots(bankTabsTable: LuaValue.Table?): List<SyndicatorItemSlot> {
        if (bankTabsTable == null || bankTabsTable.isEmpty()) return emptyList()
        val out = mutableListOf<SyndicatorItemSlot>()
        for ((tabKey, tabVal) in bankTabsTable.entries()) {
            val tabTable = tabVal as? LuaValue.Table ?: continue
            if (tabTable.isEmpty()) continue
            val tabIdx = tabKey.asIntOrNull()
            val tabName = tabTable.string("name")?.trim()?.takeIf { it.isNotEmpty() }
            val slotsTable = tabTable.table("slots") ?: continue
            for ((slotKey, slotVal) in slotsTable.entries()) {
                val slotTable = slotVal as? LuaValue.Table ?: continue
                if (slotTable.isEmpty()) continue
                parseSingleItemSlot(
                    slotTable = slotTable,
                    kind = SyndicatorContainerKind.BANK_TAB,
                    slotIndex = slotKey.asIntOrNull(),
                    bagIndex = tabIdx,
                    tabName = tabName
                )?.let { out += it }
            }
        }
        return out
    }

    private fun parseFlatSlotTable(
        slotsTable: LuaValue.Table?,
        kind: SyndicatorContainerKind
    ): List<SyndicatorItemSlot> {
        if (slotsTable == null || slotsTable.isEmpty()) return emptyList()
        val out = mutableListOf<SyndicatorItemSlot>()
        for ((slotKey, slotVal) in slotsTable.entries()) {
            val slotTable = slotVal as? LuaValue.Table ?: continue
            if (slotTable.isEmpty()) continue
            if (looksLikeItemSlotTable(slotTable)) {
                parseSingleItemSlot(
                    slotTable = slotTable,
                    kind = kind,
                    slotIndex = slotKey.asIntOrNull()
                )?.let { out += it }
            } else {
                for ((innerKey, innerVal) in slotTable.entries()) {
                    val innerTable = innerVal as? LuaValue.Table ?: continue
                    if (innerTable.isEmpty()) continue
                    if (looksLikeItemSlotTable(innerTable)) {
                        parseSingleItemSlot(
                            slotTable = innerTable,
                            kind = kind,
                            slotIndex = innerKey.asIntOrNull() ?: slotKey.asIntOrNull()
                        )?.let { out += it }
                    } else {
                        for ((deepKey, deepVal) in innerTable.entries()) {
                            val deepTable = deepVal as? LuaValue.Table ?: continue
                            if (deepTable.isEmpty()) continue
                            if (looksLikeItemSlotTable(deepTable)) {
                                parseSingleItemSlot(
                                    slotTable = deepTable,
                                    kind = kind,
                                    slotIndex = deepKey.asIntOrNull() ?: innerKey.asIntOrNull() ?: slotKey.asIntOrNull()
                                )?.let { out += it }
                            }
                        }
                    }
                }
            }
        }
        return out
    }

    private fun looksLikeItemSlotTable(table: LuaValue.Table): Boolean =
        table.get("itemID") != null ||
            table.get("itemId") != null ||
            table.get("itemLink") != null

    private fun parseSingleItemSlot(
        slotTable: LuaValue.Table,
        kind: SyndicatorContainerKind,
        slotIndex: Int? = null,
        bagIndex: Int? = null,
        tabName: String? = null
    ): SyndicatorItemSlot? {
        if (slotTable.isEmpty()) return null
        val rawLink = slotTable.string("itemLink")?.trim()?.takeIf { it.isNotEmpty() }
        val parsedLink = SavedVariablesIdentity.parseWowItemLink(rawLink)
        val itemId = slotTable.int("itemID")
            ?: slotTable.int("itemId")
            ?: parsedLink?.itemId
            ?: 0
        if (itemId <= 0) return null
        val rawCount = slotTable.int("itemCount") ?: slotTable.int("count")
        if (rawCount != null && rawCount <= 0) return null
        val itemCount = (rawCount ?: 1).coerceAtLeast(1)
        val itemName = parsedLink?.itemName
            ?: slotTable.string("itemName")?.trim()?.takeIf { it.isNotEmpty() }
            ?: slotTable.string("name")?.trim()?.takeIf { it.isNotEmpty() }
        val isBound = slotTable.bool("isBound") ?: false
        return SyndicatorItemSlot(
            itemId = itemId,
            itemCount = itemCount,
            container = kind,
            itemLink = rawLink,
            itemName = itemName,
            slotIndex = slotIndex,
            bagIndex = bagIndex,
            tabName = tabName,
            enchantId = parsedLink?.enchantId,
            suffixId = parsedLink?.suffixId,
            isBound = isBound
        )
    }

    private fun parseSummariesCharacters(summariesChars: LuaValue.Table): List<SyndicatorCharacterInventory> {
        val out = mutableListOf<SyndicatorCharacterInventory>()
        val byRealm = summariesChars.table("ByRealm") ?: summariesChars.table("byRealm")
        if (byRealm != null) {
            for ((realmKey, realmVal) in byRealm.entries()) {
                val realmName = realmKey.toString().trim().takeIf { it.isNotEmpty() }
                val charsTable = realmVal as? LuaValue.Table ?: continue
                for ((charKey, charVal) in charsTable.entries()) {
                    val summaryTable = charVal as? LuaValue.Table ?: continue
                    val charName = charKey.toString().trim().takeIf { it.isNotEmpty() } ?: continue
                    parseSummaryEntry(charName, realmName, summaryTable)?.let { out += it }
                }
            }
        } else {
            for ((rawKey, rawVal) in summariesChars.entries()) {
                val summaryTable = rawVal as? LuaValue.Table ?: continue
                val (charName, realmName) = SavedVariablesIdentity.splitCharacterRealmKey(rawKey.toString())
                if (charName.isBlank()) continue
                parseSummaryEntry(charName, realmName, summaryTable)?.let { out += it }
            }
        }
        return out
    }

    private fun parseSummaryEntry(
        charName: String,
        realmName: String?,
        summaryTable: LuaValue.Table
    ): SyndicatorCharacterInventory? {
        val bags = parseSummaryCountMap(summaryTable.table("bags"), SyndicatorContainerKind.BAGS)
        val bank = parseSummaryCountMap(summaryTable.table("bank"), SyndicatorContainerKind.BANK)
        val mail = parseSummaryCountMap(summaryTable.table("mail"), SyndicatorContainerKind.MAIL)
        val equipped = parseSummaryCountMap(summaryTable.table("equipped"), SyndicatorContainerKind.EQUIPPED)
        if (bags.isEmpty() && bank.isEmpty() && mail.isEmpty() && equipped.isEmpty()) return null
        val realms = realmName?.let { setOf(it) } ?: emptySet()
        return SyndicatorCharacterInventory(
            key = buildCharacterKey(charName, realmName, null),
            name = charName,
            realm = realmName,
            realmVariants = realms,
            moneyCopper = 0L,
            bags = bags,
            bank = bank,
            mail = mail,
            equipped = equipped,
            fromSummariesFallback = true
        )
    }

    private fun parseSummaryCountMap(
        table: LuaValue.Table?,
        kind: SyndicatorContainerKind
    ): List<SyndicatorItemSlot> {
        if (table == null || table.isEmpty()) return emptyList()
        val out = mutableListOf<SyndicatorItemSlot>()
        for ((k, v) in table.entries()) {
            val itemId = k.asIntOrNull() ?: continue
            val count = v.asIntOrNull() ?: continue
            if (itemId > 0 && count > 0) {
                out += SyndicatorItemSlot(
                    itemId = itemId,
                    itemCount = count,
                    container = kind
                )
            }
        }
        return out
    }

    private fun buildCharacterKey(name: String, realm: String?, classToken: String?): String {
        val normName = SavedVariablesIdentity.normalizeCharacterName(name)
        val normRealm = SavedVariablesIdentity.normalizeRealmKey(realm)
        val normClass = SavedVariablesIdentity.normalizeClassToken(classToken).orEmpty().lowercase(Locale.ROOT)
        return listOf(normName, normRealm, normClass).joinToString("|")
    }

    private fun canonicalKey(entry: SyndicatorCharacterInventory): String =
        buildCharacterKey(entry.name, entry.realm, entry.classToken)

    private fun findMatchingKey(
        existing: Map<String, SyndicatorCharacterInventory>,
        incoming: SyndicatorCharacterInventory
    ): String? {
        val incomingName = SavedVariablesIdentity.normalizeCharacterName(incoming.name)
        val incomingRealms = incoming.realmVariants.map { SavedVariablesIdentity.normalizeRealmKey(it) }.filter { it.isNotEmpty() }.toSet()
        return existing.entries.firstOrNull { (_, current) ->
            if (SavedVariablesIdentity.normalizeCharacterName(current.name) != incomingName) return@firstOrNull false
            if (current.wowClass != null && incoming.wowClass != null && current.wowClass != incoming.wowClass) return@firstOrNull false
            if (current.faction != null && incoming.faction != null && current.faction != incoming.faction) return@firstOrNull false
            val currentRealms = current.realmVariants.map { SavedVariablesIdentity.normalizeRealmKey(it) }.filter { it.isNotEmpty() }.toSet()
            incomingRealms.isEmpty() || currentRealms.isEmpty() || incomingRealms.any { it in currentRealms }
        }?.key
    }

    private fun mergeInto(
        target: MutableMap<String, SyndicatorCharacterInventory>,
        incoming: SyndicatorCharacterInventory
    ) {
        val matchKey = findMatchingKey(target, incoming)
        if (matchKey == null) {
            target[canonicalKey(incoming)] = incoming
            return
        }
        val prev = target.getValue(matchKey)
        val allRealms = prev.realmVariants + incoming.realmVariants
        val bestRealm = SavedVariablesIdentity.pickCanonicalRealm(prev.name, allRealms) ?: prev.realm ?: incoming.realm
        target[matchKey] = prev.copy(
            realm = bestRealm,
            realmVariants = allRealms,
            classToken = prev.classToken ?: incoming.classToken,
            wowClass = prev.wowClass ?: incoming.wowClass,
            faction = prev.faction ?: incoming.faction,
            region = prev.region ?: incoming.region,
            moneyCopper = if (incoming.moneyCopper > 0L) incoming.moneyCopper else prev.moneyCopper,
            bags = if (incoming.bags.isNotEmpty()) incoming.bags else prev.bags,
            bank = if (incoming.bank.isNotEmpty()) incoming.bank else prev.bank,
            mail = if (incoming.mail.isNotEmpty()) incoming.mail else prev.mail,
            equipped = if (incoming.equipped.isNotEmpty()) incoming.equipped else prev.equipped,
            fromSummariesFallback = prev.fromSummariesFallback && incoming.fromSummariesFallback
        )
    }
}
