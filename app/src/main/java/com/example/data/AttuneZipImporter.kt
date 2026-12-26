package com.example.data

import com.example.domain.WowClass
import com.example.domain.WowFaction
import com.example.domain.WowIconResolver
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Supported step kinds for World of Warcraft: Forever Attune chains.
 */
enum class AttuneStepKind(val displayName: String) {
    LEVEL("Level"),
    INTERACT("Interact"),
    QUEST("Quest"),
    PICK_UP("Pick Up"),
    KILL("Kill"),
    CLICK("Click"),
    TURN_IN("Turn In"),
    ITEM("Item"),
    TRAVEL("Travel"),
    ATTUNE("Attune"),
    OBJECTIVE("Objective"),
    REP("Reputation"),
    END("End");

    val isTerminal: Boolean
        get() = this == END

    companion object {
        fun parseOrNull(raw: String?): AttuneStepKind? {
            val normalized = raw?.trim()?.lowercase(Locale.ROOT)?.replace("_", " ")
                ?.replace(Regex("""\s+"""), " ")
                ?: return null
            return when (normalized) {
                "level", "lvl" -> LEVEL
                "interact", "talk", "npc", "speak", "talk to", "speak with", "speak to", "dialogue", "dialog" -> INTERACT
                "quest" -> QUEST
                "pick up", "pickup", "accept" -> PICK_UP
                "kill", "defeat", "boss", "slay", "kill boss" -> KILL
                "click", "object", "shrine", "use object", "open", "read", "inspect", "activate", "touch", "interact object" -> CLICK
                "turn in", "turnin", "complete" -> TURN_IN
                "item", "loot", "drop", "obtain", "collect", "buy", "craft", "use", "equip",
                "get", "bag", "have", "have item", "possess", "acquire", "gather", "farm",
                "purchase", "vendor", "carry", "reward", "quest item", "item drop", "loot item" -> ITEM
                "travel", "go", "go to", "enter", "zone", "location", "move", "visit",
                "explore", "discover", "die", "ghost", "spirit", "fly", "run", "teleport", "portal" -> TRAVEL
                "attune", "attunement", "chain", "prereq", "prerequisite" -> ATTUNE
                "event", "escort", "summon", "spell", "cast", "learn", "train", "riding", "mount",
                "gold", "money", "pay", "cost", "currency", "start", "begin", "note", "info",
                "misc", "objective", "trigger" -> OBJECTIVE
                "rep", "reputation", "standing", "faction rep", "faction standing" -> REP
                "end", "terminal" -> END
                else -> null
            }
        }
    }
}

/**
 * Reference target category for a verified Attune step.
 */
enum class AttuneStepRefType(val label: String) {
    LEVEL("level"),
    NPC("NPC"),
    QUEST("quest"),
    ITEM("item"),
    REPUTATION("reputation"),
    REFERENCE("reference"),
    TERMINAL("terminal")
}

/**
 * Aggregated count of skipped chains in `AttuneData.lua` grouped by skip category so Settings can
 * show clearly why chains were omitted (e.g. Reputation steps, OR prerequisite branches, etc.).
 */
data class AttuneSkipReasonBucket(
    val reasonLabel: String,
    val count: Int,
    val sampleChains: List<String> = emptyList()
)

/**
 * Validated, device-local Attune Forever definition package extracted from an official CurseForge ZIP.
 *
 * Stores only the validated chain definitions and version metadata — never raw ZIP bytes or unvalidated files.
 */
data class AttuneDefinitionPackage(
    val addonVersion: String,
    val interfaceVersions: List<String>,
    val author: String = "",
    val sourceFileName: String = "",
    val importedAtMs: Long = 0L,
    val contentHash: String = "",
    val chain: AttuneChainDefinition,
    val warnings: List<String> = emptyList(),
    val chains: List<AttuneChainDefinition> = listOf(chain),
    val skippedChainBreakdown: List<AttuneSkipReasonBucket> = emptyList()
) {
    val allChains: List<AttuneChainDefinition>
        get() = chains.ifEmpty { listOf(chain) }

    val chainCount: Int
        get() = allChains.size

    val actionableStepCount: Int
        get() = chain.steps.count { it.stepKind != AttuneStepKind.END }

    val totalActionableStepCount: Int
        get() = allChains.sumOf { c -> c.steps.count { it.stepKind != AttuneStepKind.END } }

    val totalSkippedChainCount: Int
        get() = skippedChainBreakdown.sumOf { it.count }

    val reimportableSpacerSkipCount: Int
        get() = skippedChainBreakdown
            .filter { it.reasonLabel.contains("Spacer", ignoreCase = true) }
            .sumOf { it.count }

    val hasReimportableSpacerSkips: Boolean
        get() = reimportableSpacerSkipCount > 0
}

enum class AttuneStepDiffKind {
    ADDED,
    UPDATED,
    REMOVED
}

data class AttuneStepDiff(
    val stepKey: String,
    val changeKind: AttuneStepDiffKind,
    val summary: String
)

data class AttuneChainDiff(
    val chainId: String,
    val chainName: String,
    val details: List<String>
) {
    val summary: String
        get() = "$chainName: ${details.joinToString(" · ")}"
}

private fun normAttuneText(raw: String?): String? =
    raw?.trim()?.takeIf { it.isNotEmpty() }

private fun normAttunePrereqs(keys: List<String>): Set<String> =
    keys.mapNotNull { normAttuneText(it) }.toSortedSet()

private fun normAttuneClasses(classes: Set<WowClass>): Set<WowClass> =
    classes.toSortedSet(compareBy { it.name })

private fun formatAttuneLevelRange(min: Int?, max: Int?): String = when {
    min != null && max != null && min == max -> "Lv $min"
    min != null && max != null -> "Lv $min–$max"
    min != null -> "Lv $min+"
    max != null -> "up to Lv $max"
    else -> "none"
}

private fun formatAttuneClassRestriction(classGate: WowClass?, allowedClasses: Set<WowClass>): String {
    val classes = buildSet {
        if (classGate != null) add(classGate)
        addAll(allowedClasses)
    }.sortedBy { it.name }
    return if (classes.isEmpty()) "all classes" else classes.joinToString(", ") { it.displayName }
}

private fun formatAttuneFactionRestriction(factionGate: WowFaction?): String =
    factionGate?.label ?: "both factions"

private fun escapeCanonicalField(value: String?): String =
    if (value == null) "-" else "${value.length}:$value"

private fun diffAttuneChainMetadata(
    previous: AttuneChainDefinition,
    incoming: AttuneChainDefinition
): List<String> {
    val details = mutableListOf<String>()
    val oldName = normAttuneText(previous.chainName).orEmpty()
    val newName = normAttuneText(incoming.chainName).orEmpty()
    if (oldName != newName) {
        details += "name \"$oldName\" → \"$newName\""
    }
    val oldGroup = normAttuneText(previous.groupName)
    val newGroup = normAttuneText(incoming.groupName)
    if (oldGroup != newGroup) {
        details += "category ${oldGroup ?: "none"} → ${newGroup ?: "none"}"
    }
    if (previous.minLevel != incoming.minLevel) {
        details += "minimum Lv ${previous.minLevel} → Lv ${incoming.minLevel}"
    }
    if (previous.maxLevel != incoming.maxLevel) {
        details += "maximum ${previous.maxLevel?.let { "Lv $it" } ?: "none"} → ${incoming.maxLevel?.let { "Lv $it" } ?: "none"}"
    }
    if (previous.recommendedMinLevel != incoming.recommendedMinLevel ||
        previous.recommendedMaxLevel != incoming.recommendedMaxLevel
    ) {
        details += "recommended ${formatAttuneLevelRange(previous.recommendedMinLevel, previous.recommendedMaxLevel)} → ${formatAttuneLevelRange(incoming.recommendedMinLevel, incoming.recommendedMaxLevel)}"
    }
    if (previous.factionGate != incoming.factionGate) {
        details += "faction ${formatAttuneFactionRestriction(previous.factionGate)} → ${formatAttuneFactionRestriction(incoming.factionGate)}"
    }
    if (previous.classGate != incoming.classGate ||
        normAttuneClasses(previous.allowedClasses) != normAttuneClasses(incoming.allowedClasses)
    ) {
        details += "classes ${formatAttuneClassRestriction(previous.classGate, previous.allowedClasses)} → ${formatAttuneClassRestriction(incoming.classGate, incoming.allowedClasses)}"
    }
    val oldIcon = WowIconResolver.normalizeIconName(previous.iconName)
    val newIcon = WowIconResolver.normalizeIconName(incoming.iconName)
    if (oldIcon != newIcon) {
        details += "icon updated"
    }
    return details
}

private fun diffAttuneStepFields(
    previous: AttuneStepDefinition,
    incoming: AttuneStepDefinition
): List<String> {
    val details = mutableListOf<String>()
    if (previous.stepKind != incoming.stepKind) {
        details += "kind ${previous.stepKind?.displayName ?: "?"} → ${incoming.stepKind?.displayName ?: "?"}"
    }
    if (previous.refType != incoming.refType) {
        val oldRef = "${previous.refType?.label ?: "none"}${previous.refId?.let { " #$it" } ?: ""}"
        val newRef = "${incoming.refType?.label ?: "none"}${incoming.refId?.let { " #$it" } ?: ""}"
        details += "target $oldRef → $newRef"
    } else if (previous.refId != incoming.refId) {
        val label = incoming.refType?.label ?: "target"
        details += "$label ref ${previous.refId ?: "none"} → ${incoming.refId ?: "none"}"
    }
    if (previous.questId != incoming.questId) {
        details += "quest ID ${previous.questId ?: "none"} → ${incoming.questId ?: "none"}"
    }
    if (previous.minLevel != incoming.minLevel) {
        details += "Lv ${previous.minLevel} → Lv ${incoming.minLevel}"
    }
    val oldPrereqs = normAttunePrereqs(previous.prerequisiteStepKeys)
    val newPrereqs = normAttunePrereqs(incoming.prerequisiteStepKeys)
    if (oldPrereqs != newPrereqs) {
        val oldP = oldPrereqs.joinToString(", ").ifBlank { "none" }
        val newP = newPrereqs.joinToString(", ").ifBlank { "none" }
        details += "prereq $oldP → $newP"
    }
    if (previous.prerequisiteMode != incoming.prerequisiteMode) {
        val oldMode = if (previous.prerequisiteMode == AttunePrerequisiteMode.ANY) "OR" else "AND"
        val newMode = if (incoming.prerequisiteMode == AttunePrerequisiteMode.ANY) "OR" else "AND"
        details += "prereq mode $oldMode → $newMode"
    }
    if (previous.isOrChoice != incoming.isOrChoice) {
        details += "choice flag ${previous.isOrChoice} → ${incoming.isOrChoice}"
    }
    if (previous.stage != incoming.stage) {
        details += "stage ${previous.stage ?: "none"} → ${incoming.stage ?: "none"}"
    }
    if (previous.factionGate != incoming.factionGate) {
        details += "faction ${formatAttuneFactionRestriction(previous.factionGate)} → ${formatAttuneFactionRestriction(incoming.factionGate)}"
    }
    if (previous.classGate != incoming.classGate ||
        normAttuneClasses(previous.allowedClasses) != normAttuneClasses(incoming.allowedClasses)
    ) {
        details += "classes ${formatAttuneClassRestriction(previous.classGate, previous.allowedClasses)} → ${formatAttuneClassRestriction(incoming.classGate, incoming.allowedClasses)}"
    }
    val oldTitle = normAttuneText(previous.questTitle).orEmpty()
    val newTitle = normAttuneText(incoming.questTitle).orEmpty()
    if (oldTitle != newTitle) {
        details += "title \"$oldTitle\" → \"$newTitle\""
    }
    val oldAction = normAttuneText(previous.actionSummary).orEmpty()
    val newAction = normAttuneText(incoming.actionSummary).orEmpty()
    if (oldAction != newAction) {
        details += "\"$newAction\""
    }
    val oldGiver = normAttuneText(previous.giverHint)
    val newGiver = normAttuneText(incoming.giverHint)
    if (oldGiver != newGiver) {
        details += "giver ${oldGiver ?: "none"} → ${newGiver ?: "none"}"
    }
    val oldZone = normAttuneText(previous.zoneName)
    val newZone = normAttuneText(incoming.zoneName)
    if (oldZone != newZone) {
        details += "location ${oldZone ?: "none"} → ${newZone ?: "none"}"
    }
    val oldDirections = normAttuneText(previous.directions)
    val newDirections = normAttuneText(incoming.directions)
    if (oldDirections != newDirections) {
        details += "directions updated"
    }
    val oldIcon = WowIconResolver.normalizeIconName(previous.iconName)
    val newIcon = WowIconResolver.normalizeIconName(incoming.iconName)
    if (oldIcon != newIcon) {
        details += "icon updated"
    }
    return details
}

/**
 * Builds the canonical, collision-free representation of all semantically meaningful chain & step
 * definitions. Intentionally excludes addon version, interface list, author, filename, import
 * timestamp, raw comments/formatting, `verifiedSource`, chain ordering, and unordered set ordering
 * (`allowedClasses`, `prerequisiteStepKeys`), while preserving step order inside each chain.
 */
internal fun canonicalAttuneDefinitionsString(chains: List<AttuneChainDefinition>): String {
    val uniqueSortedChains = chains
        .associateBy { it.chainId.trim() }
        .values
        .sortedBy { it.chainId.trim() }
    return buildString {
        append("attune-semantic-v4\n")
        for (chain in uniqueSortedChains) {
            append("C|")
                .append(escapeCanonicalField(chain.chainId.trim())).append('|')
                .append(escapeCanonicalField(normAttuneText(chain.chainName).orEmpty())).append('|')
                .append(escapeCanonicalField(normAttuneText(chain.groupName))).append('|')
                .append(chain.minLevel).append('|')
                .append(escapeCanonicalField(chain.maxLevel?.toString())).append('|')
                .append(escapeCanonicalField(chain.recommendedMinLevel?.toString())).append('|')
                .append(escapeCanonicalField(chain.recommendedMaxLevel?.toString())).append('|')
                .append(escapeCanonicalField(chain.factionGate?.name)).append('|')
                .append(escapeCanonicalField(chain.classGate?.name)).append('|')
                .append(escapeCanonicalField(normAttuneClasses(chain.allowedClasses).joinToString(",") { it.name })).append('|')
                .append(escapeCanonicalField(WowIconResolver.normalizeIconName(chain.iconName)))
                .append('\n')
            for (step in chain.steps) {
                val prereqs = normAttunePrereqs(step.prerequisiteStepKeys).joinToString(",")
                val stepClasses = normAttuneClasses(step.allowedClasses).joinToString(",") { it.name }
                append("S|")
                    .append(escapeCanonicalField(step.stepKey.trim())).append('|')
                    .append(escapeCanonicalField(step.stepKind?.name)).append('|')
                    .append(escapeCanonicalField(step.refType?.name)).append('|')
                    .append(escapeCanonicalField(step.refId?.toString())).append('|')
                    .append(escapeCanonicalField(step.questId?.toString())).append('|')
                    .append(escapeCanonicalField(prereqs)).append('|')
                    .append(escapeCanonicalField(step.prerequisiteMode.name)).append('|')
                    .append(step.isOrChoice).append('|')
                    .append(escapeCanonicalField(step.stage?.toString())).append('|')
                    .append(step.minLevel).append('|')
                    .append(escapeCanonicalField(step.factionGate?.name)).append('|')
                    .append(escapeCanonicalField(step.classGate?.name)).append('|')
                    .append(escapeCanonicalField(stepClasses)).append('|')
                    .append(escapeCanonicalField(normAttuneText(step.questTitle).orEmpty())).append('|')
                    .append(escapeCanonicalField(normAttuneText(step.actionSummary).orEmpty())).append('|')
                    .append(escapeCanonicalField(normAttuneText(step.giverHint))).append('|')
                    .append(escapeCanonicalField(normAttuneText(step.zoneName))).append('|')
                    .append(escapeCanonicalField(normAttuneText(step.directions))).append('|')
                    .append(escapeCanonicalField(WowIconResolver.normalizeIconName(step.iconName)))
                    .append('\n')
            }
        }
    }
}

