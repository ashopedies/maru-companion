package com.example.domain

import android.content.res.AssetManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToLong

/**
 * Pure, offline-first personal Make Gold planner for WoW: Forever.
 *
 * Truthfulness guarantees:
 * - Listings and asking prices alone NEVER produce a "High demand" badge.
 * - Craft economics compare full batch output (confirmedOutputQuantity) against one batch of materials,
 *   account for applicable AH fees, and reduce cash outlay for owned ingredients WITHOUT inflating
 *   economic margin (owned materials retain opportunity cost).
 * - Farm cards show sourced item, creature/gathering source, zone, observed drop chance, sample size
 *   (when available), and exact reference link. Classic Era fallback rows are explicitly labeled and
 *   excluded from Forever-based rankings. Gold/hour is NEVER calculated from drop chance alone.
 * - Auction prices are shown ONLY when supported by a fresh verified unit buyout quote for the active
 *   (region, ruleset) pool, kept separate from drop chance and sales demand.
 */
object MakeGoldEngine {
    // Standard per-unit stocked prices at Evie Whirlbrew, before reputation discounts.
    // https://wowfah.com/npc/evie-whirlbrew-11188
    private val vendorPrices = mapOf(
        // Alchemy vials
        3371 to 4L,       // Empty Vial
        3372 to 40L,      // Leaded Vial
        8925 to 500L,     // Crystal Vial
        18256 to 6000L,   // Imbued Vial
        // Wood (Enchanting / Cooking)
        4470 to 38L,      // Simple Wood
        11291 to 4500L,   // Star Wood
        // Blacksmithing / Engineering flux & coal
        2880 to 100L,     // Weak Flux
        3466 to 2000L,    // Strong Flux
        18567 to 150000L, // Elemental Flux
        3857 to 500L,     // Coal
        // Tailoring & Leatherworking threads, salt, bleach & common dyes
        2320 to 10L,      // Coarse Thread
        2321 to 100L,     // Fine Thread
        4291 to 500L,     // Silken Thread
        8343 to 2000L,    // Heavy Silken Thread
        14341 to 5000L,   // Rune Thread
        4289 to 50L,      // Salt
        2324 to 25L,      // Bleach
        2325 to 1000L,    // Black Dye
        2604 to 50L,      // Red Dye
        2605 to 100L,     // Green Dye
        4340 to 350L,     // Gray Dye
        4341 to 500L,     // Yellow Dye
        4342 to 2500L,    // Purple Dye
        6260 to 50L,      // Blue Dye
        6261 to 1000L,    // Orange Dye
        10290 to 2500L,   // Pink Dye
        // Engineering stocks & Enchanting rod
        4399 to 200L,     // Wooden Stock
        4400 to 2000L,    // Heavy Stock
        6217 to 124L,     // Copper Rod
        // Cooking spices, drinks, flour & vendor staples
        2678 to 2L,       // Mild Spices
        2692 to 40L,      // Hot Spices
        3713 to 160L,     // Soothing Spices
        159 to 5L,        // Refreshing Spring Water
        1179 to 25L,      // Ice Cold Milk
        1205 to 125L,     // Melon Juice
        1708 to 250L,     // Sweet Nectar
        1645 to 500L,     // Moonberry Juice
        8766 to 1000L,    // Morning Glory Dew
        4536 to 5L,       // Shiny Red Apple
        10284 to 25L,     // Simple Flour
        2596 to 50L,      // Skin of Dwarven Stout
        2894 to 200L,     // Rhapsody Malt
        17194 to 10L,     // Holiday Spices
        17196 to 50L      // Holiday Spirits
    )

    const val CACHED_FALLBACK_MAX_AGE_MS: Long = 7L * 24L * 60L * 60L * 1000L

    /** Returns the standard stocked NPC vendor price in copper for known trade reagents (e.g., vials), or null. */
    fun vendorPriceFor(itemId: Int): Long? = vendorPrices[itemId]

    /** Returns true when the item's primary/known source is a stocked NPC vendor. */
    fun isVendorSourcedItem(itemId: Int): Boolean = vendorPrices.containsKey(itemId)

    fun formatLastSeenAge(observedAtEpochMs: Long?, nowMs: Long): String {
        if (observedAtEpochMs == null || observedAtEpochMs <= 0L) return "Last seen recently"
        val diffMs = (nowMs - observedAtEpochMs).coerceAtLeast(0L)
        val hours = diffMs / (60L * 60L * 1000L)
        val days = diffMs / (24L * 60L * 60L * 1000L)
        return when {
            hours < 1L -> "Last seen <1h ago"
            hours < 24L -> "Last seen ${hours}h ago"
            else -> "Last seen ${days}d ago"
        }
    }

    private fun MarketItemSnapshot.isUsableCachedFallbackFor(
        region: WowRegion,
        ruleset: WowRuleset,
        nowMs: Long
    ): Boolean {
        if (isBidOnlyListing) return false
        if (sourceLabel.startsWith("AHledger avg", ignoreCase = true)) return false
        if (provenance != QuoteProvenance.VERIFIED_UNIT_BUYOUT) return false
        if (minBuyoutCopper == null || minBuyoutCopper <= 0L) return false
        if (observedRegion != region || observedRuleset != ruleset) return false
        // Saved scans of a named price source stay usable while stale; callers show their age.
        if (!isCarriedForward &&
            sourceId == null &&
            !sourceLabel.startsWith("Cached", ignoreCase = true) &&
            !sourceLabel.startsWith("AHledger ·", ignoreCase = true)
        ) return false
        val obs = observedAtEpochMs ?: return false
        if (obs <= 0L) return false
        val ageMs = (nowMs - obs).coerceAtLeast(0L)
        return ageMs <= CACHED_FALLBACK_MAX_AGE_MS
    }

    private fun MarketItemSnapshot.isCurrentFreshCraftQuoteFor(
        region: WowRegion,
        ruleset: WowRuleset
    ): Boolean =
        isFreshVerifiedUnitBuyoutFor(region, ruleset) &&
            !sourceLabel.startsWith("Cached", ignoreCase = true) &&
            !sourceLabel.startsWith("AHledger avg", ignoreCase = true)


    val supportedProfessions: List<String> = listOf(
        "Alchemy",
        "Blacksmithing",
        "Enchanting",
        "Engineering",
        "Herbalism",
        "Leatherworking",
        "Mining",
        "Skinning",
        "Tailoring",
        "Cooking",
        "Fishing",
        "First Aid"
    )

    // Maps trade-good itemId -> gathering/supplying profession for cross-profession synergy badges
    private val reagentSupplierProfession: Map<Int, String> = mapOf(
        13468 to "Herbalism", // Black Lotus
        13463 to "Herbalism", // Dreamfoil
        13465 to "Herbalism", // Mountain Silversage
        13464 to "Herbalism", // Golden Sansam
        13467 to "Herbalism", // Icecap
        13466 to "Herbalism", // Plaguebloom
        8831 to "Herbalism",  // Purple Lotus
        8836 to "Herbalism",  // Arthas' Tears
        8838 to "Herbalism",  // Sungrass
        8839 to "Herbalism",  // Blindweed
        8845 to "Herbalism",  // Ghost Mushroom
        8846 to "Herbalism",  // Gromsblood
        249274 to "Herbalism",// Stranglevine (Forever)
        249399 to "Herbalism",// Frilled Lichen (Forever)
        249424 to "Herbalism",// Rosecap (Forever)
        248821 to "Herbalism",// Demonsage (Forever)
        248822 to "Herbalism",// Death Lotus (Forever)
        248823 to "Herbalism",// Marefoil (Forever)
        249391 to "Mining",   // Pyrite (Forever)
        248819 to "Mining",   // Fel Crystal (Forever)
        12359 to "Mining",    // Thorium Bar
        12363 to "Mining",    // Arcane Crystal
        3860 to "Mining",     // Mithril Bar
        3575 to "Mining",     // Iron Bar
        2840 to "Mining",     // Copper Bar
        7067 to "Mining",     // Elemental Earth (also mob drop / mining nodes)
        8170 to "Skinning",   // Rugged Leather
        13422 to "Fishing",   // Stonescale Eel
        14344 to "Enchanting",// Large Brilliant Shard
        16204 to "Enchanting",// Illusion Dust
        16203 to "Enchanting" // Greater Eternal Essence
    )

