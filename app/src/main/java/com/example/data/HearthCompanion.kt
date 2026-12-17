package com.example.data

import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterProfessionEntry
import com.example.domain.EquippedSlotItem
import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.ItemDisplayResolver
import com.example.domain.ItemRarity
import com.example.domain.MarketAlert
import com.example.domain.MarketAlertKind
import com.example.domain.MarketAlertSummary
import com.example.domain.MarketItemSnapshot
import com.example.domain.SimConfig
import com.example.domain.WowClass
import com.example.domain.formatGoldCompact
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * First-seen and latest observed baseline per character so Maru accurately distinguishes
 * a confirmed crossing (e.g. Alchemy 224 -> 226) from meeting an already-skilled character (e.g. 230).
 */
data class CharacterHearthBaseline(
    val characterKey: String,
    val characterId: String,
    val firstSeenEpochMs: Long,
    val firstSeenLevel: Int,
    val lastObservedLevel: Int,
    val firstSeenProfessionSkills: Map<String, Int> = emptyMap(),
    val lastObservedProfessionSkills: Map<String, Int> = emptyMap(),
    val lastBankImportHash: String? = null,
    val lastBankObservedEpochMs: Long? = null
)

enum class SketchbookMemoryKind {
    GEAR_CHANGE,
    LEVEL_UP,
    PROFESSION_MILESTONE,
    PROFESSION_GAIN,
    BANK_INSIGHT,
    FRIEND_PAIRED
}

/**
 * Immutable dated entry in Maru's sketchbook. Gear memories capture the exact outgoing and incoming
 * items plus the exact score breakdown at the time of observation, so later upgrades never alter
 * earlier comparisons.
 */
data class SketchbookMemoryRecord(
    val id: String,
    val characterId: String,
    val characterKey: String,
    val characterName: String,
    val wowClass: WowClass,
    val observedAtEpochMs: Long,
    val kind: SketchbookMemoryKind,
    val headline: String,
    val caption: String,
    val incomingItem: EquippedSlotItem? = null,
    val outgoingItem: EquippedSlotItem? = null,
    val scoreRoleLabel: String? = null,
    val scoreDeltaPoints: Double? = null,
    val statBreakdown: List<Pair<String, Double>> = emptyList(),
    val alternateRoleLabel: String? = null,
    val alternateDeltaPoints: Double? = null,
    val professionName: String? = null,
    val oldSkill: Int? = null,
    val newSkill: Int? = null,
    val oldLevel: Int? = null,
    val newLevel: Int? = null,
    val isMilestoneCrossing: Boolean = false,
    val recipeId: Int? = null,
    val recipeName: String? = null,
    val recipeGainCopper: Long? = null
)

enum class HearthKeepsakeCategory(
    val displayTitle: String,
    val subtitle: String
) {
    LEVEL_MILESTONES(
        displayTitle = "Level Milestones (20 / 40 / 60)",
        subtitle = "Earned as your hero crosses Classic's iconic leveling landmarks"
    ),
    PROFESSION_MASTERY(
        displayTitle = "Profession Mastery (300/300)",
        subtitle = "Awarded for reaching 300/300 in any primary or secondary profession"
    ),
    EPIC_GEAR(
        displayTitle = "Epic Gear",
        subtitle = "Claimed upon equipping your first purple-quality relic"
    )
}

enum class HearthKeepsakeLayer(val zIndex: Int) {
    BACKGROUND(0), // wall, window, rafter, wooden pillar, mantel
    MIDGROUND(1),  // fireplace interior, stone hearth ledge, firewood, floor, rug edge
    FOREGROUND(2)  // wooden table, bench edge, desk beside candle
}

/**
 * Hearth keepsake progression milestones (16 total: Level 20/40/60, 300/300 across all 12 Classic
 * primary & secondary professions, and First Epic Equipped).
 *
 * ## Painterly WebP Sprite Asset Checklist (`app/src/main/res/drawable-nodpi/`)
 * Drop matching transparent-background hand-painted WebP cutouts matching `img_maru_campfire_quiet_sleep.webp`
 * (`1280×714`, warm dark-fantasy palette: `#1A1410` shadows, `#E8A44C` firelight highlights, soft dark-umber
 * ink outlines, warm firelight coming from the center-left hearth) directly into `res/drawable-nodpi/`.
 * `HearthRoomKeepsakeOverlay` discovers each drawable automatically by [spriteDrawableName] with zero
 * Kotlin edits required. Milestones without a raster sprite stay clean on the Hearth painting until added.
 *
 * | Filename (`res/drawable-nodpi/`)            | Target Size | Anchor `(x, y)`  | Perspective & Lighting Notes |
 * |---------------------------------------------|-------------|------------------|------------------------------|
 * | `keepsake_level_20_satchel.webp`            | 256×256 px  | `(0.24, 0.67)`   | 3/4 eye-level leather satchel + bronze compass resting on stone hearth edge beside woven rug; firelight from upper-right |
 * | `keepsake_level_40_bridle.webp`             | 256×320 px  | `(0.14, 0.43)`   | Hanging front-3/4 braided leather bridle + brass stirrup on wooden pillar peg left of fireplace; warm right rim light |
 * | `keepsake_level_60_crest.webp`              | 320×256 px  | `(0.42, 0.14)`   | Front-facing gilded dragonkin wall crest mounted centered above stone mantel; upward warm candle/fire underglow |
 * | `keepsake_prof_alchemy_300.webp`            | 256×288 px  | `(0.63, 0.56)`   | 3/4 tabletop ornate crystal alembic + golden flask on back corner of wooden table; firelight left, candle glow right |
 * | `keepsake_prof_herbalism_300.webp`          | 256×288 px  | `(0.56, 0.12)`   | Hanging dried Black Lotus & Golden Sansam herb bundle suspended from upper timber rafter; warm lantern rim from right |
 * | `keepsake_prof_mining_300.webp`             | 256×224 px  | `(0.56, 0.46)`   | 3/4 Arcanite bar + glowing thorium geode resting on stone hearth ledge right of fire; strong warm left firelight |
 * | `keepsake_prof_blacksmithing_300.webp`      | 288×256 px  | `(0.64, 0.49)`   | Compact dwarven iron anvil + arcanite hammer on wooden floor right of fireplace; low 3/4 angle, firelight left |
 * | `keepsake_prof_engineering_300.webp`        | 256×256 px  | `(0.08, 0.36)`   | Brass gyroscope + tiny tinkered repair bot on left stone window sill; cool blue window backlight + warm right hearth rim |
 * | `keepsake_prof_enchanting_300.webp`         | 256×256 px  | `(0.54, 0.63)`   | Floating runed arcanite rod hovering over a Large Brilliant Shard on dark velvet cushion on table; subtle violet-gold glow |
 * | `keepsake_prof_tailoring_300.webp`          | 288×320 px  | `(0.88, 0.60)`   | Embroidered silver-blue Mooncloth tapestry draped naturally over the right bench/table edge; warm candle rim |
 * | `keepsake_prof_leatherworking_300.webp`     | 320×224 px  | `(0.31, 0.72)`   | Flat floor-perspective cured Devilsaur hide rug layered beside the woven hearth rug; foreshortened oval, soft firelight |
 * | `keepsake_prof_skinning_300.webp`           | 256×224 px  | `(0.58, 0.41)`   | Curved skinner's knife + stitched pelt roll leaning beside hearth firewood/bucket; warm orange fire bounce from left |
 * | `keepsake_prof_cooking_300.webp`            | 256×256 px  | `(0.41, 0.35)`   | Cast-iron simmering kettle hanging from iron swing-arm hook inside fireplace; strong orange flame underglow |
 * | `keepsake_prof_fishing_300.webp`            | 224×384 px  | `(0.18, 0.46)`   | Tall bamboo fishing rod + woven creel leaning diagonally by left window frame/pillar; cool left light, warm right rim |
 * | `keepsake_prof_first_aid_300.webp`          | 256×224 px  | `(0.47, 0.84)`   | Linen medic satchel + neat Runecloth bandage rolls tucked under front table corner; subdued warm shadow lighting |
 * | `keepsake_epic_gear_tome.webp`              | 288×256 px  | `(0.84, 0.72)`   | 3/4 tabletop violet-runed relic tome resting on wooden desk beside candle; warm golden candle rim + subtle violet runes |
 */