data class AttunePackageDiff(
    val previousVersion: String?,
    val incomingVersion: String,
    val chainNameChanged: Boolean,
    val previousChainName: String?,
    val incomingChainName: String,
    val minLevelChanged: Boolean,
    val previousMinLevel: Int?,
    val incomingMinLevel: Int,
    val stepChanges: List<AttuneStepDiff>,
    val addedChainNames: List<String> = emptyList(),
    val removedChainNames: List<String> = emptyList(),
    val updatedChainCount: Int = 0,
    val chainChanges: List<AttuneChainDiff> = emptyList()
) {
    val versionChanged: Boolean
        get() = previousVersion != null && previousVersion != incomingVersion

    val isSameVersionReimport: Boolean
        get() = previousVersion != null && previousVersion == incomingVersion

    val hasDefinitionChanges: Boolean
        get() = chainNameChanged ||
            minLevelChanged ||
            stepChanges.isNotEmpty() ||
            addedChainNames.isNotEmpty() ||
            removedChainNames.isNotEmpty() ||
            updatedChainCount > 0 ||
            chainChanges.isNotEmpty()

    val isIdenticalReimport: Boolean
        get() = previousVersion != null && !hasDefinitionChanges && !versionChanged

    val compactCountsSummary: String
        get() = buildList {
            if (addedChainNames.isNotEmpty()) {
                val n = addedChainNames.size
                add(if (n == 1) "1 new chain" else "$n new chains")
            }
            if (updatedChainCount > 0) {
                if (isSameVersionReimport && addedChainNames.isEmpty() && removedChainNames.isEmpty()) {
                    add(
                        if (updatedChainCount == 1) "1 dungeon definition improved"
                        else "$updatedChainCount dungeon definitions improved"
                    )
                } else {
                    add("$updatedChainCount updated")
                }
            }
            if (removedChainNames.isNotEmpty()) {
                val n = removedChainNames.size
                add("$n removed")
            }
            if (isEmpty() && stepChanges.isNotEmpty()) {
                val n = stepChanges.size
                add(if (n == 1) "1 step updated" else "$n steps updated")
            }
        }.joinToString(" · ")

    companion object {
        fun compute(
            previous: AttuneDefinitionPackage?,
            incoming: AttuneDefinitionPackage
        ): AttunePackageDiff {
            if (previous == null) {
                return AttunePackageDiff(
                    previousVersion = null,
                    incomingVersion = incoming.addonVersion,
                    chainNameChanged = false,
                    previousChainName = null,
                    incomingChainName = incoming.chain.chainName,
                    minLevelChanged = false,
                    previousMinLevel = null,
                    incomingMinLevel = incoming.chain.minLevel,
                    stepChanges = emptyList()
                )
            }

            val prevById = previous.allChains.associateBy { it.chainId.trim() }
            val nextById = incoming.allChains.associateBy { it.chainId.trim() }
            val allChainIds = (prevById.keys + nextById.keys).distinct()

            val addedChainNames = mutableListOf<String>()
            val removedChainNames = mutableListOf<String>()
            val chainChanges = mutableListOf<AttuneChainDiff>()
            var updatedChainCount = 0
            val stepChanges = mutableListOf<AttuneStepDiff>()

            for (cid in allChainIds) {
                val oldChain = prevById[cid]
                val newChain = nextById[cid]
                when {
                    oldChain == null && newChain != null -> addedChainNames += newChain.chainName
                    oldChain != null && newChain == null -> removedChainNames += oldChain.chainName
                    oldChain != null && newChain != null -> {
                        val metadataDiffs = diffAttuneChainMetadata(oldChain, newChain)
                        val (chainStepDiffs, orderChanged) = diffChainSteps(oldChain, newChain)
                        val allMetaDiffs = if (orderChanged) metadataDiffs + "step order updated" else metadataDiffs
                        if (allMetaDiffs.isNotEmpty()) {
                            chainChanges += AttuneChainDiff(
                                chainId = cid,
                                chainName = newChain.chainName,
                                details = allMetaDiffs
                            )
                        }
                        if (allMetaDiffs.isNotEmpty() || chainStepDiffs.isNotEmpty()) {
                            updatedChainCount += 1
                        }
                        stepChanges += chainStepDiffs
                    }
                }
            }

            val prevPrimaryName = normAttuneText(previous.chain.chainName).orEmpty()
            val nextPrimaryName = normAttuneText(incoming.chain.chainName).orEmpty()
            return AttunePackageDiff(
                previousVersion = previous.addonVersion,
                incomingVersion = incoming.addonVersion,
                chainNameChanged = prevPrimaryName != nextPrimaryName,
                previousChainName = previous.chain.chainName,
                incomingChainName = incoming.chain.chainName,
                minLevelChanged = previous.chain.minLevel != incoming.chain.minLevel,
                previousMinLevel = previous.chain.minLevel,
                incomingMinLevel = incoming.chain.minLevel,
                stepChanges = stepChanges,
                addedChainNames = addedChainNames,
                removedChainNames = removedChainNames,
                updatedChainCount = updatedChainCount,
                chainChanges = chainChanges
            )
        }

        private fun diffChainSteps(
            previous: AttuneChainDefinition,
            incoming: AttuneChainDefinition
        ): Pair<List<AttuneStepDiff>, Boolean> {
            val prevSteps = previous.steps.associateBy { it.stepKey.trim() }
            val nextSteps = incoming.steps.associateBy { it.stepKey.trim() }
            val orderedKeys = (previous.steps.map { it.stepKey.trim() } + incoming.steps.map { it.stepKey.trim() }).distinct()
            val stepChanges = mutableListOf<AttuneStepDiff>()

            for (key in orderedKeys) {
                val oldStep = prevSteps[key]
                val newStep = nextSteps[key]
                when {
                    oldStep == null && newStep != null -> {
                        stepChanges += AttuneStepDiff(
                            stepKey = key,
                            changeKind = AttuneStepDiffKind.ADDED,
                            summary = "Added $key: ${newStep.actionSummary}"
                        )
                    }
                    oldStep != null && newStep == null -> {
                        stepChanges += AttuneStepDiff(
                            stepKey = key,
                            changeKind = AttuneStepDiffKind.REMOVED,
                            summary = "Removed $key (${oldStep.actionSummary})"
                        )
                    }
                    oldStep != null && newStep != null -> {
                        val details = diffAttuneStepFields(oldStep, newStep)
                        if (details.isNotEmpty()) {
                            stepChanges += AttuneStepDiff(
                                stepKey = key,
                                changeKind = AttuneStepDiffKind.UPDATED,
                                summary = "Updated $key: ${details.joinToString(" · ")}"
                            )
                        }
                    }
                }
            }

            val sharedPrevOrder = previous.steps.map { it.stepKey.trim() }.filter { it in nextSteps }
            val sharedNextOrder = incoming.steps.map { it.stepKey.trim() }.filter { it in prevSteps }
            val orderChanged = sharedPrevOrder != sharedNextOrder
            return stepChanges to orderChanged
        }
    }
}

sealed class AttuneZipImportResult {
    data class Success(val pkg: AttuneDefinitionPackage) : AttuneZipImportResult()
    data class Error(val message: String) : AttuneZipImportResult()
}

/**
 * Pure-data, bounded importer for official CurseForge Attune Forever release ZIPs.
 *
 * Reads only `Attune.toc`, `AttuneData.lua`, `Locales/enUS.lua`, and optional
 * `AttuneQuestGivers.lua` under strict entry and byte bounds without executing Lua.
 * Strips Lua line and block comments so disabled definitions stay disabled, verifies
 * Forever Interface `16001` (rejecting the `20400` port and unknown variants), extracts
 * chain `"120"` (Blackrock Depths Key / Dark Iron Legacy), and validates all step IDs,
 * supported kinds, prerequisite references, acyclic ordering, and terminal step before
 * returning a package.
 */
object AttuneZipImporter {
    const val SUPPORTED_CHAIN_ID: String = "120"
    const val REQUIRED_FOREVER_INTERFACE: String = "16001"
    const val REJECTED_TBC_PORT_INTERFACE: String = "20400"

    const val MAX_ZIP_BYTES: Int = 10 * 1024 * 1024 // 10 MB compressed archive limit
    const val MAX_ENTRIES: Int = 1024
    const val MAX_TOC_BYTES: Int = 64 * 1024 // 64 KB
    const val MAX_XML_BYTES: Int = 64 * 1024 // 64 KB per TOC-referenced XML manifest
    const val MAX_LUA_ENTRY_BYTES: Int = 2 * 1024 * 1024 // 2 MB per relevant Lua file
    const val MAX_TOTAL_EXTRACTED_BYTES: Int = 4 * 1024 * 1024 // 4 MB cumulative extracted limit

    private const val TOC_FILENAME = "attune.toc"
    private const val DATA_FILENAME = "attunedata.lua"
    private const val ENUS_SUFFIX = "locales/enus.lua"
    private const val QUEST_GIVERS_FILENAME = "attunequestgivers.lua"

    private val UNSUPPORTED_GATING_KEYS = setOf(
        "reputation", "rep", "standing", "faction_rep",
        "race", "races",
        "profession", "professions", "skill", "skill_level",
        "achievement", "achievements",
        "item_req", "item_count", "requires_item",
        "prereq_mode", "requires_any", "or_prereq", "any_of", "any_prereq",
        "custom_check", "condition", "eval", "eval_func", "script", "lua_func"
    )

    private val REP_STEP_ALLOWED_GATING_KEYS = setOf(
        "reputation", "rep", "standing", "faction_rep"
    )

    private val KNOWN_WOW_FACTION_NAMES: Map<Int, String> = mapOf(
        21 to "Booty Bay",
        47 to "Ironforge",
        54 to "Gnomeregan Exiles",
        59 to "Thorium Brotherhood",
        68 to "Undercity",
        69 to "Darnassus",
        72 to "Stormwind",
        76 to "Orgrimmar",
        81 to "Thunder Bluff",
        87 to "Bloodsail Buccaneers",
        92 to "Gelkis Clan Centaur",
        93 to "Magram Clan Centaur",
        270 to "Zandalar Tribe",
        349 to "Ravenholdt",
        369 to "Gadgetzan",
        470 to "Ratchet",
        509 to "The League of Arathor",
        510 to "The Defilers",
        529 to "Argent Dawn",
        530 to "Darkspear Trolls",
        576 to "Timbermaw Hold",
        577 to "Everlook",
        589 to "Wintersaber Trainers",
        609 to "Cenarion Circle",
        729 to "Frostwolf Clan",
        730 to "Stormpike Guard",
        749 to "Hydraxian Waterlords",
        809 to "Shen'dralar",
        889 to "Warsong Outriders",
        890 to "Silverwing Sentinels",
        909 to "Darkmoon Faire",
        910 to "Brood of Nozdormu"
    )

    private val STANDING_WORD_REGEX = Regex(
        """\b(hated|hostile|unfriendly|neutral|friendly|honoured|honored|revered|exalted)\b""",
        RegexOption.IGNORE_CASE
    )

    fun importFromBytes(
        zipBytes: ByteArray,
        sourceFileName: String = "",
        importedAtMs: Long = 0L
    ): AttuneZipImportResult {
        if (zipBytes.isEmpty()) {
            return AttuneZipImportResult.Error("The selected file is empty.")
        }
        if (zipBytes.size > MAX_ZIP_BYTES) {
            return AttuneZipImportResult.Error("The selected ZIP exceeds the 10 MB safety limit.")
        }
        val looksLikeZip = zipBytes.size >= 4 &&
            zipBytes[0] == 0x50.toByte() &&
            zipBytes[1] == 0x4B.toByte()
        if (!looksLikeZip) {
            return AttuneZipImportResult.Error("The selected file is not a valid ZIP archive. Choose the official Attune Forever CurseForge ZIP.")
        }
        return importFromStream(
            inputStream = ByteArrayInputStream(zipBytes),
            sourceFileName = sourceFileName,
            importedAtMs = importedAtMs
        )
    }