    // Production craft catalog: confirmedOutputQuantity remains null until patch-specific yield is verified.
    val defaultCraftSpecs: List<GoldCraftSpec> = (listOf(
        // Forever recipes and base yields: questing.wiki/wow-forever/professions/alchemy/
        GoldCraftSpec(3577, "Transmute: Iron to Gold", "Alchemy", 225, reagents = listOf(3575 to 1),
            confirmedOutputQuantity = 1, cooldownMinutes = 60),
        GoldCraftSpec(6037, "Transmute: Mithril to Truesilver", "Alchemy", 225, reagents = listOf(3860 to 1),
            confirmedOutputQuantity = 1, cooldownMinutes = 60),
        GoldCraftSpec(251290, "Transmute: Legionite", "Alchemy", 275, reagents = listOf(251291 to 1, 248819 to 1),
            confirmedOutputQuantity = 1, cooldownMinutes = 2820),
        GoldCraftSpec(12360, "Transmute: Arcanite", "Alchemy", 275, reagents = listOf(12359 to 1, 12363 to 1),
            confirmedOutputQuantity = 1, cooldownMinutes = 2820),
        GoldCraftSpec(7078, "Transmute: Air to Fire", "Alchemy", 275, reagents = listOf(7082 to 1),
            confirmedOutputQuantity = 1, cooldownMinutes = 1380),
        GoldCraftSpec(7076, "Transmute: Fire to Earth", "Alchemy", 275, reagents = listOf(7078 to 1),
            confirmedOutputQuantity = 1, cooldownMinutes = 1380),
        GoldCraftSpec(7080, "Transmute: Earth to Water", "Alchemy", 275, reagents = listOf(7076 to 1),
            confirmedOutputQuantity = 1, cooldownMinutes = 1380),
        GoldCraftSpec(7082, "Transmute: Water to Air", "Alchemy", 275, reagents = listOf(7080 to 1),
            confirmedOutputQuantity = 1, cooldownMinutes = 1380),
        GoldCraftSpec(7068, "Transmute: Elemental Fire", "Alchemy", 300, reagents = listOf(7077 to 1),
            confirmedOutputQuantity = 3, cooldownMinutes = 10),
        GoldCraftSpec(5997, "Elixir of Minor Defense", "Alchemy", 1, requiresLearnedRecipe = true,
            reagents = listOf(765 to 1, 2447 to 1, 3371 to 1), confirmedOutputQuantity = 1),
        GoldCraftSpec(3385, "Lesser Mana Potion", "Alchemy", 120, requiresLearnedRecipe = true,
            reagents = listOf(785 to 1, 3820 to 1, 3371 to 1), confirmedOutputQuantity = 1),
        GoldCraftSpec(5634, "Free Action Potion", "Alchemy", 150, requiresLearnedRecipe = true,
            reagents = listOf(6370 to 2, 3820 to 1, 3372 to 1), confirmedOutputQuantity = 1),
        GoldCraftSpec(6149, "Greater Mana Potion", "Alchemy", 205, requiresLearnedRecipe = true,
            reagents = listOf(3358 to 1, 3821 to 1, 3372 to 1), confirmedOutputQuantity = 1),
        GoldCraftSpec(9172, "Invisibility Potion", "Alchemy", 235, requiresLearnedRecipe = true,
            reagents = listOf(8845 to 1, 8838 to 1, 8925 to 1), confirmedOutputQuantity = 1),
        GoldCraftSpec(9187, "Elixir of Greater Agility", "Alchemy", 240, requiresLearnedRecipe = true,
            reagents = listOf(8838 to 1, 3821 to 1, 8925 to 1), confirmedOutputQuantity = 1),
        GoldCraftSpec(13443, "Superior Mana Potion", "Alchemy", 260, requiresLearnedRecipe = true,
            reagents = listOf(8838 to 2, 8839 to 2, 8925 to 1), confirmedOutputQuantity = 1),
        GoldCraftSpec(13452, "Elixir of the Mongoose", "Alchemy", 280, requiresLearnedRecipe = true,
            reagents = listOf(13465 to 2, 13466 to 2, 8925 to 1), confirmedOutputQuantity = 1),
        GoldCraftSpec(13454, "Greater Arcane Elixir", "Alchemy", 285, requiresLearnedRecipe = true,
            reagents = listOf(13463 to 3, 13465 to 1, 8925 to 1), confirmedOutputQuantity = 1),
        GoldCraftSpec(13444, "Major Mana Potion", "Alchemy", 295, requiresLearnedRecipe = true,
            reagents = listOf(13463 to 3, 13467 to 2, 8925 to 1), confirmedOutputQuantity = 1),
        GoldCraftSpec(13512, "Flask of Supreme Power", "Alchemy", 300, requiresLearnedRecipe = true,
            reagents = listOf(13463 to 30, 13465 to 10, 13468 to 1, 8925 to 1), confirmedOutputQuantity = 1),
        GoldCraftSpec(
            finishedItemId = 20749,
            name = "Brilliant Wizard Oil",
            profession = "Enchanting",
            requiredSkill = 300,
            requiresLearnedRecipe = true,
            recipeSourceHint = "Zandalar Tribe vendor (Rin'wosho)",
            reagents = listOf(14344 to 2, 4625 to 3, 18256 to 1),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 20748,
            name = "Brilliant Mana Oil",
            profession = "Enchanting",
            requiredSkill = 300,
            requiresLearnedRecipe = true,
            recipeSourceHint = "Zandalar Tribe vendor (Rin'wosho)",
            reagents = listOf(14344 to 2, 8831 to 3, 18256 to 1),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 20747,
            name = "Lesser Mana Oil",
            profession = "Enchanting",
            requiredSkill = 250,
            requiresLearnedRecipe = true,
            recipeSourceHint = "Silithus / Enchanting supplier",
            reagents = listOf(11176 to 3, 8831 to 2, 8925 to 1),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 20746,
            name = "Lesser Wizard Oil",
            profession = "Enchanting",
            requiredSkill = 200,
            requiresLearnedRecipe = true,
            recipeSourceHint = "Enchanting supplier vendor",
            reagents = listOf(11137 to 3, 17035 to 2, 3372 to 1),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 12810,
            name = "Enchanted Leather",
            profession = "Enchanting",
            requiredSkill = 250,
            requiresLearnedRecipe = false,
            recipeSourceHint = "Enchanting trainer",
            reagents = listOf(8170 to 1, 16202 to 1),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 11287,
            name = "Lesser Magic Wand",
            profession = "Enchanting",
            requiredSkill = 10,
            requiresLearnedRecipe = false,
            recipeSourceHint = "Enchanting trainer",
            reagents = listOf(4470 to 1, 10938 to 1),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 11288,
            name = "Greater Magic Wand",
            profession = "Enchanting",
            requiredSkill = 70,
            requiresLearnedRecipe = false,
            recipeSourceHint = "Enchanting trainer",
            reagents = listOf(4470 to 1, 10939 to 1),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 18262,
            name = "Elemental Sharpening Stone",
            profession = "Blacksmithing",
            requiredSkill = 300,
            requiresLearnedRecipe = true,
            recipeSourceHint = "Molten Core boss drop",
            reagents = listOf(7067 to 2, 12365 to 3),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 12404,
            name = "Dense Sharpening Stone",
            profession = "Blacksmithing",
            requiredSkill = 250,
            requiresLearnedRecipe = false,
            recipeSourceHint = "Blacksmithing trainer",
            reagents = listOf(12365 to 1),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 12643,
            name = "Dense Weightstone",
            profession = "Blacksmithing",
            requiredSkill = 250,
            requiresLearnedRecipe = false,
            recipeSourceHint = "Blacksmithing trainer",
            reagents = listOf(12365 to 1, 14047 to 1),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 12644,
            name = "Dense Grinding Stone",
            profession = "Blacksmithing",
            requiredSkill = 250,
            requiresLearnedRecipe = false,
            recipeSourceHint = "Blacksmithing trainer",
            reagents = listOf(12365 to 4),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 12645,
            name = "Thorium Shield Spike",
            profession = "Blacksmithing",
            requiredSkill = 275,
            requiresLearnedRecipe = true,
            recipeSourceHint = "High-level world drop",
            reagents = listOf(12359 to 4, 12644 to 4, 7076 to 2),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 7969,
            name = "Mithril Spurs",
            profession = "Blacksmithing",
            requiredSkill = 215,
            requiresLearnedRecipe = true,
            recipeSourceHint = "Mid-level world drop",
            reagents = listOf(3860 to 4, 7966 to 3),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 15872,
            name = "Arcanite Skeleton Key",
            profession = "Blacksmithing",
            requiredSkill = 275,
            requiresLearnedRecipe = false,
            recipeSourceHint = "Blacksmithing trainer",
            reagents = listOf(12360 to 1, 12644 to 1),
            confirmedOutputQuantity = 2
        ),
        GoldCraftSpec(
            finishedItemId = 16206,
            name = "Arcanite Rod",
            profession = "Blacksmithing",
            requiredSkill = 275,
            requiresLearnedRecipe = false,
            recipeSourceHint = "Blacksmithing trainer",
            reagents = listOf(12360 to 3, 12644 to 1),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 14048,
            name = "Bolt of Runecloth",
            profession = "Tailoring",
            requiredSkill = 250,
            requiresLearnedRecipe = false,
            recipeSourceHint = "Tailoring trainer",
            reagents = listOf(14047 to 5),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 14046,
            name = "Runecloth Bag",
            profession = "Tailoring",
            requiredSkill = 260,
            requiresLearnedRecipe = true,
            recipeSourceHint = "Winterspring vendor (Qia)",
            reagents = listOf(14048 to 5, 8170 to 2, 14341 to 1),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 14342,
            name = "Mooncloth",
            profession = "Tailoring",
            requiredSkill = 250,
            requiresLearnedRecipe = true,
            recipeSourceHint = "Winterspring vendor (Qia)",
            reagents = listOf(14256 to 2),
            confirmedOutputQuantity = 1,
            cooldownMinutes = 5760
        ),
        GoldCraftSpec(
            finishedItemId = 14155,
            name = "Mooncloth Bag",
            profession = "Tailoring",
            requiredSkill = 300,
            requiresLearnedRecipe = true,
            recipeSourceHint = "High-level world drop",
            reagents = listOf(14048 to 4, 14342 to 1, 14341 to 1),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 19682,
            name = "Bloodvine Vest",
            profession = "Tailoring",
            requiredSkill = 300,
            requiresLearnedRecipe = true,
            recipeSourceHint = "Zandalar Tribe vendor (Rin'wosho)",
            reagents = listOf(14342 to 3, 19726 to 5, 12804 to 4, 14048 to 4, 14227 to 2),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 19683,
            name = "Bloodvine Leggings",
            profession = "Tailoring",
            requiredSkill = 300,
            requiresLearnedRecipe = true,
            recipeSourceHint = "Zandalar Tribe vendor (Rin'wosho)",
            reagents = listOf(14342 to 4, 19726 to 4, 12804 to 4, 14048 to 4, 14227 to 2),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 19684,
            name = "Bloodvine Boots",
            profession = "Tailoring",
            requiredSkill = 300,
            requiresLearnedRecipe = true,
            recipeSourceHint = "Zandalar Tribe vendor (Rin'wosho)",
            reagents = listOf(14342 to 3, 19726 to 3, 12810 to 4, 14048 to 4, 14227 to 4),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 15063,
            name = "Devilsaur Gauntlets",
            profession = "Leatherworking",
            requiredSkill = 285,
            requiresLearnedRecipe = true,
            recipeSourceHint = "Tribal Leatherworking / Un'Goro drop",
            reagents = listOf(8170 to 30, 15417 to 8, 14341 to 1),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 15062,
            name = "Devilsaur Leggings",
            profession = "Leatherworking",
            requiredSkill = 300,
            requiresLearnedRecipe = true,
            recipeSourceHint = "Tribal Leatherworking / Un'Goro drop",
            reagents = listOf(8170 to 30, 15417 to 14, 15407 to 1, 14341 to 1),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 15564,
            name = "Rugged Armor Kit",
            profession = "Leatherworking",
            requiredSkill = 250,
            requiresLearnedRecipe = false,
            recipeSourceHint = "Leatherworking trainer",
            reagents = listOf(8170 to 5),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 15407,
            name = "Cured Rugged Hide",
            profession = "Leatherworking",
            requiredSkill = 250,
            requiresLearnedRecipe = false,
            recipeSourceHint = "Salt Shaker refinement",
            reagents = listOf(8171 to 1, 15409 to 1),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 18510,
            name = "Hide of the Wild",
            profession = "Leatherworking",
            requiredSkill = 300,
            requiresLearnedRecipe = true,
            recipeSourceHint = "Dire Maul North (Knot Thimblejack)",
            reagents = listOf(8170 to 30, 12803 to 12, 7080 to 10, 18512 to 8, 15407 to 3, 14341 to 8),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 15088,
            name = "Wicked Leather Belt",
            profession = "Leatherworking",
            requiredSkill = 280,
            requiresLearnedRecipe = true,
            recipeSourceHint = "High-level dungeon/world drop",
            reagents = listOf(8170 to 14, 2325 to 2, 14341 to 2),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 4265,
            name = "Heavy Armor Kit",
            profession = "Leatherworking",
            requiredSkill = 150,
            requiresLearnedRecipe = false,
            recipeSourceHint = "Leatherworking trainer",
            reagents = listOf(4234 to 5, 2321 to 1),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 10646,
            name = "Goblin Sapper Charge",
            profession = "Engineering",
            requiredSkill = 205,
            requiresLearnedRecipe = true,
            recipeSourceHint = "Goblin Engineering trainer",
            reagents = listOf(4338 to 1, 10505 to 3, 10560 to 1),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 18641,
            name = "Dense Dynamite",
            profession = "Engineering",
            requiredSkill = 250,
            requiresLearnedRecipe = false,
            recipeSourceHint = "Engineering trainer",
            reagents = listOf(15992 to 2, 14047 to 3),
            confirmedOutputQuantity = 2
        ),
        GoldCraftSpec(
            finishedItemId = 15993,
            name = "Thorium Grenade",
            profession = "Engineering",
            requiredSkill = 260,
            requiresLearnedRecipe = false,
            recipeSourceHint = "Engineering trainer",
            reagents = listOf(15994 to 1, 12359 to 3, 15992 to 3, 14047 to 3),
            confirmedOutputQuantity = 3
        ),
        GoldCraftSpec(
            finishedItemId = 4390,
            name = "Iron Grenade",
            profession = "Engineering",
            requiredSkill = 175,
            requiresLearnedRecipe = false,
            recipeSourceHint = "Engineering trainer",
            reagents = listOf(3575 to 1, 4377 to 1, 4306 to 1),
            confirmedOutputQuantity = 2
        ),
        GoldCraftSpec(
            finishedItemId = 10548,
            name = "Sniper Scope",
            profession = "Engineering",
            requiredSkill = 240,
            requiresLearnedRecipe = true,
            recipeSourceHint = "High-level world drop",
            reagents = listOf(10559 to 1, 7910 to 1, 6037 to 2),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 15997,
            name = "Thorium Shells",
            profession = "Engineering",
            requiredSkill = 285,
            requiresLearnedRecipe = true,
            recipeSourceHint = "Engineering schematic drop",
            reagents = listOf(12359 to 2, 15992 to 1),
            confirmedOutputQuantity = 200
        ),
        GoldCraftSpec(
            finishedItemId = 18283,
            name = "Biznicks 247x128 Accurascope",
            profession = "Engineering",
            requiredSkill = 300,
            requiresLearnedRecipe = true,
            recipeSourceHint = "Molten Core boss drop",
            reagents = listOf(17011 to 2, 7076 to 2, 16006 to 4, 11371 to 6, 16000 to 1),
            confirmedOutputQuantity = 1
        ),
        GoldCraftSpec(
            finishedItemId = 3859,
            name = "Smelt Steel",
            profession = "Mining",
            requiredSkill = 1,
            requiresLearnedRecipe = true,
            reagents = listOf(3575 to 1, 3857 to 1),
            confirmedOutputQuantity = 1
        ),
    ) + CookingCatalog.recipes + AlchemyCatalog.recipes).distinctBy { it.finishedItemId }