enum class HearthKeepsakeKind(
    val defaultTitle: String,
    val spriteDrawableName: String,
    val category: HearthKeepsakeCategory,
    val layer: HearthKeepsakeLayer,
    val xFraction: Float,
    val yFraction: Float,
    val sizeScale: Float,
    val hasGroundContactShadow: Boolean,
    val unlockRequirement: String,
    val placementLabel: String,
    val flavorText: String,
    val professionCanonicalName: String? = null
) {
    LEVEL_20_SATCHEL(
        defaultTitle = "Adventurer's Satchel & Bronze Compass",
        spriteDrawableName = "keepsake_level_20_satchel",
        category = HearthKeepsakeCategory.LEVEL_MILESTONES,
        layer = HearthKeepsakeLayer.MIDGROUND,
        xFraction = 0.24f,
        yFraction = 0.67f,
        sizeScale = 1.00f,
        hasGroundContactShadow = true,
        unlockRequirement = "Reach Level 20",
        placementLabel = "Stone hearth edge beside the woven rug",
        flavorText = "Weathered leather and a steady bronze needle that always points back to the inn."
    ),
    LEVEL_40_BRIDLE(
        defaultTitle = "Braided Leather Bridle & Brass Stirrup",
        spriteDrawableName = "keepsake_level_40_bridle",
        category = HearthKeepsakeCategory.LEVEL_MILESTONES,
        layer = HearthKeepsakeLayer.BACKGROUND,
        xFraction = 0.14f,
        yFraction = 0.43f,
        sizeScale = 1.02f,
        hasGroundContactShadow = false,
        unlockRequirement = "Reach Level 40",
        placementLabel = "Peg on the wooden pillar left of the fireplace",
        flavorText = "Hung on a sturdy peg after your first swift ride across Azeroth."
    ),
    LEVEL_60_CREST(
        defaultTitle = "Gilded Dragonkin Crest",
        spriteDrawableName = "keepsake_level_60_crest",
        category = HearthKeepsakeCategory.LEVEL_MILESTONES,
        layer = HearthKeepsakeLayer.BACKGROUND,
        xFraction = 0.42f,
        yFraction = 0.14f,
        sizeScale = 1.12f,
        hasGroundContactShadow = false,
        unlockRequirement = "Reach Level 60",
        placementLabel = "Centered above the stone fireplace mantel",
        flavorText = "Burnished gold hammered for veterans of Blackrock Spire and beyond."
    ),
    PROF_ALCHEMY_300(
        defaultTitle = "Ornate Crystal Alembic & Golden Flask",
        spriteDrawableName = "keepsake_prof_alchemy_300",
        category = HearthKeepsakeCategory.PROFESSION_MASTERY,
        layer = HearthKeepsakeLayer.FOREGROUND,
        xFraction = 0.63f,
        yFraction = 0.56f,
        sizeScale = 1.02f,
        hasGroundContactShadow = true,
        unlockRequirement = "Alchemy 300/300",
        placementLabel = "Back corner of the wooden table",
        flavorText = "Distilled over Scholomance flames until every drop gleams pure gold.",
        professionCanonicalName = "Alchemy"
    ),
    PROF_HERBALISM_300(
        defaultTitle = "Dried Black Lotus & Golden Sansam Bundle",
        spriteDrawableName = "keepsake_prof_herbalism_300",
        category = HearthKeepsakeCategory.PROFESSION_MASTERY,
        layer = HearthKeepsakeLayer.BACKGROUND,
        xFraction = 0.56f,
        yFraction = 0.12f,
        sizeScale = 1.02f,
        hasGroundContactShadow = false,
        unlockRequirement = "Herbalism 300/300",
        placementLabel = "Hanging from the upper timber rafter",
        flavorText = "Rare petals plucked at dawn in Winterspring and the Eastern Plaguelands.",
        professionCanonicalName = "Herbalism"
    ),
    PROF_MINING_300(
        defaultTitle = "Arcanite Bar & Thorium Geode",
        spriteDrawableName = "keepsake_prof_mining_300",
        category = HearthKeepsakeCategory.PROFESSION_MASTERY,
        layer = HearthKeepsakeLayer.MIDGROUND,
        xFraction = 0.56f,
        yFraction = 0.46f,
        sizeScale = 0.92f,
        hasGroundContactShadow = true,
        unlockRequirement = "Mining 300/300",
        placementLabel = "Stone hearth ledge right of the fire",
        flavorText = "Rich thorium crystal humming quietly beside a forged arcanite ingot.",
        professionCanonicalName = "Mining"
    ),
    PROF_BLACKSMITHING_300(
        defaultTitle = "Dwarven Anvil & Arcanite Hammer",
        spriteDrawableName = "keepsake_prof_blacksmithing_300",
        category = HearthKeepsakeCategory.PROFESSION_MASTERY,
        layer = HearthKeepsakeLayer.MIDGROUND,
        xFraction = 0.64f,
        yFraction = 0.49f,
        sizeScale = 0.98f,
        hasGroundContactShadow = true,
        unlockRequirement = "Blacksmithing 300/300",
        placementLabel = "Wooden floor right of the fireplace",
        flavorText = "Ironforge steel scarred by a thousand masterwork strikes.",
        professionCanonicalName = "Blacksmithing"
    ),
    PROF_ENGINEERING_300(
        defaultTitle = "Brass Gyroscope & Tinkered Repair Bot",
        spriteDrawableName = "keepsake_prof_engineering_300",
        category = HearthKeepsakeCategory.PROFESSION_MASTERY,
        layer = HearthKeepsakeLayer.BACKGROUND,
        xFraction = 0.08f,
        yFraction = 0.36f,
        sizeScale = 0.96f,
        hasGroundContactShadow = true,
        unlockRequirement = "Engineering 300/300",
        placementLabel = "Left window sill",
        flavorText = "Ticking copper gears that only occasionally puff goblin smoke.",
        professionCanonicalName = "Engineering"
    ),
    PROF_ENCHANTING_300(
        defaultTitle = "Floating Runed Rod & Brilliant Shard",
        spriteDrawableName = "keepsake_prof_enchanting_300",
        category = HearthKeepsakeCategory.PROFESSION_MASTERY,
        layer = HearthKeepsakeLayer.FOREGROUND,
        xFraction = 0.54f,
        yFraction = 0.63f,
        sizeScale = 0.96f,
        hasGroundContactShadow = true,
        unlockRequirement = "Enchanting 300/300",
        placementLabel = "Velvet cushion on the table",
        flavorText = "Arcanite runes drifting gently above a Large Brilliant Shard.",
        professionCanonicalName = "Enchanting"
    ),
    PROF_TAILORING_300(
        defaultTitle = "Embroidered Mooncloth Tapestry",
        spriteDrawableName = "keepsake_prof_tailoring_300",
        category = HearthKeepsakeCategory.PROFESSION_MASTERY,
        layer = HearthKeepsakeLayer.FOREGROUND,
        xFraction = 0.88f,
        yFraction = 0.60f,
        sizeScale = 1.04f,
        hasGroundContactShadow = false,
        unlockRequirement = "Tailoring 300/300",
        placementLabel = "Draped over the right bench & table edge",
        flavorText = "Silver-threaded felcloth purified beneath a quiet moonwell.",
        professionCanonicalName = "Tailoring"
    ),
    PROF_LEATHERWORKING_300(
        defaultTitle = "Cured Devilsaur Hide Rug",
        spriteDrawableName = "keepsake_prof_leatherworking_300",
        category = HearthKeepsakeCategory.PROFESSION_MASTERY,
        layer = HearthKeepsakeLayer.MIDGROUND,
        xFraction = 0.31f,
        yFraction = 0.72f,
        sizeScale = 1.04f,
        hasGroundContactShadow = true,
        unlockRequirement = "Leatherworking 300/300",
        placementLabel = "Layered beside the hearth rug",
        flavorText = "Tanned Un'Goro leather stitched tight enough to turn a dragon's claw.",
        professionCanonicalName = "Leatherworking"
    ),
    PROF_SKINNING_300(
        defaultTitle = "Curved Skinner's Knife & Stitched Pelt Roll",
        spriteDrawableName = "keepsake_prof_skinning_300",
        category = HearthKeepsakeCategory.PROFESSION_MASTERY,
        layer = HearthKeepsakeLayer.MIDGROUND,
        xFraction = 0.58f,
        yFraction = 0.41f,
        sizeScale = 0.94f,
        hasGroundContactShadow = true,
        unlockRequirement = "Skinning 300/300",
        placementLabel = "Beside the firewood stack",
        flavorText = "Honed to a razor curve from Finkle's favorite workshop.",
        professionCanonicalName = "Skinning"
    ),
    PROF_COOKING_300(
        defaultTitle = "Simmering Cast-Iron Kettle",
        spriteDrawableName = "keepsake_prof_cooking_300",
        category = HearthKeepsakeCategory.PROFESSION_MASTERY,
        layer = HearthKeepsakeLayer.MIDGROUND,
        xFraction = 0.41f,
        yFraction = 0.35f,
        sizeScale = 0.96f,
        hasGroundContactShadow = false,
        unlockRequirement = "Cooking 300/300",
        placementLabel = "Swing-arm hook inside the fireplace",
        flavorText = "Bubbling warmly with Chimaerok seasoning and Nightfin broth.",
        professionCanonicalName = "Cooking"
    ),
    PROF_FISHING_300(
        defaultTitle = "Master Angler's Bamboo Rod & Creel",
        spriteDrawableName = "keepsake_prof_fishing_300",
        category = HearthKeepsakeCategory.PROFESSION_MASTERY,
        layer = HearthKeepsakeLayer.BACKGROUND,
        xFraction = 0.18f,
        yFraction = 0.46f,
        sizeScale = 1.06f,
        hasGroundContactShadow = true,
        unlockRequirement = "Fishing 300/300",
        placementLabel = "Leaning by the left window frame",
        flavorText = "Nat Pagle's blessing wrapped around a well-traveled Stranglethorn pole.",
        professionCanonicalName = "Fishing"
    ),
    PROF_FIRST_AID_300(
        defaultTitle = "Linen Medic Satchel & Runecloth Bandages",
        spriteDrawableName = "keepsake_prof_first_aid_300",
        category = HearthKeepsakeCategory.PROFESSION_MASTERY,
        layer = HearthKeepsakeLayer.FOREGROUND,
        xFraction = 0.47f,
        yFraction = 0.84f,
        sizeScale = 0.98f,
        hasGroundContactShadow = true,
        unlockRequirement = "First Aid 300/300",
        placementLabel = "Tucked under the table corner",
        flavorText = "Fresh Heavy Runecloth rolls ready before the next raid pull.",
        professionCanonicalName = "First Aid"
    ),
    EPIC_GEAR_TOME(
        defaultTitle = "Violet-Runed Relic Tome",
        spriteDrawableName = "keepsake_epic_gear_tome",
        category = HearthKeepsakeCategory.EPIC_GEAR,
        layer = HearthKeepsakeLayer.FOREGROUND,
        xFraction = 0.84f,
        yFraction = 0.72f,
        sizeScale = 1.06f,
        hasGroundContactShadow = true,
        unlockRequirement = "Equip your first Epic item",
        placementLabel = "Wooden desk beside the candle",
        flavorText = "Bound in arcane violet ink to mark your first true epic treasure."
    );

    companion object {
        val painterOrdered: List<HearthKeepsakeKind> =
            entries.sortedWith(compareBy<HearthKeepsakeKind> { it.layer.zIndex }.thenBy { it.ordinal })

        fun forProfession(canonicalName: String): HearthKeepsakeKind? =
            entries.firstOrNull { it.professionCanonicalName.equals(canonicalName, ignoreCase = true) }
    }
}