    fun importFromStream(
        inputStream: InputStream,
        sourceFileName: String = "",
        importedAtMs: Long = 0L
    ): AttuneZipImportResult {
        val tocCandidates = linkedMapOf<String, String>()
        val dataCandidates = linkedMapOf<String, String>()
        val localeCandidates = linkedMapOf<String, String>()
        val questGiverCandidates = linkedMapOf<String, String>()
        val xmlCandidates = linkedMapOf<String, String>()
        var entryCount = 0
        var totalExtractedBytes = 0

        try {
            ZipInputStream(inputStream).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    entryCount += 1
                    if (entryCount > MAX_ENTRIES) {
                        return AttuneZipImportResult.Error("ZIP archive contains too many entries (limit $MAX_ENTRIES).")
                    }
                    val rawName = entry.name.orEmpty()
                    val normalizedPath = sanitizeZipPath(rawName)
                        ?: return AttuneZipImportResult.Error("ZIP archive contains an unsafe entry path ('$rawName').")
                    if (entry.isDirectory) {
                        zis.closeEntry()
                        continue
                    }

                    val lowerPath = normalizedPath.lowercase(Locale.ROOT)
                    val baseName = lowerPath.substringAfterLast('/')
                    val entryKind = when {
                        baseName == TOC_FILENAME -> RelevantEntry.TOC
                        baseName == DATA_FILENAME -> RelevantEntry.DATA
                        lowerPath == ENUS_SUFFIX || lowerPath.endsWith("/$ENUS_SUFFIX") -> RelevantEntry.LOCALE_ENUS
                        baseName == QUEST_GIVERS_FILENAME -> RelevantEntry.QUEST_GIVERS
                        lowerPath.endsWith(".xml") -> RelevantEntry.XML
                        else -> null
                    }

                    if (entryKind != null && !isMacOsJunk(normalizedPath)) {
                        val entryLimit = when (entryKind) {
                            RelevantEntry.TOC -> MAX_TOC_BYTES
                            RelevantEntry.XML -> MAX_XML_BYTES
                            else -> MAX_LUA_ENTRY_BYTES
                        }
                        val remainingTotal = MAX_TOTAL_EXTRACTED_BYTES - totalExtractedBytes
                        if (remainingTotal <= 0) {
                            return AttuneZipImportResult.Error("ZIP extracted content exceeds the 4 MB safety limit.")
                        }
                        val readLimit = minOf(entryLimit, remainingTotal)
                        val bytes = readBoundedBytes(zis, readLimit)
                            ?: return AttuneZipImportResult.Error(
                                "Entry '$normalizedPath' exceeds the maximum allowed size (${entryLimit / 1024} KB)."
                            )
                        totalExtractedBytes += bytes.size
                        val text = stripUtf8Bom(bytes.toString(Charsets.UTF_8))
                        when (entryKind) {
                            RelevantEntry.TOC -> tocCandidates[normalizedPath] = text
                            RelevantEntry.DATA -> dataCandidates[normalizedPath] = text
                            RelevantEntry.LOCALE_ENUS -> localeCandidates[normalizedPath] = text
                            RelevantEntry.QUEST_GIVERS -> questGiverCandidates[normalizedPath] = text
                            RelevantEntry.XML -> xmlCandidates[normalizedPath] = text
                        }
                    }
                    zis.closeEntry()
                }
            }
        } catch (e: Exception) {
            return AttuneZipImportResult.Error(
                "Could not read Attune ZIP archive: ${e.localizedMessage ?: "malformed ZIP stream"}."
            )
        }

        if (tocCandidates.isEmpty()) {
            return AttuneZipImportResult.Error(
                "Missing Attune.toc in the selected ZIP. Choose an official Attune Forever release ZIP from CurseForge."
            )
        }
        val selectedToc = selectSingleRootEntry(tocCandidates)
            ?: return AttuneZipImportResult.Error("Found multiple conflicting Attune.toc files in the ZIP archive.")
        val rootPrefix = selectedToc.first.substringBeforeLast('/', missingDelimiterValue = "")

        val tocMeta = parseToc(selectedToc.second)
            ?: return AttuneZipImportResult.Error(
                "Attune.toc is malformed or missing required Attune metadata (Title / Version)."
            )

        // Verify Forever 16001 variant; explicitly reject 20400 port and unknown variants.
        if (REQUIRED_FOREVER_INTERFACE !in tocMeta.interfaceVersions) {
            if (REJECTED_TBC_PORT_INTERFACE in tocMeta.interfaceVersions) {
                return AttuneZipImportResult.Error(
                    "Unsupported Attune variant: this ZIP targets Interface 20400 (Burning Crusade port), not World of Warcraft: Forever (Interface 16001). Import the Forever release (e.g. Attune-Forever-v16001-52.zip)."
                )
            }
            val found = tocMeta.interfaceVersions.joinToString(", ").ifBlank { "none" }
            return AttuneZipImportResult.Error(
                "Unsupported Attune variant: Attune.toc Interface ($found) does not include World of Warcraft: Forever (16001)."
            )
        }
        if (tocMeta.savedVariables.isNotEmpty() &&
            tocMeta.savedVariables.none { it.equals("Attune_DB", ignoreCase = true) }
        ) {
            return AttuneZipImportResult.Error(
                "Unsupported Attune manifest: Attune.toc SavedVariables (${tocMeta.savedVariables.joinToString(", ")}) does not declare Attune_DB."
            )
        }

        val warnings = mutableListOf<String>()
        val lowerTocFiles = tocMeta.fileOrder.map { it.replace('\\', '/').lowercase(Locale.ROOT) }
        if (lowerTocFiles.none { it == DATA_FILENAME || it.endsWith("/$DATA_FILENAME") }) {
            return AttuneZipImportResult.Error("Attune.toc does not list AttuneData.lua.")
        }
        val dataPath = resolveCompanionEntry(dataCandidates, rootPrefix, "AttuneData.lua")
            ?: return AttuneZipImportResult.Error("Missing AttuneData.lua alongside Attune.toc in the selected ZIP.")
        val localePath = resolveCompanionEntry(localeCandidates, rootPrefix, "Locales/enUS.lua")
        val expectedLocalePath = localePath ?: if (rootPrefix.isEmpty()) "Locales/enUS.lua" else "$rootPrefix/Locales/enUS.lua"
        val localeListedDirectly = lowerTocFiles.any { it == ENUS_SUFFIX || it.endsWith("/$ENUS_SUFFIX") }
        val localeRegisteredViaXml = !localeListedDirectly && isLocaleRegisteredViaTocXml(
            tocFileOrder = tocMeta.fileOrder,
            rootPrefix = rootPrefix,
            xmlCandidates = xmlCandidates,
            targetLocalePath = expectedLocalePath
        )
        if (!localeListedDirectly && !localeRegisteredViaXml) {
            warnings += "Attune.toc does not list Locales/enUS.lua directly (may be loaded via XML or omitted)."
        }
        if (localePath == null) {
            warnings += "Locales/enUS.lua was not found in the ZIP; using inline or fallback text from AttuneData.lua."
        }
        val questGiversPath = resolveCompanionEntry(questGiverCandidates, rootPrefix, "AttuneQuestGivers.lua")

        val dataText = dataCandidates.getValue(dataPath)
        val localeText = localePath?.let { localeCandidates[it] }
        val questGiversText = questGiversPath?.let { questGiverCandidates[it] }

        val localeOutcome = if (localeText != null) parseEnUsLocaleWithDiagnostics(localeText) else LocaleParseResult(emptyMap())
        val localeStrings = localeOutcome.strings
        if (localePath != null) {
            when {
                localeOutcome.error != null ->
                    warnings += "Locales/enUS.lua could not be parsed cleanly (${localeOutcome.error}); using partial or fallback text from AttuneData.lua."
                localeStrings.isEmpty() ->
                    warnings += "Locales/enUS.lua was found but contained no usable localization entries; using inline or fallback text from AttuneData.lua."
            }
        }
        val questGiverHints = if (questGiversText != null) {
            parseOptionalQuestGivers(questGiversText, localeStrings)
        } else {
            emptyMap()
        }

        val chainsResult = parseAllChainsFromAttuneData(
            dataText = dataText,
            localeStrings = localeStrings,
            questGiverHints = questGiverHints,
            addonVersion = tocMeta.version
        )
        val parsedChains = when (chainsResult) {
            is ParseOutcome.Failure -> return AttuneZipImportResult.Error(chainsResult.reason)
            is ParseOutcome.Ok -> chainsResult.value
        }
        warnings += parsedChains.warnings
        val allChains = parsedChains.chains
        val primaryChain = allChains.firstOrNull { it.chainId == SUPPORTED_CHAIN_ID } ?: allChains.first()

        val contentHash = computeSha256Hex(canonicalAttuneDefinitionsString(allChains))

        return AttuneZipImportResult.Success(
            AttuneDefinitionPackage(
                addonVersion = tocMeta.version,
                interfaceVersions = tocMeta.interfaceVersions,
                author = tocMeta.author,
                sourceFileName = sourceFileName.trim(),
                importedAtMs = importedAtMs,
                contentHash = contentHash,
                chain = primaryChain,
                warnings = warnings,
                chains = allChains,
                skippedChainBreakdown = parsedChains.skippedBreakdown
            )
        )
    }

    private enum class RelevantEntry {
        TOC,
        DATA,
        LOCALE_ENUS,
        QUEST_GIVERS,
        XML
    }

    private data class LocaleParseResult(
        val strings: Map<String, String>,
        val error: String? = null
    )

    private val XML_COMMENT_REGEX = Regex("""<!--[\s\S]*?-->""")
    private val XML_SCRIPT_FILE_REGEX = Regex(
        """<Script\b[^>]*\bfile\s*=\s*["']([^"']+)["'][^>]*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )
    private val XML_INCLUDE_FILE_REGEX = Regex(
        """<Include\b[^>]*\bfile\s*=\s*["']([^"']+)["'][^>]*>""",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    /**
     * Pure-text, bounded check confirming whether a TOC-listed XML manifest registers
     * [targetLocalePath] via `<Script file="..."/>` (optionally following up to 2 levels of
     * `<Include file="..."/>`). Never invokes an XML parser, external entity, or network call.
     */
    private fun isLocaleRegisteredViaTocXml(
        tocFileOrder: List<String>,
        rootPrefix: String,
        xmlCandidates: Map<String, String>,
        targetLocalePath: String
    ): Boolean {
        val xmlByLower = xmlCandidates.entries.associate { it.key.lowercase(Locale.ROOT) to (it.key to it.value) }
        val targetLower = targetLocalePath.lowercase(Locale.ROOT)
        val visited = mutableSetOf<String>()

        fun scanXml(xmlPath: String, xmlText: String, depth: Int): Boolean {
            val lowerXml = xmlPath.lowercase(Locale.ROOT)
            if (depth > 2 || !visited.add(lowerXml)) return false
            val xmlDir = xmlPath.substringBeforeLast('/', missingDelimiterValue = "")
            val uncommented = XML_COMMENT_REGEX.replace(xmlText, "")

            for (m in XML_SCRIPT_FILE_REGEX.findAll(uncommented)) {
                val rel = sanitizeZipPath(m.groupValues[1]) ?: continue
                val resolved = sanitizeZipPath(if (xmlDir.isEmpty()) rel else "$xmlDir/$rel") ?: continue
                if (resolved.equals(targetLower, ignoreCase = true)) return true
            }
            if (depth < 2) {
                for (m in XML_INCLUDE_FILE_REGEX.findAll(uncommented)) {
                    val rel = sanitizeZipPath(m.groupValues[1]) ?: continue
                    val resolved = sanitizeZipPath(if (xmlDir.isEmpty()) rel else "$xmlDir/$rel") ?: continue
                    val next = xmlByLower[resolved.lowercase(Locale.ROOT)] ?: continue
                    if (scanXml(next.first, next.second, depth + 1)) return true
                }
            }
            return false
        }

        for (rawEntry in tocFileOrder) {
            val rel = sanitizeZipPath(rawEntry) ?: continue
            if (!rel.endsWith(".xml", ignoreCase = true)) continue
            val expectedXml = sanitizeZipPath(if (rootPrefix.isEmpty()) rel else "$rootPrefix/$rel") ?: continue
            val xml = xmlByLower[expectedXml.lowercase(Locale.ROOT)] ?: continue
            if (scanXml(xml.first, xml.second, depth = 0)) return true
        }
        return false
    }

    private fun isMacOsJunk(normalizedPath: String): Boolean =
        normalizedPath.startsWith("__MACOSX/", ignoreCase = true) ||
            normalizedPath.substringAfterLast('/').startsWith("._")

    private fun sanitizeZipPath(rawName: String): String? {
        val normalized = rawName.replace('\\', '/').trim()
        if (normalized.isEmpty()) return null
        if (normalized.startsWith("/") || normalized.contains(':')) return null
        val segments = normalized.split('/').filter { it.isNotEmpty() }
        if (segments.any { it == ".." || it == "." }) return null
        return segments.joinToString("/")
    }

    private fun selectSingleRootEntry(candidates: Map<String, String>): Pair<String, String>? {
        val filtered = candidates.entries.filterNot { (path, _) -> isMacOsJunk(path) }
        return if (filtered.size == 1) {
            filtered.first().let { it.key to it.value }
        } else {
            null
        }
    }

    private fun resolveCompanionEntry(
        candidates: Map<String, String>,
        rootPrefix: String,
        relativePath: String
    ): String? {
        val expectedPath = if (rootPrefix.isEmpty()) relativePath else "$rootPrefix/$relativePath"
        candidates.keys.firstOrNull { it.equals(expectedPath, ignoreCase = true) }?.let { return it }
        val filtered = candidates.keys.filterNot { isMacOsJunk(it) }
        return filtered.singleOrNull()
    }

    private fun readBoundedBytes(stream: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val n = stream.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun stripUtf8Bom(text: String): String =
        if (text.startsWith("\uFEFF")) text.substring(1) else text

    private fun computeSha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun stripWowColorCodes(raw: String): String =
        raw.replace(Regex("""\|c[0-9a-fA-F]{8}"""), "").replace("|r", "").trim()

    // -------------------------------------------------------------------------
    // Attune.toc parser
    // -------------------------------------------------------------------------

    private data class TocMeta(
        val title: String,
        val version: String,
        val interfaceVersions: List<String>,
        val author: String,
        val savedVariables: List<String>,
        val fileOrder: List<String>
    )

    private fun parseToc(text: String): TocMeta? {
        var title = ""
        var version = ""
        var author = ""
        val interfaces = linkedSetOf<String>()
        val savedVars = linkedSetOf<String>()
        val files = mutableListOf<String>()

        text.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            if (line.startsWith("##")) {
                val body = line.removePrefix("##").trim()
                val colonIdx = body.indexOf(':')
                if (colonIdx > 0) {
                    val key = body.substring(0, colonIdx).trim().lowercase(Locale.ROOT)
                    val value = body.substring(colonIdx + 1).trim()
                    when {
                        key == "title" -> title = stripWowColorCodes(value)
                        key == "version" -> version = value
                        key == "author" -> author = value
                        key == "interface" || key.startsWith("interface-") -> {
                            value.split(',', ';', ' ', '\t')
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }
                                .forEach { interfaces += it }
                        }
                        key == "savedvariables" -> {
                            value.split(',', ';', ' ', '\t')
                                .map { it.trim() }
                                .filter { it.isNotEmpty() }
                                .forEach { savedVars += it }
                        }
                    }
                }
            } else if (!line.startsWith("#")) {
                files += line
            }
        }

        if (!title.contains("Attune", ignoreCase = true)) return null
        if (version.isBlank()) return null

        return TocMeta(
            title = title,
            version = version,
            interfaceVersions = interfaces.toList(),
            author = author,
            savedVariables = savedVars.toList(),
            fileOrder = files
        )
    }

    // -------------------------------------------------------------------------
    // Comment-aware, pure-data Lua tokenizer & parser (no execution)
    // -------------------------------------------------------------------------

    private sealed class ParseOutcome<out T> {
        data class Ok<T>(val value: T) : ParseOutcome<T>()
        data class Failure(val reason: String) : ParseOutcome<Nothing>()
    }

    private sealed class LuaDataVal {
        data class Num(val value: Double) : LuaDataVal()
        data class Str(val value: String) : LuaDataVal()
        data class Bool(val value: Boolean) : LuaDataVal()
        data object Nil : LuaDataVal()
        data class Table(
            val arrayItems: List<LuaDataVal>,
            val mapEntries: LinkedHashMap<String, LuaDataVal>
        ) : LuaDataVal() {
            fun getCI(vararg names: String): LuaDataVal? {
                for (name in names) {
                    mapEntries[name]?.let { return it }
                }
                for (name in names) {
                    val lower = name.lowercase(Locale.ROOT)
                    mapEntries.entries.firstOrNull { it.key.lowercase(Locale.ROOT) == lower }
                        ?.let { return it.value }
                }
                return null
            }

            fun stringCI(vararg names: String): String? = when (val v = getCI(*names)) {
                is Str -> v.value.trim().takeIf { it.isNotEmpty() }
                is Num -> if (v.value % 1.0 == 0.0) v.value.toLong().toString() else v.value.toString()
                else -> null
            }

            fun intCI(vararg names: String): Int? = when (val v = getCI(*names)) {
                is Num -> if (v.value.isFinite() && v.value % 1.0 == 0.0) v.value.toInt() else null
                is Str -> v.value.trim().toIntOrNull()
                else -> null
            }

            fun boolCI(vararg names: String): Boolean? = when (val v = getCI(*names)) {
                is Bool -> v.value
                is Num -> v.value != 0.0
                else -> null
            }
        }
    }

    private enum class TokKind {
        IDENT, NUMBER, STRING,
        LBRACE, RBRACE, LBRACKET, RBRACKET, LPAREN, RPAREN,
        EQUALS, COMMA, SEMICOLON, COLON, DOT, CONCAT, MINUS, PLUS,
        EOF
    }

    private data class Tok(val kind: TokKind, val text: String, val line: Int)

    private class LuaTokenizer(private val src: String) {
        private var pos = 0
        private var line = 1
        var error: String? = null
            private set

        fun tokenize(): List<Tok> {
            val out = mutableListOf<Tok>()
            val n = src.length
            while (pos < n && error == null) {
                val c = src[pos]
                when {
                    c == '\n' -> { line++; pos++ }
                    c.isWhitespace() -> pos++
                    c == '-' && peek(1) == '-' -> skipComment()
                    c == '"' || c == '\'' -> out += readQuotedString(c)
                    c == '[' && (peek(1) == '[' || peek(1) == '=') -> {
                        val longStr = tryReadLongString()
                        if (longStr != null) {
                            out += longStr
                        } else {
                            out += Tok(TokKind.LBRACKET, "[", line)
                            pos++
                        }
                    }
                    c.isDigit() || (c == '.' && peek(1)?.isDigit() == true) -> out += readNumber()
                    c.isLetter() || c == '_' -> out += readIdent()
                    c == '{' -> { out += Tok(TokKind.LBRACE, "{", line); pos++ }
                    c == '}' -> { out += Tok(TokKind.RBRACE, "}", line); pos++ }
                    c == '[' -> { out += Tok(TokKind.LBRACKET, "[", line); pos++ }
                    c == ']' -> { out += Tok(TokKind.RBRACKET, "]", line); pos++ }
                    c == '(' -> { out += Tok(TokKind.LPAREN, "(", line); pos++ }
                    c == ')' -> { out += Tok(TokKind.RPAREN, ")", line); pos++ }
                    c == '=' -> { out += Tok(TokKind.EQUALS, "=", line); pos++ }
                    c == ',' -> { out += Tok(TokKind.COMMA, ",", line); pos++ }
                    c == ';' -> { out += Tok(TokKind.SEMICOLON, ";", line); pos++ }
                    c == ':' -> { out += Tok(TokKind.COLON, ":", line); pos++ }
                    c == '.' && peek(1) == '.' -> { out += Tok(TokKind.CONCAT, "..", line); pos += 2 }
                    c == '.' -> { out += Tok(TokKind.DOT, ".", line); pos++ }
                    c == '-' -> { out += Tok(TokKind.MINUS, "-", line); pos++ }
                    c == '+' -> { out += Tok(TokKind.PLUS, "+", line); pos++ }
                    else -> {
                        out += Tok(TokKind.IDENT, c.toString(), line)
                        pos++
                    }
                }
            }
            out += Tok(TokKind.EOF, "", line)
            return out
        }

        private fun peek(offset: Int): Char? = src.getOrNull(pos + offset)

        private fun skipComment() {
            pos += 2
            if (pos < src.length && src[pos] == '[') {
                val eqCount = countLongBracketEquals(pos)
                if (eqCount >= 0) {
                    pos += eqCount + 2
                    val closeSeq = "]" + "=".repeat(eqCount) + "]"
                    val closeIdx = src.indexOf(closeSeq, pos)
                    if (closeIdx >= 0) {
                        for (k in pos until closeIdx) {
                            if (src[k] == '\n') line++
                        }
                        pos = closeIdx + closeSeq.length
                        return
                    } else {
                        pos = src.length
                        return
                    }
                }
            }
            while (pos < src.length && src[pos] != '\n') pos++
        }

        private fun countLongBracketEquals(start: Int): Int {
            if (src.getOrNull(start) != '[') return -1
            var i = start + 1
            var count = 0
            while (i < src.length && src[i] == '=') {
                count++
                i++
            }
            return if (src.getOrNull(i) == '[') count else -1
        }

        private fun tryReadLongString(): Tok? {
            val startLine = line
            val eqCount = countLongBracketEquals(pos)
            if (eqCount < 0) return null
            pos += eqCount + 2
            if (src.getOrNull(pos) == '\r') pos++
            if (src.getOrNull(pos) == '\n') {
                line++
                pos++
            }
            val closeSeq = "]" + "=".repeat(eqCount) + "]"
            val closeIdx = src.indexOf(closeSeq, pos)
            if (closeIdx < 0) {
                error = "Unterminated long string literal starting at line $startLine."
                pos = src.length
                return Tok(TokKind.STRING, "", startLine)
            }
            val content = src.substring(pos, closeIdx)
            for (ch in content) if (ch == '\n') line++
            pos = closeIdx + closeSeq.length
            return Tok(TokKind.STRING, content, startLine)
        }

        private fun readQuotedString(quote: Char): Tok {
            val startLine = line
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val c = src[pos++]
                if (c == quote) return Tok(TokKind.STRING, sb.toString(), startLine)
                if (c == '\n') {
                    line++
                    sb.append(c)
                } else if (c == '\\' && pos < src.length) {
                    val esc = src[pos++]
                    when (esc) {
                        'n' -> sb.append('\n')
                        't' -> sb.append('\t')
                        'r' -> sb.append('\r')
                        '\\' -> sb.append('\\')
                        '"' -> sb.append('"')
                        '\'' -> sb.append('\'')
                        in '0'..'9' -> {
                            var num = esc - '0'
                            var digits = 1
                            while (digits < 3 && pos < src.length && src[pos] in '0'..'9') {
                                num = num * 10 + (src[pos++] - '0')
                                digits++
                            }
                            sb.append(num.toChar())
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(c)
                }
            }
            error = "Unterminated string literal starting at line $startLine."
            return Tok(TokKind.STRING, sb.toString(), startLine)
        }

        private fun readNumber(): Tok {
            val startLine = line
            val start = pos
            if (src[pos] == '0' && (peek(1) == 'x' || peek(1) == 'X')) {
                pos += 2
                while (pos < src.length && src[pos] in "0123456789abcdefABCDEF") pos++
                return Tok(TokKind.NUMBER, src.substring(start, pos), startLine)
            }
            while (pos < src.length && (src[pos].isDigit() || src[pos] == '.')) pos++
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            return Tok(TokKind.NUMBER, src.substring(start, pos), startLine)
        }

        private fun readIdent(): Tok {
            val startLine = line
            val start = pos
            while (pos < src.length && (src[pos].isLetterOrDigit() || src[pos] == '_')) pos++
            return Tok(TokKind.IDENT, src.substring(start, pos), startLine)
        }
    }

    private class LuaSubsetParser(
        private val tokens: List<Tok>,
        private val localeStrings: Map<String, String> = emptyMap(),
        private val stringConsts: Map<String, String> = emptyMap(),
        private val numberConsts: Map<String, Double> = emptyMap(),
        private val allowLocaleLookup: Boolean = true
    ) {
        var index = 0

        fun peek(offset: Int = 0): Tok = tokens.getOrElse(index + offset) { tokens.last() }

        fun next(): Tok {
            val t = peek()
            if (index < tokens.lastIndex) index++
            return t
        }

        fun parseValue(depth: Int = 0): ParseOutcome<LuaDataVal> {
            if (depth > 24) return ParseOutcome.Failure("Lua table nesting exceeds safe depth limit.")
            val t = peek()
            return when (t.kind) {
                TokKind.LBRACE -> parseTable(depth + 1)
                TokKind.STRING -> parseStringOrConcat(depth)
                TokKind.NUMBER, TokKind.MINUS, TokKind.PLUS -> parseNumberExpr()
                TokKind.IDENT -> when (t.text) {
                    "true" -> { next(); ParseOutcome.Ok(LuaDataVal.Bool(true)) }
                    "false" -> { next(); ParseOutcome.Ok(LuaDataVal.Bool(false)) }
                    "nil" -> { next(); ParseOutcome.Ok(LuaDataVal.Nil) }
                    "function" -> ParseOutcome.Failure("Unsupported Lua function expression inside Attune data at line ${t.line}.")
                    else -> {
                        if (isLocaleTableLookupAt(0) || t.text in stringConsts) {
                            parseStringOrConcat(depth)
                        } else if (t.text in numberConsts && peek(1).kind != TokKind.LBRACKET && peek(1).kind != TokKind.DOT) {
                            next()
                            if (peek().kind == TokKind.LPAREN || peek().kind == TokKind.COLON) {
                                ParseOutcome.Failure("Unsupported function call '${t.text}(...)' at line ${t.line}.")
                            } else {
                                ParseOutcome.Ok(LuaDataVal.Num(numberConsts.getValue(t.text)))
                            }
                        } else if (peek(1).kind == TokKind.LPAREN || peek(1).kind == TokKind.COLON) {
                            ParseOutcome.Failure("Unsupported Lua call expression '${t.text}' at line ${t.line}.")
                        } else if (peek(1).kind == TokKind.LBRACKET || peek(1).kind == TokKind.DOT) {
                            // Pure-data member / bracket-indexed lookup (e.g. ns.L["key"], Attune_GROUPS[1], L[KEY])
                            // optionally followed by `..` concatenation or `or` fallback.
                            parseStringOrConcat(depth)
                        } else {
                            // Bare identifier value (e.g. enum-like constant such as `Both` or `Alliance`)
                            next()
                            ParseOutcome.Ok(LuaDataVal.Str(t.text))
                        }
                    }
                }
                else -> ParseOutcome.Failure("Unexpected token '${t.text}' at line ${t.line}.")
            }
        }

        private fun isLocaleTableLookupAt(offset: Int): Boolean {
            if (!allowLocaleLookup) return false
            val t0 = peek(offset)
            if (t0.kind != TokKind.IDENT || !isLocaleVarName(t0.text)) return false
            val t1 = peek(offset + 1)
            return (t1.kind == TokKind.LBRACKET &&
                (peek(offset + 2).kind == TokKind.STRING || peek(offset + 2).kind == TokKind.NUMBER) &&
                peek(offset + 3).kind == TokKind.RBRACKET) ||
                (t1.kind == TokKind.DOT && peek(offset + 2).kind == TokKind.IDENT)
        }

        private fun consumeLocaleLookupWithFound(): Pair<String, Boolean> {
            next() // Lang / L
            val key = if (peek().kind == TokKind.LBRACKET) {
                next() // '['
                val k = next().text
                if (peek().kind == TokKind.RBRACKET) next()
                k
            } else {
                next() // '.'
                next().text
            }
            val resolved = localeStrings[key]
            return if (resolved != null) resolved to true else key to false
        }

        private fun parseMemberOrIndexRef(depth: Int): ParseOutcome<Pair<String, Boolean>> {
            if (depth > 24) return ParseOutcome.Failure("Lua expression nesting exceeds safe depth limit.")
            val baseTok = next()
            if (baseTok.kind != TokKind.IDENT) {
                return ParseOutcome.Failure("Expected identifier at line ${baseTok.line}, found '${baseTok.text}'.")
            }
            if (peek().kind == TokKind.LPAREN || peek().kind == TokKind.COLON) {
                return ParseOutcome.Failure("Unsupported Lua call expression '${baseTok.text}' at line ${baseTok.line}.")
            }

            var currentPath = baseTok.text
            var lastSegmentName = baseTok.text
            var lastResolvedValue: String? = null
            var unresolvedLocale = false

            while (peek().kind == TokKind.DOT || peek().kind == TokKind.LBRACKET) {
                if (peek().kind == TokKind.DOT) {
                    next() // '.'
                    val fieldTok = peek()
                    if (fieldTok.kind != TokKind.IDENT) {
                        return ParseOutcome.Failure("Expected field name after '.' at line ${fieldTok.line}, found '${fieldTok.text}'.")
                    }
                    next()
                    if (peek().kind == TokKind.LPAREN || peek().kind == TokKind.COLON) {
                        return ParseOutcome.Failure("Unsupported Lua call expression '$currentPath.${fieldTok.text}' at line ${fieldTok.line}.")
                    }
                    if (allowLocaleLookup && isLocaleVarName(lastSegmentName)) {
                        val resolved = localeStrings[fieldTok.text]
                        if (resolved != null) {
                            lastResolvedValue = resolved
                            unresolvedLocale = false
                        } else {
                            lastResolvedValue = fieldTok.text
                            unresolvedLocale = true
                        }
                    } else {
                        lastResolvedValue = null
                        unresolvedLocale = false
                    }
                    currentPath = "$currentPath.${fieldTok.text}"
                    lastSegmentName = fieldTok.text
                } else {
                    val bracketTok = next() // '['
                    val keyResult = parseBracketIndexExpr(depth + 1)
                    val keyStr = when (keyResult) {
                        is ParseOutcome.Failure -> return keyResult
                        is ParseOutcome.Ok -> keyResult.value
                    }
                    if (peek().kind != TokKind.RBRACKET) {
                        return ParseOutcome.Failure("Expected ']' after index '$keyStr' at line ${bracketTok.line}.")
                    }
                    next() // ']'
                    if (peek().kind == TokKind.LPAREN || peek().kind == TokKind.COLON) {
                        return ParseOutcome.Failure("Unsupported Lua call expression '$currentPath[$keyStr]' at line ${bracketTok.line}.")
                    }
                    if (allowLocaleLookup && isLocaleVarName(lastSegmentName)) {
                        val resolved = localeStrings[keyStr]
                        if (resolved != null) {
                            lastResolvedValue = resolved
                            unresolvedLocale = false
                        } else {
                            lastResolvedValue = keyStr
                            unresolvedLocale = true
                        }
                    } else {
                        lastResolvedValue = null
                        unresolvedLocale = false
                    }
                    currentPath = "$currentPath[$keyStr]"
                    lastSegmentName = keyStr
                }
            }

            if (lastResolvedValue != null) {
                return ParseOutcome.Ok(lastResolvedValue to !unresolvedLocale)
            }
            return ParseOutcome.Ok(currentPath to true)
        }

        private fun parseBracketIndexExpr(depth: Int): ParseOutcome<String> {
            if (depth > 24) return ParseOutcome.Failure("Lua table key nesting exceeds safe depth limit.")
            val t = peek()
            return when (t.kind) {
                TokKind.STRING -> {
                    when (val s = parseStringOrConcat(depth)) {
                        is ParseOutcome.Failure -> s
                        is ParseOutcome.Ok -> ParseOutcome.Ok((s.value as LuaDataVal.Str).value)
                    }
                }
                TokKind.NUMBER, TokKind.MINUS, TokKind.PLUS -> {
                    var sign = ""
                    while (peek().kind == TokKind.MINUS || peek().kind == TokKind.PLUS) {
                        if (next().kind == TokKind.MINUS) {
                            sign = if (sign == "-") "" else "-"
                        }
                    }
                    val numTok = peek()
                    if (numTok.kind != TokKind.NUMBER) {
                        return ParseOutcome.Failure("Expected numeric table key at line ${numTok.line}, found '${numTok.text}'.")
                    }
                    next()
                    ParseOutcome.Ok(sign + numTok.text)
                }
                TokKind.IDENT -> when (t.text) {
                    "true", "false" -> {
                        next()
                        ParseOutcome.Ok(t.text)
                    }
                    "function", "nil" -> ParseOutcome.Failure("Unsupported table key '${t.text}' at line ${t.line}.")
                    else -> {
                        when {
                            isLocaleTableLookupAt(0) &&
                                peek(if (peek(1).kind == TokKind.DOT) 3 else 4).let {
                                    it.kind != TokKind.DOT && it.kind != TokKind.LBRACKET
                                } -> {
                                val (resolved, _) = consumeLocaleLookupWithFound()
                                ParseOutcome.Ok(resolved)
                            }
                            t.text in stringConsts && peek(1).kind != TokKind.DOT && peek(1).kind != TokKind.LBRACKET -> {
                                next()
                                ParseOutcome.Ok(stringConsts.getValue(t.text))
                            }
                            t.text in numberConsts && peek(1).kind != TokKind.DOT && peek(1).kind != TokKind.LBRACKET -> {
                                next()
                                val d = numberConsts.getValue(t.text)
                                val formatted = if (d % 1.0 == 0.0) d.toLong().toString() else d.toString()
                                ParseOutcome.Ok(formatted)
                            }
                            peek(1).kind == TokKind.DOT || peek(1).kind == TokKind.LBRACKET -> {
                                when (val ref = parseMemberOrIndexRef(depth + 1)) {
                                    is ParseOutcome.Failure -> ref
                                    is ParseOutcome.Ok -> ParseOutcome.Ok(ref.value.first)
                                }
                            }
                            peek(1).kind == TokKind.LPAREN || peek(1).kind == TokKind.COLON -> {
                                ParseOutcome.Failure("Unsupported Lua call expression '${t.text}' in table key at line ${t.line}.")
                            }
                            else -> {
                                next()
                                ParseOutcome.Ok(t.text)
                            }
                        }
                    }
                }
                else -> ParseOutcome.Failure("Unsupported table key '${t.text}' at line ${t.line}.")
            }
        }

        private fun parseStringOrConcat(depth: Int = 0): ParseOutcome<LuaDataVal> {
            val sb = StringBuilder()
            var unresolvedSingleLocale = false
            var partCount = 0
            while (true) {
                val t = peek()
                when {
                    t.kind == TokKind.STRING -> {
                        next()
                        sb.append(t.text)
                        partCount++
                    }
                    t.kind == TokKind.IDENT && t.text in stringConsts && peek(1).kind != TokKind.DOT && peek(1).kind != TokKind.LBRACKET -> {
                        next()
                        sb.append(stringConsts.getValue(t.text))
                        partCount++
                    }
                    t.kind == TokKind.IDENT && (peek(1).kind == TokKind.DOT || peek(1).kind == TokKind.LBRACKET) -> {
                        when (val ref = parseMemberOrIndexRef(depth + 1)) {
                            is ParseOutcome.Failure -> return ref
                            is ParseOutcome.Ok -> {
                                val (resolved, found) = ref.value
                                sb.append(resolved)
                                partCount++
                                if (partCount == 1 && !found) unresolvedSingleLocale = true
                            }
                        }
                    }
                    t.kind == TokKind.NUMBER -> {
                        next()
                        sb.append(t.text)
                        partCount++
                    }
                    else -> return ParseOutcome.Failure("Expected string expression at line ${t.line}, found '${t.text}'.")
                }
                if (peek().kind == TokKind.CONCAT) {
                    unresolvedSingleLocale = false
                    next()
                } else {
                    break
                }
            }
            var result = sb.toString()
            // Support pure-data Lua fallback idioms such as `Lang["C_120"] or "Blackrock Depths Key"`
            while (peek().kind == TokKind.IDENT && peek().text == "or") {
                next() // consume 'or'
                val fallback = when (val fb = parseStringOrConcat(depth + 1)) {
                    is ParseOutcome.Failure -> return fb
                    is ParseOutcome.Ok -> (fb.value as LuaDataVal.Str).value
                }
                if (unresolvedSingleLocale || result.isBlank()) {
                    result = fallback
                    unresolvedSingleLocale = false
                }
            }
            return ParseOutcome.Ok(LuaDataVal.Str(result))
        }

        private fun parseNumberExpr(): ParseOutcome<LuaDataVal> {
            var sign = 1.0
            while (peek().kind == TokKind.MINUS || peek().kind == TokKind.PLUS) {
                if (next().kind == TokKind.MINUS) sign = -sign
            }
            val numTok = peek()
            if (numTok.kind != TokKind.NUMBER) {
                return ParseOutcome.Failure("Expected number at line ${numTok.line}, found '${numTok.text}'.")
            }
            next()
            val parsed = if (numTok.text.startsWith("0x", ignoreCase = true)) {
                numTok.text.substring(2).toLongOrNull(16)?.toDouble()
            } else {
                numTok.text.toDoubleOrNull()
            } ?: return ParseOutcome.Failure("Invalid number '${numTok.text}' at line ${numTok.line}.")
            return ParseOutcome.Ok(LuaDataVal.Num(sign * parsed))
        }

        private fun parseTable(depth: Int): ParseOutcome<LuaDataVal> {
            if (next().kind != TokKind.LBRACE) {
                return ParseOutcome.Failure("Expected '{' at line ${peek().line}.")
            }
            val arrayItems = mutableListOf<LuaDataVal>()
            val mapEntries = linkedMapOf<String, LuaDataVal>()

            while (peek().kind != TokKind.RBRACE && peek().kind != TokKind.EOF) {
                val t = peek()
                if (t.kind == TokKind.LBRACKET) {
                    val bracketLine = next().line
                    val key = when (val k = parseBracketIndexExpr(depth + 1)) {
                        is ParseOutcome.Failure -> return k
                        is ParseOutcome.Ok -> k.value
                    }
                    if (next().kind != TokKind.RBRACKET) {
                        return ParseOutcome.Failure("Expected ']' after table key '$key' at line $bracketLine.")
                    }
                    if (next().kind != TokKind.EQUALS) {
                        return ParseOutcome.Failure("Expected '=' after table key '$key' at line $bracketLine.")
                    }
                    val value = when (val v = parseValue(depth)) {
                        is ParseOutcome.Failure -> return v
                        is ParseOutcome.Ok -> v.value
                    }
                    mapEntries[key] = value
                } else if (t.kind == TokKind.IDENT && peek(1).kind == TokKind.EQUALS) {
                    val key = next().text
                    next() // '='
                    val value = when (val v = parseValue(depth)) {
                        is ParseOutcome.Failure -> return v
                        is ParseOutcome.Ok -> v.value
                    }
                    mapEntries[key] = value
                } else {
                    val value = when (val v = parseValue(depth)) {
                        is ParseOutcome.Failure -> return v
                        is ParseOutcome.Ok -> v.value
                    }
                    arrayItems += value
                }

                if (peek().kind == TokKind.COMMA || peek().kind == TokKind.SEMICOLON) {
                    next()
                } else if (peek().kind != TokKind.RBRACE) {
                    return ParseOutcome.Failure("Expected ',' or '}' in Lua table at line ${peek().line}, found '${peek().text}'.")
                }
            }

            if (next().kind != TokKind.RBRACE) {
                return ParseOutcome.Failure("Unclosed Lua table near line ${peek().line}.")
            }
            return ParseOutcome.Ok(LuaDataVal.Table(arrayItems, mapEntries))
        }
    }

    // -------------------------------------------------------------------------
    // Locales/enUS.lua & optional AttuneQuestGivers.lua parsers
    // -------------------------------------------------------------------------

    private fun isLocaleVarName(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return name == "Lang" ||
            name == "L" ||
            lower == "attunelang" ||
            lower == "attune_lang" ||
            lower == "attune_l" ||
            lower == "locale" ||
            lower == "locales"
    }

    private fun parseEnUsLocaleWithDiagnostics(localeText: String): LocaleParseResult {
        val tokenizer = LuaTokenizer(localeText)
        val tokens = tokenizer.tokenize()
        val result = linkedMapOf<String, String>()
        var i = 0
        while (i < tokens.size - 4) {
            val t0 = tokens[i]
            if (t0.kind == TokKind.IDENT) {
                if (tokens[i + 1].kind == TokKind.LBRACKET &&
                    (tokens[i + 2].kind == TokKind.STRING || tokens[i + 2].kind == TokKind.NUMBER) &&
                    tokens[i + 3].kind == TokKind.RBRACKET &&
                    tokens[i + 4].kind == TokKind.EQUALS
                ) {
                    val key = tokens[i + 2].text
                    val p = LuaSubsetParser(tokens, localeStrings = result, allowLocaleLookup = true)
                    p.index = i + 5
                    val parsed = p.parseValue()
                    if (parsed is ParseOutcome.Ok) {
                        when (val v = parsed.value) {
                            is LuaDataVal.Str -> {
                                result[key] = v.value
                                i = p.index
                                continue
                            }
                            is LuaDataVal.Bool -> if (v.value) {
                                result[key] = key
                                i = p.index
                                continue
                            }
                            else -> Unit
                        }
                    }
                } else if (tokens[i + 1].kind == TokKind.DOT &&
                    tokens[i + 2].kind == TokKind.IDENT &&
                    tokens[i + 3].kind == TokKind.EQUALS &&
                    isLocaleVarName(t0.text)
                ) {
                    val key = tokens[i + 2].text
                    val p = LuaSubsetParser(tokens, localeStrings = result, allowLocaleLookup = true)
                    p.index = i + 4
                    val parsed = p.parseValue()
                    if (parsed is ParseOutcome.Ok) {
                        when (val v = parsed.value) {
                            is LuaDataVal.Str -> {
                                result[key] = v.value
                                i = p.index
                                continue
                            }
                            is LuaDataVal.Bool -> if (v.value) {
                                result[key] = key
                                i = p.index
                                continue
                            }
                            else -> Unit
                        }
                    }
                }
            }
            i++
        }
        return LocaleParseResult(strings = result, error = tokenizer.error)
    }

    private fun parseOptionalQuestGivers(
        text: String,
        localeStrings: Map<String, String>
    ): Map<Int, String> {
        val tokens = LuaTokenizer(text).tokenize()
        val hints = linkedMapOf<Int, String>()
        var i = 0
        while (i < tokens.size - 2) {
            if (tokens[i].kind == TokKind.EQUALS && tokens[i + 1].kind == TokKind.LBRACE) {
                val p = LuaSubsetParser(tokens, localeStrings = localeStrings)
                p.index = i + 1
                val parsed = p.parseValue()
                if (parsed is ParseOutcome.Ok && parsed.value is LuaDataVal.Table) {
                    collectQuestGiverHints(parsed.value, hints)
                    i = p.index
                    continue
                }
            }
            i++
        }
        return hints
    }

    private fun collectQuestGiverHints(table: LuaDataVal.Table, out: MutableMap<Int, String>) {
        table.mapEntries.forEach { (k, v) ->
            val qid = k.toIntOrNull()
            if (qid != null && v is LuaDataVal.Table) {
                val npc = v.stringCI("NAME", "NPC", "GIVER")
                val zone = v.stringCI("ZONE", "LOCATION")
                val combined = listOfNotNull(npc, zone).joinToString(" · ")
                if (combined.isNotBlank()) out.putIfAbsent(qid, combined)
            }
        }
        table.arrayItems.forEach { item ->
            val tbl = item as? LuaDataVal.Table ?: return@forEach
            val qid = tbl.intCI("QUEST", "QUEST_ID", "ID") ?: return@forEach
            val npc = tbl.stringCI("NAME", "NPC", "GIVER")
            val zone = tbl.stringCI("ZONE", "LOCATION")
            val combined = listOfNotNull(npc, zone).joinToString(" · ")
            if (combined.isNotBlank()) out.putIfAbsent(qid, combined)
        }
    }

    // -------------------------------------------------------------------------
    // AttuneData.lua extraction & strict validation for all supported chains
    // -------------------------------------------------------------------------

    private data class LookupTables(
        val quests: MutableMap<Int, String> = linkedMapOf(),
        val npcs: MutableMap<Int, String> = linkedMapOf(),
        val objects: MutableMap<Int, String> = linkedMapOf(),
        val items: MutableMap<Int, String> = linkedMapOf(),
        val zones: MutableMap<Int, String> = linkedMapOf(),
        val factions: MutableMap<Int, String> = linkedMapOf()
    )

    private data class ParsedChainsBundle(
        val chains: List<AttuneChainDefinition>,
        val warnings: List<String>,
        val skippedBreakdown: List<AttuneSkipReasonBucket> = emptyList()
    )

    private fun parseAllChainsFromAttuneData(
        dataText: String,
        localeStrings: Map<String, String>,
        questGiverHints: Map<Int, String>,
        addonVersion: String
    ): ParseOutcome<ParsedChainsBundle> {
        val tokenizer = LuaTokenizer(dataText)
        val tokens = tokenizer.tokenize()
        tokenizer.error?.let { return ParseOutcome.Failure("Could not parse AttuneData.lua: $it") }

        // Pass 1: collect simple top-level local string/number constants
        val stringConsts = linkedMapOf<String, String>()
        val numberConsts = linkedMapOf<String, Double>()
        var ci = 0
        while (ci < tokens.size - 3) {
            if (tokens[ci].kind == TokKind.IDENT && tokens[ci].text == "local" &&
                tokens[ci + 1].kind == TokKind.IDENT &&
                tokens[ci + 2].kind == TokKind.EQUALS
            ) {
                val constName = tokens[ci + 1].text
                if (tokens[ci + 3].kind == TokKind.STRING) {
                    val p = LuaSubsetParser(tokens, localeStrings, stringConsts, numberConsts)
                    p.index = ci + 3
                    val parsed = p.parseValue()
                    if (parsed is ParseOutcome.Ok && parsed.value is LuaDataVal.Str) {
                        stringConsts[constName] = parsed.value.value
                    }
                } else if (tokens[ci + 3].kind == TokKind.NUMBER) {
                    tokens[ci + 3].text.toDoubleOrNull()?.let { numberConsts[constName] = it }
                }
            }
            ci++
        }

        // Pass 2: locate Attune data tables (supports both nested `Attune_Data = { attunes=..., steps=... }`
        // and split `Attune_Data.attunes = {...}` / `Attune_Data.steps = {...}`).
        var attunesTable: LuaDataVal.Table? = null
        var stepsTable: LuaDataVal.Table? = null
        val lookups = LookupTables()
        var parseFailureReason: String? = null

        var i = 0
        while (i < tokens.size - 2) {
            val tok = tokens[i]
            // Pattern A: `<root>.<field> = { ... }` or `<root>["<field>"] = { ... }`
            if (tok.kind == TokKind.IDENT && tokens[i + 1].kind == TokKind.DOT &&
                i + 4 < tokens.size &&
                tokens[i + 2].kind == TokKind.IDENT &&
                tokens[i + 3].kind == TokKind.EQUALS &&
                tokens[i + 4].kind == TokKind.LBRACE
            ) {
                val field = tokens[i + 2].text.lowercase(Locale.ROOT)
                if (field in setOf("attunes", "chains", "steps", "quests", "npcs", "objects", "clicks", "items", "zones", "factions", "reputations", "reps")) {
                    val p = LuaSubsetParser(tokens, localeStrings, stringConsts, numberConsts)
                    p.index = i + 4
                    when (val res = p.parseValue()) {
                        is ParseOutcome.Failure -> {
                            if (field == "attunes" || field == "chains" || field == "steps") {
                                parseFailureReason = "Could not parse AttuneData.lua ($field): ${res.reason}"
                                break
                            }
                        }
                        is ParseOutcome.Ok -> {
                            val tbl = res.value as? LuaDataVal.Table
                            if (tbl != null) {
                                when (field) {
                                    "attunes", "chains" -> attunesTable = tbl
                                    "steps" -> stepsTable = tbl
                                    "quests" -> collectIdNameMap(tbl, lookups.quests)
                                    "npcs" -> collectIdNameMap(tbl, lookups.npcs)
                                    "objects", "clicks" -> collectIdNameMap(tbl, lookups.objects)
                                    "items" -> collectIdNameMap(tbl, lookups.items)
                                    "zones" -> collectIdNameMap(tbl, lookups.zones)
                                    "factions", "reputations", "reps" -> collectIdNameMap(tbl, lookups.factions)
                                }
                            }
                            i = p.index
                            continue
                        }
                    }
                }
            } else if (tok.kind == TokKind.IDENT && tokens[i + 1].kind == TokKind.LBRACKET &&
                i + 5 < tokens.size &&
                tokens[i + 2].kind == TokKind.STRING &&
                tokens[i + 3].kind == TokKind.RBRACKET &&
                tokens[i + 4].kind == TokKind.EQUALS &&
                tokens[i + 5].kind == TokKind.LBRACE
            ) {
                val field = tokens[i + 2].text.lowercase(Locale.ROOT)
                if (field in setOf("attunes", "chains", "steps", "quests", "npcs", "objects", "clicks", "items", "zones", "factions", "reputations", "reps")) {
                    val p = LuaSubsetParser(tokens, localeStrings, stringConsts, numberConsts)
                    p.index = i + 5
                    when (val res = p.parseValue()) {
                        is ParseOutcome.Failure -> {
                            if (field == "attunes" || field == "chains" || field == "steps") {
                                parseFailureReason = "Could not parse AttuneData.lua ($field): ${res.reason}"
                                break
                            }
                        }
                        is ParseOutcome.Ok -> {
                            val tbl = res.value as? LuaDataVal.Table
                            if (tbl != null) {
                                when (field) {
                                    "attunes", "chains" -> attunesTable = tbl
                                    "steps" -> stepsTable = tbl
                                    "quests" -> collectIdNameMap(tbl, lookups.quests)
                                    "npcs" -> collectIdNameMap(tbl, lookups.npcs)
                                    "objects", "clicks" -> collectIdNameMap(tbl, lookups.objects)
                                    "items" -> collectIdNameMap(tbl, lookups.items)
                                    "zones" -> collectIdNameMap(tbl, lookups.zones)
                                    "factions", "reputations", "reps" -> collectIdNameMap(tbl, lookups.factions)
                                }
                            }
                            i = p.index
                            continue
                        }
                    }
                }
            } else if (tok.kind == TokKind.IDENT &&
                tok.text.lowercase(Locale.ROOT) in setOf("attune_data", "attunedata", "attunes", "steps") &&
                tokens[i + 1].kind == TokKind.EQUALS &&
                tokens[i + 2].kind == TokKind.LBRACE
            ) {
                val varName = tok.text.lowercase(Locale.ROOT)
                val p = LuaSubsetParser(tokens, localeStrings, stringConsts, numberConsts)
                p.index = i + 2
                when (val res = p.parseValue()) {
                    is ParseOutcome.Failure -> {
                        parseFailureReason = "Could not parse AttuneData.lua (${tok.text}): ${res.reason}"
                        break
                    }
                    is ParseOutcome.Ok -> {
                        val tbl = res.value as? LuaDataVal.Table
                        if (tbl != null) {
                            when (varName) {
                                "attunes" -> attunesTable = tbl
                                "steps" -> stepsTable = tbl
                                else -> {
                                    (tbl.getCI("attunes", "chains") as? LuaDataVal.Table)?.let { attunesTable = it }
                                    (tbl.getCI("steps") as? LuaDataVal.Table)?.let { stepsTable = it }
                                    (tbl.getCI("quests") as? LuaDataVal.Table)?.let { collectIdNameMap(it, lookups.quests) }
                                    (tbl.getCI("npcs") as? LuaDataVal.Table)?.let { collectIdNameMap(it, lookups.npcs) }
                                    (tbl.getCI("objects", "clicks") as? LuaDataVal.Table)?.let { collectIdNameMap(it, lookups.objects) }
                                    (tbl.getCI("items") as? LuaDataVal.Table)?.let { collectIdNameMap(it, lookups.items) }
                                    (tbl.getCI("zones") as? LuaDataVal.Table)?.let { collectIdNameMap(it, lookups.zones) }
                                    (tbl.getCI("factions", "reputations", "reps") as? LuaDataVal.Table)?.let {
                                        collectIdNameMap(it, lookups.factions)
                                    }
                                }
                            }
                        }
                        i = p.index
                        continue
                    }
                }
            }
            i++
        }

        if (parseFailureReason != null) {
            return ParseOutcome.Failure(parseFailureReason)
        }
        val rawAttunes = attunesTable
            ?: return ParseOutcome.Failure(
                "AttuneData.lua does not contain a supported attunes definition table. Retain your current working definitions."
            )

        val chainCandidates = extractAllChainEntries(rawAttunes)
        if (chainCandidates.isEmpty()) {
            return ParseOutcome.Failure(
                "AttuneData.lua does not contain any enabled attunement chains. Retain your current working definitions."
            )
        }

        val validChains = mutableListOf<AttuneChainDefinition>()
        val skippedEntries = mutableListOf<SkippedChainEntry>()

        for ((chainId, chainEntry) in chainCandidates) {
            if (chainEntry.boolCI("DISABLED") == true || chainEntry.boolCI("ENABLED") == false) {
                continue
            }
            when (
                val parsed = parseSingleChain(
                    chainId = chainId,
                    chainEntry = chainEntry,
                    stepsTable = stepsTable,
                    lookups = lookups,
                    localeStrings = localeStrings,
                    questGiverHints = questGiverHints,
                    addonVersion = addonVersion
                )
            ) {
                is ParseOutcome.Ok -> validChains += parsed.value
                is ParseOutcome.Failure -> {
                    val hintName = chainEntry.stringCI("NAME", "TITLE", "LABEL")
                        ?.let { stripWowColorCodes(resolveLocaleKeyIfPresent(it, localeStrings)) }
                        ?: localeStrings["C_$chainId"]?.let { stripWowColorCodes(it) }
                        ?: "Chain $chainId"
                    skippedEntries += SkippedChainEntry(
                        chainId = chainId,
                        chainLabel = hintName,
                        category = categorizeSkipReason(parsed.reason),
                        reason = parsed.reason
                    )
                }
            }
        }

        if (validChains.isEmpty()) {
            val firstError = skippedEntries.firstOrNull()?.reason
                ?: "AttuneData.lua does not contain any supported attunement chains."
            return ParseOutcome.Failure(firstError)
        }

        val skippedBreakdown = skippedEntries
            .groupBy { it.category }
            .map { (category, entries) ->
                AttuneSkipReasonBucket(
                    reasonLabel = category,
                    count = entries.size,
                    sampleChains = entries.map { it.chainLabel }.distinct().take(4)
                )
            }
            .sortedWith(compareByDescending<AttuneSkipReasonBucket> { it.count }.thenBy { it.reasonLabel })

        val parseWarnings = mutableListOf<String>()
        if (skippedEntries.isNotEmpty()) {
            val topSummary = skippedBreakdown.take(3).joinToString(" · ") { "${it.reasonLabel}: ${it.count}" }
            val extraBuckets = if (skippedBreakdown.size > 3) " · +${skippedBreakdown.size - 3} more" else ""
            parseWarnings += "Skipped ${skippedEntries.size} unsupported chain${if (skippedEntries.size == 1) "" else "s"} from AttuneData.lua ($topSummary$extraBuckets)."
        }
        return ParseOutcome.Ok(
            ParsedChainsBundle(
                chains = validChains,
                warnings = parseWarnings,
                skippedBreakdown = skippedBreakdown
            )
        )
    }

    private data class SkippedChainEntry(
        val chainId: String,
        val chainLabel: String,
        val category: String,
        val reason: String
    )

    private fun categorizeSkipReason(reason: String): String {
        val kindMatch = Regex("""Unsupported step kind '([^']+)'""", RegexOption.IGNORE_CASE).find(reason)
        if (kindMatch != null) {
            return "Unsupported step kind '${kindMatch.groupValues[1]}'"
        }
        val gateMatch = Regex("""Unsupported gating field '([^']+)'""", RegexOption.IGNORE_CASE).find(reason)
        if (gateMatch != null) {
            val field = gateMatch.groupValues[1].uppercase(Locale.ROOT)
            return when (field) {
                "REPUTATION", "REP", "FACTION_STANDING", "STANDING" -> "Reputation gating"
                "PROFESSION", "SKILL" -> "Profession/skill gating"
                "ACHIEVEMENT" -> "Achievement gating"
                else -> "Unsupported gating field '${gateMatch.groupValues[1]}'"
            }
        }
        return when {
            reason.contains("mixed prerequisite", ignoreCase = true) ||
                reason.contains("unsupported OR prerequisite", ignoreCase = true) ||
                reason.contains("unsupported prerequisite mode", ignoreCase = true) ->
                "OR prerequisite branches"
            reason.contains("missing its terminal End step", ignoreCase = true) ->
                "Missing terminal End step"
            reason.contains("No enabled steps found", ignoreCase = true) ||
                reason.contains("contains no actionable steps", ignoreCase = true) ->
                "No enabled steps"
            reason.contains("unsupported class gate", ignoreCase = true) ->
                "Unsupported class gate"
            reason.contains("unsupported faction gate", ignoreCase = true) ->
                "Unsupported faction gate"
            reason.contains("missing a valid numeric", ignoreCase = true) ||
                reason.contains("has invalid", ignoreCase = true) ||
                reason.contains("out-of-range level", ignoreCase = true) ->
                "Missing/invalid step reference ID"
            reason.contains("unknown prerequisite", ignoreCase = true) ->
                "Unknown prerequisite reference"
            reason.contains("cycle", ignoreCase = true) ->
                "Prerequisite cycle"
            reason.contains("missing a display name", ignoreCase = true) ->
                "Missing chain name"
            else -> "Other unsupported schema"
        }
    }

    private fun parseSingleChain(
        chainId: String,
        chainEntry: LuaDataVal.Table,
        stepsTable: LuaDataVal.Table?,
        lookups: LookupTables,
        localeStrings: Map<String, String>,
        questGiverHints: Map<Int, String>,
        addonVersion: String
    ): ParseOutcome<AttuneChainDefinition> {
        validateNoUnsupportedGatingFields(chainEntry, "chain $chainId")?.let { err ->
            return ParseOutcome.Failure(err)
        }

        val rawChainName: String = chainEntry.stringCI("NAME", "TITLE", "LABEL")
            ?: localeStrings["C_$chainId"]
            ?: (if (chainId == SUPPORTED_CHAIN_ID) localeStrings["BRD_KEY"] else null)
            ?: return ParseOutcome.Failure("Chain $chainId is missing a display name in AttuneData.lua.")
        val chainName = stripWowColorCodes(resolveLocaleKeyIfPresent(rawChainName, localeStrings))

        val chainFactionRaw = chainEntry.stringCI("FACTION")
            ?.let { stripWowColorCodes(resolveLocaleKeyIfPresent(it, localeStrings)) }
        val chainFaction = parseFactionGate(chainFactionRaw)
            ?: return ParseOutcome.Failure(
                "Chain $chainId declares an unsupported faction gate ('${chainEntry.stringCI("FACTION")}')."
            )
        val chainClass = parseClassGate(chainEntry.getCI("CLASS", "CLASSES", "CLASS_GATE"))
            ?: return ParseOutcome.Failure(
                "Chain $chainId declares an unsupported class gate ('${chainEntry.stringCI("CLASS", "CLASSES", "CLASS_GATE") ?: "table"}')."
            )

        // Collect steps either from nested `chainEntry.steps` or top-level `Attune_Data.steps`
        val nestedSteps = chainEntry.getCI("steps") as? LuaDataVal.Table
        val rawStepEntries = extractStepEntriesForChain(
            stepsTable = nestedSteps ?: stepsTable
                ?: return ParseOutcome.Failure("AttuneData.lua does not contain a supported steps table."),
            chainId = chainId,
            isNestedUnderChain = nestedSteps != null
        )
        if (rawStepEntries.isEmpty()) {
            return ParseOutcome.Failure(
                "No enabled steps found for chain $chainId in AttuneData.lua."
            )
        }

        val parsedSteps = mutableListOf<ParsedRawStep>()
        val seenKeys = linkedSetOf<String>()
        val disabledKeys = linkedSetOf<String>()
        val spacerPrereqsByKey = linkedMapOf<String, List<String>>()

        for ((explicitKey, stepTbl) in rawStepEntries) {
            if (stepTbl.boolCI("DISABLED") == true || stepTbl.boolCI("ENABLED") == false) {
                resolveStepKey(explicitKey, stepTbl, chainId)?.let { disabledKeys += it }
                continue
            }

            val rawKind = stepTbl.stringCI("ACTION", "TYPE", "KIND", "STEP_KIND")
            if (isVisualSpacerStepKind(rawKind)) {
                val spacerKey = resolveStepKey(explicitKey, stepTbl, chainId)
                if (spacerKey != null && spacerKey.startsWith("$chainId-") && spacerKey.substringAfter('-').isNotBlank()) {
                    val spacerPrereqs = (parsePrerequisites(stepTbl, spacerKey, chainId) as? ParseOutcome.Ok)
                        ?.value
                        ?.keys
                        .orEmpty()
                    spacerPrereqsByKey[spacerKey] = (spacerPrereqsByKey[spacerKey].orEmpty() + spacerPrereqs).distinct()
                }
                continue
            }

            val preliminaryKind = AttuneStepKind.parseOrNull(rawKind)
            validateNoUnsupportedGatingFields(
                tbl = stepTbl,
                context = "step ${explicitKey ?: "?"}",
                allowedKeys = if (preliminaryKind == AttuneStepKind.REP) REP_STEP_ALLOWED_GATING_KEYS else emptySet()
            )?.let { err ->
                return ParseOutcome.Failure(err)
            }

            val stepKey = resolveStepKey(explicitKey, stepTbl, chainId)
                ?: return ParseOutcome.Failure("Found a chain $chainId step without a valid '<chainId>-<stepId>' identifier.")
            if (!stepKey.startsWith("$chainId-") || stepKey.substringAfter('-').isBlank()) {
                return ParseOutcome.Failure("Invalid step identifier '$stepKey' under chain $chainId.")
            }
            if (!seenKeys.add(stepKey)) {
                return ParseOutcome.Failure("Duplicate step identifier '$stepKey' in chain $chainId.")
            }

            if (rawKind == null) {
                return ParseOutcome.Failure("Step $stepKey is missing its step kind (ACTION / TYPE).")
            }
            val stepKind = preliminaryKind
                ?: return ParseOutcome.Failure(
                    "Unsupported step kind '$rawKind' on step $stepKey. Maru cannot evaluate this update safely and kept your working definitions."
                )

            val prereqOutcome = parsePrerequisites(stepTbl, stepKey, chainId)
            val parsedPrereqs = when (prereqOutcome) {
                is ParseOutcome.Failure -> return prereqOutcome
                is ParseOutcome.Ok -> prereqOutcome.value
            }
            val isOrChoice = stepTbl.boolCI("OR") == true
            val stage = stepTbl.intCI("STAGE")?.takeIf { it >= 0 }

            val stepFactionRaw = stepTbl.stringCI("FACTION")
                ?.let { stripWowColorCodes(resolveLocaleKeyIfPresent(it, localeStrings)) }
            val stepFaction = parseFactionGate(stepFactionRaw)
                ?: return ParseOutcome.Failure(
                    "Step $stepKey declares an unsupported faction gate ('${stepTbl.stringCI("FACTION")}')."
                )
            val stepClass = parseClassGate(stepTbl.getCI("CLASS", "CLASSES", "CLASS_GATE"))
                ?: return ParseOutcome.Failure(
                    "Step $stepKey declares an unsupported class gate ('${stepTbl.stringCI("CLASS", "CLASSES", "CLASS_GATE") ?: "table"}')."
                )

            val zoneName = if (stepKind == AttuneStepKind.REP) {
                resolveNonNumericZoneOnly(stepTbl, lookups, localeStrings)
            } else {
                resolveZoneName(stepTbl, lookups, localeStrings)
            }
            val explicitText = stepTbl.stringCI("ACTION_TEXT", "DISPLAY_ACTION", "TEXT", "DESC", "SUMMARY")
                ?.let { stripWowColorCodes(resolveLocaleKeyIfPresent(it, localeStrings)) }
            val explicitTitle = stepTbl.stringCI("TITLE", "QUEST_TITLE", "NAME", "LABEL")
                ?.let { stripWowColorCodes(resolveLocaleKeyIfPresent(it, localeStrings)) }
            val explicitStepText = stepTbl.stringCI("STEP")
                ?.let { stripWowColorCodes(resolveLocaleKeyIfPresent(it, localeStrings)) }
                ?.takeIf { it.isNotBlank() }
            val explicitDirections = stepTbl.stringCI("NOTE", "DIRECTIONS", "INSTRUCTIONS", "HINT")
                ?.let { stripWowColorCodes(resolveLocaleKeyIfPresent(it, localeStrings)) }
                ?.takeIf { it.isNotBlank() }
            val hasReadableFallback = !explicitTitle.isNullOrBlank() ||
                !explicitText.isNullOrBlank() ||
                !explicitStepText.isNullOrBlank() ||
                !zoneName.isNullOrBlank()

            val refOutcome = resolveReference(stepKind, stepTbl, stepKey, hasReadableFallback)
            val (refType, refId, explicitStepLevel) = when (refOutcome) {
                is ParseOutcome.Failure -> return refOutcome
                is ParseOutcome.Ok -> refOutcome.value
            }

            val giverHint = stepTbl.stringCI("GIVER_HINT", "GIVER")
                ?.let { stripWowColorCodes(resolveLocaleKeyIfPresent(it, localeStrings)) }
                ?.takeUnless { stepKind == AttuneStepKind.REP && it.trim().toIntOrNull() != null }
                ?: (if (refType == AttuneStepRefType.QUEST && refId != null) questGiverHints[refId] else null)
                ?: zoneName

            val display = buildStepDisplay(
                stepKind = stepKind,
                stepTbl = stepTbl,
                refId = refId,
                zoneName = zoneName,
                explicitTitle = explicitTitle,
                explicitText = explicitText,
                explicitStepText = explicitStepText,
                explicitDirections = explicitDirections,
                lookups = lookups,
                localeStrings = localeStrings
            )

            val stepCeilingLevel = listOfNotNull(
                explicitStepLevel,
                stepTbl.intCI("MAX_LEVEL", "LEVEL_MAX", "MAX_LVL", "RECOMMENDED_LEVEL", "REC_LEVEL"),
                if (stepKind != AttuneStepKind.LEVEL && stepKind != AttuneStepKind.REP) {
                    stepTbl.intCI("LEVEL", "LVL")
                } else {
                    null
                }
            ).filter { it in 1..80 }.maxOrNull()

            val questId = if (refType == AttuneStepRefType.QUEST) refId else null
            val stepIconName = WowIconResolver.normalizeIconName(
                stepTbl.stringCI("ICON", "ICON_PATH", "TEXTURE")
            )
            parsedSteps += ParsedRawStep(
                stepKey = stepKey,
                stepKind = stepKind,
                prereqs = parsedPrereqs.keys,
                prerequisiteMode = parsedPrereqs.mode,
                isOrChoice = isOrChoice,
                stage = stage,
                refType = refType,
                refId = refId,
                questId = questId,
                explicitLevel = explicitStepLevel,
                ceilingLevel = stepCeilingLevel,
                factionGate = stepFaction.faction,
                classGate = stepClass.singleClass,
                allowedClasses = stepClass.allowedClasses,
                questTitle = display.questTitle,
                actionSummary = display.actionSummary,
                zoneName = zoneName,
                giverHint = giverHint,
                directions = display.directions,
                iconName = stepIconName
            )
        }

        // Validate terminal step(s), prerequisite references, and acyclicity
        val terminalSteps = parsedSteps.filter { it.stepKind == AttuneStepKind.END }
        if (terminalSteps.isEmpty()) {
            return ParseOutcome.Failure("Chain $chainId is missing its terminal End step.")
        }
        val actionableSteps = parsedSteps.filter { it.stepKind != AttuneStepKind.END }
        if (actionableSteps.isEmpty()) {
            return ParseOutcome.Failure("Chain $chainId contains no actionable steps.")
        }

        val parsedStepKeys = parsedSteps.mapTo(mutableSetOf()) { it.stepKey }
        fun resolveVisiblePrereqs(ownerKey: String, rawPrereqs: List<String>): List<String> {
            if (disabledKeys.isEmpty() && spacerPrereqsByKey.isEmpty()) return rawPrereqs
            val resolved = linkedSetOf<String>()
            val visited = mutableSetOf(ownerKey)
            fun collect(keys: List<String>, viaSpacer: Boolean) {
                for (key in keys) {
                    if (!visited.add(key)) continue
                    when {
                        key in disabledKeys -> Unit
                        key in spacerPrereqsByKey -> collect(spacerPrereqsByKey.getValue(key), viaSpacer = true)
                        viaSpacer && key !in parsedStepKeys -> Unit
                        else -> resolved += key
                    }
                }
            }
            collect(rawPrereqs, viaSpacer = false)
            return resolved.toList()
        }

        val normalizedSteps = if (disabledKeys.isEmpty() && spacerPrereqsByKey.isEmpty()) {
            parsedSteps
        } else {
            parsedSteps.map { step ->
                step.copy(prereqs = resolveVisiblePrereqs(step.stepKey, step.prereqs))
            }
        }
        val stepByKey = normalizedSteps.associateBy { it.stepKey }
        val terminalKeys = terminalSteps.mapTo(mutableSetOf()) { it.stepKey }

        for (step in normalizedSteps) {
            for (prereq in step.prereqs) {
                if (prereq == step.stepKey) {
                    return ParseOutcome.Failure("Step ${step.stepKey} cannot list itself as a prerequisite.")
                }
                if (prereq !in stepByKey) {
                    return ParseOutcome.Failure(
                        "Step ${step.stepKey} references unknown prerequisite '$prereq' outside chain $chainId."
                    )
                }
                if (prereq in terminalKeys) {
                    return ParseOutcome.Failure("Step ${step.stepKey} cannot depend on terminal step $prereq.")
                }
            }
        }

        // Cycle check via DFS
        val visitState = mutableMapOf<String, Int>() // 0=unvisited, 1=visiting, 2=done
        fun hasCycle(key: String): Boolean {
            when (visitState[key] ?: 0) {
                1 -> return true
                2 -> return false
            }
            visitState[key] = 1
            for (prereq in stepByKey[key]?.prereqs.orEmpty()) {
                if (hasCycle(prereq)) return true
            }
            visitState[key] = 2
            return false
        }
        for (step in normalizedSteps) {
            if (hasCycle(step.stepKey)) {
                return ParseOutcome.Failure("Chain $chainId contains a prerequisite cycle involving ${step.stepKey}.")
            }
        }

        // Propagate level gates along prerequisite edges (e.g. Level 48 gate on 120-10 gates downstream steps)
        val memoLevel = mutableMapOf<String, Int>()
        fun effectiveMinLevel(key: String): Int {
            memoLevel[key]?.let { return it }
            val step = stepByKey.getValue(key)
            val own = step.explicitLevel ?: 1
            val inherited = if (step.prerequisiteMode == AttunePrerequisiteMode.ANY) {
                step.prereqs.minOfOrNull { effectiveMinLevel(it) } ?: 1
            } else {
                step.prereqs.maxOfOrNull { effectiveMinLevel(it) } ?: 1
            }
            val resolved = maxOf(own, inherited)
            memoLevel[key] = resolved
            return resolved
        }

        val rawLevelSpec = chainEntry.stringCI("LEVELS", "LEVEL", "LVL", "LEVEL_RANGE")
            ?.let { stripWowColorCodes(resolveLocaleKeyIfPresent(it, localeStrings)) }
        val explicitRange = parseExplicitLevelRange(rawLevelSpec)
        val parsedRange = explicitRange ?: parseLevelRange(rawLevelSpec)
        val explicitRecommendedMin = explicitRange?.first?.takeIf { it in 1..80 }
        val explicitRecommendedMax = listOfNotNull(
            chainEntry.intCI("MAX_LEVEL", "LEVEL_MAX", "MAX_LVL"),
            chainEntry.intCI("RECOMMENDED_LEVEL", "REC_LEVEL", "SUGGESTED_LEVEL"),
            explicitRange?.second
        ).filter { it in 1..80 }.maxOrNull()
        val explicitMinLevel = chainEntry.intCI("MIN_LEVEL", "REQ_LEVEL", "LEVEL_MIN", "MIN_LVL", "REQ_LVL")
            ?: parsedRange?.first
        val explicitMaxLevel = listOfNotNull(
            explicitRecommendedMax,
            parsedRange?.second
        ).filter { it in 1..80 }.maxOrNull()
        val fallbackLevel = chainEntry.intCI("LEVEL", "LVL", "LEVELS")?.takeIf { it in 1..80 }
            ?: parsedRange?.first
        val rootLevelGate = normalizedSteps.firstOrNull {
            it.stepKind == AttuneStepKind.LEVEL &&
                it.prereqs.isEmpty() &&
                it.factionGate == null &&
                it.classGate == null &&
                it.allowedClasses.isEmpty()
        }?.explicitLevel
        val lowestRootLevelGate = normalizedSteps
            .filter { it.stepKind == AttuneStepKind.LEVEL && it.prereqs.isEmpty() }
            .mapNotNull { it.explicitLevel }
            .minOrNull()
        val earliestRootStepLevel = normalizedSteps
            .filter { it.stepKind != AttuneStepKind.END && it.prereqs.isEmpty() }
            .mapNotNull { it.explicitLevel }
            .minOrNull()
        val chainMinLevel = when {
            explicitMinLevel != null && rootLevelGate != null -> maxOf(explicitMinLevel, rootLevelGate)
            explicitMinLevel != null -> explicitMinLevel
            rootLevelGate != null -> rootLevelGate
            lowestRootLevelGate != null -> lowestRootLevelGate
            earliestRootStepLevel != null -> earliestRootStepLevel
            fallbackLevel != null -> fallbackLevel
            else -> 1
        }
        val highestStepLevel = normalizedSteps
            .filter { it.stepKind != AttuneStepKind.END }
            .mapNotNull { it.ceilingLevel ?: it.explicitLevel }
            .filter { it in 2..80 }
            .maxOrNull()
        val chainMaxLevel = listOfNotNull(
            explicitMaxLevel,
            highestStepLevel,
            chainMinLevel.takeIf { it > 1 }
        ).maxOrNull()
        val groupName = chainEntry.stringCI("GROUP", "CATEGORY", "SUBCATEGORY", "INSTANCE_TYPE")
            ?.let { stripWowColorCodes(resolveLocaleKeyIfPresent(it, localeStrings)) }
            ?.takeIf { it.isNotBlank() }
        val chainIconName = WowIconResolver.normalizeIconName(
            chainEntry.stringCI("ICON", "ICON_PATH", "TEXTURE")
        )

        val finalSteps = normalizedSteps.map { raw ->
            val stepMin = maxOf(effectiveMinLevel(raw.stepKey), if (raw.stepKind == AttuneStepKind.LEVEL) raw.explicitLevel ?: 1 else 1)
            AttuneStepDefinition(
                stepKey = raw.stepKey,
                questTitle = raw.questTitle,
                actionSummary = raw.actionSummary,
                minLevel = stepMin,
                questId = raw.questId,
                giverHint = raw.giverHint,
                factionGate = raw.factionGate,
                prerequisiteStepKeys = raw.prereqs,
                stepKind = raw.stepKind,
                refType = raw.refType,
                refId = raw.refId,
                zoneName = raw.zoneName,
                classGate = raw.classGate,
                allowedClasses = raw.allowedClasses,
                directions = raw.directions,
                prerequisiteMode = raw.prerequisiteMode,
                isOrChoice = raw.isOrChoice,
                stage = raw.stage,
                iconName = raw.iconName
            )
        }

        return ParseOutcome.Ok(
            AttuneChainDefinition(
                chainId = chainId,
                chainName = chainName,
                minLevel = chainMinLevel,
                factionGate = chainFaction.faction,
                verifiedSource = "Attune Forever v$addonVersion (CurseForge ZIP)",
                steps = finalSteps,
                classGate = chainClass.singleClass,
                allowedClasses = chainClass.allowedClasses,
                maxLevel = chainMaxLevel,
                groupName = groupName,
                recommendedMinLevel = explicitRecommendedMin,
                recommendedMaxLevel = explicitRecommendedMax,
                iconName = chainIconName
            )
        )
    }

    private fun parseExplicitLevelRange(raw: String?): Pair<Int, Int>? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val rangeMatch = Regex("""(\d{1,2})\s*[-–—]\s*(\d{1,2})""").find(text) ?: return null
        val lo = rangeMatch.groupValues[1].toIntOrNull()
        val hi = rangeMatch.groupValues[2].toIntOrNull()
        return if (lo != null && hi != null && lo in 1..80 && hi in 1..80) {
            minOf(lo, hi) to maxOf(lo, hi)
        } else {
            null
        }
    }

    private fun parseLevelRange(raw: String?): Pair<Int, Int>? {
        parseExplicitLevelRange(raw)?.let { return it }
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val singleMatch = Regex("""^(?:(?:lv|lvl|level)\.?\s*)?(\d{1,2})\+?$""", RegexOption.IGNORE_CASE)
            .matchEntire(text)
        val single = singleMatch?.groupValues?.get(1)?.toIntOrNull()
        return if (single != null && single in 1..80) single to single else null
    }

    private fun isVisualSpacerStepKind(raw: String?): Boolean {
        val normalized = raw?.trim()?.lowercase(Locale.ROOT)?.replace("_", " ")
            ?.replace(Regex("""\s+"""), " ")
            ?: return false
        return normalized in setOf("spacer", "space", "separator", "divider", "blank", "empty", "gap")
    }

    private data class FactionGateResult(val faction: WowFaction?)
    private data class ClassGateResult(
        val singleClass: WowClass?,
        val allowedClasses: Set<WowClass> = emptySet()
    )

    private fun parseFactionGate(raw: String?): FactionGateResult? {
        if (raw.isNullOrBlank()) return FactionGateResult(null)
        return when (raw.trim().lowercase(Locale.ROOT)) {
            "both", "all", "neutral", "any", "none", "0" -> FactionGateResult(null)
            "horde", "h" -> FactionGateResult(WowFaction.HORDE)
            "alliance", "a" -> FactionGateResult(WowFaction.ALLIANCE)
            else -> null
        }
    }

    private fun parseClassGate(rawVal: LuaDataVal?): ClassGateResult? {
        if (rawVal == null || rawVal is LuaDataVal.Nil) return ClassGateResult(null)
        val tokens = when (rawVal) {
            is LuaDataVal.Str -> {
                val trimmed = rawVal.value.trim()
                if (trimmed.isEmpty()) return ClassGateResult(null)
                trimmed.split(',', ';', '|', '&').map { it.trim() }.filter { it.isNotEmpty() }
            }
            is LuaDataVal.Num -> {
                if (rawVal.value == 0.0) return ClassGateResult(null)
                return null
            }
            is LuaDataVal.Table -> buildList {
                rawVal.arrayItems.forEach { item ->
                    if (item is LuaDataVal.Str && item.value.isNotBlank()) add(item.value.trim())
                }
                rawVal.mapEntries.forEach { (k, v) ->
                    when (v) {
                        is LuaDataVal.Bool -> if (v.value && k.isNotBlank()) add(k.trim())
                        is LuaDataVal.Str -> if (v.value.isNotBlank()) add(v.value.trim())
                        else -> Unit
                    }
                }
            }
            else -> return null
        }
        if (tokens.isEmpty()) return ClassGateResult(null)
        if (tokens.any { it.lowercase(Locale.ROOT) in setOf("all", "any", "both", "none", "0") }) {
            return ClassGateResult(null)
        }
        val parsed = linkedSetOf<WowClass>()
        for (token in tokens) {
            val wowClass = SavedVariablesIdentity.parseClassOrNull(token) ?: return null
            parsed += wowClass
        }
        return if (parsed.size == 1) {
            ClassGateResult(singleClass = parsed.single(), allowedClasses = parsed)
        } else {
            ClassGateResult(singleClass = null, allowedClasses = parsed)
        }
    }

    private fun validateNoUnsupportedGatingFields(
        tbl: LuaDataVal.Table,
        context: String,
        allowedKeys: Set<String> = emptySet()
    ): String? {
        for ((key, value) in tbl.mapEntries) {
            val lower = key.lowercase(Locale.ROOT)
            if (lower in UNSUPPORTED_GATING_KEYS && lower !in allowedKeys) {
                val active = when (value) {
                    LuaDataVal.Nil -> false
                    is LuaDataVal.Bool -> value.value
                    is LuaDataVal.Str -> value.value.isNotBlank() &&
                        !value.value.equals("all", ignoreCase = true) &&
                        !value.value.equals("and", ignoreCase = true)
                    is LuaDataVal.Num -> value.value != 0.0
                    is LuaDataVal.Table -> value.arrayItems.isNotEmpty() || value.mapEntries.isNotEmpty()
                }
                if (active) {
                    return "Unsupported gating field '$key' in $context. Maru cannot evaluate these semantics safely and kept your working definitions."
                }
            }
        }
        return null
    }

    private fun extractAllChainEntries(attunesTable: LuaDataVal.Table): List<Pair<String, LuaDataVal.Table>> {
        val result = mutableListOf<Pair<String, LuaDataVal.Table>>()
        val seenIds = linkedSetOf<String>()

        for (item in attunesTable.arrayItems) {
            val tbl = item as? LuaDataVal.Table ?: continue
            val id = tbl.stringCI("ID", "CHAIN_ID", "ATTUNE_ID", "ID_ATTUNE")?.trim()
                ?.takeIf { it.isNotEmpty() } ?: continue
            if (seenIds.add(id)) {
                result += id to tbl
            }
        }
        for ((mapKey, value) in attunesTable.mapEntries) {
            val tbl = value as? LuaDataVal.Table ?: continue
            val id = tbl.stringCI("ID", "CHAIN_ID", "ATTUNE_ID", "ID_ATTUNE")?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: mapKey.trim().takeIf { it.isNotEmpty() }
                ?: continue
            if (seenIds.add(id)) {
                result += id to tbl
            }
        }
        return result
    }

    private fun extractStepEntriesForChain(
        stepsTable: LuaDataVal.Table,
        chainId: String,
        isNestedUnderChain: Boolean = false
    ): List<Pair<String?, LuaDataVal.Table>> {
        val out = mutableListOf<Pair<String?, LuaDataVal.Table>>()
        for (item in stepsTable.arrayItems) {
            val tbl = item as? LuaDataVal.Table ?: continue
            val attuneRef = tbl.stringCI("ATTUNE", "CHAIN", "CHAIN_ID", "ID_ATTUNE")
            val idRef = tbl.stringCI("ID", "KEY", "STEP_KEY", "ID_STEP", "STEP_ID", "STEP")
            if (isNestedUnderChain || attuneRef == chainId || idRef?.startsWith("$chainId-") == true) {
                out += idRef to tbl
            }
        }
        for ((k, value) in stepsTable.mapEntries) {
            val tbl = value as? LuaDataVal.Table ?: continue
            val attuneRef = tbl.stringCI("ATTUNE", "CHAIN", "CHAIN_ID", "ID_ATTUNE")
            val idRef = tbl.stringCI("ID", "KEY", "STEP_KEY", "ID_STEP", "STEP_ID", "STEP") ?: k
            if (isNestedUnderChain || attuneRef == chainId || idRef.startsWith("$chainId-") || k.startsWith("$chainId-")) {
                out += idRef to tbl
            }
        }
        return out
    }

    private fun resolveStepKey(
        explicitKey: String?,
        stepTbl: LuaDataVal.Table,
        chainId: String
    ): String? {
        val direct = stepTbl.stringCI("ID", "KEY", "STEP_KEY")
        if (!direct.isNullOrBlank()) {
            return if ('-' in direct) direct else "$chainId-$direct"
        }
        val stepPart = stepTbl.stringCI("ID_STEP", "STEP_ID", "STEP")
        if (!stepPart.isNullOrBlank()) {
            return if ('-' in stepPart) stepPart else "$chainId-$stepPart"
        }
        if (!explicitKey.isNullOrBlank()) {
            return if ('-' in explicitKey) explicitKey else "$chainId-$explicitKey"
        }
        return null
    }

    private fun normalizePrereqToken(token: String, chainId: String): String =
        if ('-' in token) token else "$chainId-$token"

    private data class ParsedPrereqs(
        val keys: List<String>,
        val mode: AttunePrerequisiteMode = AttunePrerequisiteMode.ALL
    )

    private val PREREQ_WORD_OR_REGEX = Regex("""\bOR\b""", RegexOption.IGNORE_CASE)
    private val PREREQ_WORD_AND_REGEX = Regex("""\bAND\b""", RegexOption.IGNORE_CASE)

    private fun parsePrereqString(
        raw: String,
        stepKey: String,
        chainId: String
    ): ParseOutcome<ParsedPrereqs> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "0" || trimmed.equals("none", ignoreCase = true)) {
            return ParseOutcome.Ok(ParsedPrereqs(emptyList(), AttunePrerequisiteMode.ALL))
        }
        val hasPipe = '|' in trimmed
        val hasWordOr = PREREQ_WORD_OR_REGEX.containsMatchIn(trimmed)
        val hasOrOp = hasPipe || hasWordOr
        val hasAndPunct = '&' in trimmed || ',' in trimmed || ';' in trimmed
        val hasWordAnd = PREREQ_WORD_AND_REGEX.containsMatchIn(trimmed)
        val hasAndOp = hasAndPunct || hasWordAnd
        if (hasOrOp && hasAndOp) {
            return ParseOutcome.Failure(
                "Step $stepKey uses unsupported mixed prerequisite operators ('$trimmed')."
            )
        }
        val parts = if (hasOrOp) {
            trimmed.split(Regex("""\||\bOR\b""", RegexOption.IGNORE_CASE))
        } else {
            trimmed.split(Regex("""[&,;]|\bAND\b""", RegexOption.IGNORE_CASE))
        }
        val mode = if (hasOrOp) AttunePrerequisiteMode.ANY else AttunePrerequisiteMode.ALL
        val cleaned = mutableListOf<String>()
        for (part in parts) {
            val token = part.trim()
            if (token.isEmpty()) {
                return ParseOutcome.Failure(
                    "Step $stepKey has malformed prerequisite expression ('$trimmed')."
                )
            }
            if (token != "0" && !token.equals("none", ignoreCase = true)) {
                cleaned += normalizePrereqToken(token, chainId)
            }
        }
        val distinctKeys = cleaned.distinct()
        return ParseOutcome.Ok(
            ParsedPrereqs(
                keys = distinctKeys,
                mode = if (distinctKeys.size > 1) mode else AttunePrerequisiteMode.ALL
            )
        )
    }

    private fun parsePrerequisites(
        stepTbl: LuaDataVal.Table,
        stepKey: String,
        chainId: String
    ): ParseOutcome<ParsedPrereqs> {
        val raw = stepTbl.getCI("FOLLOWS", "PREREQ", "PREREQS", "REQ", "PREV", "PARENT", "PARENTS", "LINK", "LINKS", "REQUIRES", "NEED")
            ?: return ParseOutcome.Ok(ParsedPrereqs(emptyList(), AttunePrerequisiteMode.ALL))
        return when (raw) {
            LuaDataVal.Nil -> ParseOutcome.Ok(ParsedPrereqs(emptyList(), AttunePrerequisiteMode.ALL))
            is LuaDataVal.Num -> {
                if (!raw.value.isFinite() || raw.value % 1.0 != 0.0 || raw.value < 0.0) {
                    ParseOutcome.Failure("Step $stepKey has invalid prerequisite value '${raw.value}'.")
                } else {
                    val numId = raw.value.toLong()
                    if (numId == 0L) ParseOutcome.Ok(ParsedPrereqs(emptyList(), AttunePrerequisiteMode.ALL))
                    else ParseOutcome.Ok(ParsedPrereqs(listOf("$chainId-$numId"), AttunePrerequisiteMode.ALL))
                }
            }
            is LuaDataVal.Str -> parsePrereqString(raw.value, stepKey, chainId)
            is LuaDataVal.Table -> {
                val keys = mutableListOf<String>()
                var explicitMode: AttunePrerequisiteMode? = null
                var inferredMode: AttunePrerequisiteMode? = null
                fun recordInferredMode(m: AttunePrerequisiteMode, count: Int): String? {
                    if (count <= 1) return null
                    if (inferredMode != null && inferredMode != m) {
                        return "Step $stepKey uses unsupported mixed prerequisite operators in table."
                    }
                    inferredMode = m
                    return null
                }
                if (raw.mapEntries.isNotEmpty()) {
                    val modeStr = raw.stringCI("MODE", "OP")
                    if (modeStr != null) {
                        explicitMode = when {
                            modeStr.equals("AND", ignoreCase = true) || modeStr.equals("ALL", ignoreCase = true) ->
                                AttunePrerequisiteMode.ALL
                            modeStr.equals("OR", ignoreCase = true) || modeStr.equals("ANY", ignoreCase = true) ->
                                AttunePrerequisiteMode.ANY
                            else -> return ParseOutcome.Failure("Step $stepKey uses unsupported prerequisite mode '$modeStr'.")
                        }
                    }
                }
                for (item in raw.arrayItems) {
                    when (item) {
                        is LuaDataVal.Str -> when (val parsed = parsePrereqString(item.value, stepKey, chainId)) {
                            is ParseOutcome.Failure -> return parsed
                            is ParseOutcome.Ok -> {
                                recordInferredMode(parsed.value.mode, parsed.value.keys.size)?.let {
                                    return ParseOutcome.Failure(it)
                                }
                                keys += parsed.value.keys
                            }
                        }
                        is LuaDataVal.Num -> {
                            if (!item.value.isFinite() || item.value % 1.0 != 0.0 || item.value < 0.0) {
                                return ParseOutcome.Failure("Step $stepKey has invalid prerequisite value '${item.value}'.")
                            }
                            val numId = item.value.toLong()
                            if (numId != 0L) keys += "$chainId-$numId"
                        }
                        is LuaDataVal.Table -> {
                            val nestedId = item.stringCI("ID", "KEY", "STEP", "ID_STEP")
                            if (nestedId != null && nestedId != "0") {
                                keys += normalizePrereqToken(nestedId.trim(), chainId)
                            }
                        }
                        else -> return ParseOutcome.Failure("Step $stepKey has an unsupported prerequisite entry.")
                    }
                }
                if (raw.mapEntries.isNotEmpty()) {
                    raw.mapEntries.forEach { (k, v) ->
                        if (k.lowercase(Locale.ROOT) !in setOf("mode", "op")) {
                            when (v) {
                                is LuaDataVal.Str -> when (val parsed = parsePrereqString(v.value, stepKey, chainId)) {
                                    is ParseOutcome.Failure -> return parsed
                                    is ParseOutcome.Ok -> {
                                        recordInferredMode(parsed.value.mode, parsed.value.keys.size)?.let {
                                            return ParseOutcome.Failure(it)
                                        }
                                        keys += parsed.value.keys
                                    }
                                }
                                is LuaDataVal.Num -> {
                                    if (v.value.isFinite() && v.value % 1.0 == 0.0 && v.value > 0.0) {
                                        keys += "$chainId-${v.value.toLong()}"
                                    }
                                }
                                else -> Unit
                            }
                        }
                    }
                }
                if (explicitMode != null && inferredMode != null && explicitMode != inferredMode) {
                    return ParseOutcome.Failure(
                        "Step $stepKey uses unsupported mixed prerequisite operators (table mode vs expression)."
                    )
                }
                val valueEntryCount = raw.arrayItems.size + raw.mapEntries.count { (k, _) ->
                    k.lowercase(Locale.ROOT) !in setOf("mode", "op")
                }
                if (explicitMode == null && inferredMode == AttunePrerequisiteMode.ANY && valueEntryCount > 1) {
                    return ParseOutcome.Failure(
                        "Step $stepKey uses unsupported mixed prerequisite operators in table."
                    )
                }
                val distinctKeys = keys.distinct()
                val finalMode = if (distinctKeys.size > 1) {
                    explicitMode ?: inferredMode ?: AttunePrerequisiteMode.ALL
                } else {
                    AttunePrerequisiteMode.ALL
                }
                ParseOutcome.Ok(ParsedPrereqs(distinctKeys, finalMode))
            }
            else -> ParseOutcome.Failure("Step $stepKey has an unsupported prerequisite format.")
        }
    }

    private data class ResolvedRef(
        val refType: AttuneStepRefType,
        val refId: Int?,
        val explicitStepLevel: Int?
    )

    private fun resolveReference(
        stepKind: AttuneStepKind,
        stepTbl: LuaDataVal.Table,
        stepKey: String,
        hasReadableFallback: Boolean
    ): ParseOutcome<ResolvedRef> {
        val explicitMinLevel = stepTbl.intCI("MIN_LEVEL", "REQ_LEVEL", "LEVEL_MIN", "MIN_LVL", "REQ_LVL")
        return when (stepKind) {
            AttuneStepKind.LEVEL -> {
                val lvl = stepTbl.intCI("LEVEL", "ID_WOWHEAD", "TARGET", "REF", "REF_ID", "ID_REF", "VALUE", "VAL", "DATA")
                    ?: return ParseOutcome.Failure("Level step $stepKey is missing a valid numeric level target.")
                if (lvl !in 1..80) {
                    return ParseOutcome.Failure("Level step $stepKey has out-of-range level '$lvl'.")
                }
                ParseOutcome.Ok(ResolvedRef(AttuneStepRefType.LEVEL, lvl, maxOf(lvl, explicitMinLevel ?: 1)))
            }
            AttuneStepKind.INTERACT, AttuneStepKind.KILL -> {
                val npcId = stepTbl.intCI("NPC", "NPC_ID", "ID_WOWHEAD", "TARGET", "REF", "REF_ID", "ID_REF", "VALUE", "VAL", "DATA")
                when {
                    npcId != null && npcId > 0 -> ParseOutcome.Ok(ResolvedRef(AttuneStepRefType.NPC, npcId, explicitMinLevel))
                    (npcId == null || npcId == 0) && hasReadableFallback ->
                        ParseOutcome.Ok(ResolvedRef(AttuneStepRefType.NPC, null, explicitMinLevel))
                    npcId != null ->
                        ParseOutcome.Failure("${stepKind.displayName} step $stepKey has invalid NPC ID '$npcId'.")
                    else ->
                        ParseOutcome.Failure("${stepKind.displayName} step $stepKey is missing a valid numeric NPC ID.")
                }
            }
            AttuneStepKind.QUEST, AttuneStepKind.PICK_UP, AttuneStepKind.TURN_IN -> {
                val questId = stepTbl.intCI("QUEST", "QUEST_ID", "ID_WOWHEAD", "TARGET", "REF", "REF_ID", "ID_REF", "VALUE", "VAL", "DATA")
                    ?: return ParseOutcome.Failure("${stepKind.displayName} step $stepKey is missing a valid numeric quest ID.")
                if (questId <= 0) {
                    return ParseOutcome.Failure("${stepKind.displayName} step $stepKey has invalid quest ID '$questId'.")
                }
                ParseOutcome.Ok(ResolvedRef(AttuneStepRefType.QUEST, questId, explicitMinLevel))
            }
            AttuneStepKind.CLICK -> {
                val clickRef = stepTbl.intCI("CLICK", "CLICK_ID", "OBJECT", "OBJECT_ID", "ID_WOWHEAD", "TARGET", "REF", "REF_ID", "ID_REF", "VALUE", "VAL", "DATA")
                when {
                    clickRef != null && clickRef > 0 -> ParseOutcome.Ok(ResolvedRef(AttuneStepRefType.REFERENCE, clickRef, explicitMinLevel))
                    (clickRef == null || clickRef == 0) && hasReadableFallback ->
                        ParseOutcome.Ok(ResolvedRef(AttuneStepRefType.REFERENCE, null, explicitMinLevel))
                    clickRef != null ->
                        ParseOutcome.Failure("Click step $stepKey has invalid reference ID '$clickRef'.")
                    else ->
                        ParseOutcome.Failure("Click step $stepKey is missing a valid numeric reference ID.")
                }
            }
            AttuneStepKind.ITEM -> {
                val itemId = stepTbl.intCI("ITEM", "ITEM_ID", "ID_WOWHEAD", "TARGET", "REF", "REF_ID", "ID_REF", "VALUE", "VAL", "DATA")
                when {
                    itemId != null && itemId > 0 -> ParseOutcome.Ok(ResolvedRef(AttuneStepRefType.ITEM, itemId, explicitMinLevel))
                    (itemId == null || itemId == 0) && hasReadableFallback ->
                        ParseOutcome.Ok(ResolvedRef(AttuneStepRefType.ITEM, null, explicitMinLevel))
                    itemId != null ->
                        ParseOutcome.Failure("Item step $stepKey has invalid item ID '$itemId'.")
                    else ->
                        ParseOutcome.Failure("Item step $stepKey is missing a valid numeric item ID.")
                }
            }
            AttuneStepKind.TRAVEL, AttuneStepKind.ATTUNE, AttuneStepKind.OBJECTIVE -> {
                val ref = stepTbl.intCI("ID_WOWHEAD", "TARGET", "REF", "REF_ID", "ID_REF", "VALUE", "VAL", "DATA", "ATTUNE_REF", "CHAIN_REF")
                if (ref != null && ref < 0) {
                    return ParseOutcome.Failure("${stepKind.displayName} step $stepKey has invalid reference ID '$ref'.")
                }
                ParseOutcome.Ok(ResolvedRef(AttuneStepRefType.REFERENCE, ref?.takeIf { it > 0 }, explicitMinLevel))
            }
            AttuneStepKind.REP -> {
                // In Attune Forever AttuneData.lua, TYPE="Rep" stores the faction ID in LOCATION
                // and the reputation point threshold (e.g. "0", "3000", "9000", "21000", "42000")
                // in ID_WOWHEAD. Never interpret ID_WOWHEAD as a faction ID on Rep steps.
                val factionId = stepTbl.intCI(
                    "LOCATION", "FACTION_ID", "REP_ID", "REPUTATION_ID",
                    "TARGET", "REF", "REF_ID", "ID_REF", "DATA"
                )
                if (factionId != null && factionId < 0) {
                    return ParseOutcome.Failure("Reputation step $stepKey has invalid faction ID '$factionId'.")
                }
                ParseOutcome.Ok(
                    ResolvedRef(
                        refType = AttuneStepRefType.REPUTATION,
                        refId = factionId?.takeIf { it > 0 },
                        explicitStepLevel = explicitMinLevel
                    )
                )
            }
            AttuneStepKind.END -> {
                ParseOutcome.Ok(ResolvedRef(AttuneStepRefType.TERMINAL, null, explicitMinLevel))
            }
        }
    }

    private fun resolveNonNumericZoneOnly(
        stepTbl: LuaDataVal.Table,
        lookups: LookupTables,
        localeStrings: Map<String, String>
    ): String? {
        val zoneVal = stepTbl.getCI("ZONE", "SUBZONE") ?: return null
        return when (zoneVal) {
            is LuaDataVal.Str -> {
                val trimmed = zoneVal.value.trim()
                if (trimmed.isEmpty() || trimmed.toIntOrNull() != null) return null
                stripWowColorCodes(resolveLocaleKeyIfPresent(trimmed, localeStrings))
                    .takeIf { it.isNotBlank() && it.toIntOrNull() == null }
            }
            else -> null
        }
    }

    private fun resolveZoneName(
        stepTbl: LuaDataVal.Table,
        lookups: LookupTables,
        localeStrings: Map<String, String>
    ): String? {
        val zoneVal = stepTbl.getCI("ZONE", "LOCATION", "SUBZONE", "ZONE_ID") ?: return null
        return when (zoneVal) {
            is LuaDataVal.Str -> {
                val trimmed = zoneVal.value.trim()
                if (trimmed.isEmpty()) return null
                val asInt = trimmed.toIntOrNull()
                if (asInt != null) {
                    lookups.zones[asInt] ?: localeStrings["Z_$asInt"]
                } else {
                    stripWowColorCodes(resolveLocaleKeyIfPresent(trimmed, localeStrings))
                }
            }
            is LuaDataVal.Num -> {
                val id = zoneVal.value.toInt()
                lookups.zones[id] ?: localeStrings["Z_$id"]
            }
            else -> null
        }
    }

    private data class StepDisplay(
        val questTitle: String,
        val actionSummary: String,
        val directions: String? = null
    )

    private fun isInstructionalOrDirectionText(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val directionPattern = Regex(
            """\b(?:is located (?:at|in|near|on|behind|inside)|starts from|at the end of|corridor that starts|can be found|found at|found in|inside the|upper level of|lower level of)\b""",
            RegexOption.IGNORE_CASE
        )
        if (directionPattern.containsMatchIn(trimmed)) return true
        if (trimmed.endsWith(".") && trimmed.length > 30 && Regex("""\b(?:is|are|was|were|starts|leads|contains|corridor)\b""", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)) {
            return true
        }
        return false
    }

    private fun cleanActionPrefix(candidate: String, vararg prefixes: String): Pair<String, String?> {
        val trimmed = candidate.trim()
        for (prefix in prefixes) {
            if (trimmed.startsWith(prefix, ignoreCase = true)) {
                val remainder = trimmed.substring(prefix.length).trim()
                if (remainder.isNotEmpty()) {
                    return remainder to trimmed
                }
            }
        }
        return trimmed to null
    }

    private fun buildStepDisplay(
        stepKind: AttuneStepKind,
        stepTbl: LuaDataVal.Table,
        refId: Int?,
        zoneName: String?,
        explicitTitle: String?,
        explicitText: String?,
        explicitStepText: String? = null,
        explicitDirections: String? = null,
        lookups: LookupTables,
        localeStrings: Map<String, String>
    ): StepDisplay {
        return when (stepKind) {
            AttuneStepKind.LEVEL -> {
                val action = explicitText ?: "Reach level ${refId ?: 1}"
                val title = explicitTitle ?: action
                StepDisplay(title, action, explicitDirections)
            }
            AttuneStepKind.INTERACT -> {
                val rawNpc = explicitStepText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: explicitTitle?.takeUnless(::isInstructionalOrDirectionText)
                    ?: refId?.let { lookupNpcName(it, lookups, localeStrings) }?.takeUnless(::isInstructionalOrDirectionText)
                    ?: "NPC #${refId ?: 0}"
                val (cleanNpc, customAction) = cleanActionPrefix(rawNpc, "Talk to ", "Speak with ", "Interact with ")
                val action = explicitText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: customAction
                    ?: "Talk to $cleanNpc"
                val directions = explicitDirections
                    ?: explicitText?.takeIf(::isInstructionalOrDirectionText)
                StepDisplay(cleanNpc, action, directions)
            }
            AttuneStepKind.QUEST -> {
                val rawTitle = explicitStepText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: explicitTitle?.takeUnless(::isInstructionalOrDirectionText)
                    ?: refId?.let { lookupQuestName(it, lookups, localeStrings) }?.takeUnless(::isInstructionalOrDirectionText)
                    ?: "Quest #${refId ?: 0}"
                val (cleanTitle, customAction) = cleanActionPrefix(rawTitle, "Complete ")
                val action = explicitText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: customAction
                    ?: "Complete $cleanTitle"
                val directions = explicitDirections
                    ?: explicitText?.takeIf(::isInstructionalOrDirectionText)
                    ?: refId?.let { localeStrings["Q2_$it"] }?.takeIf { it.isNotBlank() }
                StepDisplay(cleanTitle, action, directions)
            }
            AttuneStepKind.PICK_UP -> {
                val rawTitle = explicitStepText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: explicitTitle?.takeUnless(::isInstructionalOrDirectionText)
                    ?: refId?.let { lookupQuestName(it, lookups, localeStrings) }?.takeUnless(::isInstructionalOrDirectionText)
                    ?: "Quest #${refId ?: 0}"
                val (cleanTitle, customAction) = cleanActionPrefix(rawTitle, "Pick up ", "Accept ")
                val action = explicitText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: customAction
                    ?: "Pick up $cleanTitle"
                val directions = explicitDirections
                    ?: explicitText?.takeIf(::isInstructionalOrDirectionText)
                    ?: refId?.let { localeStrings["Q2_$it"] }?.takeIf { it.isNotBlank() }
                StepDisplay(cleanTitle, action, directions)
            }
            AttuneStepKind.KILL -> {
                val rawNpc = explicitStepText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: explicitTitle?.takeUnless(::isInstructionalOrDirectionText)
                    ?: refId?.let { lookupNpcName(it, lookups, localeStrings) }?.takeUnless(::isInstructionalOrDirectionText)
                    ?: "NPC #${refId ?: 0}"
                val (cleanNpc, customAction) = cleanActionPrefix(rawNpc, "Defeat ", "Slay ", "Kill ")
                val action = explicitText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: customAction
                    ?: "Defeat $cleanNpc"
                val directions = explicitDirections
                    ?: explicitText?.takeIf(::isInstructionalOrDirectionText)
                StepDisplay(cleanNpc, action, directions)
            }
            AttuneStepKind.CLICK -> {
                val lookupRaw = refId?.let { id ->
                    lookups.objects[id]
                        ?: localeStrings["O1_$id"]
                        ?: localeStrings["O_$id"]
                        ?: localeStrings["S1_$id"]
                        ?: localeStrings["S_$id"]
                        ?: localeStrings["C1_$id"]
                        ?: localeStrings["C_$id"]
                        ?: localeStrings["CLICK_$id"]
                }
                val isLookupDirections = lookupRaw != null && isInstructionalOrDirectionText(lookupRaw)
                val candidateObjName = explicitStepText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: explicitTitle?.takeUnless(::isInstructionalOrDirectionText)
                    ?: lookupRaw?.takeUnless(::isInstructionalOrDirectionText)
                    ?: "Shrine object"
                val candidateDirections = explicitDirections
                    ?: (if (isLookupDirections) lookupRaw else null)
                    ?: explicitText?.takeIf(::isInstructionalOrDirectionText)
                    ?: explicitStepText?.takeIf(::isInstructionalOrDirectionText)
                    ?: explicitTitle?.takeIf(::isInstructionalOrDirectionText)
                val (cleanObj, customAction) = cleanActionPrefix(
                    candidateObjName,
                    "Interact with the ", "Interact with ", "Click on the ", "Click on ", "Touch the ", "Use the "
                )
                val prefixed = if (cleanObj.startsWith("the ", ignoreCase = true)) cleanObj else "the $cleanObj"
                val action = explicitText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: customAction
                    ?: "Interact with $prefixed"
                StepDisplay(cleanObj, action, candidateDirections)
            }
            AttuneStepKind.TURN_IN -> {
                val rawTitle = explicitStepText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: explicitTitle?.takeUnless(::isInstructionalOrDirectionText)
                    ?: refId?.let { lookupQuestName(it, lookups, localeStrings) }?.takeUnless(::isInstructionalOrDirectionText)
                    ?: "Quest #${refId ?: 0}"
                val (cleanTitle, customAction) = cleanActionPrefix(rawTitle, "Turn in ")
                val action = explicitText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: customAction
                    ?: "Turn in $cleanTitle"
                val directions = explicitDirections
                    ?: explicitText?.takeIf(::isInstructionalOrDirectionText)
                    ?: refId?.let { localeStrings["Q2_$it"] }?.takeIf { it.isNotBlank() }
                StepDisplay(cleanTitle, action, directions)
            }
            AttuneStepKind.ITEM -> {
                val rawItem = explicitStepText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: explicitTitle?.takeUnless(::isInstructionalOrDirectionText)
                    ?: refId?.let { lookupItemName(it, lookups, localeStrings) }?.takeUnless(::isInstructionalOrDirectionText)
                    ?: "Item #${refId ?: 0}"
                val (cleanItem, customAction) = cleanActionPrefix(rawItem, "Obtain ", "Loot ", "Collect ", "Get ")
                val action = explicitText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: customAction
                    ?: "Obtain $cleanItem"
                val directions = explicitDirections
                    ?: explicitText?.takeIf(::isInstructionalOrDirectionText)
                StepDisplay(cleanItem, action, directions)
            }
            AttuneStepKind.TRAVEL -> {
                val rawDest = explicitStepText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: explicitTitle?.takeUnless(::isInstructionalOrDirectionText)
                    ?: zoneName?.takeIf { it.isNotBlank() }
                    ?: refId?.let { lookups.zones[it] ?: localeStrings["Z_$it"] }
                    ?: "Destination"
                val (cleanDest, customAction) = cleanActionPrefix(rawDest, "Travel to ", "Go to ")
                val action = explicitText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: customAction
                    ?: "Travel to $cleanDest"
                val directions = explicitDirections
                    ?: explicitText?.takeIf(::isInstructionalOrDirectionText)
                StepDisplay(cleanDest, action, directions)
            }
            AttuneStepKind.ATTUNE -> {
                val rawChain = explicitStepText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: explicitTitle?.takeUnless(::isInstructionalOrDirectionText)
                    ?: refId?.let { localeStrings["C_$it"] }
                    ?: "Prerequisite attunement"
                val (cleanChain, customAction) = cleanActionPrefix(rawChain, "Attune to ", "Complete ")
                val action = explicitText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: customAction
                    ?: "Complete $cleanChain"
                StepDisplay(cleanChain, action, explicitDirections)
            }
            AttuneStepKind.OBJECTIVE -> {
                val rawLabel = explicitStepText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: explicitTitle?.takeUnless(::isInstructionalOrDirectionText)
                    ?: explicitText?.takeUnless(::isInstructionalOrDirectionText)
                    ?: zoneName?.takeIf { it.isNotBlank() }?.let { "Objective in $it" }
                    ?: "Complete objective"
                val action = explicitText?.takeUnless(::isInstructionalOrDirectionText) ?: rawLabel
                val directions = explicitDirections
                    ?: explicitText?.takeIf(::isInstructionalOrDirectionText)
                StepDisplay(rawLabel, action, directions)
            }
            AttuneStepKind.REP -> {
                val (repTitle, repAction) = buildReputationStepDisplay(
                    stepTbl = stepTbl,
                    refId = refId,
                    explicitTitle = explicitTitle,
                    explicitText = explicitText,
                    explicitStepText = explicitStepText,
                    lookups = lookups,
                    localeStrings = localeStrings
                )
                StepDisplay(repTitle, repAction, explicitDirections)
            }
            AttuneStepKind.END -> {
                val action = explicitText ?: "Chain complete"
                val title = explicitTitle ?: "Done"
                StepDisplay(title, action, null)
            }
        }
    }

    private fun buildReputationStepDisplay(
        stepTbl: LuaDataVal.Table,
        refId: Int?,
        explicitTitle: String?,
        explicitText: String?,
        explicitStepText: String?,
        lookups: LookupTables,
        localeStrings: Map<String, String>
    ): Pair<String, String> {
        val explicitStanding = resolveExplicitReputationStanding(stepTbl, localeStrings)
        val thresholdStanding = parseReputationPointThreshold(stepTbl.getCI("ID_WOWHEAD"), localeStrings)
        val (titleStanding, titleFaction) = explicitTitle?.let(::extractStandingAndFactionFromText) ?: (null to null)
        val (stepStanding, stepFaction) = explicitStepText?.let(::extractStandingAndFactionFromText) ?: (null to null)
        val (textStanding, textFaction) = explicitText?.let(::extractStandingAndFactionFromText) ?: (null to null)
        val legacyStanding = resolveLegacyReputationStanding(stepTbl, localeStrings)

        // Prefer verified addon standing/threshold fields (never OFFSET), then localized STEP text,
        // then explicit title/text, then legacy fallback aliases.
        val standing = explicitStanding
            ?: thresholdStanding
            ?: stepStanding
            ?: titleStanding
            ?: textStanding
            ?: legacyStanding

        val explicitFactionField = stepTbl.stringCI("FACTION_NAME", "REP_FACTION", "REP_NAME", "REPUTATION_NAME")
            ?.let { stripWowColorCodes(resolveLocaleKeyIfPresent(it, localeStrings)).trim() }
            ?.takeIf(::isReadableFactionName)
        val cleanTitleFaction = titleFaction?.takeIf(::isReadableFactionName)
        val cleanStepFaction = stepFaction?.takeIf(::isReadableFactionName)
        val cleanTextFaction = textFaction?.takeIf(::isReadableFactionName)
        val lookedUpFaction = refId?.let { lookupFactionName(it, lookups, localeStrings) }
            ?.takeIf(::isReadableFactionName)

        // Prefer verified addon-provided faction names over fallback tables, and never invent a
        // synthetic "Faction #<id>" label from numeric thresholds or unresolved IDs.
        val resolvedFaction = explicitFactionField
            ?: cleanStepFaction
            ?: cleanTitleFaction
            ?: lookedUpFaction
            ?: cleanTextFaction

        val formatted = when {
            standing != null && !resolvedFaction.isNullOrBlank() -> "Reach $standing with $resolvedFaction"
            standing != null -> "Reach $standing reputation"
            !resolvedFaction.isNullOrBlank() -> {
                if (resolvedFaction.contains("reputation", ignoreCase = true) ||
                    resolvedFaction.startsWith("reach ", ignoreCase = true)
                ) {
                    resolvedFaction
                } else {
                    "Build reputation with $resolvedFaction"
                }
            }
            !explicitStepText.isNullOrBlank() && explicitStepText.trim().toIntOrNull() == null ->
                explicitStepText.trim()
            !explicitTitle.isNullOrBlank() && explicitTitle.trim().toIntOrNull() == null ->
                explicitTitle.trim()
            !explicitText.isNullOrBlank() && explicitText.trim().toIntOrNull() == null ->
                explicitText.trim()
            else -> "Reach required reputation"
        }

        val action = explicitText
            ?.takeIf { it.isNotBlank() && it.trim().toIntOrNull() == null && it.length > formatted.length }
            ?: formatted
        return formatted to action
    }

    private fun isReadableFactionName(candidate: String): Boolean {
        val trimmed = candidate.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.toIntOrNull() != null) return false
        if (trimmed.startsWith("faction #", ignoreCase = true)) return false
        if (canonicalStandingWordOrNull(trimmed) != null) return false
        return true
    }

    private fun resolveExplicitReputationStanding(
        stepTbl: LuaDataVal.Table,
        localeStrings: Map<String, String>
    ): String? {
        val explicitKeys = listOf(
            "STANDING", "FACTION_STANDING", "REP_STANDING", "STANDING_ID",
            "MIN_STANDING", "STANDING_MIN",
            "REQ_REP", "TARGET_REP", "FACTION_REP",
            "REP_LEVEL", "TIER", "RANK"
        )
        for (key in explicitKeys) {
            val parsed = parseReputationStandingLabel(stepTbl.getCI(key), localeStrings)
            if (parsed != null) return parsed
        }
        return null
    }

    private fun resolveLegacyReputationStanding(
        stepTbl: LuaDataVal.Table,
        localeStrings: Map<String, String>
    ): String? {
        // Note: OFFSET is intentionally excluded — in Attune Forever it is a baseline/display
        // offset (e.g. 42000 for Brood of Nozdormu or 3000 for Timbermaw Hold), NOT the required
        // target standing.
        val legacyKeys = listOf(
            "ID_WOWHEAD_EXT", "EXT", "QTY", "QUANTITY",
            "SUBTYPE", "AMOUNT", "COUNT", "MIN", "EXTRA",
            "GOAL", "PARAM", "THRESHOLD",
            "VALUE", "VAL", "REP", "REPUTATION", "LEVEL", "LVL"
        )
        for (key in legacyKeys) {
            val parsed = parseReputationStandingLabel(stepTbl.getCI(key), localeStrings)
            if (parsed != null) return parsed
        }
        return null
    }

    /**
     * Parses WoW Classic / Attune Forever reputation point thresholds as used in `ID_WOWHEAD`
     * on `TYPE="Rep"` records (`"0"` = Neutral, `"3000"` = Friendly, `"9000"` = Honored,
     * `"21000"` = Revered, `"42000"` = Exalted). Intentionally does NOT treat small integers
     * `1..8` as standing enum values to avoid misinterpreting unknown thresholds.
     */
    private fun parseReputationPointThreshold(
        rawVal: LuaDataVal?,
        localeStrings: Map<String, String>
    ): String? {
        if (rawVal == null || rawVal is LuaDataVal.Nil) return null
        fun fromThreshold(points: Int): String? = when (points) {
            -42000 -> "Hated"
            -6000 -> "Hostile"
            -3000 -> "Unfriendly"
            0 -> "Neutral"
            3000 -> "Friendly"
            9000 -> "Honored"
            21000 -> "Revered"
            42000 -> "Exalted"
            else -> null
        }
        return when (rawVal) {
            is LuaDataVal.Num -> if (rawVal.value.isFinite() && rawVal.value % 1.0 == 0.0) {
                fromThreshold(rawVal.value.toInt())
            } else {
                null
            }
            is LuaDataVal.Str -> {
                val resolved = stripWowColorCodes(resolveLocaleKeyIfPresent(rawVal.value, localeStrings)).trim()
                if (resolved.isEmpty()) return null
                resolved.toIntOrNull()?.let(::fromThreshold) ?: canonicalStandingWordOrNull(resolved)
            }
            else -> null
        }
    }

    private fun parseReputationStandingLabel(
        rawVal: LuaDataVal?,
        localeStrings: Map<String, String>
    ): String? {
        if (rawVal == null || rawVal is LuaDataVal.Nil) return null
        fun fromNumber(num: Int): String? = when (num) {
            -42000 -> "Hated"
            -6000 -> "Hostile"
            -3000 -> "Unfriendly"
            0 -> "Neutral"
            1 -> "Hated"
            2 -> "Hostile"
            3 -> "Unfriendly"
            4 -> "Neutral"
            5 -> "Friendly"
            6 -> "Honored"
            7 -> "Revered"
            8 -> "Exalted"
            3000 -> "Friendly"
            9000 -> "Honored"
            21000 -> "Revered"
            42000 -> "Exalted"
            else -> null
        }
        return when (rawVal) {
            is LuaDataVal.Num -> fromNumber(rawVal.value.toInt())
            is LuaDataVal.Str -> {
                val resolved = stripWowColorCodes(resolveLocaleKeyIfPresent(rawVal.value, localeStrings)).trim()
                if (resolved.isEmpty()) return null
                resolved.toIntOrNull()?.let { return fromNumber(it) }
                val labelIndex = Regex("""^(?:FACTION_STANDING_LABEL|STANDING_)([1-8])$""", RegexOption.IGNORE_CASE)
                    .matchEntire(resolved)
                    ?.groupValues
                    ?.getOrNull(1)
                    ?.toIntOrNull()
                if (labelIndex != null) return fromNumber(labelIndex)
                canonicalStandingWordOrNull(resolved)
            }
            else -> null
        }
    }

    private fun canonicalStandingWordOrNull(raw: String): String? =
        when (raw.trim().lowercase(Locale.ROOT)) {
            "hated" -> "Hated"
            "hostile" -> "Hostile"
            "unfriendly" -> "Unfriendly"
            "neutral" -> "Neutral"
            "friendly" -> "Friendly"
            "honored", "honoured" -> "Honored"
            "revered" -> "Revered"
            "exalted" -> "Exalted"
            else -> null
        }

    private fun extractStandingAndFactionFromText(text: String): Pair<String?, String?> {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return null to null
        val match = STANDING_WORD_REGEX.find(cleaned) ?: return null to cleaned
        val standing = canonicalStandingWordOrNull(match.value)
        var remainder = (cleaned.substring(0, match.range.first) + " " + cleaned.substring(match.range.last + 1))
            .replace(Regex("""\(\s*\)"""), " ")
            .replace(Regex("""\[\s*]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val leadingNoise = Regex("""^(?:(?:reach|get|attain|earn|gain|build|reputation|rep|standing|with|to)\b|[-:–—·,()\[\]])+\s*""", RegexOption.IGNORE_CASE)
        val trailingNoise = Regex("""\s*(?:(?:reputation|rep|standing|with)\b|[-:–—·,()\[\]])+$""", RegexOption.IGNORE_CASE)
        var prev: String
        do {
            prev = remainder
            remainder = remainder.replace(leadingNoise, "").replace(trailingNoise, "").trim()
        } while (remainder != prev)
        return standing to remainder.takeIf { it.isNotBlank() }
    }

    private fun lookupFactionName(id: Int, lookups: LookupTables, locale: Map<String, String>): String? =
        lookups.factions[id]
            ?: locale["F1_$id"]
            ?: locale["F_$id"]
            ?: locale["R1_$id"]
            ?: locale["R_$id"]
            ?: locale["REP_$id"]
            ?: locale["FACTION_$id"]
            ?: KNOWN_WOW_FACTION_NAMES[id]

    private fun lookupQuestName(id: Int, lookups: LookupTables, locale: Map<String, String>): String? =
        lookups.quests[id]
            ?: locale["Q1_$id"]
            ?: locale["Q_$id"]
            ?: locale["T1_$id"]
            ?: locale["QUEST_$id"]

    private fun lookupNpcName(id: Int, lookups: LookupTables, locale: Map<String, String>): String? =
        lookups.npcs[id]
            ?: locale["N1_$id"]
            ?: locale["N_$id"]
            ?: locale["NPC_$id"]

    private fun lookupObjectName(id: Int, lookups: LookupTables, locale: Map<String, String>): String? =
        lookups.objects[id]
            ?: locale["O1_$id"]
            ?: locale["O_$id"]
            ?: locale["S1_$id"]
            ?: locale["S_$id"]
            ?: locale["C1_$id"]
            ?: locale["C_$id"]
            ?: locale["CLICK_$id"]

    private fun lookupItemName(id: Int, lookups: LookupTables, locale: Map<String, String>): String? =
        lookups.items[id]
            ?: locale["I1_$id"]
            ?: locale["I_$id"]
            ?: locale["ITEM_$id"]

    private fun resolveLocaleKeyIfPresent(raw: String, localeStrings: Map<String, String>): String =
        localeStrings[raw] ?: raw

    private fun collectIdNameMap(table: LuaDataVal.Table, out: MutableMap<Int, String>) {
        table.mapEntries.forEach { (k, v) ->
            val id = k.toIntOrNull() ?: return@forEach
            val name = when (v) {
                is LuaDataVal.Str -> v.value.trim()
                is LuaDataVal.Table -> v.stringCI("NAME", "TITLE", "LABEL").orEmpty()
                else -> ""
            }
            if (name.isNotBlank()) out[id] = stripWowColorCodes(name)
        }
        table.arrayItems.forEach { item ->
            val tbl = item as? LuaDataVal.Table ?: return@forEach
            val id = tbl.intCI("ID", "QUEST_ID", "NPC_ID", "ZONE_ID", "ITEM_ID", "FACTION_ID", "REP_ID") ?: return@forEach
            val name = tbl.stringCI("NAME", "TITLE", "LABEL") ?: return@forEach
            out[id] = stripWowColorCodes(name)
        }
    }

    private data class ParsedRawStep(
        val stepKey: String,
        val stepKind: AttuneStepKind,
        val prereqs: List<String>,
        val prerequisiteMode: AttunePrerequisiteMode = AttunePrerequisiteMode.ALL,
        val isOrChoice: Boolean = false,
        val stage: Int? = null,
        val refType: AttuneStepRefType,
        val refId: Int?,
        val questId: Int?,
        val explicitLevel: Int?,
        val ceilingLevel: Int? = null,
        val factionGate: WowFaction?,
        val classGate: WowClass?,
        val allowedClasses: Set<WowClass> = emptySet(),
        val questTitle: String,
        val actionSummary: String,
        val zoneName: String?,
        val giverHint: String?,
        val directions: String? = null,
        val iconName: String? = null
    )
}