    // Ordinary mob drops + gathering routes with concrete creature/node sources, zones, and exact Wowhead Forever reference URLs.
    val defaultFarmSpecs: List<GoldFarmSpec> = listOf(
        GoldFarmSpec(
            farmId = "farm_badlands_earth",
            title = "Elemental Earth Rock Elementals",
            primaryItemId = 7067,
            primaryItemName = "Elemental Earth",
            sourceName = "Rock Elemental / Rumbling Exile",
            sourceKind = FarmSourceKind.CREATURE_DROP,
            location = "Badlands / Arathi Highlands",
            minLevel = 40,
            requiredProfession = null,
            requiredSkill = null,
            isGathering = false,
            trackedDropIds = listOf(7067),
            sourceReferenceName = "Wowhead Forever",
            sourceReferenceUrl = "https://www.wowhead.com/forever/item=7067#dropped-by",
            notes = "Ordinary mob drop loop; feeds Blacksmithing & raid protection potions."
        ),
        GoldFarmSpec(
            farmId = "farm_felwood_satyrs",
            title = "Felcloth & Runecloth Satyrs",
            primaryItemId = 14256,
            primaryItemName = "Felcloth",
            sourceName = "Jadefire Satyr / Jadefire Felsworn",
            sourceKind = FarmSourceKind.CREATURE_DROP,
            location = "Felwood (Jadefire Run / Jaedenar)",
            minLevel = 52,
            requiredProfession = null,
            requiredSkill = null,
            isGathering = false,
            trackedDropIds = listOf(14256, 14047),
            sourceReferenceName = "Wowhead Forever",
            sourceReferenceUrl = "https://www.wowhead.com/forever/item=14256#dropped-by",
            notes = "Ordinary solo mob farm; no gathering profession required."
        ),
        GoldFarmSpec(
            farmId = "farm_azshara_water",
            title = "Essence of Water Elementals",
            primaryItemId = 7080,
            primaryItemName = "Essence of Water",
            sourceName = "Toxic Horror / Bay of Storms Water Elementals",
            sourceKind = FarmSourceKind.CREATURE_DROP,
            location = "Azshara (Bay of Storms) / Felwood",
            minLevel = 54,
            requiredProfession = null,
            requiredSkill = null,
            isGathering = false,
            trackedDropIds = listOf(7080),
            sourceReferenceName = "Wowhead Forever",
            sourceReferenceUrl = "https://www.wowhead.com/forever/item=7080#dropped-by",
            notes = "Ordinary mob drop; open-world competition varies by hour."
        ),
        GoldFarmSpec(
            farmId = "farm_strat_orbs",
            title = "Stratholme Live Righteous Orbs",
            primaryItemId = 12811,
            primaryItemName = "Righteous Orb",
            sourceName = "Crimson Elite / Scarlet Crusade",
            sourceKind = FarmSourceKind.CREATURE_DROP,
            location = "Eastern Plaguelands (Stratholme Live)",
            minLevel = 58,
            requiredProfession = null,
            requiredSkill = null,
            isGathering = false,
            trackedDropIds = listOf(12811, 14047, 14344),
            sourceReferenceName = "Wowhead Forever",
            sourceReferenceUrl = "https://www.wowhead.com/forever/item=12811#dropped-by",
            notes = "Instanced 5-player dungeon farm; zero open-world node competition."
        ),
        GoldFarmSpec(
            farmId = "farm_winterspring_herbs",
            title = "Winterspring Herb Loop",
            primaryItemId = 13467,
            primaryItemName = "Icecap",
            sourceName = "Icecap herb node",
            sourceKind = FarmSourceKind.HERBALISM_NODE,
            location = "Winterspring",
            minLevel = 55,
            requiredProfession = "Herbalism",
            requiredSkill = 285,
            isGathering = true,
            trackedDropIds = listOf(13467, 13465, 13468),
            sourceReferenceName = "Wowhead Forever",
            sourceReferenceUrl = "https://www.wowhead.com/forever/item=13467#gathered-from-object",
            notes = "Gathering route for Icecap, Mountain Silversage, and occasional Black Lotus."
        ),
        GoldFarmSpec(
            farmId = "farm_plaguelands_herbs",
            title = "Plaguelands Plaguebloom & Silversage",
            primaryItemId = 13466,
            primaryItemName = "Plaguebloom",
            sourceName = "Plaguebloom herb node",
            sourceKind = FarmSourceKind.HERBALISM_NODE,
            location = "Eastern / Western Plaguelands",
            minLevel = 54,
            requiredProfession = "Herbalism",
            requiredSkill = 285,
            isGathering = true,
            trackedDropIds = listOf(13466, 13465, 13463),
            sourceReferenceName = "Wowhead Forever",
            sourceReferenceUrl = "https://www.wowhead.com/forever/item=13466#gathered-from-object",
            notes = "Gathering route directly supplying Elixir of the Mongoose & Arcane Elixir."
        ),
        GoldFarmSpec(
            farmId = "farm_epl_mining",
            title = "Rich Thorium Vein Loop",
            primaryItemId = 12363,
            primaryItemName = "Arcane Crystal",
            sourceName = "Rich Thorium Vein",
            sourceKind = FarmSourceKind.MINING_VEIN,
            location = "Eastern Plaguelands / Un'Goro Crater",
            minLevel = 55,
            requiredProfession = "Mining",
            requiredSkill = 275,
            isGathering = true,
            trackedDropIds = listOf(12363, 12359),
            sourceReferenceName = "Wowhead Forever",
            sourceReferenceUrl = "https://www.wowhead.com/forever/item=12363#mined-from-object",
            notes = "Gathering route for Rich Thorium veins (Arcane Crystals & Thorium)."
        ),
        GoldFarmSpec(
            farmId = "farm_ungoro_leather",
            title = "Un'Goro Rugged Leather Loop",
            primaryItemId = 8170,
            primaryItemName = "Rugged Leather",
            sourceName = "Devilsaur / Un'Goro Beasts",
            sourceKind = FarmSourceKind.SKINNING_BEAST,
            location = "Un'Goro Crater",
            minLevel = 53,
            requiredProfession = "Skinning",
            requiredSkill = 250,
            isGathering = true,
            trackedDropIds = listOf(8170),
            sourceReferenceName = "Wowhead Forever",
            sourceReferenceUrl = "https://www.wowhead.com/forever/item=8170#skinned-from",
            notes = "Beast skinning loop; supplies Leatherworking recipes."
        ),
        GoldFarmSpec(
            farmId = "farm_azshara_fishing",
            title = "Azshara Stonescale Eel Pools",
            primaryItemId = 13422,
            primaryItemName = "Stonescale Eel",
            sourceName = "Stonescale Eel Swarm / Coastal Waters",
            sourceKind = FarmSourceKind.FISHING_POOL,
            location = "Azshara Coast / Tanaris",
            minLevel = 45,
            requiredProfession = "Fishing",
            requiredSkill = 225,
            isGathering = true,
            trackedDropIds = listOf(13422),
            sourceReferenceName = "Wowhead Forever",
            sourceReferenceUrl = "https://www.wowhead.com/forever/item=13422#fished-in",
            notes = "Coastal pool fishing; low combat risk."
        )
    )

    /**
     * Classifies a drop observation row, explicitly detecting Wowhead's "(Classic Era)" fallback rows
     * so they are always labeled as Classic Era fallback and excluded from Forever-based rankings.
     */
    fun classifyDropObservation(
        farmId: String,
        itemId: Int,
        sourceName: String,
        zone: String,
        rawVersionOrRowLabel: String? = null,
        rawDropChancePct: Double? = null,
        rawSampleSize: Int? = null,
        sourceReferenceName: String = "Wowhead Forever",
        sourceReferenceUrl: String,
        cachedAtEpochMs: Long? = null
    ): FarmDropObservation {
        val validPct = rawDropChancePct?.takeIf { !it.isNaN() && it in 0.0..100.0 }
        val validSample = rawSampleSize?.takeIf { it > 0 }
        val label = rawVersionOrRowLabel.orEmpty()
        val isClassicEraFallback = label.contains("(Classic Era)", ignoreCase = true) ||
            label.contains("Classic Era", ignoreCase = true)

        return when {
            validPct == null -> FarmDropObservation(
                farmId = farmId,
                itemId = itemId,
                sourceName = sourceName,
                zone = zone,
                basis = DropRateBasis.FOREVER_UNKNOWN,
                dropChancePct = null,
                sampleSize = null,
                gameVersionLabel = "WoW: Forever",
                sourceReferenceName = sourceReferenceName,
                sourceReferenceUrl = sourceReferenceUrl,
                cachedAtEpochMs = cachedAtEpochMs
            )

            isClassicEraFallback -> FarmDropObservation(
                farmId = farmId,
                itemId = itemId,
                sourceName = sourceName,
                zone = zone,
                basis = DropRateBasis.CLASSIC_ERA_FALLBACK,
                dropChancePct = validPct,
                sampleSize = validSample,
                gameVersionLabel = "Classic Era fallback",
                sourceReferenceName = sourceReferenceName,
                sourceReferenceUrl = sourceReferenceUrl,
                cachedAtEpochMs = cachedAtEpochMs
            )

            else -> FarmDropObservation(
                farmId = farmId,
                itemId = itemId,
                sourceName = sourceName,
                zone = zone,
                basis = DropRateBasis.FOREVER_OBSERVED,
                dropChancePct = validPct,
                sampleSize = validSample,
                gameVersionLabel = "WoW: Forever",
                sourceReferenceName = sourceReferenceName,
                sourceReferenceUrl = sourceReferenceUrl,
                cachedAtEpochMs = cachedAtEpochMs
            )
        }
    }