/**
 * Rare permanent object placed around the tavern hearth for Level 20/40/60 milestones,
 * 300/300 profession mastery, or equipping your first Epic item. Always records whether
 * the milestone was witnessed crossing the threshold or sighted on baseline import.
 */
data class HearthKeepsakeRecord(
    val id: String,
    val kind: HearthKeepsakeKind,
    val title: String,
    val story: String,
    val characterId: String,
    val characterName: String,
    val professionName: String? = null,
    val observedValue: Int? = null,
    val earnedAtEpochMs: Long,
    val isBaselineSighting: Boolean = false
)

enum class HearthArrivalKind {
    FIRST_MEETING,
    MILESTONE_LEVEL,
    CONFIRMED_GEAR,
    STANDARD_LEVEL,
    PROFESSION_MILESTONE,
    WATCH_PRICE_SWING,
    BANK_INSIGHT,
    LUA_PROGRESS,
    FIRST_PAIRING,
    WELCOME_BACK,
    QUIET_SLEEP
}

enum class HearthDogPose {
    QUIET_SLEEP,
    ATTENTIVE_CLASS
}

data class HearthArrivalVerdict(
    val kind: HearthArrivalKind,
    val dogPose: HearthDogPose,
    val arrivalKey: String? = null,
    val headline: String? = null,
    val detail: String? = null,
    val actionLabel: String? = null,
    val gearChange: ResolvedGearChange? = null,
    val gearEvaluation: GearChangeEvaluation? = null,
    val keepsakeEarned: HearthKeepsakeRecord? = null,
    val memoryLinked: SketchbookMemoryRecord? = null,
    val watchAlert: MarketAlert? = null
) {
    val isQuietCaptionFree: Boolean
        get() = kind == HearthArrivalKind.QUIET_SLEEP
}

data class ProfessionObservationOutcome(
    val updatedBaseline: CharacterHearthBaseline,
    val newMemories: List<SketchbookMemoryRecord>,
    val newKeepsakes: List<HearthKeepsakeRecord>,
    val milestoneCrossingMemory: SketchbookMemoryRecord?,
    val milestoneKeepsake: HearthKeepsakeRecord?
)

object HearthCompanion {

    private val PROFESSION_MILESTONE_THRESHOLDS = listOf(75, 150, 225, 300)
    const val WELCOME_BACK_GAP_MS: Long = 7L * 24L * 60L * 60L * 1000L
    const val ACTIVE_EVENT_AWAKE_WINDOW_MS: Long = 60L * 60L * 1000L
    const val EXTENDED_IDLE_SLEEP_MS: Long = 2L * 60L * 60L * 1000L

    fun formatHearthDate(epochMs: Long): String {
        if (epochMs <= 0L) return "Unknown date"
        val fmt = SimpleDateFormat("MMMM d, yyyy", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }
        return fmt.format(Date(epochMs))
    }

    fun formatHearthShortDate(epochMs: Long): String {
        if (epochMs <= 0L) return ""
        val fmt = SimpleDateFormat("MMM d, yyyy", Locale.US).apply {
            timeZone = TimeZone.getDefault()
        }
        return fmt.format(Date(epochMs))
    }

    private fun firstWordName(name: String): String =
        name.trim().substringBefore(' ').ifBlank { name.trim().ifBlank { "Hero" } }