    /**
     * Selects the preferred drop observation for a farm:
     * 1. Forever-specific observation (preferring larger sample size)
     * 2. Explicitly labeled Classic Era fallback (excluded from Forever-based rankings)
     * 3. Default honest "Forever drop rate unknown" pointing to the exact reference page.
     */
    fun selectPreferredDropObservation(
        spec: GoldFarmSpec,
        candidates: List<FarmDropObservation>
    ): FarmDropObservation {
        val matching = candidates.filter {
            it.farmId == spec.farmId && it.itemId == spec.primaryItemId && it.hasValidReferenceUrl
        }
        val foreverBest = matching
            .filter { it.isEligibleForForeverRanking }
            .sortedWith(
                compareByDescending<FarmDropObservation> { it.sampleSize ?: -1 }
                    .thenByDescending { it.cachedAtEpochMs ?: 0L }
            )
            .firstOrNull()
        if (foreverBest != null) return foreverBest

        val classicFallback = matching
            .filter { it.basis == DropRateBasis.CLASSIC_ERA_FALLBACK && it.dropChancePct != null }
            .sortedWith(
                compareByDescending<FarmDropObservation> { it.sampleSize ?: -1 }
                    .thenByDescending { it.cachedAtEpochMs ?: 0L }
            )
            .firstOrNull()
        if (classicFallback != null) return classicFallback

        return defaultUnknownObservation(spec)
    }

    fun defaultUnknownObservation(spec: GoldFarmSpec): FarmDropObservation = FarmDropObservation(
        farmId = spec.farmId,
        itemId = spec.primaryItemId,
        sourceName = spec.sourceName,
        zone = spec.zone,
        basis = DropRateBasis.FOREVER_UNKNOWN,
        dropChancePct = null,
        sampleSize = null,
        gameVersionLabel = "WoW: Forever",
        sourceReferenceName = spec.sourceReferenceName,
        sourceReferenceUrl = spec.sourceReferenceUrl,
        cachedAtEpochMs = null
    )

    const val DROP_DATA_ATTRIBUTION: String =
        "Drop data: Drop Tables contributors (CC BY-SA 4.0) & wow-forever-kb"

    fun formatDropChanceSummary(obs: FarmDropObservation): String {
        val pct = obs.dropChancePct
        val pctText = pct?.let { String.format(Locale.US, "%.1f%%", it) }
        val killsText = obs.sampleSize?.takeIf { it > 0 }?.let {
            NumberFormat.getIntegerInstance(Locale.US).format(it)
        }
        return when (obs.basis) {
            DropRateBasis.FOREVER_OBSERVED -> when {
                pctText == null -> "Drop rate unrecorded"
                killsText != null -> "~$pctText drop ($killsText kills)"
                else -> "~$pctText Forever drop"
            }

            DropRateBasis.CLASSIC_ERA_FALLBACK ->
                if (pctText != null) "~$pctText Classic est." else "Drop rate unrecorded"

            DropRateBasis.FOREVER_UNKNOWN -> "Drop rate unrecorded"
        }
    }

    fun formatDropRateBadge(obs: FarmDropObservation): String {
        val pctText = obs.dropChancePct?.let { String.format(Locale.US, "%.1f%%", it) }
        return when (obs.basis) {
            DropRateBasis.FOREVER_OBSERVED ->
                if (pctText != null) "~$pctText Forever drop" else "Drop rate unrecorded"

            DropRateBasis.CLASSIC_ERA_FALLBACK ->
                if (pctText != null) "~$pctText Classic est." else "Drop rate unrecorded"

            DropRateBasis.FOREVER_UNKNOWN -> "Drop rate unrecorded"
        }
    }

    /**
     * Sorts farm opportunities. Forever-based drop-rate sorting strictly excludes
     * Classic Era fallback rows and unknown percentages from Forever rankings.
     */
    fun sortFarmOpportunities(
        opportunities: List<FarmGoldOpportunity>,
        sort: MakeGoldSort
    ): List<FarmGoldOpportunity> = when (sort) {
        MakeGoldSort.READINESS -> opportunities.sortedWith(
            compareBy<FarmGoldOpportunity> { it.readiness.ordinal }
                .thenByDescending { if (it.dropObservation.isEligibleForForeverRanking) 1 else 0 }
                .thenByDescending {
                    if (it.dropObservation.isEligibleForForeverRanking) it.dropObservation.dropChancePct ?: -1.0 else -1.0
                }
                .thenByDescending { it.verifiedUnitBuyoutCopper ?: -1L }
                .thenBy { it.spec.primaryItemName }
        )

        MakeGoldSort.FOREVER_DROP_RATE -> {
            val rankedForever = opportunities
                .filter { it.dropObservation.isEligibleForForeverRanking }
                .sortedWith(
                    compareByDescending<FarmGoldOpportunity> { it.dropObservation.dropChancePct ?: -1.0 }
                        .thenByDescending { it.dropObservation.sampleSize ?: -1 }
                        .thenBy { it.spec.primaryItemName }
                )
            val unranked = opportunities
                .filterNot { it.dropObservation.isEligibleForForeverRanking }
                .sortedWith(
                    compareBy<FarmGoldOpportunity> { it.readiness.ordinal }
                        .thenBy { it.spec.primaryItemName }
                )
            rankedForever + unranked
        }

        MakeGoldSort.ASKING_PRICE -> opportunities.sortedWith(
            compareByDescending<FarmGoldOpportunity> { it.verifiedUnitBuyoutCopper ?: -1L }
                .thenBy { it.spec.primaryItemName }
        )

        MakeGoldSort.LISTINGS -> opportunities.sortedWith(
            compareByDescending<FarmGoldOpportunity> { it.listingCount ?: -1 }
                .thenBy { it.spec.primaryItemName }
        )

        MakeGoldSort.NAME -> opportunities.sortedBy { it.spec.primaryItemName }
    }

    fun craftGainComparator(): Comparator<CraftGoldOpportunity> =
        compareByDescending<CraftGoldOpportunity> { it.isEligibleForPersonalSuggestion }
            .thenByDescending { it.estimatedEconomicMarginCopper?.toDouble() }
            .thenBy { it.spec.name }

    fun sortCraftOpportunitiesForGain(
        opportunities: List<CraftGoldOpportunity>
    ): List<CraftGoldOpportunity> = opportunities.sortedWith(craftGainComparator())

    /**
     * Demand assessment strictly requires observed sales volume evidence.
     * Listings and asking prices alone ALWAYS return DEMAND_UNKNOWN.
     */
    fun assessDemand(
        snapshot: MarketItemSnapshot?,
        region: WowRegion,
        ruleset: WowRuleset
    ): DemandAssessment {
        if (snapshot == null ||
            snapshot.observedRegion != region ||
            snapshot.observedRuleset != ruleset
        ) {
            return DemandAssessment(
                status = DemandStatus.DEMAND_UNKNOWN,
                evidenceSummary = "Demand unknown — no sales volume data for ${region.code} ${ruleset.apiName}."
            )
        }
        val sales = snapshot.salesEvidence
        if (sales == null || sales.soldUnitsObserved < 0 || sales.observationWindowHours <= 0) {
            val listingNote = snapshot.quantity?.let {
                " ($it listed; listings alone do not prove sales)"
            }.orEmpty()
            return DemandAssessment(
                status = DemandStatus.DEMAND_UNKNOWN,
                evidenceSummary = "Demand unknown$listingNote."
            )
        }
        val dailyRate = sales.soldUnitsObserved.toDouble() * (24.0 / sales.observationWindowHours.toDouble())
        val status = when {
            dailyRate >= 25.0 -> DemandStatus.HIGH_DEMAND
            dailyRate >= 6.0 -> DemandStatus.MODERATE_DEMAND
            else -> DemandStatus.LOW_DEMAND
        }
        val period = "${sales.observationWindowHours}h window"
        return DemandAssessment(
            status = status,
            evidenceSummary = "${sales.soldUnitsObserved} sold / ${sales.observationWindowHours}h · ${sales.sourceLabel}",
            observationPeriodLabel = period
        )
    }

    private data class ResolvedCraftSpec(
        val spec: GoldCraftSpec,
        val scannedEntry: ScannedTradeSkillRecipe? = null,
        val scannedProfession: ScannedProfessionRecipes? = null,
        val scannedNames: Map<Int, String> = emptyMap()
    )

    private fun normalizeRecipeMatchKey(raw: String): String =
        raw.trim().replace('’', '\'').lowercase()

    private fun resolveEffectiveCraftSpecs(
        baseSpecs: List<GoldCraftSpec>,
        profile: CharacterProfessionProfile?
    ): List<ResolvedCraftSpec> {
        val scannedByProf = profile?.scannedRecipes.orEmpty()
            .entries
            .associate { (k, v) -> professionKey(k) to v }
        if (scannedByProf.isEmpty()) {
            return baseSpecs.map { ResolvedCraftSpec(spec = it) }
        }

        val consumedByProf = mutableMapOf<String, MutableSet<Int>>()
        val resolved = baseSpecs.map { base ->
            val pKey = professionKey(base.profession)
            val scannedProf = scannedByProf[pKey]
            if (scannedProf == null) {
                ResolvedCraftSpec(spec = base)
            } else {
                val baseNameKey = normalizeRecipeMatchKey(base.name)
                val matchIdx = scannedProf.entries.indexOfFirst { entry ->
                    (entry.craftedItemId > 0 && entry.craftedItemId == base.finishedItemId) ||
                        normalizeRecipeMatchKey(entry.name) == baseNameKey
                }
                if (matchIdx >= 0) {
                    consumedByProf.getOrPut(pKey) { mutableSetOf() }.add(matchIdx)
                    val entry = scannedProf.entries[matchIdx]
                    val liveReagents = entry.reagents
                        .filter { it.id > 0 }
                        .map { it.id to it.count.coerceAtLeast(1) }
                    val effectiveReagents = if (liveReagents.isNotEmpty()) liveReagents else base.reagents
                    val effectiveYield = entry.minMade.takeIf { it > 0 } ?: base.confirmedOutputQuantity
                    val effectiveOutputId = entry.craftedItemId.takeIf { it > 0 } ?: base.finishedItemId
                    val namesMap = buildMap<Int, String> {
                        if (entry.craftedItemId > 0 && entry.name.isNotBlank()) {
                            put(entry.craftedItemId, entry.name)
                        }
                        entry.reagents.forEach { r ->
                            if (r.id > 0 && r.name.isNotBlank()) put(r.id, r.name)
                        }
                    }
                    ResolvedCraftSpec(
                        spec = base.copy(
                            finishedItemId = effectiveOutputId,
                            reagents = effectiveReagents,
                            confirmedOutputQuantity = effectiveYield,
                            requiresLearnedRecipe = !entry.learned
                        ),
                        scannedEntry = entry,
                        scannedProfession = scannedProf,
                        scannedNames = namesMap
                    )
                } else {
                    ResolvedCraftSpec(spec = base, scannedProfession = scannedProf)
                }
            }
        }.toMutableList()

        val seenOutputAndProf = resolved.map { professionKey(it.spec.profession) to it.spec.finishedItemId }.toMutableSet()
        scannedByProf.forEach { (pKey, scannedProf) ->
            val consumed = consumedByProf[pKey].orEmpty()
            scannedProf.entries.forEachIndexed { idx, entry ->
                if (idx in consumed) return@forEachIndexed
                if (entry.craftedItemId <= 0) return@forEachIndexed
                val liveReagents = entry.reagents
                    .filter { it.id > 0 }
                    .map { it.id to it.count.coerceAtLeast(1) }
                if (liveReagents.isEmpty()) return@forEachIndexed
                if ((pKey to entry.craftedItemId) in seenOutputAndProf) return@forEachIndexed
                seenOutputAndProf.add(pKey to entry.craftedItemId)

                val namesMap = buildMap<Int, String> {
                    if (entry.name.isNotBlank()) put(entry.craftedItemId, entry.name)
                    entry.reagents.forEach { r ->
                        if (r.id > 0 && r.name.isNotBlank()) put(r.id, r.name)
                    }
                }
                val newSpec = GoldCraftSpec(
                    finishedItemId = entry.craftedItemId,
                    name = entry.name,
                    profession = scannedProf.profession,
                    requiredSkill = profile?.skillFor(scannedProf.profession)
                        ?: scannedProf.skill.takeIf { it > 0 }
                        ?: 1,
                    requiresLearnedRecipe = !entry.learned,
                    recipeSourceHint = "Scanned via SavedVariables",
                    reagents = liveReagents,
                    confirmedOutputQuantity = entry.minMade.coerceAtLeast(1)
                )
                resolved += ResolvedCraftSpec(
                    spec = newSpec,
                    scannedEntry = entry,
                    scannedProfession = scannedProf,
                    scannedNames = namesMap
                )
            }
        }

        return resolved
    }

    fun evaluateCrafts(
        character: ForeverCharacter?,
        profile: CharacterProfessionProfile?,
        marketMap: Map<Int, MarketItemSnapshot>,
        region: WowRegion,
        ruleset: WowRuleset,
        specs: List<GoldCraftSpec> = craftSpecs(),
        nowMs: Long = System.currentTimeMillis()
    ): List<CraftGoldOpportunity> {
        val catalogNames = ForeverCatalog.trackedMarketItems.associate { it.itemId to it.name }
        val resolvedSpecs = resolveEffectiveCraftSpecs(specs, profile)

        return resolvedSpecs.map { resolved ->
            val spec = resolved.spec
            val scannedEntry = resolved.scannedEntry
            val scannedProf = resolved.scannedProfession
            val finishedSnap = marketMap[spec.finishedItemId]?.takeIf {
                it.observedRegion == region && it.observedRuleset == ruleset
            }
            val demand = assessDemand(finishedSnap, region, ruleset)

            // 1. Character readiness
            val (readiness, readinessReason) = evaluateCraftReadiness(
                character = character,
                profile = profile,
                spec = spec,
                scannedEntry = scannedEntry
            )

            // 2. Cross-profession supply detection
            val suppliedReagentsByProf = mutableMapOf<String, MutableList<String>>()
            var oldestCachedObsMs: Long? = null
            var usedRollingAvgFallback = false
            var usedCachedFallbackPrice = false
            fun noteFallbackSnapshot(snap: MarketItemSnapshot) {
                usedCachedFallbackPrice = true
                if (snap.sourceLabel.startsWith("AHledger avg", ignoreCase = true)) {
                    usedRollingAvgFallback = true
                } else {
                    val obsMs = snap.observedAtEpochMs
                    if (obsMs != null && obsMs > 0L) {
                        oldestCachedObsMs = oldestCachedObsMs?.let { minOf(it, obsMs) } ?: obsMs
                    }
                }
            }

            val reagentBreakdowns = spec.reagents.map { (matId, reqQty) ->
                val matSnap = marketMap[matId]?.takeIf {
                    it.observedRegion == region && it.observedRuleset == ruleset
                }
                val matName = matSnap?.name
                    ?: resolved.scannedNames[matId]
                    ?: catalogNames[matId]
                    ?: ItemDisplayResolver.verifiedEnglishBaseName(matId)
                    ?: "Item #$matId"
                val exactCount = profile?.exactOwnedCount(matId) ?: 0
                val ownedQty = exactCount.coerceAtMost(reqQty)
                val isPresenceOnly = profile?.isMaterialPresentWithoutExactCount(matId) == true
                val toBuyQty = (reqQty - ownedQty).coerceAtLeast(0)
                val vendor = vendorPrices[matId]
                val useVendor = vendor != null
                val freshAuctionUnit = if (useVendor) {
                    null
                } else {
                    matSnap?.takeIf {
                        it.isCurrentFreshCraftQuoteFor(region, ruleset)
                    }?.minBuyoutCopper
                }
                val cachedAuctionSnap = if (!useVendor && freshAuctionUnit == null) {
                    matSnap?.takeIf { it.isUsableCachedFallbackFor(region, ruleset, nowMs) }
                } else {
                    null
                }
                val cachedAuctionUnit = cachedAuctionSnap?.minBuyoutCopper
                val auctionUnit = if (useVendor) null else (freshAuctionUnit ?: cachedAuctionUnit)
                if (!useVendor && cachedAuctionSnap != null) {
                    noteFallbackSnapshot(cachedAuctionSnap)
                }
                val unitBuyout = if (useVendor) vendor else auctionUnit
                val supplier = reagentSupplierProfession[matId]?.takeIf { profName ->
                    !profName.equals(spec.profession, ignoreCase = true) &&
                        profile?.hasProfession(profName) == true
                }
                if (supplier != null) {
                    suppliedReagentsByProf.getOrPut(supplier) { mutableListOf() }.add(matName)
                }
                CraftReagentBreakdown(
                    itemId = matId,
                    itemName = matName,
                    requiredQty = reqQty,
                    ownedQty = ownedQty,
                    toBuyQty = toBuyQty,
                    unitBuyoutCopper = unitBuyout,
                    fullOpportunityCostCopper = unitBuyout?.times(reqQty),
                    cashOutlayCopper = if (toBuyQty == 0) 0L else unitBuyout?.times(toBuyQty),
                    auctionUnit = auctionUnit,
                    buySource = if (useVendor) "Vendor" else "AH",
                    suppliedByProfession = supplier,
                    listingCount = if (useVendor) null else matSnap?.quantity,
                    isPresenceOnly = isPresenceOnly
                )
            }
            val crossProfNote = if (suppliedReagentsByProf.isNotEmpty()) {
                suppliedReagentsByProf.entries.joinToString(" · ") { (prof, mats) ->
                    "Your $prof can supply ${mats.joinToString(", ")}"
                }
            } else {
                null
            }

            // 3. Batch economics (requires confirmed yield + fresh verified, 7-day cached, or AHledger avg fallback quotes)
            val yieldQty = spec.confirmedOutputQuantity?.takeIf { it > 0 }
            val finishedFreshUnit = finishedSnap?.takeIf {
                it.isCurrentFreshCraftQuoteFor(region, ruleset)
            }?.minBuyoutCopper
            val finishedCachedSnap = if (finishedFreshUnit == null) {
                finishedSnap?.takeIf { it.isUsableCachedFallbackFor(region, ruleset, nowMs) }
            } else {
                null
            }
            if (finishedCachedSnap != null) {
                noteFallbackSnapshot(finishedCachedSnap)
            }
            val finishedCachedUnit = finishedCachedSnap?.minBuyoutCopper
            val finishedResolvedUnit = finishedFreshUnit ?: finishedCachedUnit
            val allReagentsPriced = reagentBreakdowns.isNotEmpty() &&
                reagentBreakdowns.all { it.unitBuyoutCopper != null }

            val canComputeEconomics = yieldQty != null && finishedResolvedUnit != null && allReagentsPriced
            val actuallyUsedCachedFallback = canComputeEconomics &&
                (usedCachedFallbackPrice || usedRollingAvgFallback || oldestCachedObsMs != null)
            val cachedFallbackAgeLabel = when {
                !canComputeEconomics -> null
                oldestCachedObsMs != null -> formatLastSeenAge(oldestCachedObsMs, nowMs)
                usedRollingAvgFallback -> "AHledger avg · 0 listed"
                usedCachedFallbackPrice -> "Cached AH quote"
                else -> null
            }
            val grossProceeds = if (canComputeEconomics) finishedResolvedUnit!! * yieldQty!! else null
            val ahFee = grossProceeds?.let { (it.toDouble() * spec.ahFeeRate).roundToLong() }
            val netProceeds = if (grossProceeds != null && ahFee != null) grossProceeds - ahFee else null
            val fullMatCost = if (canComputeEconomics) {
                reagentBreakdowns.sumOf { it.fullOpportunityCostCopper ?: 0L }
            } else null
            val cashOutlay = if (canComputeEconomics) {
                reagentBreakdowns.sumOf { it.cashOutlayCopper ?: 0L }
            } else null
            val econMargin = if (netProceeds != null && fullMatCost != null) {
                netProceeds - fullMatCost
            } else null

            val missingReagents = reagentBreakdowns.filter { it.unitBuyoutCopper == null }
            val pricingStatusNote = when {
                canComputeEconomics && cachedFallbackAgeLabel != null ->
                    "Cached AH quote ($cachedFallbackAgeLabel)."
                canComputeEconomics -> null
                yieldQty == null -> "Batch yield unconfirmed for this patch — margin withheld."
                finishedSnap == null || !finishedSnap.hasObservedQuote ->
                    if (spec.finishedItemId > 0) {
                        "Missing quote: ${spec.name} (#${spec.finishedItemId})"
                    } else {
                        "No verified quote for ${spec.name} on ${region.code} ${ruleset.apiName}."
                    }
                finishedResolvedUnit == null && finishedSnap.provenance == QuoteProvenance.VERIFIED_UNIT_BUYOUT ->
                    if (spec.finishedItemId > 0) {
                        "Missing quote: ${spec.name} (#${spec.finishedItemId}) · stale quote retained"
                    } else {
                        "Stale quote retained — fresh craft margin suppressed until refresh succeeds."
                    }
                finishedSnap.provenance != QuoteProvenance.VERIFIED_UNIT_BUYOUT ->
                    if (spec.finishedItemId > 0) {
                        "Missing quote: ${spec.name} (#${spec.finishedItemId}) · unverified unit buyout"
                    } else {
                        "Unverified provider price — margin withheld until unit buyout is confirmed."
                    }
                missingReagents.isNotEmpty() -> {
                    val missingSummary = missingReagents.take(2).joinToString(", ") {
                        "${it.itemName} (#${it.itemId})"
                    }
                    "Missing quote: $missingSummary"
                }
                else -> "Missing fresh verified quote for one or more reagents."
            }

            val marked = reagentBreakdowns.filter { it.ownedQty > 0 }
            val markedGain = if (netProceeds != null && cashOutlay != null && marked.isNotEmpty() &&
                marked.all { vendorPrices[it.itemId] != null || it.auctionUnit != null }) {
                val netResale = marked.sumOf {
                    val unitVal = vendorPrices[it.itemId] ?: requireNotNull(it.auctionUnit)
                    val gross = it.ownedQty * unitVal
                    gross - (gross * spec.ahFeeRate).roundToLong()
                }
                netProceeds - cashOutlay - netResale
            } else null
            val thinSupplyItems = buildList {
                val finishedQty = finishedSnap?.quantity
                if (finishedResolvedUnit != null && finishedQty != null && finishedQty in 1..2) {
                    add("${spec.name} ($finishedQty listed)")
                }
                reagentBreakdowns.forEach { mat ->
                    val qty = mat.listingCount
                    if (mat.buySource == "AH" && mat.unitBuyoutCopper != null && qty != null && qty in 1..2) {
                        add("${mat.itemName} ($qty listed)")
                    }
                }
            }
            val thinSupplyWarning = if (thinSupplyItems.isNotEmpty()) {
                "Thin AH supply: ${thinSupplyItems.joinToString(", ")}"
            } else {
                null
            }
            val depositCautionNote = if (canComputeEconomics) {
                "AH listing deposit not included (unsold relists add cost)."
            } else {
                null
            }
            val feePct = (spec.ahFeeRate * 100).toInt()
            val priceBasisLabel = if (cachedFallbackAgeLabel != null) {
                "Cached AH estimate ($cachedFallbackAgeLabel · ${feePct}% AH fee)"
            } else {
                "Asking-price estimate (${feePct}% AH fee)"
            }
            val calcSummary = buildString {
                if (canComputeEconomics) {
                    append("Batch output: ${yieldQty}x @ ${formatGoldCompact(finishedResolvedUnit!!)} = ${formatGoldCompact(grossProceeds!!)} gross\n")
                    append("AH fee (${feePct}%): -${formatGoldCompact(ahFee!!)} → ${formatGoldCompact(netProceeds!!)} net proceeds\n")
                    append("Buy all inputs: ${formatGoldCompact(fullMatCost!!)}\n")
                    if (cashOutlay != fullMatCost) {
                        append("Buy unmarked inputs: ${formatGoldCompact(cashOutlay!!)}\n")
                    }
                    append("Estimated margin: ${if (econMargin!! >= 0) "+" else ""}${formatGoldCompact(econMargin)} · $priceBasisLabel")
                } else {
                    append(pricingStatusNote ?: "Pricing unavailable.")
                }
                if (markedGain != null) {
                    append("\nExtra from crafting vs selling marked inputs: ${formatGoldCompact(markedGain)} per batch")
                }
                val ownedStockSummary = spec.reagents.mapNotNull { (matId, _) ->
                    val count = profile?.exactOwnedCount(matId) ?: 0
                    if (count > 0) {
                        val label = reagentBreakdowns.firstOrNull { it.itemId == matId }?.itemName ?: "Item #$matId"
                        "$label ×$count"
                    } else null
                }
                if (ownedStockSummary.isNotEmpty()) {
                    val craftable = craftableBatchesFromStock(spec, profile?.ownedMaterials.orEmpty())
                    val craftsSuffix = if (craftable > 0) " ($craftable full craft${if (craftable == 1) "" else "s"})" else ""
                    append("\nIn bags & bank: ${ownedStockSummary.joinToString(", ")}$craftsSuffix")
                }
                val presenceOnlySummary = spec.reagents.mapNotNull { (matId, _) ->
                    if (profile?.isMaterialPresentWithoutExactCount(matId) == true) {
                        val label = reagentBreakdowns.firstOrNull { it.itemId == matId }?.itemName ?: "Item #$matId"
                        "$label (qty unknown)"
                    } else null
                }
                if (presenceOnlySummary.isNotEmpty()) {
                    append("\nMarked present (qty unknown): ${presenceOnlySummary.joinToString(", ")}")
                }
                if (crossProfNote != null) {
                    append("\nSynergy: $crossProfNote")
                }
                if (thinSupplyWarning != null) {
                    append("\nCaution: $thinSupplyWarning")
                }
                if (depositCautionNote != null) {
                    append("\nNote: $depositCautionNote")
                }
            }

            val manualKnown = profile?.knownRecipeIds?.contains(spec.finishedItemId) == true
            val isConfirmedKnown = when {
                scannedEntry != null -> scannedEntry.learned || manualKnown
                else -> manualKnown
            }
            val isScannedFromAddon = scannedEntry != null
            val isScannedUnlearned = when {
                scannedEntry != null -> !isConfirmedKnown
                scannedProf != null -> !isConfirmedKnown
                else -> false
            }

            CraftGoldOpportunity(
                spec = spec,
                readiness = readiness,
                readinessReason = readinessReason,
                crossProfessionNote = crossProfNote,
                demand = demand,
                outputPerBatch = yieldQty,
                finishedUnitBuyoutCopper = finishedSnap?.takeIf { it.hasObservedQuote && it.provenance == QuoteProvenance.VERIFIED_UNIT_BUYOUT }?.minBuyoutCopper,
                grossProceedsCopper = grossProceeds,
                ahFeeCopper = ahFee,
                estimatedNetProceedsCopper = netProceeds,
                fullMaterialCostCopper = fullMatCost,
                cashOutlayNowCopper = cashOutlay,
                estimatedEconomicMarginCopper = econMargin,
                priceBasisLabel = priceBasisLabel,
                pricingStatusNote = pricingStatusNote,
                reagents = reagentBreakdowns,
                sourceLabel = finishedSnap?.sourceLabel ?: "No observed quote",
                region = region,
                ruleset = ruleset,
                observedAtEpochMs = finishedSnap?.observedAtEpochMs,
                isStale = (finishedSnap?.isStale == true || (finishedSnap != null && finishedResolvedUnit == null)) && cachedFallbackAgeLabel == null,
                listingCount = finishedSnap?.quantity,
                calculationSummary = calcSummary,
                markedGain = markedGain,
                marketAvg7dCopper = finishedSnap?.marketAvg7dCopper,
                pctVsAvg = finishedSnap?.pctVsAvg,
                priceHistoryCopper = finishedSnap?.priceSeries7d?.map { it.priceCopper }.orEmpty(),
                isRecipeConfirmedKnown = isConfirmedKnown,
                isKnownFromScan = scannedEntry?.learned == true,
                thinSupplyWarning = thinSupplyWarning,
                depositCautionNote = depositCautionNote,
                cachedFallbackAgeLabel = cachedFallbackAgeLabel,
                isScannedFromAddon = isScannedFromAddon,
                isScannedUnlearned = isScannedUnlearned,
                usesCachedFallbackPrice = actuallyUsedCachedFallback,
                effectSummary = ConsumableEffectCatalog.summaryFor(spec.finishedItemId, spec.name)
            )
        }
    }