    fun computeBankInventoryHash(
        ownedMaterials: Map<Int, Int>,
        presentMaterialIds: Set<Int> = emptySet()
    ): String? {
        val nonZero = ownedMaterials.entries
            .filter { it.key > 0 && it.value > 0 }
            .sortedBy { it.key }
        val presentOnly = presentMaterialIds
            .filter { it > 0 && (ownedMaterials[it] ?: 0) <= 0 }
            .sorted()
        if (nonZero.isEmpty() && presentOnly.isEmpty()) return null
        val exactPayload = nonZero.joinToString(",") { "${it.key}:${it.value}" }
        val presentPayload = if (presentOnly.isEmpty()) "" else "|p:${presentOnly.joinToString(",")}"
        val digest = MessageDigest.getInstance("SHA-256")
            .digest((exactPayload + presentPayload).toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun keepsakeId(kind: HearthKeepsakeKind, charKey: String): String =
        "keepsake|${kind.name.lowercase(Locale.ROOT)}|$charKey"

    /**
     * Evaluates all 16 Hearth progression milestones (Level 20/40/60, 300/300 primary & secondary
     * professions, and First Epic Equipped) from a character's synced Armory/profile state.
     * Already-persisted keepsakes in [existingKeepsakes] are never revoked on partial syncs.
     */
    fun evaluateCharacterKeepsakes(
        hero: ForeverCharacter,
        professions: List<CharacterProfessionEntry> = emptyList(),
        existingKeepsakes: Map<String, HearthKeepsakeRecord> = emptyMap(),
        previousLevel: Int? = null,
        previousEquippedItems: List<EquippedSlotItem>? = null,
        previousProfessionSkills: Map<String, Int>? = null,
        nowMs: Long
    ): List<HearthKeepsakeRecord> {
        val charKey = CampfireMemory.key(hero)
        val earned = mutableListOf<HearthKeepsakeRecord>()
        val dateText = formatHearthDate(nowMs)

        fun maybeAdd(
            kind: HearthKeepsakeKind,
            isCrossing: Boolean,
            story: String,
            professionName: String? = null,
            observedValue: Int? = null
        ) {
            val id = keepsakeId(kind, charKey)
            val existing = existingKeepsakes[id]
            // Preserve existing confirmed keepsakes; allow a confirmed crossing to upgrade an earlier baseline sighting.
            if (existing != null && (!existing.isBaselineSighting || !isCrossing)) return
            earned += HearthKeepsakeRecord(
                id = id,
                kind = kind,
                title = kind.defaultTitle,
                story = story,
                characterId = hero.id,
                characterName = hero.name,
                professionName = professionName,
                observedValue = observedValue,
                earnedAtEpochMs = nowMs,
                isBaselineSighting = !isCrossing
            )
        }

        // 1. Level Milestones: 20, 40, 60
        listOf(
            20 to HearthKeepsakeKind.LEVEL_20_SATCHEL,
            40 to HearthKeepsakeKind.LEVEL_40_BRIDLE,
            60 to HearthKeepsakeKind.LEVEL_60_CREST
        ).forEach { (threshold, kind) ->
            if (hero.level >= threshold) {
                val crossed = previousLevel != null && previousLevel < threshold
                val story = if (crossed) {
                    "${hero.name} reached Level $threshold ($previousLevel → ${hero.level}) on $dateText."
                } else {
                    "Maru noted ${hero.name} at Level ${hero.level} on $dateText."
                }
                maybeAdd(
                    kind = kind,
                    isCrossing = crossed,
                    story = story,
                    observedValue = hero.level
                )
            }
        }

        // 2. Profession Mastery: 300/300 for any Classic primary or secondary profession
        professions.forEach { entry ->
            val canonical = GuildPlanning.canonicalProfessionName(entry.name)
            val skill = entry.skillLevel.coerceAtLeast(0)
            if (canonical.isBlank() || skill < 300) return@forEach
            val kind = HearthKeepsakeKind.forProfession(canonical) ?: return@forEach
            val priorSkill = previousProfessionSkills?.get(canonical)
            val crossed = priorSkill != null && priorSkill < 300
            val story = if (crossed) {
                "${hero.name} mastered $canonical 300/300 ($priorSkill → $skill) on $dateText."
            } else {
                "Maru first saw ${hero.name} at $canonical $skill/300 on $dateText."
            }
            maybeAdd(
                kind = kind,
                isCrossing = crossed,
                story = story,
                professionName = canonical,
                observedValue = skill
            )
        }

        // 3. First Epic Equipped: at least 1 equipped slot with Epic (purple) quality
        val epicItem = hero.equippedItems.firstOrNull { it.rarity == ItemRarity.EPIC }
        if (epicItem != null) {
            val hadPriorEpic = previousEquippedItems?.any { it.rarity == ItemRarity.EPIC } == true
            val crossed = previousEquippedItems != null && !hadPriorEpic
            val itemLabel = epicItem.name.ifBlank { "${epicItem.slot.label} relic" }
            val story = if (crossed) {
                "${hero.name} equipped first Epic relic ($itemLabel) on $dateText."
            } else {
                "Maru first saw ${hero.name} wearing Epic gear ($itemLabel) on $dateText."
            }
            maybeAdd(
                kind = HearthKeepsakeKind.EPIC_GEAR_TOME,
                isCrossing = crossed,
                story = story,
                observedValue = epicItem.itemLevel.takeIf { it > 0 }
            )
        }

        return earned
    }

    /**
     * Observes a character's verified profession skills against their [existingBaseline].
     * - First sighting of a profession at 300/300 records an honest baseline keepsake
     *   without a celebration greeting.
     * - Crossing 300/300 from below (e.g. 299 -> 300) earns a confirmed mastery keepsake
     *   and sketchbook milestone memory.
     * - Crossing 75/150/225 still records sketchbook memories, while Hearth keepsakes are
     *   reserved strictly for 300/300 profession mastery.
     * - Identical re-syncs emit zero memories and zero keepsakes.
     */
    fun observeProfessions(
        hero: ForeverCharacter,
        entries: List<CharacterProfessionEntry>,
        existingBaseline: CharacterHearthBaseline?,
        existingKeepsakes: Map<String, HearthKeepsakeRecord>,
        nowMs: Long
    ): ProfessionObservationOutcome {
        val charKey = CampfireMemory.key(hero)
        val base = existingBaseline ?: CharacterHearthBaseline(
            characterKey = charKey,
            characterId = hero.id,
            firstSeenEpochMs = nowMs,
            firstSeenLevel = hero.level,
            lastObservedLevel = hero.level
        )
        if (entries.isEmpty()) {
            return ProfessionObservationOutcome(base, emptyList(), emptyList(), null, null)
        }

        val firstSkills = base.firstSeenProfessionSkills.toMutableMap()
        val lastSkills = base.lastObservedProfessionSkills.toMutableMap()
        val newMemories = mutableListOf<SketchbookMemoryRecord>()
        val newKeepsakes = mutableListOf<HearthKeepsakeRecord>()
        var primaryMilestoneMemory: SketchbookMemoryRecord? = null
        var primaryMilestoneKeepsake: HearthKeepsakeRecord? = null
        val shortName = firstWordName(hero.name)

        entries.forEach { entry ->
            val canonical = GuildPlanning.canonicalProfessionName(entry.name)
            val newSkill = entry.skillLevel.coerceAtLeast(0)
            if (canonical.isBlank() || newSkill <= 0) return@forEach

            val priorSkill = lastSkills[canonical]
            if (priorSkill == null) {
                firstSkills[canonical] = newSkill
                lastSkills[canonical] = newSkill

                // Baseline sighting: if Maru first meets a hero already at 300/300, record honest mastery keepsake without celebration
                val masteryKind = if (newSkill >= 300) HearthKeepsakeKind.forProfession(canonical) else null
                if (masteryKind != null) {
                    val ksId = keepsakeId(masteryKind, charKey)
                    if (ksId !in existingKeepsakes) {
                        newKeepsakes += HearthKeepsakeRecord(
                            id = ksId,
                            kind = masteryKind,
                            title = masteryKind.defaultTitle,
                            story = "Maru first saw ${hero.name} at $canonical $newSkill/300 on ${formatHearthDate(nowMs)}.",
                            characterId = hero.id,
                            characterName = hero.name,
                            professionName = canonical,
                            observedValue = newSkill,
                            earnedAtEpochMs = nowMs,
                            isBaselineSighting = true
                        )
                    }
                }
                return@forEach
            }

            if (newSkill <= priorSkill) {
                return@forEach
            }

            lastSkills[canonical] = newSkill
            val crossed = PROFESSION_MILESTONE_THRESHOLDS.lastOrNull { threshold ->
                priorSkill < threshold && newSkill >= threshold
            }

            if (crossed != null) {
                val memId = "sketch|prof|$charKey|${canonical.lowercase(Locale.ROOT)}|$crossed"
                val mem = SketchbookMemoryRecord(
                    id = memId,
                    characterId = hero.id,
                    characterKey = charKey,
                    characterName = hero.name,
                    wowClass = hero.wowClass,
                    observedAtEpochMs = nowMs,
                    kind = SketchbookMemoryKind.PROFESSION_MILESTONE,
                    headline = "$shortName crossed $canonical $crossed",
                    caption = "$canonical $priorSkill → $newSkill · Confirmed milestone",
                    professionName = canonical,
                    oldSkill = priorSkill,
                    newSkill = newSkill,
                    isMilestoneCrossing = true
                )
                newMemories += mem
                if (primaryMilestoneMemory == null) primaryMilestoneMemory = mem

                val masteryKind = if (crossed >= 300) HearthKeepsakeKind.forProfession(canonical) else null
                if (masteryKind != null) {
                    val ksId = keepsakeId(masteryKind, charKey)
                    val ks = HearthKeepsakeRecord(
                        id = ksId,
                        kind = masteryKind,
                        title = masteryKind.defaultTitle,
                        story = "${hero.name} mastered $canonical 300/300 ($priorSkill → $newSkill) on ${formatHearthDate(nowMs)}.",
                        characterId = hero.id,
                        characterName = hero.name,
                        professionName = canonical,
                        observedValue = newSkill,
                        earnedAtEpochMs = nowMs,
                        isBaselineSighting = false
                    )
                    newKeepsakes += ks
                    if (primaryMilestoneKeepsake == null) primaryMilestoneKeepsake = ks
                }
            } else {
                val memId = "sketch|prof|$charKey|${canonical.lowercase(Locale.ROOT)}|$priorSkill->$newSkill"
                newMemories += SketchbookMemoryRecord(
                    id = memId,
                    characterId = hero.id,
                    characterKey = charKey,
                    characterName = hero.name,
                    wowClass = hero.wowClass,
                    observedAtEpochMs = nowMs,
                    kind = SketchbookMemoryKind.PROFESSION_GAIN,
                    headline = "$shortName progressed in $canonical",
                    caption = "$canonical $priorSkill → $newSkill",
                    professionName = canonical,
                    oldSkill = priorSkill,
                    newSkill = newSkill,
                    isMilestoneCrossing = false
                )
            }
        }

        return ProfessionObservationOutcome(
            updatedBaseline = base.copy(
                firstSeenProfessionSkills = firstSkills,
                lastObservedProfessionSkills = lastSkills
            ),
            newMemories = newMemories,
            newKeepsakes = newKeepsakes,
            milestoneCrossingMemory = primaryMilestoneMemory,
            milestoneKeepsake = primaryMilestoneKeepsake
        )
    }

    /**
     * Captures immutable gear and level sketchbook entries from a confirmed [CampfireMemory] delta.
     */
    fun recordMemoryFromGearDelta(
        gearMemory: CampfireMemory,
        config: SimConfig,
        intent: CharacterPlayIntent,
        savedProfile: SavedArmoryProfileRecord?,
        marketItems: Map<Int, MarketItemSnapshot>
    ): Pair<List<SketchbookMemoryRecord>, List<HearthKeepsakeRecord>> {
        if (gearMemory.previous == null) return emptyList<SketchbookMemoryRecord>() to emptyList()
        val hero = gearMemory.latest
        val charKey = CampfireMemory.key(hero)
        val shortName = firstWordName(hero.name)
        val memories = mutableListOf<SketchbookMemoryRecord>()
        val keepsakes = mutableListOf<HearthKeepsakeRecord>()

        val evals = gearMemory.evaluateEachChange(config, intent, savedProfile)
        evals.forEach { (change, eval) ->
            val incomingName = ItemDisplayResolver.displayName(change.incoming, marketItems)
            val outgoingName = change.outgoing?.let { ItemDisplayResolver.displayName(it, marketItems) }
                ?: "empty slot"
            val scoreText = eval.primaryVerdict.deltaPoints?.let { "%+.1f pts".format(it) }
                ?: "score unavailable"
            val isWand = change.incoming.slot == GearSlot.RANGED &&
                hero.wowClass in setOf(WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK)
            val headline = if (isWand) {
                "$shortName finally replaced a wand"
            } else {
                "$shortName equipped $incomingName"
            }
            val caption = "Replaced $outgoingName · $scoreText"
            val memId = "sketch|gear|$charKey|${gearMemory.observed}|${change.incoming.slot.name}|${change.incoming.itemId}"
            memories += SketchbookMemoryRecord(
                id = memId,
                characterId = hero.id,
                characterKey = charKey,
                characterName = hero.name,
                wowClass = hero.wowClass,
                observedAtEpochMs = gearMemory.observed,
                kind = SketchbookMemoryKind.GEAR_CHANGE,
                headline = headline,
                caption = caption,
                incomingItem = change.incoming,
                outgoingItem = change.outgoing,
                scoreRoleLabel = eval.primaryVerdict.roleLabel,
                scoreDeltaPoints = eval.primaryVerdict.deltaPoints,
                statBreakdown = eval.primaryVerdict.breakdown.take(6),
                alternateRoleLabel = eval.alternateVerdict?.roleLabel,
                alternateDeltaPoints = eval.alternateVerdict?.deltaPoints
            )
        }

        // Unlock Violet-Runed Relic Tome when crossing into first Epic equipped
        val previousEquipped = gearMemory.previous.equippedItems
        val firstNewEpic = hero.equippedItems.firstOrNull { it.rarity == ItemRarity.EPIC }
        if (firstNewEpic != null && previousEquipped.none { it.rarity == ItemRarity.EPIC }) {
            val epicName = ItemDisplayResolver.displayName(firstNewEpic, marketItems)
            keepsakes += HearthKeepsakeRecord(
                id = keepsakeId(HearthKeepsakeKind.EPIC_GEAR_TOME, charKey),
                kind = HearthKeepsakeKind.EPIC_GEAR_TOME,
                title = HearthKeepsakeKind.EPIC_GEAR_TOME.defaultTitle,
                story = "${hero.name} equipped first Epic relic ($epicName) on ${formatHearthDate(gearMemory.observed)}.",
                characterId = hero.id,
                characterName = hero.name,
                observedValue = firstNewEpic.itemLevel.takeIf { it > 0 },
                earnedAtEpochMs = gearMemory.observed,
                isBaselineSighting = false
            )
        }

        gearMemory.levelGain?.let { (oldLv, newLv) ->
            val isLv20Crossing = oldLv < 20 && newLv >= 20
            val isMountCrossing = oldLv < 40 && newLv >= 40
            val isCapCrossing = oldLv < 60 && newLv >= 60
            memories += SketchbookMemoryRecord(
                id = "sketch|level|$charKey|$newLv",
                characterId = hero.id,
                characterKey = charKey,
                characterName = hero.name,
                wowClass = hero.wowClass,
                observedAtEpochMs = gearMemory.observed,
                kind = SketchbookMemoryKind.LEVEL_UP,
                headline = when {
                    isCapCrossing -> "$shortName reached Level 60"
                    isMountCrossing -> "$shortName reached Level 40"
                    isLv20Crossing -> "$shortName reached Level 20"
                    else -> "$shortName reached Level $newLv"
                },
                caption = "Level $oldLv → $newLv",
                oldLevel = oldLv,
                newLevel = newLv,
                isMilestoneCrossing = isLv20Crossing || isMountCrossing || isCapCrossing
            )
            if (isLv20Crossing) {
                keepsakes += HearthKeepsakeRecord(
                    id = keepsakeId(HearthKeepsakeKind.LEVEL_20_SATCHEL, charKey),
                    kind = HearthKeepsakeKind.LEVEL_20_SATCHEL,
                    title = HearthKeepsakeKind.LEVEL_20_SATCHEL.defaultTitle,
                    story = "${hero.name} reached Level 20 ($oldLv → $newLv) on ${formatHearthDate(gearMemory.observed)}.",
                    characterId = hero.id,
                    characterName = hero.name,
                    observedValue = newLv,
                    earnedAtEpochMs = gearMemory.observed,
                    isBaselineSighting = false
                )
            }
            if (isMountCrossing) {
                keepsakes += HearthKeepsakeRecord(
                    id = keepsakeId(HearthKeepsakeKind.LEVEL_40_BRIDLE, charKey),
                    kind = HearthKeepsakeKind.LEVEL_40_BRIDLE,
                    title = HearthKeepsakeKind.LEVEL_40_BRIDLE.defaultTitle,
                    story = "${hero.name} reached Level 40 ($oldLv → $newLv) on ${formatHearthDate(gearMemory.observed)}.",
                    characterId = hero.id,
                    characterName = hero.name,
                    observedValue = newLv,
                    earnedAtEpochMs = gearMemory.observed,
                    isBaselineSighting = false
                )
            }
            if (isCapCrossing) {
                keepsakes += HearthKeepsakeRecord(
                    id = keepsakeId(HearthKeepsakeKind.LEVEL_60_CREST, charKey),
                    kind = HearthKeepsakeKind.LEVEL_60_CREST,
                    title = HearthKeepsakeKind.LEVEL_60_CREST.defaultTitle,
                    story = "${hero.name} reached Level 60 ($oldLv → $newLv) on ${formatHearthDate(gearMemory.observed)}.",
                    characterId = hero.id,
                    characterName = hero.name,
                    observedValue = newLv,
                    earnedAtEpochMs = gearMemory.observed,
                    isBaselineSighting = false
                )
            }
        }

        return memories to keepsakes
    }

    /**
     * Resolves ONE arrival moment for [CampfireScreen]. When a baseline exists and no new event
     * is present (or the arrival has already been acknowledged), returns [HearthArrivalKind.QUIET_SLEEP]
     * with a strictly caption-free curled-sleeping pose.
     */
    fun evaluateArrival(
        activeHero: ForeverCharacter?,
        gearMemory: CampfireMemory?,
        summary: CampfireSync?,
        baseline: CharacterHearthBaseline?,
        perItemEvaluations: List<Pair<ResolvedGearChange, GearChangeEvaluation>>,
        levelGain: Pair<Int, Int>?,
        recentMemories: List<SketchbookMemoryRecord>,
        keepsakes: List<HearthKeepsakeRecord>,
        acknowledgedArrivalKeys: Set<String>,
        marketItems: Map<Int, MarketItemSnapshot>,
        lastAppOpenEpochMs: Long?,
        nowMs: Long,
        lastSyncObservedMs: Long? = null,
        latestNewAhUpgradeMs: Long? = null,
        watchAlertSummary: MarketAlertSummary = MarketAlertSummary()
    ): HearthArrivalVerdict {
        if (activeHero == null) {
            return HearthArrivalVerdict(
                kind = HearthArrivalKind.FIRST_MEETING,
                dogPose = HearthDogPose.ATTENTIVE_CLASS
            )
        }

        val hasBaseline = (gearMemory?.previous != null) || baseline != null || summary != null
        if (!hasBaseline) {
            // Hero just added with no baseline yet -> preserve attentive class portrait & blink
            return HearthArrivalVerdict(
                kind = HearthArrivalKind.FIRST_MEETING,
                dogPose = HearthDogPose.ATTENTIVE_CLASS
            )
        }

        val charKey = CampfireMemory.key(activeHero)

        // 1. Milestone Level Up (20 / 40 / 60)
        if (levelGain != null && (
                (levelGain.first < 20 && levelGain.second >= 20) ||
                    (levelGain.first < 40 && levelGain.second >= 40) ||
                    (levelGain.first < 60 && levelGain.second >= 60)
                )
        ) {
            val arrivalKey = "level_milestone|$charKey|${levelGain.second}|${gearMemory?.observed ?: 0L}"
            if (arrivalKey !in acknowledgedArrivalKeys) {
                val matchingKeepsake = keepsakes.firstOrNull {
                    it.characterId == activeHero.id &&
                        it.kind in setOf(
                            HearthKeepsakeKind.LEVEL_20_SATCHEL,
                            HearthKeepsakeKind.LEVEL_40_BRIDLE,
                            HearthKeepsakeKind.LEVEL_60_CREST
                        ) &&
                        !it.isBaselineSighting
                }
                return HearthArrivalVerdict(
                    kind = HearthArrivalKind.MILESTONE_LEVEL,
                    dogPose = HearthDogPose.ATTENTIVE_CLASS,
                    arrivalKey = arrivalKey,
                    headline = "Level ${levelGain.first} → ${levelGain.second}.",
                    detail = "${activeHero.name} reached a milestone since last visit.",
                    actionLabel = "Review milestone",
                    keepsakeEarned = matchingKeepsake
                )
            }
        }

        // 2. Confirmed Gear Upgrade (attaching Epic Relic Tome if this swap unlocked first Epic)
        if (perItemEvaluations.isNotEmpty() && gearMemory != null) {
            val first = perItemEvaluations.first()
            val incoming = first.first.incoming
            val outgoing = first.first.outgoing
            val arrivalKey = "gear|$charKey|${gearMemory.observed}|${incoming.slot.name}|${incoming.itemId}"
            if (arrivalKey !in acknowledgedArrivalKeys) {
                val incomingName = ItemDisplayResolver.displayName(incoming, marketItems)
                val outgoingName = outgoing?.let { ItemDisplayResolver.displayName(it, marketItems) } ?: "prior gear"
                val deltaStr = first.second.primaryVerdict.deltaPoints?.let { " · %+.1f pts".format(it) }.orEmpty()
                val epicKeepsake = if (incoming.rarity == ItemRarity.EPIC) {
                    keepsakes.firstOrNull {
                        it.characterId == activeHero.id &&
                            it.kind == HearthKeepsakeKind.EPIC_GEAR_TOME &&
                            !it.isBaselineSighting
                    }
                } else null
                return HearthArrivalVerdict(
                    kind = HearthArrivalKind.CONFIRMED_GEAR,
                    dogPose = HearthDogPose.ATTENTIVE_CLASS,
                    arrivalKey = arrivalKey,
                    headline = "That one's new.",
                    detail = "${firstWordName(activeHero.name)} replaced $outgoingName with $incomingName$deltaStr",
                    actionLabel = "Compare items",
                    gearChange = first.first,
                    gearEvaluation = first.second,
                    keepsakeEarned = epicKeepsake
                )
            }
        }

        // 3. Standard Level Up
        if (levelGain != null && gearMemory != null) {
            val arrivalKey = "level|$charKey|${levelGain.second}|${gearMemory.observed}"
            if (arrivalKey !in acknowledgedArrivalKeys) {
                return HearthArrivalVerdict(
                    kind = HearthArrivalKind.STANDARD_LEVEL,
                    dogPose = HearthDogPose.ATTENTIVE_CLASS,
                    arrivalKey = arrivalKey,
                    headline = "Level ${levelGain.second} now.",
                    detail = "${activeHero.name} climbed from Lv ${levelGain.first} since last check.",
                    actionLabel = "Open Sketchbook"
                )
            }
        }

        // 4. Meaningful Profession Milestone Crossing (225 Alchemy, etc.) — NOT baseline sightings!
        val latestProfMilestone = recentMemories.firstOrNull {
            it.characterKey == charKey &&
                it.kind == SketchbookMemoryKind.PROFESSION_MILESTONE &&
                it.isMilestoneCrossing
        }
        if (latestProfMilestone != null) {
            val arrivalKey = "prof_milestone|${latestProfMilestone.id}"
            if (arrivalKey !in acknowledgedArrivalKeys) {
                val shelfProp = keepsakes.firstOrNull {
                    it.characterId == activeHero.id &&
                        !it.isBaselineSighting &&
                        it.professionName.equals(latestProfMilestone.professionName, ignoreCase = true)
                }
                val crossedThreshold = PROFESSION_MILESTONE_THRESHOLDS.lastOrNull { t ->
                    (latestProfMilestone.oldSkill ?: 0) < t && (latestProfMilestone.newSkill ?: 0) >= t
                } ?: latestProfMilestone.newSkill
                return HearthArrivalVerdict(
                    kind = HearthArrivalKind.PROFESSION_MILESTONE,
                    dogPose = HearthDogPose.ATTENTIVE_CLASS,
                    arrivalKey = arrivalKey,
                    headline = "${latestProfMilestone.professionName ?: "Profession"} crossed $crossedThreshold.",
                    detail = "${latestProfMilestone.caption}. Kept a reminder on the mantel.",
                    actionLabel = "Check recipes in Gold",
                    keepsakeEarned = shelfProp,
                    memoryLinked = latestProfMilestone
                )
            }
        }

        // 5. Watched Item Meaningful Price Swing (exclusively for user-watched items)
        val topWatchAlert = watchAlertSummary.alerts.firstOrNull()
        if (topWatchAlert != null) {
            val arrivalKey = "watch_swing|$charKey|${topWatchAlert.itemId}|${topWatchAlert.kind.name}|${topWatchAlert.currentBuyoutCopper}|${topWatchAlert.baselineCopper}"
            if (arrivalKey !in acknowledgedArrivalKeys) {
                val pctRounded = abs(topWatchAlert.pctVsBaseline).roundToInt()
                val verb = if (topWatchAlert.kind == MarketAlertKind.SNIPE) "dropped" else "jumped"
                val deltaSign = if (topWatchAlert.deltaCopper >= 0L) "+" else "-"
                val deltaFormatted = "$deltaSign${formatGoldCompact(abs(topWatchAlert.deltaCopper))}"
                val detail = "${formatGoldCompact(topWatchAlert.currentBuyoutCopper)} ($deltaFormatted ${topWatchAlert.baselineSource.shortLabel}) · ${topWatchAlert.kind.actionHint}."
                return HearthArrivalVerdict(
                    kind = HearthArrivalKind.WATCH_PRICE_SWING,
                    dogPose = HearthDogPose.ATTENTIVE_CLASS,
                    arrivalKey = arrivalKey,
                    headline = "${topWatchAlert.itemName} $verb $pctRounded%",
                    detail = detail,
                    actionLabel = "Open Watch",
                    watchAlert = topWatchAlert
                )
            }
        }

        // 5b. Grounded Lua sync reaction (Poise scale change, Syndicator mail/gold delta, TrainerSpells progress)
        if (summary != null &&
            summary.luaOutcome == SyncSourceOutcome.SUCCEEDED_CHANGED &&
            summary.hasNewResult &&
            summary.destinationKind != CampfireDestinationKind.VIEW_CRAFT &&
            !summary.reactionLine.isNullOrBlank()
        ) {
            val arrivalKey = "lua_progress|$charKey|${summary.checked}|${summary.destinationKind.name}|${summary.lines.firstOrNull().orEmpty()}"
            if (arrivalKey !in acknowledgedArrivalKeys) {
                val actionLabel = when (summary.destinationKind) {
                    CampfireDestinationKind.VIEW_GEAR -> "Open Gear"
                    CampfireDestinationKind.VIEW_GOLD -> "Open Gold"
                    CampfireDestinationKind.NONE -> "Open Sketchbook"
                    CampfireDestinationKind.VIEW_CRAFT -> null
                }
                return HearthArrivalVerdict(
                    kind = HearthArrivalKind.LUA_PROGRESS,
                    dogPose = HearthDogPose.ATTENTIVE_CLASS,
                    arrivalKey = arrivalKey,
                    headline = summary.reactionLine,
                    detail = summary.lines.joinToString(" · ").takeIf { it.isNotBlank() },
                    actionLabel = actionLabel
                )
            }
        }

        // 6. Welcome back after > 7 days away
        if (lastAppOpenEpochMs != null && lastAppOpenEpochMs > 0L && nowMs - lastAppOpenEpochMs > WELCOME_BACK_GAP_MS) {
            val dayBucket = nowMs / (24L * 60L * 60L * 1000L)
            val arrivalKey = "welcome_back|$charKey|$dayBucket"
            if (arrivalKey !in acknowledgedArrivalKeys) {
                return HearthArrivalVerdict(
                    kind = HearthArrivalKind.WELCOME_BACK,
                    dogPose = HearthDogPose.ATTENTIVE_CLASS,
                    arrivalKey = arrivalKey,
                    headline = "Good to see you back.",
                    detail = "${activeHero.name} and the hearth waited right where you left them.",
                    actionLabel = "Open Sketchbook"
                )
            }
        }

        // 7. Quiet Visit -> keep Maru awake in his active class scene for ACTIVE_EVENT_AWAKE_WINDOW_MS (60m)
        //    ONLY when actual new progress was observed (new gear equipped, level gained, new
        //    milestone/keepsake unlocked, confirmed non-craft sync result, or newly found AH upgrade).
        //    A no-change Sync All never starts or extends this 60-minute awake window.
        @Suppress("UNUSED_VARIABLE")
        val ignoredRoutineSyncMs = lastSyncObservedMs
        val latestRecentGearOrLevelMs = gearMemory?.observed?.takeIf {
            it > 0L && gearMemory.previous != null && (perItemEvaluations.isNotEmpty() || levelGain != null)
        }
        val latestRecentMemoryMs = recentMemories
            .asSequence()
            .filter {
                it.characterKey == charKey && it.kind in setOf(
                    SketchbookMemoryKind.GEAR_CHANGE,
                    SketchbookMemoryKind.LEVEL_UP,
                    SketchbookMemoryKind.PROFESSION_MILESTONE,
                    SketchbookMemoryKind.FRIEND_PAIRED
                )
            }
            .maxOfOrNull { it.observedAtEpochMs }
        val latestMilestoneKeepsakeMs = keepsakes
            .asSequence()
            .filter { it.characterId == activeHero.id && !it.isBaselineSighting }
            .maxOfOrNull { it.earnedAtEpochMs }
        val latestConfirmedSyncResultMs = summary?.takeIf {
            it.hasNewResult &&
                it.destinationKind != CampfireDestinationKind.VIEW_CRAFT &&
                it.checked > 0L
        }?.checked
        val latestNewUpgradeMs = latestNewAhUpgradeMs?.takeIf { it > 0L }
        val latestProgressEventMs = listOfNotNull(
            latestRecentGearOrLevelMs,
            latestRecentMemoryMs,
            latestMilestoneKeepsakeMs,
            latestConfirmedSyncResultMs,
            latestNewUpgradeMs
        ).maxOrNull()
        val stayAwakeAfterProgress = latestProgressEventMs != null &&
            nowMs >= latestProgressEventMs &&
            (nowMs - latestProgressEventMs) <= ACTIVE_EVENT_AWAKE_WINDOW_MS

        return HearthArrivalVerdict(
            kind = HearthArrivalKind.QUIET_SLEEP,
            dogPose = if (stayAwakeAfterProgress) {
                HearthDogPose.ATTENTIVE_CLASS
            } else {
                HearthDogPose.QUIET_SLEEP
            }
        )
    }
}

// ---------- JSON serialization helpers shared by LocalPersonalStore & PhoneTransferCodec ----------

internal fun encodeEquippedSlotItemJson(item: EquippedSlotItem): JSONObject = JSONObject()
    .put("slot", item.slot.name)
    .put("itemId", item.itemId)
    .put("name", item.name)
    .put("itemLevel", item.itemLevel)
    .put("rarity", item.rarity.name)
    .put("enchantName", item.enchantName ?: JSONObject.NULL)
    .put("stats", JSONObject()
        .put("strength", item.stats.strength)
        .put("agility", item.stats.agility)
        .put("stamina", item.stats.stamina)
        .put("intellect", item.stats.intellect)
        .put("spirit", item.stats.spirit)
        .put("attackPower", item.stats.attackPower)
        .put("spellPower", item.stats.spellPower)
        .put("healingPower", item.stats.healingPower)
        .put("hitPct", item.stats.hitPct)
        .put("critPct", item.stats.critPct)
        .put("hastePct", item.stats.hastePct)
        .put("mp5", item.stats.mp5)
        .put("armor", item.stats.armor)
        .put("weaponDps", item.stats.weaponDps)
    )

internal fun decodeEquippedSlotItemJson(obj: JSONObject): EquippedSlotItem {
    val s = obj.optJSONObject("stats")
    val stats = if (s == null) com.example.domain.CharacterStats() else com.example.domain.CharacterStats(
        strength = s.optDouble("strength", 0.0),
        agility = s.optDouble("agility", 0.0),
        stamina = s.optDouble("stamina", 0.0),
        intellect = s.optDouble("intellect", 0.0),
        spirit = s.optDouble("spirit", 0.0),
        attackPower = s.optDouble("attackPower", 0.0),
        spellPower = s.optDouble("spellPower", 0.0),
        healingPower = s.optDouble("healingPower", 0.0),
        hitPct = s.optDouble("hitPct", 0.0),
        critPct = s.optDouble("critPct", 0.0),
        hastePct = s.optDouble("hastePct", 0.0),
        mp5 = s.optDouble("mp5", 0.0),
        armor = s.optDouble("armor", 0.0),
        weaponDps = s.optDouble("weaponDps", 0.0)
    )
    return EquippedSlotItem(
        slot = GearSlot.fromRaw(obj.optString("slot")),
        itemId = obj.optInt("itemId", 0),
        name = obj.optString("name"),
        itemLevel = obj.optInt("itemLevel", 0),
        rarity = ItemRarity.fromRaw(obj.optString("rarity")),
        enchantName = if (obj.isNull("enchantName")) null else obj.optString("enchantName").takeIf { it.isNotBlank() },
        stats = stats
    )
}

internal fun encodeCharacterHearthBaselineJson(b: CharacterHearthBaseline): JSONObject {
    val firstProfs = JSONObject()
    b.firstSeenProfessionSkills.forEach { (k, v) -> firstProfs.put(k, v) }
    val lastProfs = JSONObject()
    b.lastObservedProfessionSkills.forEach { (k, v) -> lastProfs.put(k, v) }
    return JSONObject()
        .put("characterKey", b.characterKey)
        .put("characterId", b.characterId)
        .put("firstSeenEpochMs", b.firstSeenEpochMs)
        .put("firstSeenLevel", b.firstSeenLevel)
        .put("lastObservedLevel", b.lastObservedLevel)
        .put("firstSeenProfessionSkills", firstProfs)
        .put("lastObservedProfessionSkills", lastProfs)
        .put("lastBankImportHash", b.lastBankImportHash ?: JSONObject.NULL)
        .put("lastBankObservedEpochMs", b.lastBankObservedEpochMs ?: JSONObject.NULL)
}

internal fun decodeCharacterHearthBaselineJson(obj: JSONObject): CharacterHearthBaseline {
    val firstProfs = buildMap {
        obj.optJSONObject("firstSeenProfessionSkills")?.let { p ->
            p.keys().forEach { k -> put(k, p.optInt(k, 0)) }
        }
    }
    val lastProfs = buildMap {
        obj.optJSONObject("lastObservedProfessionSkills")?.let { p ->
            p.keys().forEach { k -> put(k, p.optInt(k, 0)) }
        }
    }
    return CharacterHearthBaseline(
        characterKey = obj.optString("characterKey"),
        characterId = obj.optString("characterId"),
        firstSeenEpochMs = obj.optLong("firstSeenEpochMs", 0L),
        firstSeenLevel = obj.optInt("firstSeenLevel", 1),
        lastObservedLevel = obj.optInt("lastObservedLevel", 1),
        firstSeenProfessionSkills = firstProfs,
        lastObservedProfessionSkills = lastProfs,
        lastBankImportHash = if (obj.isNull("lastBankImportHash")) null else obj.optString("lastBankImportHash").takeIf { it.isNotBlank() },
        lastBankObservedEpochMs = if (obj.isNull("lastBankObservedEpochMs")) null else obj.optLong("lastBankObservedEpochMs", 0L).takeIf { it > 0L }
    )
}

internal fun encodeSketchbookMemoryJson(m: SketchbookMemoryRecord): JSONObject {
    val breakdownArr = JSONArray()
    m.statBreakdown.forEach { (stat, pts) ->
        breakdownArr.put(JSONObject().put("stat", stat).put("pts", pts))
    }
    return JSONObject()
        .put("id", m.id)
        .put("characterId", m.characterId)
        .put("characterKey", m.characterKey)
        .put("characterName", m.characterName)
        .put("wowClass", m.wowClass.name)
        .put("observedAtEpochMs", m.observedAtEpochMs)
        .put("kind", m.kind.name)
        .put("headline", m.headline)
        .put("caption", m.caption)
        .put("incomingItem", m.incomingItem?.let(::encodeEquippedSlotItemJson) ?: JSONObject.NULL)
        .put("outgoingItem", m.outgoingItem?.let(::encodeEquippedSlotItemJson) ?: JSONObject.NULL)
        .put("scoreRoleLabel", m.scoreRoleLabel ?: JSONObject.NULL)
        .put("scoreDeltaPoints", m.scoreDeltaPoints ?: JSONObject.NULL)
        .put("statBreakdown", breakdownArr)
        .put("alternateRoleLabel", m.alternateRoleLabel ?: JSONObject.NULL)
        .put("alternateDeltaPoints", m.alternateDeltaPoints ?: JSONObject.NULL)
        .put("professionName", m.professionName ?: JSONObject.NULL)
        .put("oldSkill", m.oldSkill ?: JSONObject.NULL)
        .put("newSkill", m.newSkill ?: JSONObject.NULL)
        .put("oldLevel", m.oldLevel ?: JSONObject.NULL)
        .put("newLevel", m.newLevel ?: JSONObject.NULL)
        .put("isMilestoneCrossing", m.isMilestoneCrossing)
        .put("recipeId", m.recipeId ?: JSONObject.NULL)
        .put("recipeName", m.recipeName ?: JSONObject.NULL)
        .put("recipeGainCopper", m.recipeGainCopper ?: JSONObject.NULL)
}

internal fun decodeSketchbookMemoryJson(obj: JSONObject): SketchbookMemoryRecord {
    val breakdown = buildList {
        obj.optJSONArray("statBreakdown")?.let { arr ->
            for (i in 0 until arr.length()) {
                val entry = arr.optJSONObject(i) ?: continue
                add(entry.optString("stat") to entry.optDouble("pts", 0.0))
            }
        }
    }
    val kind = runCatching { SketchbookMemoryKind.valueOf(obj.optString("kind")) }
        .getOrDefault(SketchbookMemoryKind.GEAR_CHANGE)
    return SketchbookMemoryRecord(
        id = obj.optString("id"),
        characterId = obj.optString("characterId"),
        characterKey = obj.optString("characterKey"),
        characterName = obj.optString("characterName"),
        wowClass = WowClass.fromRaw(obj.optString("wowClass")),
        observedAtEpochMs = obj.optLong("observedAtEpochMs", 0L),
        kind = kind,
        headline = obj.optString("headline"),
        caption = obj.optString("caption"),
        incomingItem = obj.optJSONObject("incomingItem")?.let(::decodeEquippedSlotItemJson),
        outgoingItem = obj.optJSONObject("outgoingItem")?.let(::decodeEquippedSlotItemJson),
        scoreRoleLabel = if (obj.isNull("scoreRoleLabel")) null else obj.optString("scoreRoleLabel").takeIf { it.isNotBlank() },
        scoreDeltaPoints = if (obj.isNull("scoreDeltaPoints")) null else obj.optDouble("scoreDeltaPoints").takeUnless { it.isNaN() },
        statBreakdown = breakdown,
        alternateRoleLabel = if (obj.isNull("alternateRoleLabel")) null else obj.optString("alternateRoleLabel").takeIf { it.isNotBlank() },
        alternateDeltaPoints = if (obj.isNull("alternateDeltaPoints")) null else obj.optDouble("alternateDeltaPoints").takeUnless { it.isNaN() },
        professionName = if (obj.isNull("professionName")) null else obj.optString("professionName").takeIf { it.isNotBlank() },
        oldSkill = if (obj.isNull("oldSkill")) null else obj.optInt("oldSkill", 0).takeIf { it > 0 },
        newSkill = if (obj.isNull("newSkill")) null else obj.optInt("newSkill", 0).takeIf { it > 0 },
        oldLevel = if (obj.isNull("oldLevel")) null else obj.optInt("oldLevel", 0).takeIf { it > 0 },
        newLevel = if (obj.isNull("newLevel")) null else obj.optInt("newLevel", 0).takeIf { it > 0 },
        isMilestoneCrossing = obj.optBoolean("isMilestoneCrossing", false),
        recipeId = if (obj.isNull("recipeId")) null else obj.optInt("recipeId", 0).takeIf { it > 0 },
        recipeName = if (obj.isNull("recipeName")) null else obj.optString("recipeName").takeIf { it.isNotBlank() },
        recipeGainCopper = if (obj.isNull("recipeGainCopper")) null else obj.optLong("recipeGainCopper")
    )
}

internal fun encodeHearthKeepsakeJson(k: HearthKeepsakeRecord): JSONObject = JSONObject()
    .put("id", k.id)
    .put("kind", k.kind.name)
    .put("title", k.title)
    .put("story", k.story)
    .put("characterId", k.characterId)
    .put("characterName", k.characterName)
    .put("professionName", k.professionName ?: JSONObject.NULL)
    .put("observedValue", k.observedValue ?: JSONObject.NULL)
    .put("earnedAtEpochMs", k.earnedAtEpochMs)
    .put("isBaselineSighting", k.isBaselineSighting)

internal fun decodeHearthKeepsakeJson(obj: JSONObject): HearthKeepsakeRecord? {
    val rawKind = obj.optString("kind").trim()
    val migratedKind = when (rawKind) {
        "MOUNT_40_CREST" -> HearthKeepsakeKind.LEVEL_40_BRIDLE
        "LEVEL_60_SEAL" -> HearthKeepsakeKind.LEVEL_60_CREST
        "FRIEND_PAIRED_MUG", "ALCHEMY_225_VIAL", "" -> return null
        else -> runCatching { HearthKeepsakeKind.valueOf(rawKind) }.getOrNull() ?: return null
    }
    val rawId = obj.optString("id")
    if (rawId.isBlank()) return null
    val normalizedTitle = if (rawKind == "MOUNT_40_CREST" || rawKind == "LEVEL_60_SEAL") {
        migratedKind.defaultTitle
    } else {
        obj.optString("title", migratedKind.defaultTitle).ifBlank { migratedKind.defaultTitle }
    }
    return HearthKeepsakeRecord(
        id = rawId,
        kind = migratedKind,
        title = normalizedTitle,
        story = obj.optString("story"),
        characterId = obj.optString("characterId"),
        characterName = obj.optString("characterName"),
        professionName = if (obj.isNull("professionName")) null else obj.optString("professionName").takeIf { it.isNotBlank() },
        observedValue = if (obj.isNull("observedValue")) null else obj.optInt("observedValue", 0).takeIf { it > 0 },
        earnedAtEpochMs = obj.optLong("earnedAtEpochMs", 0L),
        isBaselineSighting = obj.optBoolean("isBaselineSighting", false)
    )
}