    private fun evaluateCraftReadiness(
        character: ForeverCharacter?,
        profile: CharacterProfessionProfile?,
        spec: GoldCraftSpec,
        scannedEntry: ScannedTradeSkillRecipe? = null
    ): Pair<OpportunityReadiness, String> {
        if (character == null) {
            return OpportunityReadiness.REQUIREMENTS_UNKNOWN to "Select or import a character first."
        }
        if (profile == null || profile.professions.isEmpty()) {
            return OpportunityReadiness.REQUIREMENTS_UNKNOWN to "Professions not entered for ${character.name}."
        }
        val charSkill = profile.skillFor(spec.profession)
            ?: return OpportunityReadiness.REQUIRES_RECIPE_OR_SKILL to
                "Requires ${spec.profession} (${character.name} does not have it)."
        if (scannedEntry != null && scannedEntry.learned) {
            return OpportunityReadiness.READY_NOW to "Learned (${spec.profession} $charSkill)."
        }
        val reqSkill = spec.requiredSkill
        if (scannedEntry != null && !scannedEntry.learned) {
            if (reqSkill != null && charSkill < reqSkill) {
                return OpportunityReadiness.REQUIRES_RECIPE_OR_SKILL to
                    "Needs ${spec.profession} $reqSkill (you have $charSkill)."
            }
            return OpportunityReadiness.READY_NOW to "Unlearned recipe (${spec.profession} $charSkill)."
        }
        if (reqSkill == null) {
            return OpportunityReadiness.REQUIREMENTS_UNKNOWN to
                "Required ${spec.profession} skill level is unconfirmed."
        }
        if (charSkill < reqSkill) {
            return OpportunityReadiness.REQUIRES_RECIPE_OR_SKILL to
                "Needs ${spec.profession} $reqSkill (you have $charSkill)."
        }
        return OpportunityReadiness.READY_NOW to "Skill met (${spec.profession} $charSkill)."
    }

    fun evaluateFarms(
        character: ForeverCharacter?,
        profile: CharacterProfessionProfile?,
        marketMap: Map<Int, MarketItemSnapshot>,
        region: WowRegion,
        ruleset: WowRuleset,
        cachedDropObservations: Map<String, FarmDropObservation> = emptyMap(),
        specs: List<GoldFarmSpec> = defaultFarmSpecs
    ): List<FarmGoldOpportunity> {
        return specs.map { spec ->
            val primarySnap = marketMap[spec.primaryItemId]?.takeIf {
                it.observedRegion == region && it.observedRuleset == ruleset
            }
            val demand = assessDemand(primarySnap, region, ruleset)
            val (readiness, readinessReason) = evaluateFarmReadiness(character, profile, spec)

            val cached = cachedDropObservations[spec.farmId]
                ?.takeIf { it.basis != DropRateBasis.FOREVER_UNKNOWN && it.dropChancePct != null }
            val candidates = if (cached != null) {
                listOf(cached)
            } else {
                listOfNotNull(resolveTsvDropObservation(spec))
            }
            val dropObservation = selectPreferredDropObservation(spec, candidates)

            // Cross-profession synergy: does any craft profession on this character use a drop from this farm?
            val feedsProfessions = if (profile != null && profile.professions.isNotEmpty()) {
                craftSpecs()
                    .filter { craft ->
                        profile.hasProfession(craft.profession) &&
                            craft.reagents.any { (matId, _) -> matId in spec.trackedDropIds }
                    }
                    .map { it.profession }
                    .distinct()
            } else {
                emptyList()
            }
            val crossProfNote = if (feedsProfessions.isNotEmpty()) {
                "Feeds your ${feedsProfessions.joinToString(", ")} crafts"
            } else {
                null
            }

            val fitReason = buildFarmFitReason(character, profile, spec, readiness, crossProfNote)

            // Auction price is strictly separate from drop chance and requires a verified unit buyout for this pool.
            val verifiedUnitBuyout = primarySnap
                ?.takeIf { it.isFreshVerifiedUnitBuyoutFor(region, ruleset) }
                ?.minBuyoutCopper
            val staleUnitBuyout = primarySnap
                ?.takeIf {
                    it.hasObservedQuote &&
                        it.isStale &&
                        it.provenance == QuoteProvenance.VERIFIED_UNIT_BUYOUT
                }
                ?.minBuyoutCopper

            val poolLabel = "${region.code} ${ruleset.apiName}"
            val priceStatusLabel = when {
                verifiedUnitBuyout != null -> "Current $poolLabel: ${formatGoldCompact(verifiedUnitBuyout)}"
                staleUnitBuyout != null -> "Stale $poolLabel quote: ${formatGoldCompact(staleUnitBuyout)}"
                else -> "$poolLabel price unavailable"
            }

            val dropSummary = formatDropChanceSummary(dropObservation)
            val calcSummary = buildString {
                append("Source: ${dropObservation.sourceName} (${spec.sourceKind.label})\n")
                append("Zone: ${dropObservation.zone}\n")
                append("Drop chance: $dropSummary\n")
                append("Auction price: $priceStatusLabel\n")
                append("Sales demand: ${demand.evidenceSummary}")
            }

            FarmGoldOpportunity(
                spec = spec,
                dropObservation = dropObservation,
                readiness = readiness,
                readinessReason = readinessReason,
                fitReason = fitReason,
                crossProfessionNote = crossProfNote,
                demand = demand,
                verifiedUnitBuyoutCopper = verifiedUnitBuyout,
                staleUnitBuyoutCopper = staleUnitBuyout,
                priceStatusLabel = priceStatusLabel,
                listingCount = primarySnap?.quantity,
                sourceLabel = primarySnap?.sourceLabel ?: "Auction quote unavailable",
                region = region,
                ruleset = ruleset,
                observedAtEpochMs = primarySnap?.observedAtEpochMs,
                isStale = primarySnap?.isStale == true,
                calculationSummary = calcSummary,
                marketAvg7dCopper = primarySnap?.marketAvg7dCopper,
                pctVsAvg = primarySnap?.pctVsAvg,
                priceHistoryCopper = primarySnap?.priceSeries7d?.map { it.priceCopper }.orEmpty()
            )
        }
    }

    private fun evaluateFarmReadiness(
        character: ForeverCharacter?,
        profile: CharacterProfessionProfile?,
        spec: GoldFarmSpec
    ): Pair<OpportunityReadiness, String> {
        if (character == null) {
            return OpportunityReadiness.REQUIREMENTS_UNKNOWN to "Select or import a character first."
        }
        val minLvl = spec.minLevel
        if (minLvl != null && character.level < minLvl) {
            return OpportunityReadiness.REQUIRES_RECIPE_OR_SKILL to
                "Needs Lv $minLvl+ (${character.name} is Lv ${character.level})."
        }
        if (spec.requiredProfession != null) {
            if (profile == null || profile.professions.isEmpty()) {
                return OpportunityReadiness.REQUIREMENTS_UNKNOWN to
                    "Enter ${character.name}'s professions to verify ${spec.requiredProfession}."
            }
            val skill = profile.skillFor(spec.requiredProfession)
                ?: return OpportunityReadiness.REQUIRES_RECIPE_OR_SKILL to
                    "Requires ${spec.requiredProfession} (${character.name} does not have it)."
            val reqSkill = spec.requiredSkill
                ?: return OpportunityReadiness.REQUIREMENTS_UNKNOWN to
                    "${spec.requiredProfession} skill requirement unconfirmed."
            if (skill < reqSkill) {
                return OpportunityReadiness.REQUIRES_RECIPE_OR_SKILL to
                    "Needs ${spec.requiredProfession} $reqSkill (you have $skill)."
            }
            return OpportunityReadiness.READY_NOW to
                "Ready now (${spec.requiredProfession} $skill, Lv ${character.level})."
        }
        return if (minLvl == null) {
            OpportunityReadiness.REQUIREMENTS_UNKNOWN to "Level requirement unconfirmed."
        } else {
            OpportunityReadiness.READY_NOW to "Ready now (Lv ${character.level} · no gathering profession needed)."
        }
    }

    private fun buildFarmFitReason(
        character: ForeverCharacter?,
        profile: CharacterProfessionProfile?,
        spec: GoldFarmSpec,
        readiness: OpportunityReadiness,
        crossProfNote: String?
    ): String {
        if (character == null) return spec.notes
        val parts = mutableListOf<String>()
        if (spec.isGathering && spec.requiredProfession != null) {
            val skill = profile?.skillFor(spec.requiredProfession)
            if (skill != null && readiness == OpportunityReadiness.READY_NOW) {
                parts += "Your ${spec.requiredProfession} ($skill) qualifies"
            } else {
                parts += "Requires ${spec.requiredProfession} ${spec.requiredSkill ?: "?"}"
            }
        } else {
            parts += "Lv ${character.level} ${character.wowClass.displayName} ordinary drop route"
        }
        if (crossProfNote != null) {
            parts += crossProfNote
        }
        return parts.joinToString(" · ")
    }

    fun formatObservationAge(observedAtEpochMs: Long?, nowMs: Long, isStale: Boolean): String {
        if (observedAtEpochMs == null || observedAtEpochMs <= 0L) return "No quote"
        val diffSec = ((nowMs - observedAtEpochMs).coerceAtLeast(0L)) / 1000L
        val age = when {
            diffSec < 60L -> "${diffSec}s ago"
            diffSec < 3600L -> "${diffSec / 60L}m ago"
            diffSec < 86400L -> "${diffSec / 3600L}h ago"
            else -> "${diffSec / 86400L}d ago"
        }
        return if (isStale) "Stale · observed $age" else "Observed $age"
    }

    private val tsvLock = Any()
    private val _catalogVersionFlow = MutableStateFlow(0)
    val catalogVersionFlow: StateFlow<Int> = _catalogVersionFlow.asStateFlow()

    @Volatile
    private var tsvLoaded: Boolean = false

    @Volatile
    private var tsvCraftSpecs: List<GoldCraftSpec> = emptyList()

    @Volatile
    private var mergedCraftSpecsCache: List<GoldCraftSpec> = defaultCraftSpecs

    @Volatile
    private var reagentIndexCache: Map<Int, List<GoldCraftSpec>> = buildReagentIndex(defaultCraftSpecs)

    fun isTsvCatalogLoaded(): Boolean = tsvLoaded

    fun craftSpecs(): List<GoldCraftSpec> = mergedCraftSpecsCache

    fun recipesForReagent(
        itemId: Int,
        profile: CharacterProfessionProfile? = null
    ): List<GoldCraftSpec> {
        if (profile == null || profile.scannedRecipes.isEmpty()) {
            return reagentIndexCache[itemId].orEmpty()
        }
        return resolveEffectiveCraftSpecs(mergedCraftSpecsCache, profile)
            .map { it.spec }
            .filter { spec -> spec.reagents.any { it.first == itemId } }
    }

    /**
     * Selects the highest-priority fully priced craft opportunity for a material so that having
     * at least one priced recipe promotes the material into the actionable list instead of
     * trapping it under "Needs AH quote" because of a second unpriced recipe.
     */
    fun selectBestPricedMaterialRecipe(recipes: List<CraftGoldOpportunity>): CraftGoldOpportunity? {
        val priced = recipes.filter { it.markedGain != null }
        if (priced.isEmpty()) return null
        val keep = priced.firstOrNull { (it.markedGain ?: Long.MIN_VALUE) > it.closeThreshold }
        if (keep != null) return keep
        val close = priced.firstOrNull { opp ->
            opp.markedGain?.let { gain -> gain in -opp.closeThreshold..opp.closeThreshold } == true
        }
        return close ?: priced.first()
    }

    /**
     * Returns the exact `(itemId, itemName)` pairs missing a usable quote for an unpriced craft
     * opportunity (output item first when unquoted, followed by any unquoted reagents).
     */
    fun missingQuoteItemsFor(opp: CraftGoldOpportunity): List<Pair<Int, String>> {
        val missing = LinkedHashMap<Int, String>()
        val outputUnpriced = opp.finishedUnitBuyoutCopper == null ||
            (opp.isStale && opp.grossProceedsCopper == null) ||
            (opp.grossProceedsCopper == null &&
                opp.outputPerBatch != null &&
                opp.reagents.isNotEmpty() &&
                opp.reagents.all { it.unitBuyoutCopper != null })
        if (outputUnpriced && opp.spec.finishedItemId > 0) {
            missing[opp.spec.finishedItemId] = opp.spec.name
        }
        opp.reagents.forEach { mat ->
            val needsQuote = if (vendorPriceFor(mat.itemId) != null) {
                false
            } else if (mat.ownedQty > 0) {
                mat.auctionUnit == null
            } else {
                mat.unitBuyoutCopper == null
            }
            if (needsQuote && mat.itemId > 0) {
                missing.putIfAbsent(mat.itemId, mat.itemName)
            }
        }
        return missing.entries.map { it.key to it.value }
    }

    /**
     * Formats a transparent missing-quote label such as
     * `"Missing quote: Filet of Redgill (#13930)"` for an unpriced recipe or material.
     */
    fun formatMissingQuoteHint(opp: CraftGoldOpportunity): String? {
        val items = missingQuoteItemsFor(opp)
        if (items.isEmpty()) return null
        return "Missing quote: " + items.take(2).joinToString(", ") { (id, name) -> "$name (#$id)" }
    }

    fun formatMissingQuoteHint(recipes: List<CraftGoldOpportunity>): String? {
        for (opp in recipes) {
            formatMissingQuoteHint(opp)?.let { return it }
        }
        return null
    }

    /**
     * Returns how many complete craft batches the character's scanned bag/bank stack counts
     * can supply for the non-vendor reagents of [spec] that are present in [ownedMaterials].
     */
    fun craftableBatchesFromStock(
        spec: GoldCraftSpec,
        ownedMaterials: Map<Int, Int>
    ): Int {
        val trackedReagents = spec.reagents.filter { (matId, reqQty) ->
            reqQty > 0 && vendorPrices[matId] == null
        }.ifEmpty { spec.reagents.filter { it.second > 0 } }
        if (trackedReagents.isEmpty()) return 0
        return trackedReagents.minOf { (matId, reqQty) ->
            (ownedMaterials[matId] ?: 0).coerceAtLeast(0) / reqQty
        }
    }

    /**
     * Computes the bounded set of item IDs relevant to a bag/bank scan: all scanned items plus
     * the output item IDs and co-reagent item IDs of any recipe that consumes a scanned item.
     */
    fun relatedRecipeItemIds(
        scannedIds: Set<Int>,
        specs: List<GoldCraftSpec> = craftSpecs()
    ): Set<Int> {
        if (scannedIds.isEmpty()) return emptySet()
        val related = LinkedHashSet<Int>(scannedIds.size * 2)
        related.addAll(scannedIds)
        for (spec in specs) {
            if (spec.reagents.any { (reagentId, _) -> reagentId in scannedIds }) {
                if (spec.finishedItemId > 0) related.add(spec.finishedItemId)
                for ((reagentId, _) in spec.reagents) {
                    if (reagentId > 0) related.add(reagentId)
                }
            }
        }
        return related
    }

    private fun buildReagentIndex(specs: List<GoldCraftSpec>): Map<Int, List<GoldCraftSpec>> {
        val map = LinkedHashMap<Int, MutableList<GoldCraftSpec>>()
        for (spec in specs) {
            for ((reagentId, _) in spec.reagents) {
                map.getOrPut(reagentId) { mutableListOf() }.add(spec)
            }
        }
        return map
    }

    /**
     * Parses `app/src/main/assets/profession_recipes.tsv` rows:
     * `recipeId \t profession \t recipeName \t requiredSkill \t craftedItemId \t craftedQty \t reagents`
     * where `reagents` is comma-separated `itemId:qty` pairs.
     */
    fun parseProfessionRecipesTsv(lines: Sequence<String>): List<GoldCraftSpec> {
        val parsed = ArrayList<GoldCraftSpec>(1600)
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("recipeId\t") || line.startsWith("#")) continue
            val cols = line.split('\t')
            if (cols.size < 7) continue
            val recipeId = cols[0].trim().toIntOrNull() ?: continue
            val profession = cols[1].trim()
            val recipeName = cols[2].trim()
            if (profession.isEmpty() || recipeName.isEmpty()) continue
            val requiredSkill = cols[3].trim().toIntOrNull()
            val craftedItemId = cols[4].trim().toIntOrNull() ?: 0
            val craftedQty = (cols[5].trim().toIntOrNull() ?: 1).coerceAtLeast(1)
            val reagents = cols[6].split(',').mapNotNull { token ->
                val parts = token.trim().split(':')
                if (parts.size != 2) return@mapNotNull null
                val itemId = parts[0].toIntOrNull() ?: return@mapNotNull null
                val qty = parts[1].toIntOrNull() ?: return@mapNotNull null
                if (itemId > 0 && qty > 0) itemId to qty else null
            }
            if (reagents.isEmpty()) continue
            val finishedId = if (craftedItemId > 0) craftedItemId else -recipeId
            parsed.add(
                GoldCraftSpec(
                    finishedItemId = finishedId,
                    name = recipeName,
                    profession = profession,
                    requiredSkill = requiredSkill,
                    requiresLearnedRecipe = true,
                    reagents = reagents,
                    confirmedOutputQuantity = craftedQty
                )
            )
        }
        return parsed
    }

    fun loadTsvRecipesFromLines(lines: Sequence<String>) {
        val parsed = parseProfessionRecipesTsv(lines)
        synchronized(tsvLock) {
            tsvCraftSpecs = parsed
            val merged = (defaultCraftSpecs + parsed).distinctBy { it.finishedItemId }
            mergedCraftSpecsCache = merged
            reagentIndexCache = buildReagentIndex(merged)
            tsvLoaded = true
            _catalogVersionFlow.value = _catalogVersionFlow.value + 1
        }
    }

    suspend fun ensureTsvRecipesLoaded(assets: AssetManager) {
        if (tsvLoaded) return
        withContext(Dispatchers.IO) {
            if (tsvLoaded) return@withContext
            val parsed = runCatching {
                assets.open("profession_recipes.tsv").bufferedReader().useLines { lines ->
                    parseProfessionRecipesTsv(lines)
                }
            }.getOrDefault(emptyList())
            synchronized(tsvLock) {
                if (tsvLoaded) return@synchronized
                tsvCraftSpecs = parsed
                val merged = (defaultCraftSpecs + parsed).distinctBy { it.finishedItemId }
                mergedCraftSpecsCache = merged
                reagentIndexCache = buildReagentIndex(merged)
                tsvLoaded = true
                _catalogVersionFlow.value = _catalogVersionFlow.value + 1
            }
        }
    }

    private val dropRatesLock = Any()

    @Volatile
    private var dropRatesLoaded: Boolean = false

    @Volatile
    private var dropRatesCache: Map<Int, List<ForeverDropRateEntry>> = emptyMap()

    fun isForeverDropRatesLoaded(): Boolean = dropRatesLoaded

    fun lookupForeverDropRates(itemId: Int): List<ForeverDropRateEntry> =
        dropRatesCache[itemId].orEmpty()

    /**
     * Parses `app/src/main/assets/forever_drop_rates.tsv` rows:
     * `itemId \t sourceName \t dropPct \t sampleKills \t sourceTag`
     */
    fun parseForeverDropRatesTsv(lines: Sequence<String>): Map<Int, List<ForeverDropRateEntry>> {
        val byItem = LinkedHashMap<Int, MutableList<ForeverDropRateEntry>>(8192)
        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("itemId\t")) continue
            val cols = line.split('\t')
            if (cols.size < 5) continue
            val itemId = cols[0].trim().toIntOrNull() ?: continue
            val sourceName = cols[1].trim()
            if (sourceName.isEmpty()) continue
            val dropPct = cols[2].trim().toDoubleOrNull()
                ?.takeIf { !it.isNaN() && it in 0.0..100.0 }
                ?: continue
            val sampleKills = (cols[3].trim().toIntOrNull() ?: 0).coerceAtLeast(0)
            val sourceTag = cols[4].trim()
            val isForever = sourceTag.equals("Forever", ignoreCase = true)
            byItem.getOrPut(itemId) { mutableListOf() }.add(
                ForeverDropRateEntry(
                    itemId = itemId,
                    sourceName = sourceName,
                    dropChancePct = dropPct,
                    sampleKills = sampleKills,
                    isForeverVerified = isForever
                )
            )
        }
        return byItem
    }

    fun loadForeverDropRatesFromLines(lines: Sequence<String>) {
        val parsed = parseForeverDropRatesTsv(lines)
        synchronized(dropRatesLock) {
            dropRatesCache = parsed
            dropRatesLoaded = true
            _catalogVersionFlow.value = _catalogVersionFlow.value + 1
        }
    }

    fun clearForeverDropRatesForTest() {
        synchronized(dropRatesLock) {
            dropRatesCache = emptyMap()
            dropRatesLoaded = false
            _catalogVersionFlow.value = _catalogVersionFlow.value + 1
        }
    }

    suspend fun ensureForeverDropRatesLoaded(assets: AssetManager) {
        if (dropRatesLoaded) return
        withContext(Dispatchers.IO) {
            if (dropRatesLoaded) return@withContext
            val parsed = runCatching {
                assets.open("forever_drop_rates.tsv").bufferedReader().useLines { lines ->
                    parseForeverDropRatesTsv(lines)
                }
            }.getOrDefault(emptyMap())
            synchronized(dropRatesLock) {
                if (dropRatesLoaded) return@synchronized
                dropRatesCache = parsed
                dropRatesLoaded = true
                _catalogVersionFlow.value = _catalogVersionFlow.value + 1
            }
        }
    }

    fun resolveBestDropRateEntry(
        itemId: Int,
        preferredSourceHint: String? = null,
        preferredZoneHint: String? = null,
        sourceKind: FarmSourceKind? = null
    ): ForeverDropRateEntry? {
        val entries = dropRatesCache[itemId].orEmpty()
        if (entries.isEmpty()) return null
        val hintTokens = buildList {
            preferredSourceHint?.let { add(it) }
            preferredZoneHint?.let { add(it) }
        }.flatMap { raw ->
            raw.lowercase(Locale.US)
                .split(Regex("[^a-z0-9']+"))
                .filter { it.length >= 4 && it !in setOf("herb", "node", "drop", "from", "crater", "coast", "live", "waters") }
        }.toSet()

        fun keywordMatchScore(sourceName: String): Int {
            if (hintTokens.isEmpty()) return 0
            val lower = sourceName.lowercase(Locale.US)
            var score = 0
            for (token in hintTokens) {
                if (lower.contains(token)) score += 1
            }
            return score
        }

        val isNodeGathering = sourceKind == FarmSourceKind.HERBALISM_NODE ||
            sourceKind == FarmSourceKind.MINING_VEIN ||
            sourceKind == FarmSourceKind.FISHING_POOL

        return entries.sortedWith(
            compareByDescending<ForeverDropRateEntry> {
                if (isNodeGathering) {
                    if (keywordMatchScore(it.sourceName) > 0) 2 else if (it.isForeverVerified) 1 else 0
                } else {
                    if (it.isForeverVerified) 1 else 0
                }
            }
                .thenByDescending { if (!it.sourceName.startsWith("NPC #")) 1 else 0 }
                .thenByDescending { keywordMatchScore(it.sourceName) }
                .thenByDescending { if (it.sampleKills >= 20) 1 else 0 }
                .thenByDescending { it.sampleKills }
                .thenByDescending { it.dropChancePct }
        ).firstOrNull()
    }

    fun resolveTsvDropObservation(spec: GoldFarmSpec): FarmDropObservation? {
        val entry = resolveBestDropRateEntry(
            itemId = spec.primaryItemId,
            preferredSourceHint = spec.sourceName,
            preferredZoneHint = spec.location,
            sourceKind = spec.sourceKind
        ) ?: return null
        val displaySource = if (entry.sourceName.startsWith("NPC #")) {
            spec.sourceName
        } else {
            entry.sourceName
        }
        return FarmDropObservation(
            farmId = spec.farmId,
            itemId = spec.primaryItemId,
            sourceName = displaySource,
            zone = spec.zone,
            basis = if (entry.isForeverVerified) {
                DropRateBasis.FOREVER_OBSERVED
            } else {
                DropRateBasis.CLASSIC_ERA_FALLBACK
            },
            dropChancePct = entry.dropChancePct,
            sampleSize = entry.sampleKills.takeIf { it > 0 },
            gameVersionLabel = if (entry.isForeverVerified) "WoW: Forever" else "Classic est.",
            sourceReferenceName = if (entry.isForeverVerified) {
                "Drop Tables contributors (CC BY-SA 4.0)"
            } else {
                "wow-forever-kb"
            },
            sourceReferenceUrl = spec.sourceReferenceUrl,
            cachedAtEpochMs = null
        )
    }

    /**
     * Summarizes whether crafting [opp] for personal / self-use saves gold compared to buying the
     * finished item directly on the AH (where keeping the craft avoids the 5% AH selling cut).
     * Strictly uses existing observed quotes and reagent costs without inventing mechanics.
     */
    fun summarizeSelfUse(opp: CraftGoldOpportunity): CraftSelfUseSummary {
        val outputQty = opp.outputPerBatch?.takeIf { it > 0 }
        val fullCost = opp.fullMaterialCostCopper
        val ahUnit = opp.finishedUnitBuyoutCopper?.takeIf { it > 0L }
        val craftUnit = if (outputQty != null && fullCost != null) {
            (fullCost.toDouble() / outputQty).roundToLong()
        } else null
        val cashOutlayLine = if (
            opp.cashOutlayNowCopper != null &&
            fullCost != null &&
            opp.cashOutlayNowCopper < fullCost
        ) {
            "With bank mats: ${formatGoldCompact(opp.cashOutlayNowCopper)} cash needed now (full mat value ${formatGoldCompact(fullCost)})."
        } else null

        if (outputQty != null && fullCost != null && ahUnit != null && craftUnit != null) {
            val buyBatchCopper = ahUnit * outputQty
            val savingsPerBatch = buyBatchCopper - fullCost
            val batchTag = if (outputQty > 1) " (${outputQty}x/batch)" else ""
            return when {
                savingsPerBatch > 0L -> {
                    val headline = if (outputQty > 1) {
                        "Self-use: Crafting saves ${formatGoldCompact(savingsPerBatch)} per batch (${outputQty}x)"
                    } else {
                        "Self-use: Crafting saves ${formatGoldCompact(savingsPerBatch)} vs AH"
                    }
                    val ahCutNote = if (opp.estimatedEconomicMarginCopper != null && opp.estimatedEconomicMarginCopper <= 0L) {
                        " Selling loses to the 5% AH cut, but keeping it still beats buying."
                    } else {
                        " Keeping avoids the 5% AH fee."
                    }
                    CraftSelfUseSummary(
                        verdict = CraftSelfUseVerdict.CRAFT_CHEAPER,
                        headline = headline,
                        detail = "Craft cost ${formatGoldCompact(craftUnit)} ea vs AH ask ${formatGoldCompact(ahUnit)} ea$batchTag.$ahCutNote",
                        cashOutlayLine = cashOutlayLine,
                        craftCostPerUnitCopper = craftUnit,
                        ahBuyPerUnitCopper = ahUnit,
                        savingsPerBatchCopper = savingsPerBatch
                    )
                }
                savingsPerBatch < 0L -> {
                    CraftSelfUseSummary(
                        verdict = CraftSelfUseVerdict.BUY_AH_CHEAPER,
                        headline = "Self-use: Buying on AH is ${formatGoldCompact(-savingsPerBatch)} cheaper$batchTag",
                        detail = "AH ask ${formatGoldCompact(ahUnit)} ea vs ${formatGoldCompact(craftUnit)} ea in reagents — buy finished or sell mats.",
                        cashOutlayLine = cashOutlayLine,
                        craftCostPerUnitCopper = craftUnit,
                        ahBuyPerUnitCopper = ahUnit,
                        savingsPerBatchCopper = savingsPerBatch
                    )
                }
                else -> {
                    CraftSelfUseSummary(
                        verdict = CraftSelfUseVerdict.BREAK_EVEN,
                        headline = "Self-use: Break-even with AH (${formatGoldCompact(craftUnit)} ea)",
                        detail = "Reagent value matches AH asking price$batchTag.",
                        cashOutlayLine = cashOutlayLine,
                        craftCostPerUnitCopper = craftUnit,
                        ahBuyPerUnitCopper = ahUnit,
                        savingsPerBatchCopper = 0L
                    )
                }
            }
        }

        if (craftUnit != null && outputQty != null) {
            val batchTag = if (outputQty > 1) " (${outputQty}x/batch)" else ""
            return CraftSelfUseSummary(
                verdict = CraftSelfUseVerdict.MISSING_QUOTE,
                headline = "Self-use cost: ${formatGoldCompact(craftUnit)} ea in reagents",
                detail = "No AH quote on the finished item$batchTag to compare buying vs crafting.",
                cashOutlayLine = cashOutlayLine,
                craftCostPerUnitCopper = craftUnit,
                ahBuyPerUnitCopper = null,
                savingsPerBatchCopper = null
            )
        }

        val fallbackDetail = if (ahUnit != null) {
            "AH ask is ${formatGoldCompact(ahUnit)} ea; missing a reagent quote or yield to compare craft cost."
        } else {
            "Missing AH quotes to compare crafting for yourself vs buying."
        }
        return CraftSelfUseSummary(
            verdict = CraftSelfUseVerdict.MISSING_QUOTE,
            headline = "Self-use comparison unavailable",
            detail = fallbackDetail,
            cashOutlayLine = cashOutlayLine,
            craftCostPerUnitCopper = craftUnit,
            ahBuyPerUnitCopper = ahUnit,
            savingsPerBatchCopper = null
        )
    }
}
