package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Checkroom
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Gavel
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Landscape
import androidx.compose.material.icons.filled.LocalFlorist
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.SetMeal
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Texture
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.example.data.CampfireMemory
import com.example.data.GearSlotHistoryResolver
import com.example.data.GearSlotHistorySectionData
import com.example.data.gearScoreFor
import com.example.data.matchingScoreProfile
import com.example.domain.CatalogItem
import com.example.domain.CharacterPlayIntent
import com.example.domain.CharacterStats
import com.example.domain.CraftGoldOpportunity
import com.example.domain.CraftSelfUseVerdict
import com.example.domain.DropRateBasis
import com.example.domain.EquippedSlotItem
import com.example.domain.FarmGoldOpportunity
import com.example.domain.ForeverCatalog
import com.example.domain.ForeverCharacter
import com.example.domain.GearComparisonAssessment
import com.example.domain.GearComparisonReliability
import com.example.domain.GearComparisonVerdict
import com.example.domain.GearScore
import com.example.domain.GearSlot
import com.example.domain.GearStatRelevance
import com.example.domain.GearStatTradeOffRow
import com.example.domain.GoldCraftSpec
import com.example.domain.ItemDisplayResolver
import com.example.domain.ItemPriceHistoryRecord
import com.example.domain.ItemRarity
import com.example.domain.MakeGoldEngine
import com.example.domain.MarketItemSnapshot
import com.example.domain.MarketPriceSourceId
import com.example.domain.UpgradeCandidateResult
import com.example.domain.WowIconResolver
import com.example.domain.computeRawStatDeltaLines
import com.example.domain.formatGoldCompact
import com.example.domain.formatRelativeAge
import com.example.domain.gainPerGold
import com.example.ui.MaruUiState
import com.example.ui.screens.RecipeLearningLink
import com.example.ui.theme.maruColors
import com.example.ui.theme.maruTabularFontFamily
import java.util.Locale
import kotlin.math.abs

@Immutable
data class BaseItemFacts(
    val itemId: Int,
    val name: String,
    val slot: GearSlot?,
    val rarity: ItemRarity,
    val itemLevel: Int,
    val requiredLevel: Int,
    val categoryLabel: String,
    val sourceLabel: String,
    val stats: CharacterStats,
    val effectLines: List<String> = emptyList(),
    val bondingLabel: String? = null,
    val weaponSpeedSec: Double? = null,
    /** Quiet source note, set only for upgrade candidates whose data comes from a Classic row. */
    val statsSourceNote: String? = null
)

internal const val CLASSIC_STATS_NOTE = "Stats from Classic data, may differ in Forever"

@Immutable
data class EquippedInstanceFacts(
    val slot: GearSlot,
    val equippedItem: EquippedSlotItem?,
    val isViewingEquippedItem: Boolean = false,
    /** [equippedItem] is the item from a saved memory, which the character no longer wears. */
    val isNoLongerWorn: Boolean = false
)

/** Whether [item] is among [equippedItems]. Rings and trinkets may have moved; another suffix is another item. */
internal fun isWearing(equippedItems: List<EquippedSlotItem>, item: EquippedSlotItem): Boolean {
    fun suffixOf(name: String) =
        com.example.domain.RandomSuffixResolver.splitBaseNameAndSuffix(name)?.second?.lowercase()
    return item.itemId > 0 && equippedItems.any {
        it.itemId == item.itemId && suffixOf(it.name) == suffixOf(item.name)
    }
}

@Immutable
data class ItemMarketQuoteFacts(
    val minBuyoutCopper: Long?,
    val marketPoolLabel: String,
    val observedAtEpochMs: Long?,
    val quoteAgeLabel: String,
    val quantity: Int? = null,
    val isOfflineOrCached: Boolean = false,
    val sourceLabel: String = MarketPriceSourceId.UMBRAL.displayName,
    val marketAvg7dCopper: Long? = null,
    val vendorPriceCopper: Long? = null,
    val historyCoverage: com.example.domain.PriceHistoryCoverage = com.example.domain.PriceHistoryCoverage.UNKNOWN,
    val bidCopper: Long? = null,
    val hasObservedBuyout: Boolean = minBuyoutCopper != null && minBuyoutCopper > 0L,
    val hasActiveDealOrSpike: Boolean = false,
    val marketComparison: com.example.domain.GearMarketPriceComparison? = null,
    val sourceId: MarketPriceSourceId? = null
) {
    fun resolvedSourceId(): MarketPriceSourceId =
        sourceId ?: MarketPriceSourceId.fromSourceLabel(sourceLabel) ?: MarketPriceSourceId.UMBRAL
}

/**
 * Limits taps on a small inline link to its own bounds. Compose otherwise widens a link to 48dp, which
 * takes taps meant for the clickable row around it and opens the browser instead of the item sheet.
 */
@Composable
internal fun ExactTapBounds(content: @Composable () -> Unit) {
    val base = LocalViewConfiguration.current
    val exact = remember(base) {
        object : ViewConfiguration by base {
            override val minimumTouchTargetSize: DpSize = DpSize.Zero
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides exact, content = content)
}

@Composable
fun MarketSourceAttributionLink(
    sourceId: MarketPriceSourceId,
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val uriHandler = LocalUriHandler.current
    Text(
        text = "${sourceId.attributionLabel} ↗",
        style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Medium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clickable(onClickLabel = "Open ${sourceId.displayName}") {
                runCatching { uriHandler.openUri(sourceId.attributionUrl) }
            }
            .testTag("market_source_attribution")
    )
}

data class ItemRecipeContext(
    val heading: String = "Crafting & recipes",
    val verdictLabel: String? = null,
    val coverageLabel: String? = null,
    val recipes: List<CraftGoldOpportunity> = emptyList(),
    val unpricedRows: List<List<String>> = emptyList(),
    val pinnedRecipeIds: Set<Int> = emptySet(),
    val activeCharacterName: String? = null,
    val knownRecipeIds: Set<Int> = emptySet(),
    val onToggleKnownRecipe: ((Int, Boolean) -> Unit)? = null,
    val onTogglePinCraft: ((CraftGoldOpportunity) -> Unit)? = null,
    val onOpenCraft: ((CraftGoldOpportunity) -> Unit)? = null,
    val onFindFarm: ((String) -> Unit)? = null,
    val onInspectReagent: ((Int) -> Unit)? = null
)

data class ItemFarmContext(
    val opportunity: FarmGoldOpportunity,
    val isPinned: Boolean = false,
    val onOpenDropTable: (() -> Unit)? = null,
    val onTogglePinFarm: (() -> Unit)? = null
)

@Immutable
data class ItemSwapComparison(
    val slot: GearSlot,
    val candidateName: String,
    val candidateRarity: ItemRarity,
    val candidateItemLevel: Int,
    val candidateStats: CharacterStats,
    val replacedName: String,
    val replacedRarity: ItemRarity?,
    val replacedItemLevel: Int?,
    val replacedStats: CharacterStats?,
    val removedOffhandName: String? = null,
    val candidateItemId: Int? = null,
    val candidateIconName: String? = null,
    val replacedItemId: Int? = null,
    val replacedIconName: String? = null,
    val profileLabel: String,
    val deltaPoints: Double?,
    val gainPercent: Double? = null,
    val equippedScore: Double? = null,
    val candidateScore: Double? = null,
    val gainPerGold: Double?,
    val priceCopper: Long?,
    val marketPoolLabel: String,
    val quoteAgeLabel: String?,
    val scoreNotes: List<String>,
    val rawStatDeltas: List<String> = emptyList(),
    val weightedContributions: List<Pair<String, Double>> = emptyList(),
    val mainReason: String? = null,
    val scoringAssumptions: String? = null,
    val sketchMemoryHeader: SketchbookGearMemoryHeader? = null,
    val marketComparison: com.example.domain.GearMarketPriceComparison? = null,
    val assessment: GearComparisonAssessment? = null,
    val replacedEnchantName: String? = null,
    val replacedWeaponSpeedSec: Double? = null,
    val candidateWeaponSpeedSec: Double? = null,
    val replacedEffectLines: List<String> = emptyList(),
    val candidateEffectLines: List<String> = emptyList(),
    val displacedOffhandStats: CharacterStats? = null,
    val displacedOffhandEnchantName: String? = null,
    val displacedOffhandEffectLines: List<String> = emptyList(),
    val candidateStatsSourceNote: String? = null
)

@Immutable
data class SketchbookGearMemoryHeader(
    val characterName: String,
    val slotLabel: String,
    val transitionLine: String,
    val observedAtEpochMs: Long,
    val dryReaction: String?,
    val currentMemoryId: String
)

data class MaruItemSheetData(
    val baseItem: BaseItemFacts,
    val equippedInstance: EquippedInstanceFacts?,
    val marketQuote: ItemMarketQuoteFacts?,
    val swapComparison: ItemSwapComparison?,
    val recipeContext: ItemRecipeContext? = null,
    val farmContext: ItemFarmContext? = null,
    val priceHistory: ItemPriceHistoryRecord? = null,
    val referenceNowMs: Long = System.currentTimeMillis(),
    val showPriceHistory: Boolean = false,
    val slotHistory: GearSlotHistorySectionData? = null,
    val isWatched: Boolean = false,
    val onToggleWatch: (() -> Unit)? = null
)

/**
 * Shared offline base-item index used across Campfire, Gear, Armory, Gold, Crafting, and Market
 * so every screen resolves the same canonical identity, rarity, category/slot, and static facts.
 */
object HearthItemCatalogIndex {
    val gearById: Map<Int, CatalogItem> by lazy {
        ForeverCatalog.gearCatalog.associateBy { it.itemId }
    }

    val marketCatalogById: Map<Int, ForeverCatalog.MarketCatalogEntry> by lazy {
        ForeverCatalog.trackedMarketItems.associateBy { it.itemId }
    }

    val craftSpecById: Map<Int, GoldCraftSpec> by lazy {
        MakeGoldEngine.defaultCraftSpecs.associateBy { it.finishedItemId }
    }

    fun resolveBaseItemFacts(
        itemId: Int,
        fallbackName: String = "",
        fallbackSlot: GearSlot? = null,
        fallbackRarity: ItemRarity? = null,
        fallbackCategory: String = "",
        fallbackItemLevel: Int = 0,
        fallbackRequiredLevel: Int = 0,
        fallbackSource: String = "",
        fallbackStats: CharacterStats = CharacterStats(),
        marketItem: MarketItemSnapshot? = null,
        databaseStats: CharacterStats? = null,
        // Ring or trinket slot (or any other) this item is compared with; the catalog only knows the first.
        comparedSlot: GearSlot? = null
    ): BaseItemFacts {
        val gear = gearById[itemId]
        val marketCatalog = marketCatalogById[itemId]
        val dbMeta = ItemDisplayResolver.upgradeDbItemDetails(itemId)
        val craftSpec = craftSpecById[itemId]
        val resolvedSlot = comparedSlot ?: gear?.slot ?: fallbackSlot ?: dbMeta?.slot
        val resolvedName = ItemDisplayResolver.resolve(
            itemId = itemId,
            rawName = fallbackName,
            marketItems = marketItem?.let { mapOf(itemId to it) } ?: emptyMap()
        ).displayName
        val resolvedRarity = gear?.rarity
            ?: marketCatalog?.rarity
            ?: fallbackRarity
            ?: dbMeta?.rarity
            ?: marketItem?.rarity
            ?: ItemRarity.COMMON
        val dbCategory = dbMeta?.let { meta ->
            when {
                meta.itemClass.isNotBlank() && meta.subclass.isNotBlank() &&
                    !meta.subclass.equals(meta.itemClass, ignoreCase = true) ->
                    "${meta.itemClass} · ${meta.subclass}"
                meta.subclass.isNotBlank() -> meta.subclass
                meta.itemClass.isNotBlank() -> meta.itemClass
                else -> ""
            }
        }.orEmpty()
        val resolvedCategory = when {
            resolvedSlot != null -> itemCategoryLabel(resolvedSlot, resolvedName)
            !marketCatalog?.category.isNullOrBlank() -> marketCatalog.category
            dbCategory.isNotBlank() -> dbCategory
            fallbackCategory.isNotBlank() -> fallbackCategory
            !marketItem?.category.isNullOrBlank() -> marketItem.category
            craftSpec != null -> "${craftSpec.profession} craft"
            else -> "Item"
        }
        val craftSource = craftSpec?.let { spec ->
            val skill = spec.requiredSkill?.let { " $it" }.orEmpty()
            "Crafted · ${spec.profession}$skill"
        }
        val resolvedSource = when {
            gear != null && gear.sourceLocation.isNotBlank() -> gear.sourceLocation
            dbMeta != null && dbMeta.sourceSummary.isNotBlank() -> dbMeta.sourceSummary
            fallbackSource.isNotBlank() -> fallbackSource
            craftSource != null -> craftSource
            marketCatalog != null -> "${marketCatalog.category} · Forever catalog"
            !marketItem?.sourceLabel.isNullOrBlank() -> marketItem!!.sourceLabel
            else -> "Offline catalog"
        }
        val resolvedStats = when {
            fallbackStats != CharacterStats() -> fallbackStats
            gear != null && gear.stats != CharacterStats() -> gear.stats
            else -> databaseStats ?: dbMeta?.stats ?: CharacterStats()
        }
        val resolvedItemLevel = fallbackItemLevel.takeIf { it > 0 }
            ?: gear?.itemLevel?.takeIf { it > 0 }
            ?: dbMeta?.itemLevel
            ?: 0
        val resolvedReqLevel = fallbackRequiredLevel.takeIf { it > 0 }
            ?: gear?.requiredLevel?.takeIf { it > 0 }
            ?: dbMeta?.requiredLevel
            ?: 0
        val resolvedSpeed = gear?.weaponSpeedSec ?: dbMeta?.weaponSpeedSec
        return BaseItemFacts(
            itemId = itemId,
            name = resolvedName,
            slot = resolvedSlot,
            rarity = resolvedRarity,
            itemLevel = resolvedItemLevel,
            requiredLevel = resolvedReqLevel,
            categoryLabel = resolvedCategory,
            sourceLabel = resolvedSource,
            stats = resolvedStats,
            effectLines = dbMeta?.effectLines.orEmpty(),
            bondingLabel = dbMeta?.bonding?.takeIf { it.isNotBlank() },
            weaponSpeedSec = resolvedSpeed
        )
    }
}

@Composable
fun itemRarityColor(rarity: ItemRarity): Color {
    val colors = MaterialTheme.maruColors
    return when (rarity) {
        ItemRarity.COMMON -> colors.rarityCommon
        ItemRarity.UNCOMMON -> colors.rarityUncommon
        ItemRarity.RARE -> colors.rarityRare
        ItemRarity.EPIC -> colors.rarityEpic
        ItemRarity.LEGENDARY -> colors.rarityLegendary
    }
}

fun itemRarityLabel(rarity: ItemRarity): String = when (rarity) {
    ItemRarity.COMMON -> "Common"
    ItemRarity.UNCOMMON -> "Uncommon"
    ItemRarity.RARE -> "Rare"
    ItemRarity.EPIC -> "Epic"
    ItemRarity.LEGENDARY -> "Legendary"
}

private val TrousersFallbackIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "MaruTrousersFallback",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.Black)) {
            moveTo(6.5f, 3f)
            lineTo(17.5f, 3f)
            lineTo(18.5f, 20.5f)
            lineTo(13.8f, 20.5f)
            lineTo(12f, 9.8f)
            lineTo(10.2f, 20.5f)
            lineTo(5.5f, 20.5f)
            close()
        }
    }.build()
}

fun itemCategoryIcon(
    slot: GearSlot?,
    itemName: String = "",
    category: String = ""
): ImageVector = when (slot) {
    GearSlot.RANGED -> Icons.Filled.AutoFixHigh
    GearSlot.MAIN_HAND -> Icons.Filled.Gavel
    GearSlot.OFF_HAND -> Icons.Filled.Shield
    GearSlot.LEGS -> TrousersFallbackIcon
    GearSlot.FINGER1, GearSlot.FINGER2, GearSlot.NECK -> Icons.Filled.Diamond
    GearSlot.TRINKET1, GearSlot.TRINKET2 -> Icons.Filled.AutoAwesome
    null -> {
        val lowerName = itemName.lowercase()
        val lowerCat = category.lowercase()
        when {
            lowerCat.contains("enchant") || lowerName.contains("enchant") || lowerName.startsWith("formula:") ->
                Icons.Filled.AutoAwesome
            lowerCat.contains("consumable") || lowerName.contains("potion") || lowerName.contains("elixir") ||
                lowerName.contains("flask") || lowerName.contains("vial") || lowerName.contains("oil") ||
                lowerName.contains("draught") || lowerName.contains("tonic") ->
                Icons.Filled.Science
            lowerName.contains("lotus") || lowerName.contains("herb") || lowerName.contains("leaf") ||
                lowerName.contains("bloom") || lowerName.contains("grass") || lowerName.contains("weed") ||
                lowerName.contains("mushroom") || lowerName.contains("moss") || lowerName.contains("sage") ||
                lowerName.contains("thorn") || lowerName.contains("kelp") || lowerName.contains("root") ||
                lowerName.contains("vine") || lowerName.contains("lichen") || lowerName.contains("cap") ||
                lowerName.contains("foil") || lowerName.contains("flower") || lowerName.contains("petal") ||
                lowerName.contains("briar") || lowerName.contains("thistle") || lowerName.contains("fern") ||
                lowerName.contains("blossom") || lowerName.contains("spore") || lowerName.contains("frond") ||
                lowerCat.contains("herb") ->
                Icons.Filled.LocalFlorist
            lowerName.contains("eel") || lowerName.contains("fish") || lowerName.contains("salmon") ||
                lowerName.contains("snapper") || lowerName.contains("catfish") || lowerName.contains("trout") ||
                lowerName.contains("tuna") || lowerName.contains("squid") || lowerName.contains("clam") ||
                lowerName.contains("lobster") || lowerName.contains("oyster") || lowerName.contains("mackerel") ||
                lowerName.contains("bass") || lowerName.contains("shark") || lowerName.contains("blackmouth") ||
                lowerName.contains("firefin") || lowerCat.contains("fish") ->
                Icons.Filled.SetMeal
            lowerName.contains("dye") || lowerName.contains("pigment") || lowerName.contains("ink") ->
                Icons.Filled.Palette
            lowerName.contains("cloth") || lowerName.contains("silk") || lowerName.contains("linen") ||
                lowerName.contains("wool") || lowerName.contains("mageweave") || lowerName.contains("runecloth") ||
                lowerName.contains("felcloth") || lowerName.contains("leather") || lowerName.contains("hide") ||
                lowerName.contains("scale") || lowerName.contains("pelt") || lowerName.contains("thread") ||
                lowerCat.contains("cloth") || lowerCat.contains("leather") ->
                Icons.Filled.Texture
            lowerName.contains("gem") || lowerName.contains("crystal") || lowerName.contains("pearl") ||
                lowerName.contains("ruby") || lowerName.contains("sapphire") || lowerName.contains("emerald") ||
                lowerName.contains("opal") || lowerName.contains("diamond") || lowerName.contains("aquamarine") ||
                lowerName.contains("citrine") || lowerName.contains("jade") || lowerName.contains("malachite") ->
                Icons.Filled.Diamond
            lowerName.contains("ore") || lowerName.contains("pyrite") || lowerName.contains("mithril") ||
                lowerName.contains("thorium") || lowerName.contains("copper") || lowerName.contains("iron") ||
                lowerName.contains("bar") || lowerName.contains("stone") || lowerName.contains("ingot") ||
                lowerCat.contains("metal") || lowerCat.contains("ore") ->
                Icons.Filled.Landscape
            lowerCat.contains("craft") || lowerName.startsWith("transmute:") || lowerName.startsWith("recipe:") ||
                lowerName.startsWith("pattern:") || lowerName.startsWith("plans:") || lowerName.startsWith("schematic:") ->
                Icons.Filled.Build
            lowerCat.contains("gear") || lowerCat.contains("boe") ->
                Icons.Filled.Checkroom
            else -> Icons.Filled.Inventory2
        }
    }
    else -> if (itemName.contains("wand", ignoreCase = true) || itemName.contains("zauberstab", ignoreCase = true)) {
        Icons.Filled.AutoFixHigh
    } else {
        Icons.Filled.Checkroom
    }
}

fun itemCategoryLabel(
    slot: GearSlot?,
    itemName: String = "",
    category: String = ""
): String = when (slot) {
    GearSlot.RANGED -> if (
        itemName.contains("wand", ignoreCase = true) ||
        itemName.contains("zauberstab", ignoreCase = true) ||
        itemName.contains("finger", ignoreCase = true)
    ) "Ranged · Wand" else "Ranged"
    GearSlot.MAIN_HAND -> "Weapon · Main Hand"
    GearSlot.OFF_HAND -> "Off Hand"
    GearSlot.FINGER1, GearSlot.FINGER2 -> "Jewelry · Ring"
    GearSlot.NECK -> "Jewelry · Neck"
    GearSlot.TRINKET1, GearSlot.TRINKET2 -> "Relic · Trinket"
    null -> category.ifBlank { "Item" }
    else -> "Armor · ${slot.label}"
}

/**
 * Shared quality-framed item icon badge used identically across Campfire, Gear (AH upgrades),
 * Armory equipped gear, Gold, Crafting, Market, and the native offline Item Sheet.
 */
@Composable
fun HearthItemIcon(
    slot: GearSlot?,
    rarity: ItemRarity,
    itemName: String = "",
    category: String = "",
    size: Dp = 44.dp,
    modifier: Modifier = Modifier,
    itemId: Int? = null,
    iconName: String? = null,
    iconTestTag: String? = null
) {
    val qualityColor = itemRarityColor(rarity)
    val cornerRadius = if (size <= 28.dp) 6.dp else 11.dp
    val borderWidth = if (size <= 28.dp) 1.dp else 1.5.dp
    val shape = RoundedCornerShape(cornerRadius)
    val registry = LocalVerifiedItemIcons.current
    val urlProvider = LocalWowIconUrlProvider.current
    val resolved = remember(itemId, itemName, iconName, registry, urlProvider) {
        val primary = WowIconResolver.resolveItemIcon(
            itemId = itemId,
            itemName = itemName,
            explicitIconRaw = iconName,
            verifiedIconsByItemId = registry.byItemId,
            verifiedIconsByBaseName = registry.byBaseName
        )
        val primaryIcon = primary.canonicalIconName
        if (primaryIcon != null && urlProvider.buildIconUrl(primaryIcon) == null && !iconName.isNullOrBlank()) {
            // If an explicit Forever FileDataID token is unsupported by an alternate provider,
            // fall back cleanly to the verified Classic icon name in the registry.
            WowIconResolver.resolveItemIcon(
                itemId = itemId,
                itemName = itemName,
                explicitIconRaw = null,
                verifiedIconsByItemId = registry.byItemId,
                verifiedIconsByBaseName = registry.byBaseName
            )
        } else {
            primary
        }
    }
    val fallbackDescription = "${itemRarityLabel(rarity)} ${slot?.label ?: category.ifBlank { "Item" }}"
    val fallbackTint = if (rarity == ItemRarity.COMMON) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        qualityColor
    }
    val fallbackBorderColor = if (rarity == ItemRarity.COMMON) {
        MaterialTheme.maruColors.cardBorder.copy(alpha = 0.85f)
    } else {
        qualityColor.copy(alpha = 0.72f)
    }
    val fallbackBackground = if (rarity == ItemRarity.COMMON) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        qualityColor.copy(alpha = 0.14f)
    }
    val verifiedIcon = resolved.canonicalIconName
    if (verifiedIcon != null) {
        WowIconBadge(
            iconName = verifiedIcon,
            size = size,
            cornerRadius = cornerRadius,
            borderColor = qualityColor.copy(alpha = 0.82f),
            borderWidth = borderWidth,
            backgroundColor = qualityColor.copy(alpha = 0.14f),
            contentDescription = fallbackDescription,
            iconTestTag = iconTestTag,
            modifier = modifier,
            fallback = {
                Icon(
                    imageVector = itemCategoryIcon(slot, itemName, category),
                    contentDescription = fallbackDescription,
                    tint = fallbackTint,
                    modifier = Modifier.size(size * 0.52f)
                )
            }
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(fallbackBackground)
                .border(borderWidth, fallbackBorderColor, shape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = itemCategoryIcon(slot, itemName, category),
                contentDescription = fallbackDescription,
                tint = fallbackTint,
                modifier = Modifier.size(size * 0.52f)
            )
        }
    }
}

/**
 * Shared responsive item header row used across Campfire, Gear, Gold, Market, and the Item Sheet.
 * Automatically moves the price and market/quote age below the item name only when layout space
 * is constrained (narrow phone width or enlarged system text), keeping consistent card alignment
 * across varying item title lengths.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HearthItemSummaryRow(
    name: String,
    slot: GearSlot?,
    rarity: ItemRarity,
    subtitle: String,
    modifier: Modifier = Modifier,
    category: String = "",
    priceCopper: Long? = null,
    marketLabel: String? = null,
    quoteAgeLabel: String? = null,
    pointsDeltaLabel: String? = null,
    pointsDeltaTag: String? = null,
    isVerifiedPositiveDelta: Boolean? = null,
    sourceLabel: String? = null,
    itemLevelLabel: String? = null,
    itemLevelTag: String? = null,
    inventoryLocation: ItemInventoryLocation? = null,
    iconSize: Dp = 44.dp,
    itemId: Int? = null,
    iconName: String? = null,
    compactGearMode: Boolean = false,
    onItemNameClick: (() -> Unit)? = null
) {
    val qualityColor = itemRarityColor(rarity)
    val fontScale = LocalDensity.current.fontScale

    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val hasPriceBlock = (priceCopper != null) || !marketLabel.isNullOrBlank() || !quoteAgeLabel.isNullOrBlank()
        val stackPriceBelow = hasPriceBlock && (
            maxWidth < 290.dp ||
                fontScale >= 1.2f
            )

        Column(verticalArrangement = Arrangement.spacedBy(if (compactGearMode) 5.dp else 8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HearthItemIcon(
                    slot = slot,
                    rarity = rarity,
                    itemName = name,
                    category = category,
                    size = iconSize,
                    itemId = itemId,
                    iconName = iconName
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(if (compactGearMode) 2.dp else 3.dp)
                ) {
                    ExactTapBounds {
                        Text(
                            text = name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = qualityColor,
                            maxLines = if (stackPriceBelow) 4 else 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .then(
                                    if (onItemNameClick != null) {
                                        Modifier.clickable(
                                            onClickLabel = "Open $name online",
                                            onClick = onItemNameClick
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .testTag("hearth_item_name")
                        )
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = if (stackPriceBelow) 3 else 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(if (compactGearMode) 5.dp else 6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (!compactGearMode) {
                            HearthMetaPill(
                                text = itemRarityLabel(rarity),
                                tint = qualityColor
                            )
                        }
                        val kindLabel = slot?.label ?: category.takeIf { it.isNotBlank() }
                        if (compactGearMode) {
                            val hasKind = !kindLabel.isNullOrBlank()
                            val hasIlvl = !itemLevelLabel.isNullOrBlank()
                            if (hasKind || hasIlvl) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.align(Alignment.CenterVertically)
                                ) {
                                    if (hasKind) {
                                        Text(
                                            text = kindLabel!!,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (hasKind && hasIlvl) {
                                        Text(
                                            text = "·",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.maruColors.mutedText
                                        )
                                    }
                                    if (hasIlvl) {
                                        Box(
                                            modifier = itemLevelTag?.let { Modifier.testTag(it) } ?: Modifier
                                        ) {
                                            Text(
                                                text = itemLevelLabel!!,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontFamily = maruTabularFontFamily()
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            if (!kindLabel.isNullOrBlank()) {
                                HearthMetaPill(
                                    text = kindLabel,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!itemLevelLabel.isNullOrBlank()) {
                                HearthMetaPill(
                                    text = itemLevelLabel,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = itemLevelTag?.let { Modifier.testTag(it) } ?: Modifier
                                )
                            }
                        }
                        if (!sourceLabel.isNullOrBlank()) {
                            SourceIconBadge(
                                sourceLabel = sourceLabel,
                                iconSize = if (compactGearMode) 14.dp else 15.dp,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                        if (inventoryLocation != null) {
                            InventoryLocationIcon(
                                location = inventoryLocation,
                                iconSize = 15.dp,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                        if (!pointsDeltaLabel.isNullOrBlank()) {
                            val trimmed = pointsDeltaLabel.trim()
                            val isNegative = trimmed.startsWith("-")
                            val isZeroOrText = trimmed == "+0%" || trimmed == "0%" || trimmed == "+0.0%" ||
                                trimmed == "+0 pts" || trimmed == "+0.0 pts" || trimmed == "0 pts" ||
                                (!trimmed.startsWith("+") && !isNegative)
                            val positive = isVerifiedPositiveDelta ?: (!isNegative && !isZeroOrText)
                            val neutral = (!positive && !isNegative) || isZeroOrText
                            TrendDeltaBadge(
                                deltaText = pointsDeltaLabel,
                                isPositive = positive,
                                isNeutral = neutral,
                                modifier = pointsDeltaTag?.let { Modifier.testTag(it) } ?: Modifier
                            )
                        }
                    }
                }
                if (hasPriceBlock && !stackPriceBelow) {
                    ItemPriceAndQuoteBlock(
                        priceCopper = priceCopper,
                        marketLabel = marketLabel,
                        quoteAgeLabel = quoteAgeLabel,
                        stackedBelow = false,
                        modifier = Modifier.testTag("hearth_item_price_trailing")
                    )
                }
            }

            if (hasPriceBlock && stackPriceBelow) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("hearth_item_price_below")
                ) {
                    ItemPriceAndQuoteBlock(
                        priceCopper = priceCopper,
                        marketLabel = marketLabel,
                        quoteAgeLabel = quoteAgeLabel,
                        stackedBelow = true,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemPriceAndQuoteBlock(
    priceCopper: Long?,
    marketLabel: String?,
    quoteAgeLabel: String?,
    stackedBelow: Boolean,
    modifier: Modifier = Modifier
) {
    val marketMeta = listOfNotNull(
        marketLabel?.takeIf { it.isNotBlank() },
        quoteAgeLabel?.takeIf { it.isNotBlank() }
    ).joinToString(" · ")

    if (stackedBelow) {
        FlowRow(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (priceCopper != null && priceCopper > 0L) {
                WowCurrencyText(copper = priceCopper)
            } else {
                Text(
                    text = "No saved quote",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.maruColors.mutedText
                )
            }
            if (marketMeta.isNotBlank()) {
                Text(
                    text = marketMeta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    } else {
        Column(
            modifier = modifier,
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (priceCopper != null && priceCopper > 0L) {
                WowCurrencyText(copper = priceCopper)
            }
            if (!marketLabel.isNullOrBlank()) {
                Text(
                    text = marketLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            if (!quoteAgeLabel.isNullOrBlank()) {
                Text(
                    text = quoteAgeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.maruColors.mutedText,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
internal fun HearthMetaPill(
    text: String,
    tint: Color,
    containerColor: Color = tint.copy(alpha = 0.12f),
    borderColor: Color? = tint.copy(alpha = 0.34f),
    tabular: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = containerColor,
        border = borderColor?.let { BorderStroke(0.85.dp, it) },
        modifier = modifier
    ) {
        Text(
            text = text,
            style = if (tabular) {
                MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily())
            } else {
                MaterialTheme.typography.labelSmall
            },
            color = tint,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

/**
 * Native offline Item Sheet separating Base Item Facts, Equipped Instance, Market Quote &
 * Price History, Crafting/Recipe context, and Farm context — with a separate Compare action when
 * a swap comparison applies.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaruItemDetailSheet(
    data: MaruItemSheetData,
    initialShowCompare: Boolean = false,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showCompare by remember(data.baseItem.itemId, initialShowCompare) {
        mutableStateOf(initialShowCompare && data.swapComparison != null)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        BackHandler(enabled = showCompare) {
            showCompare = false
        }
        MaruItemDetailSheetContent(
            data = data,
            showCompare = showCompare,
            onToggleCompare = { showCompare = it },
            onClose = onDismiss
        )
    }
}

@Composable
fun MaruItemDetailSheetContent(
    data: MaruItemSheetData,
    showCompare: Boolean,
    onToggleCompare: (Boolean) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val uriHandler = LocalUriHandler.current
    LaunchedEffect(showCompare, data.baseItem.itemId) {
        scrollState.scrollTo(0)
    }
    val isMaterialSheet = data.baseItem.slot == null &&
        data.equippedInstance == null &&
        data.swapComparison == null
    val marketItemNameClick: (() -> Unit)? = data.marketQuote?.let { quote ->
        if (data.baseItem.itemId > 0) {
            val source = quote.resolvedSourceId()
            val onClick: () -> Unit = {
                runCatching { uriHandler.openUri(source.itemUrl(data.baseItem.itemId, data.baseItem.name)) }
            }
            onClick
        } else {
            null
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(scrollState)
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .testTag("maru_offline_item_sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (showCompare && data.swapComparison != null) {
            SwapComparisonSheetBody(
                comparison = data.swapComparison,
                slotHistory = data.slotHistory,
                referenceNowMs = data.referenceNowMs,
                onBackToItem = { onToggleCompare(false) },
                onClose = onClose
            )
        } else {
            // Shared item identity header + close icon
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    HearthItemSummaryRow(
                        name = data.baseItem.name,
                        slot = data.baseItem.slot,
                        rarity = data.baseItem.rarity,
                        category = data.baseItem.categoryLabel,
                        subtitle = buildString {
                            append(data.baseItem.categoryLabel)
                            if (data.baseItem.itemLevel > 0) append(" · ilvl ${data.baseItem.itemLevel}")
                            if (data.baseItem.requiredLevel > 0) append(" · Req Lv ${data.baseItem.requiredLevel}")
                        },
                        // Material sheets move acquisition details into the expandable "Where to find" section
                        // instead of repeating long drop paragraphs in the compact header.
                        sourceLabel = if (isMaterialSheet) null else data.baseItem.sourceLabel.takeIf { it.isNotBlank() },
                        inventoryLocation = if (data.equippedInstance?.isViewingEquippedItem == true) {
                            ItemInventoryLocation.EQUIPPED
                        } else null,
                        iconSize = 48.dp,
                        itemId = data.baseItem.itemId.takeIf { it > 0 },
                        iconName = data.equippedInstance
                            ?.takeIf { it.isViewingEquippedItem || it.isNoLongerWorn }
                            ?.equippedItem?.iconName,
                        onItemNameClick = marketItemNameClick
                    )
                }
                if (data.onToggleWatch != null && data.baseItem.itemId > 0) {
                    IconButton(
                        onClick = data.onToggleWatch,
                        modifier = Modifier.testTag("item_sheet_watch_button")
                    ) {
                        Icon(
                            imageVector = if (data.isWatched) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                            contentDescription = if (data.isWatched) {
                                "Stop watching ${data.baseItem.name}"
                            } else {
                                "Watch ${data.baseItem.name}"
                            },
                            tint = if (data.isWatched) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("close_analytics_sheet")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close item sheet")
                }
            }

            if (isMaterialSheet) {
                // Material priority order:
                // 1. Market value & price history
                data.marketQuote?.let { quote ->
                    MarketQuoteAndHistoryCard(
                        quote = quote,
                        priceHistory = data.priceHistory,
                        referenceNowMs = data.referenceNowMs,
                        showPriceHistory = data.showPriceHistory || data.priceHistory != null
                    )
                }

                // 2. Material crafting verdict & opportunities
                data.recipeContext?.let { recipeCtx ->
                    RecipeContextCard(
                        context = recipeCtx,
                        itemId = data.baseItem.itemId,
                        itemName = data.baseItem.name,
                        hasFarmSource = data.farmContext != null,
                        onCloseSheet = onClose
                    )
                }

                // 3. Expandable "Where to find" acquisition details (only when non-redundant)
                val nonRedundantSource = remember(data.baseItem.sourceLabel, data.recipeContext) {
                    filterNonRedundantAcquisitionSource(
                        rawSource = data.baseItem.sourceLabel,
                        recipeContext = data.recipeContext
                    )
                }
                if (nonRedundantSource != null) {
                    ExpandableWhereToFindCard(
                        rawSource = nonRedundantSource,
                        itemId = data.baseItem.itemId
                    )
                }

                // 4. Structured farm source (when available) with drop-table link & Watch
                data.farmContext?.let { farmCtx ->
                    FarmContextCard(context = farmCtx)
                }

                // 5. Genuine item effects/stats/bonding details (omits boilerplate card when none exist)
                MaterialItemDetailsCardIfPresent(data = data)
            } else {
            // 1. Base Item Facts (strictly static item properties, never mixed with enchants or quotes)
            LedgerFactCard(
                title = "Base item facts",
                subtitle = buildList {
                    if (data.baseItem.sourceLabel.isNotBlank()) add(data.baseItem.sourceLabel)
                    if (data.baseItem.itemId > 0) add("ID #${data.baseItem.itemId}")
                }.joinToString(" · "),
                modifier = Modifier.testTag("item_sheet_base_facts")
            ) {
                val statLines = formatItemStatLines(data.baseItem.stats, data.baseItem.slot)
                val effectLines = data.baseItem.effectLines.map { normalizeTooltipDurationGrammar(it) }
                val needsEffectFallback = shouldShowMissingUseEffectWarning(data.baseItem)

                if (statLines.isNotEmpty()) {
                    statLines.forEach { statLine ->
                        Text(
                            text = statLine,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (effectLines.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("item_sheet_effect_lines"),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        effectLines.forEach { effectLine ->
                            Text(
                                text = effectLine,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.maruColors.dealGreen
                            )
                        }
                    }
                }
                data.baseItem.weaponSpeedSec?.takeIf { it > 0.0 }?.let { speed ->
                    Text(
                        text = "Attack speed ${String.format(Locale.US, "%.2f", speed)} sec",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                data.baseItem.bondingLabel?.takeIf { it.isNotBlank() }?.let { bonding ->
                    Text(
                        text = bonding,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                data.baseItem.statsSourceNote?.let { StatsSourceNote(it) }

                if (statLines.isEmpty() && effectLines.isEmpty()) {
                    if (data.baseItem.slot != null) {
                        Text(
                            text = "Fixed base stat breakdown unavailable offline.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (needsEffectFallback) {
                        Text(
                            text = "Use-effect & tooltip text isn't in the offline catalog yet — no stats or mechanics guessed. Tap the recipe lookup icon below to verify exact in-game effects.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("item_sheet_effect_fallback")
                        )
                    }
                }
            }

            // 2. Equipped Instance (character-specific worn slot + enchant)
            data.equippedInstance?.let { instance ->
                LedgerFactCard(
                    title = when {
                        instance.isViewingEquippedItem -> "Equipped instance"
                        instance.isNoLongerWorn -> "Worn back then (${instance.slot.label})"
                        else -> "Currently equipped (${instance.slot.label})"
                    },
                    subtitle = "Character slot state · separate from base item",
                    modifier = Modifier.testTag("item_sheet_equipped_instance")
                ) {
                    val worn = instance.equippedItem
                    if (worn == null) {
                        Text(
                            text = "Empty ${instance.slot.label} slot",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        val resolvedWorn = ItemDisplayResolver.resolve(worn.itemId, worn.name)
                        Text(
                            text = resolvedWorn.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            color = itemRarityColor(worn.rarity),
                            fontWeight = FontWeight.SemiBold
                        )
                        resolvedWorn.importedSubtitle?.let { subtitle ->
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.maruColors.mutedText,
                                modifier = Modifier.testTag("item_sheet_imported_name")
                            )
                        }
                        val meta = buildList {
                            if (worn.itemLevel > 0) add("ilvl ${worn.itemLevel}")
                            add(itemRarityLabel(worn.rarity))
                        }.joinToString(" · ")
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = if (!worn.enchantName.isNullOrBlank()) {
                                "Enchant: ${worn.enchantName}"
                            } else {
                                "Enchant: none recorded"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (!worn.enchantName.isNullOrBlank()) {
                                MaterialTheme.maruColors.arcaneBlue
                            } else {
                                MaterialTheme.maruColors.mutedText
                            }
                        )
                    }
                }
            }

            // 3. Market Quote & Stock-Quote Price History
            data.marketQuote?.let { quote ->
                MarketQuoteAndHistoryCard(
                    quote = quote,
                    priceHistory = data.priceHistory,
                    referenceNowMs = data.referenceNowMs,
                    showPriceHistory = data.showPriceHistory || data.priceHistory != null
                )
            }

            // 4. Contextual Crafting / Recipe Actions (when opened from Crafting, Materials, or related item)
            data.recipeContext?.let { recipeCtx ->
                RecipeContextCard(
                    context = recipeCtx,
                    itemId = data.baseItem.itemId,
                    itemName = data.baseItem.name,
                    onCloseSheet = onClose
                )
            }

            // 5. Contextual Farm / Drop Source (when opened from Farms or related item)
            data.farmContext?.let { farmCtx ->
                FarmContextCard(context = farmCtx)
            }
            }

            // Separate Compare action + Close
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (data.swapComparison != null) {
                    Button(
                        onClick = { onToggleCompare(true) },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("item_sheet_compare_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.CompareArrows,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Compare")
                    }
                }
                OutlinedButton(
                    onClick = onClose,
                    modifier = Modifier
                        .then(if (data.swapComparison == null) Modifier.fillMaxWidth() else Modifier)
                        .heightIn(min = 48.dp)
                        .testTag("item_sheet_close_button")
                ) {
                    Text("Close")
                }
            }

            if (isMaterialSheet && data.baseItem.itemId > 0) {
                Text(
                    text = "Item ID #${data.baseItem.itemId}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.maruColors.mutedText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("item_sheet_item_id_footer")
                )
            }

            // 6. Compact Slot history beneath current item stats and primary actions
            data.slotHistory
                ?.takeIf { it.entries.isNotEmpty() }
                ?.let { history ->
                    SlotHistoryCard(slotHistory = history)
                }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun SlotHistoryCard(
    slotHistory: GearSlotHistorySectionData,
    modifier: Modifier = Modifier
) {
    val configuration = LocalConfiguration.current
    val locale = remember(configuration) {
        configuration.locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()
    }
    var expanded by remember(slotHistory.characterKey, slotHistory.slot, slotHistory.entries.size) {
        mutableStateOf(false)
    }
    val latest = slotHistory.entries.first()
    val olderEntries = slotHistory.entries.drop(1)

    LedgerFactCard(
        title = "Slot history",
        subtitle = slotHistory.slotGroupLabel,
        modifier = modifier.testTag("item_sheet_slot_history")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("slot_history_entry_0"),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = latest.transitionLine,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            latest.firstObservedLabel(locale)?.let { observedText ->
                Text(
                    text = observedText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (olderEntries.isNotEmpty()) {
            if (expanded) {
                olderEntries.forEachIndexed { idx, entry ->
                    HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.55f))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("slot_history_entry_${idx + 1}"),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = entry.transitionLine,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        entry.firstObservedLabel(locale)?.let { observedText ->
                            Text(
                                text = observedText,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            val toggleLabel = if (expanded) {
                "Hide earlier changes"
            } else if (olderEntries.size == 1) {
                "Show 1 earlier change"
            } else {
                "Show ${olderEntries.size} earlier changes"
            }
            TextButton(
                onClick = { expanded = !expanded },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("slot_history_expand_button")
            ) {
                Text(
                    text = toggleLabel,
                    style = MaterialTheme.typography.labelLarge
                )
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = toggleLabel,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun SketchbookMemoryDetailCard(
    header: SketchbookGearMemoryHeader,
    slotHistory: GearSlotHistorySectionData?,
    modifier: Modifier = Modifier
) {
    val configuration = LocalConfiguration.current
    val locale = remember(configuration) {
        configuration.locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.getDefault()
    }
    var showSlotHistory by remember(header.currentMemoryId) { mutableStateOf(false) }
    val firstObservedText = remember(header.observedAtEpochMs, locale) {
        GearSlotHistoryResolver.formatFirstObserved(header.observedAtEpochMs, locale)
    }
    val hasAdditionalSlotChanges = slotHistory != null && slotHistory.entries.size > 1

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f),
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .testTag("sketch_memory_detail_header")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "${header.characterName} · ${header.slotLabel}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = header.transitionLine,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("sketch_detail_transition_line")
            )
            if (!firstObservedText.isNullOrBlank()) {
                Text(
                    text = firstObservedText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("sketch_detail_first_observed")
                )
            }
            if (!header.dryReaction.isNullOrBlank()) {
                HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.55f))
                Text(
                    text = header.dryReaction,
                    style = MaterialTheme.typography.bodySmall,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("sketch_detail_maru_reaction")
                )
            }
            if (slotHistory != null && slotHistory.entries.size > 1) {
                TextButton(
                    onClick = { showSlotHistory = !showSlotHistory },
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("sketch_detail_view_slot_history_button")
                ) {
                    Text(
                        text = if (showSlotHistory) "Hide slot history" else "View slot history",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = if (showSlotHistory) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (showSlotHistory) "Hide slot history" else "View slot history",
                        modifier = Modifier.size(18.dp)
                    )
                }
                if (showSlotHistory) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("sketch_detail_slot_history_list"),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        slotHistory.entries.forEachIndexed { idx, entry ->
                            HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.55f))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("sketch_detail_slot_history_entry_$idx"),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                val isCurrentEntry = entry.sourceMemoryId == header.currentMemoryId
                                Text(
                                    text = entry.transitionLine,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrentEntry) FontWeight.SemiBold else FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                entry.firstObservedLabel(locale)?.let { observedText ->
                                    Text(
                                        text = if (isCurrentEntry) "$observedText · This memory" else observedText,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (isCurrentEntry) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

internal fun normalizeTooltipDurationGrammar(text: String): String =
    text
        .replace(Regex("""\b1\s+hrs\b""", RegexOption.IGNORE_CASE), "1 hour")
        .replace(Regex("""\b1\s+mins\b""", RegexOption.IGNORE_CASE), "1 min")
        .replace(Regex("""\b1\s+secs\b""", RegexOption.IGNORE_CASE), "1 sec")
        .replace(Regex("""\b1\s+days\b""", RegexOption.IGNORE_CASE), "1 day")

internal fun formatMarketQuoteSubtitle(
    marketPoolLabel: String,
    sourceLabel: String,
    includePoolLabel: Boolean = true,
    hideRedundantTimestamp: Boolean = false
): String {
    val tokens = mutableListOf<String>()
    val seenLower = mutableSetOf<String>()
    val poolParts = marketPoolLabel
        .split(" · ")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    val poolPartsLower = poolParts.map { it.lowercase(Locale.US) }.toSet()

    if (includePoolLabel) {
        poolParts.forEach { part ->
            if (seenLower.add(part.lowercase(Locale.US))) {
                tokens += part
            }
        }
    }

    sourceLabel
        .split(" · ")
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .forEach { part ->
            val lower = part.lowercase(Locale.US)
            if (!includePoolLabel && lower in poolPartsLower) return@forEach
            val isScanTimestamp = hideRedundantTimestamp &&
                (lower.startsWith("scanned ") || lower.startsWith("saved scan "))
            if (!isScanTimestamp && seenLower.add(lower)) {
                tokens += part
            }
        }

    return tokens.joinToString(" · ")
}

internal data class StructuredSourceGroups(
    val gathering: List<String> = emptyList(),
    val drops: List<String> = emptyList(),
    val containers: List<String> = emptyList(),
    val questsAndVendors: List<String> = emptyList(),
    val other: List<String> = emptyList(),
    val rawFallback: String? = null
) {
    val hasStructuredGroups: Boolean
        get() = rawFallback == null && (
            gathering.isNotEmpty() ||
                drops.isNotEmpty() ||
                containers.isNotEmpty() ||
                questsAndVendors.isNotEmpty() ||
                other.isNotEmpty()
            )

    val summaryHint: String
        get() {
            if (!hasStructuredGroups) return "View acquisition sources"
            val parts = buildList {
                if (gathering.isNotEmpty()) add("Gathering")
                if (drops.isNotEmpty()) add(if (drops.size == 1) "1 drop" else "${drops.size} drops")
                if (containers.isNotEmpty()) add(if (containers.size == 1) "1 container" else "${containers.size} containers")
                if (questsAndVendors.isNotEmpty()) add("Quests / vendors")
                if (other.isNotEmpty()) add("Other")
            }
            return parts.joinToString(" · ").ifBlank { "View acquisition sources" }
        }
}

internal fun partitionSourceSummary(raw: String): StructuredSourceGroups {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return StructuredSourceGroups()
    val rawSegments = trimmed
        .split('|', '\n')
        .map { it.trim() }
        .filter { it.isNotEmpty() }

    val knownPrefixRegex = Regex(
        """^(Drop|Drops|Creature|Mob|Container|Chest|Crate|Lockbox|World drop|Quest|Vendor|Merchant|Herb|Herbalism|Mining|Skinning|Fishing|Gather|Gathering|Crafted|Recipe|Treasure|Disenchant)\s*:""",
        RegexOption.IGNORE_CASE
    )
    // Only split into categories when the source string genuinely carries explicit structured prefixes.
    val looksStructured = rawSegments.size >= 2 && rawSegments.any { knownPrefixRegex.containsMatchIn(it) }
    if (!looksStructured) {
        return StructuredSourceGroups(rawFallback = trimmed)
    }

    val gathering = mutableListOf<String>()
    val drops = mutableListOf<String>()
    val containers = mutableListOf<String>()
    val questsAndVendors = mutableListOf<String>()
    val other = mutableListOf<String>()

    rawSegments.forEach { seg ->
        val lower = seg.lowercase(Locale.US)
        when {
            lower.startsWith("herb:") || lower.startsWith("herbalism:") ||
                lower.startsWith("mining:") || lower.startsWith("skinning:") ||
                lower.startsWith("fishing:") || lower.startsWith("gather:") ||
                lower.startsWith("gathering:") -> gathering += seg
            lower.startsWith("drop:") || lower.startsWith("drops:") ||
                lower.startsWith("creature:") || lower.startsWith("mob:") -> drops += seg
            lower.startsWith("container:") || lower.startsWith("chest:") ||
                lower.startsWith("crate:") || lower.startsWith("lockbox:") ||
                lower.startsWith("treasure:") -> containers += seg
            lower.startsWith("quest:") || lower.startsWith("vendor:") ||
                lower.startsWith("merchant:") -> questsAndVendors += seg
            else -> other += seg
        }
    }

    return StructuredSourceGroups(
        gathering = gathering,
        drops = drops,
        containers = containers,
        questsAndVendors = questsAndVendors,
        other = other
    )
}

private val NON_CRAFTING_ACQUISITION_KEYWORDS = listOf(
    "drop", "drops", "dropped", "vendor", "vendors", "merchant", "quest", "quests",
    "container", "containers", "chest", "chests", "crate", "crates", "lockbox",
    "treasure", "gather", "gathered", "gathering", "herb", "herbs", "herbalism",
    "mining", "mined", "vein", "veins", "skinning", "skinned", "fishing", "fished",
    "pool", "pools", "sold by", "reward", "reputation", "dungeon", "raid", "boss",
    "disenchant", "disenchanted", "salvage", "pickpocket", "zone", "world"
)

internal fun filterNonRedundantAcquisitionSource(
    rawSource: String,
    recipeContext: ItemRecipeContext?
): String? {
    val trimmed = rawSource.trim()
    if (trimmed.isEmpty()) return null

    val segments = trimmed
        .split('|', '\n')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
    if (segments.isEmpty()) return null

    val displayedRecipes = recipeContext?.recipes.orEmpty()
    val recipeProfessions = displayedRecipes
        .mapNotNull { it.spec.profession.trim().lowercase(Locale.US).takeIf { p -> p.isNotEmpty() } }
        .toSet()
    val recipeNames = displayedRecipes
        .mapNotNull { it.spec.name.trim().lowercase(Locale.US).takeIf { n -> n.isNotEmpty() } }
        .toSet()

    val kept = segments.filterNot { segment ->
        isRedundantCraftOrCatalogSource(
            segment = segment,
            recipeProfessions = recipeProfessions,
            recipeNames = recipeNames
        )
    }
    return kept.joinToString(" | ").takeIf { it.isNotBlank() }
}

private fun isRedundantCraftOrCatalogSource(
    segment: String,
    recipeProfessions: Set<String>,
    recipeNames: Set<String>
): Boolean {
    val normalized = segment
        .trim()
        .lowercase(Locale.US)
        .replace('’', '\'')
    if (normalized.isEmpty()) return true

    if (NON_CRAFTING_ACQUISITION_KEYWORDS.any { kw ->
            Regex("""\b${Regex.escape(kw)}\b""").containsMatchIn(normalized)
        }
    ) {
        return false
    }

    if (normalized == "offline catalog" ||
        normalized == "forever catalog" ||
        normalized.endsWith("· forever catalog") ||
        normalized == "umbral market" ||
        normalized == "ahledger" ||
        normalized == "seeded quote"
    ) {
        return true
    }

    if (recipeProfessions.isEmpty() && recipeNames.isEmpty()) {
        return false
    }

    val stripped = normalized
        .removePrefix("crafted by")
        .removePrefix("created by")
        .removePrefix("taught by")
        .removePrefix("crafted")
        .removePrefix("craft")
        .removePrefix("recipe")
        .trim()
        .trimStart(':', '·', '-', '–', '—')
        .trim()
        .removeSurrounding("(", ")")
        .trim()

    if (stripped.isEmpty()) {
        return normalized.startsWith("craft")
    }
    if (recipeNames.any { name ->
            stripped == name ||
                stripped.startsWith("$name ") ||
                stripped.startsWith("$name ·") ||
                stripped.startsWith("$name (") ||
                normalized == name
        }
    ) {
        return true
    }
    return recipeProfessions.any { prof ->
        stripped == prof ||
            Regex("""^${Regex.escape(prof)}(\s*\(?\s*\d+\s*\)?)?$""").matches(stripped) ||
            stripped.startsWith("$prof ·") ||
            stripped.startsWith("$prof:")
    }
}

@Composable
private fun ExpandableWhereToFindCard(
    rawSource: String,
    itemId: Int
) {
    var expanded by remember(itemId, rawSource) { mutableStateOf(false) }
    val groups = remember(rawSource) { partitionSourceSummary(rawSource) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("item_sheet_where_to_find")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .testTag("item_sheet_where_to_find_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Where to find",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = groups.summaryHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse sources" else "Expand sources",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (expanded) {
                HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.65f))
                if (groups.hasStructuredGroups) {
                    @Composable
                    fun SourceGroupBlock(label: String, lines: List<String>) {
                        if (lines.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                lines.forEach { line ->
                                    Text(
                                        text = line,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    SourceGroupBlock("Gathering", groups.gathering)
                    SourceGroupBlock("Creature drops", groups.drops)
                    SourceGroupBlock("Containers", groups.containers)
                    SourceGroupBlock("Quests & vendors", groups.questsAndVendors)
                    SourceGroupBlock("Other sources", groups.other)
                } else if (!groups.rawFallback.isNullOrBlank()) {
                    Text(
                        text = groups.rawFallback,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("item_sheet_where_to_find_body")
                    )
                }
            }
        }
    }
}

internal fun shouldShowMissingUseEffectWarning(baseItem: BaseItemFacts): Boolean {
    if (baseItem.slot != null) return false
    val lowerCat = baseItem.categoryLabel.lowercase(Locale.US)
    val lowerName = baseItem.name.lowercase(Locale.US)
    if (lowerCat.contains("consumable") || lowerCat.contains("potion") ||
        lowerCat.contains("elixir") || lowerCat.contains("flask") ||
        lowerCat.contains("food") || lowerCat.contains("drink") ||
        lowerCat.contains("scroll") || lowerCat.contains("bandage")
    ) {
        return true
    }
    return lowerName.contains("potion") || lowerName.contains("elixir") ||
        lowerName.contains("flask") || lowerName.contains("oil") ||
        lowerName.contains("draught") || lowerName.contains("tonic") ||
        lowerName.contains("bandage") || lowerName.contains("scroll") ||
        lowerName.contains("grenade") || lowerName.contains("dynamite") ||
        lowerName.contains("sapper") || lowerName.contains("bomb")
}

@Composable
private fun MaterialItemDetailsCardIfPresent(data: MaruItemSheetData) {
    val statLines = remember(data.baseItem.stats, data.baseItem.slot) {
        formatItemStatLines(data.baseItem.stats, data.baseItem.slot)
    }
    val effectLines = remember(data.baseItem.effectLines) {
        data.baseItem.effectLines.map { normalizeTooltipDurationGrammar(it) }
    }
    val needsEffectFallback = remember(data.baseItem, statLines, effectLines) {
        statLines.isEmpty() && effectLines.isEmpty() && shouldShowMissingUseEffectWarning(data.baseItem)
    }
    val hasExtras = statLines.isNotEmpty() ||
        effectLines.isNotEmpty() ||
        needsEffectFallback ||
        !data.baseItem.bondingLabel.isNullOrBlank() ||
        (data.baseItem.weaponSpeedSec ?: 0.0) > 0.0

    if (!hasExtras) return

    LedgerFactCard(
        title = "Item details",
        subtitle = null,
        modifier = Modifier.testTag("item_sheet_base_facts")
    ) {
        if (statLines.isNotEmpty()) {
            statLines.forEach { statLine ->
                Text(
                    text = statLine,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        if (effectLines.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("item_sheet_effect_lines"),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                effectLines.forEach { effectLine ->
                    Text(
                        text = effectLine,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.maruColors.dealGreen
                    )
                }
            }
        }
        data.baseItem.weaponSpeedSec?.takeIf { it > 0.0 }?.let { speed ->
            Text(
                text = "Attack speed ${String.format(Locale.US, "%.2f", speed)} sec",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        data.baseItem.bondingLabel?.takeIf { it.isNotBlank() }?.let { bonding ->
            Text(
                text = bonding,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (needsEffectFallback) {
            Text(
                text = "Use-effect & tooltip text isn't in the offline catalog yet — no stats or mechanics guessed. Tap the recipe lookup icon above to verify exact in-game effects.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("item_sheet_effect_fallback")
            )
        }
    }
}

@Composable
private fun MarketQuoteAndHistoryCard(
    quote: ItemMarketQuoteFacts,
    priceHistory: ItemPriceHistoryRecord?,
    referenceNowMs: Long,
    showPriceHistory: Boolean
) {
    val hasQuote = quote.hasObservedBuyout && quote.minBuyoutCopper != null && quote.minBuyoutCopper > 0L
    val bidOnly = !hasQuote && quote.bidCopper != null && quote.bidCopper > 0L
    val historyShowsPool = showPriceHistory && hasQuote
    val resolvedSourceId = quote.resolvedSourceId()
    val quoteSubtitle = remember(
        quote.marketPoolLabel,
        quote.sourceLabel,
        resolvedSourceId,
        historyShowsPool
    ) {
        formatMarketQuoteSubtitle(
            marketPoolLabel = quote.marketPoolLabel,
            sourceLabel = quote.sourceLabel,
            includePoolLabel = !historyShowsPool,
            hideRedundantTimestamp = true
        ).ifBlank {
            if (historyShowsPool) resolvedSourceId.displayName else quote.marketPoolLabel
        }
    }
    LedgerFactCard(
        title = "Market value",
        subtitle = quoteSubtitle,
        modifier = Modifier.testTag("item_sheet_market_quote")
    ) {
        // The history section owns the latest-price headline when shown; avoid a duplicate price row.
        val headlineInHistory = showPriceHistory && hasQuote
        if (hasQuote) {
            if (!headlineInHistory) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    WowCurrencyText(copper = quote.minBuyoutCopper!!)
                    Text(
                        text = quote.quoteAgeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (quote.isOfflineOrCached) {
                            MaterialTheme.maruColors.volatilityAmber
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
            val ageAlreadySaysCached = quote.quoteAgeLabel.contains("cached", ignoreCase = true)
            val isHistoricalEstimate = quote.sourceLabel.contains("avg", ignoreCase = true)
            val extra = buildList {
                if (headlineInHistory) {
                    when {
                        quote.isOfflineOrCached && !ageAlreadySaysCached -> add("Cached observation")
                        isHistoricalEstimate -> add("Historical average")
                        else -> add("Current ask")
                    }
                }
                quote.marketAvg7dCopper?.takeIf { it > 0L }?.let { add("7d avg ${formatGoldCompact(it)}") }
                quote.quantity?.takeIf { it > 0 }?.let { add("$it listed") }
                quote.bidCopper?.takeIf { it > 0L }?.let { add("Current bid ${formatGoldCompact(it)} (no buyout now)") }
                if (!headlineInHistory && quote.isOfflineOrCached && !ageAlreadySaysCached) {
                    add("Offline cached snapshot")
                }
                if (headlineInHistory && quote.quoteAgeLabel.isNotBlank()) add(quote.quoteAgeLabel)
            }.joinToString(" · ")
            if (extra.isNotBlank()) {
                Text(
                    text = extra,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (quote.isOfflineOrCached && headlineInHistory) {
                        MaterialTheme.maruColors.volatilityAmber
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        } else if (bidOnly) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                WowCurrencyText(copper = quote.bidCopper!!)
                Text(
                    text = "Bid only · no buyout",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.maruColors.volatilityAmber
                )
            }
            val bidMeta = buildList {
                quote.quantity?.takeIf { it > 0 }?.let { add("$it listed") }
                if (quote.quoteAgeLabel.isNotBlank()) add(quote.quoteAgeLabel)
                quote.marketAvg7dCopper?.takeIf { it > 0L }?.let { add("7d avg ${formatGoldCompact(it)}") }
            }.joinToString(" · ")
            if (bidMeta.isNotBlank()) {
                Text(
                    text = bidMeta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Text(
                text = "No saved auction quote for ${quote.marketPoolLabel}.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        quote.vendorPriceCopper?.let { vendorCopper ->
            Text(
                text = "NPC vendor price · ${formatGoldCompact(vendorCopper)} (stocked reagent)",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.maruColors.dealGreen,
                modifier = Modifier.testTag("item_sheet_vendor_price")
            )
        }
        quote.marketComparison?.let { comparison ->
            GearMarketComparisonBreakdown(
                comparison = comparison,
                referenceNowMs = referenceNowMs,
                modifier = Modifier.testTag("item_sheet_market_comparison")
            )
        }
        if (showPriceHistory) {
            HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.6f))
            ItemPriceHistorySection(
                history = priceHistory,
                fallbackPriceCopper = quote.minBuyoutCopper.takeIf { quote.hasObservedBuyout },
                fallbackObservedAtEpochMs = quote.observedAtEpochMs.takeIf { quote.hasObservedBuyout },
                fallbackMarketLabel = quote.marketPoolLabel,
                referenceNowMs = referenceNowMs,
                coverage = quote.historyCoverage,
                hasActiveDealOrSpike = quote.hasActiveDealOrSpike
            )
        }
        if (hasQuote || bidOnly || priceHistory != null) {
            MarketSourceAttributionLink(
                sourceId = resolvedSourceId,
                compact = true
            )
        }
    }
}

/**
 * Restrained single-line historical market comparison indicator for compact gear cards.
 * Uses muted green (below median), muted amber (above median), and neutral styling (sparse),
 * always pairing color with clear directional text cues (never color alone).
 */
@Composable
fun GearMarketComparisonIndicator(
    comparison: com.example.domain.GearMarketPriceComparison,
    modifier: Modifier = Modifier
) {
    val label = comparison.compactCardLabel ?: return
    val (prefix, tint) = when (comparison.verdict) {
        com.example.domain.GearPriceComparisonVerdict.BELOW_MEDIAN ->
            "↓ " to MaterialTheme.maruColors.dealGreen.copy(alpha = 0.90f)
        com.example.domain.GearPriceComparisonVerdict.ABOVE_MEDIAN ->
            "↑ " to MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.90f)
        com.example.domain.GearPriceComparisonVerdict.NEAR_MEDIAN,
        com.example.domain.GearPriceComparisonVerdict.SPARSE_HISTORY ->
            "" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = "$prefix$label",
        style = MaterialTheme.typography.labelMedium.copy(fontFamily = maruTabularFontFamily()),
        fontWeight = if (comparison.verdict == com.example.domain.GearPriceComparisonVerdict.BELOW_MEDIAN ||
            comparison.verdict == com.example.domain.GearPriceComparisonVerdict.ABOVE_MEDIAN
        ) {
            FontWeight.SemiBold
        } else {
            FontWeight.Normal
        },
        color = tint,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
    )
}

/**
 * Expanded historical market comparison breakdown shown inside item details and swap sheets.
 * Explains current price, historical median/reference, percentage difference, observation count,
 * covered observation period, and last historical observation time.
 */
@Composable
internal fun GearMarketComparisonBreakdown(
    comparison: com.example.domain.GearMarketPriceComparison,
    referenceNowMs: Long,
    modifier: Modifier = Modifier
) {
    val (prefix, headlineTint, borderTint) = when (comparison.verdict) {
        com.example.domain.GearPriceComparisonVerdict.BELOW_MEDIAN -> Triple(
            "↓ ",
            MaterialTheme.maruColors.dealGreen,
            MaterialTheme.maruColors.dealGreen.copy(alpha = 0.36f)
        )
        com.example.domain.GearPriceComparisonVerdict.ABOVE_MEDIAN -> Triple(
            "↑ ",
            MaterialTheme.maruColors.volatilityAmber,
            MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.36f)
        )
        com.example.domain.GearPriceComparisonVerdict.NEAR_MEDIAN,
        com.example.domain.GearPriceComparisonVerdict.SPARSE_HISTORY -> Triple(
            "",
            MaterialTheme.colorScheme.onSurface,
            MaterialTheme.maruColors.cardBorder
        )
    }
    val currentStr = com.example.domain.formatExactCurrency(comparison.currentPriceCopper)
    val baselineStr = com.example.domain.formatExactCurrency(comparison.baselineCopper)
    val lastObsText = if (comparison.lastHistoricalObservedAtMs > 0L && referenceNowMs > 0L) {
        "Last prior observation ${formatRelativeAge(comparison.lastHistoricalObservedAtMs, referenceNowMs)}"
    } else {
        null
    }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
        border = BorderStroke(0.85.dp, borderTint),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = "$prefix${comparison.expandedHeadline}",
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = maruTabularFontFamily()),
                fontWeight = FontWeight.SemiBold,
                color = headlineTint,
                modifier = Modifier.testTag("item_sheet_market_comparison_headline")
            )
            val priceLine = buildString {
                append("Current $currentStr · ${comparison.baselineLabel} $baselineStr")
                if (comparison.verdict != com.example.domain.GearPriceComparisonVerdict.SPARSE_HISTORY) {
                    append(" (${comparison.formattedPercentDifference()})")
                }
            }
            Text(
                text = priceLine,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = maruTabularFontFamily()),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("item_sheet_market_comparison_prices")
            )
            Text(
                text = comparison.observationsSummary(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.maruColors.mutedText,
                modifier = Modifier.testTag("item_sheet_market_comparison_samples")
            )
            if (!lastObsText.isNullOrBlank()) {
                Text(
                    text = lastObsText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.maruColors.mutedText,
                    modifier = Modifier.testTag("item_sheet_market_comparison_last_obs")
                )
            }
        }
    }
}

/**
 * Resolves the effect text for a crafted recipe output using the same
 * [HearthItemCatalogIndex.resolveBaseItemFacts] offline item DB lookup that the Craft tab
 * displays, falling back to [CraftGoldOpportunity.effectSummary] when the offline DB has no
 * effect lines for that item.
 */
internal fun resolveCraftRecipeEffectText(recipe: CraftGoldOpportunity): String? {
    val dbEffectLines = HearthItemCatalogIndex.resolveBaseItemFacts(
        itemId = recipe.spec.finishedItemId,
        fallbackName = recipe.spec.name,
        fallbackCategory = recipe.spec.profession
    ).effectLines
        .map { normalizeTooltipDurationGrammar(it.trim()) }
        .filter { it.isNotEmpty() }
    if (dbEffectLines.isNotEmpty()) {
        return dbEffectLines.joinToString(" · ")
    }
    return recipe.effectSummary?.trim()?.takeIf { it.isNotEmpty() }?.let {
        normalizeTooltipDurationGrammar(it)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipeContextCard(
    context: ItemRecipeContext,
    itemId: Int,
    itemName: String,
    hasFarmSource: Boolean = false,
    onCloseSheet: () -> Unit
) {
    val sub = listOfNotNull(
        context.verdictLabel?.takeIf { it.isNotBlank() },
        context.coverageLabel?.takeIf { it.isNotBlank() }
    ).joinToString(" · ").ifBlank { "Crafting & reagent breakdown" }

    LedgerFactCard(
        title = context.heading,
        subtitle = sub,
        modifier = Modifier.testTag("item_sheet_recipe_context")
    ) {
        if (context.verdictLabel == "Needs AH quote") {
            MakeGoldEngine.formatMissingQuoteHint(context.recipes)?.let { missingHint ->
                Text(
                    text = missingHint,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("material_missing_quote_detail")
                )
            }
        }
        if (context.recipes.isEmpty() && context.unpricedRows.isEmpty()) {
            Text(
                text = "No matching recipe found for $itemName in the selected professions.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        context.recipes.take(4).forEachIndexed { idx, recipe ->
            if (idx > 0) HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.55f))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val recipeOutputBase = remember(recipe.spec.finishedItemId, recipe.spec.name) {
                        HearthItemCatalogIndex.resolveBaseItemFacts(
                            itemId = recipe.spec.finishedItemId,
                            fallbackName = recipe.spec.name,
                            fallbackCategory = "Consumable"
                        )
                    }
                    HearthItemIcon(
                        slot = recipeOutputBase.slot,
                        rarity = recipeOutputBase.rarity,
                        itemName = recipe.spec.name,
                        category = recipeOutputBase.categoryLabel,
                        size = 28.dp,
                        itemId = recipe.spec.finishedItemId.takeIf { it > 0 }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = recipe.spec.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (recipe.shouldShowUnlearnedBadge) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.maruColors.volatilityAmberContainer.copy(alpha = 0.85f),
                                    border = BorderStroke(
                                        0.75.dp,
                                        MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.5f)
                                    ),
                                    modifier = Modifier.testTag("item_sheet_unlearned_badge_${recipe.spec.finishedItemId}")
                                ) {
                                    Text(
                                        text = "Unlearned",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.maruColors.volatilityAmber,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                        Text(
                            text = "${recipe.spec.profession} ${recipe.spec.requiredSkill ?: "?"} · ${
                                recipe.outputPerBatch?.let { "Yields ${it}x/batch" } ?: "Yield unconfirmed"
                            }",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    RecipeLearningLink(recipe.spec.name)
                }

                resolveCraftRecipeEffectText(recipe)?.let { effect ->
                    Text(
                        text = effect,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.dealGreen,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("item_sheet_recipe_effect_${recipe.spec.finishedItemId}")
                    )
                }

                val profitText = when {
                    recipe.markedGain != null -> {
                        val sign = if (recipe.markedGain > 0L) "+" else ""
                        "Craft vs selling marked inputs: $sign${formatGoldCompact(recipe.markedGain)} per craft"
                    }
                    recipe.estimatedEconomicMarginCopper != null -> {
                        val sign = if (recipe.estimatedEconomicMarginCopper > 0L) "+" else ""
                        "Profit per craft: $sign${formatGoldCompact(recipe.estimatedEconomicMarginCopper)} · margin ${"%.1f".format(recipe.marginPercent)}%"
                    }
                    else -> MakeGoldEngine.formatMissingQuoteHint(recipe)
                        ?: recipe.pricingStatusNote
                        ?: "Missing ingredient or output quote."
                }

                Text(
                    text = profitText,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                if (recipe.spec.finishedItemId == itemId) {
                    val selfUse = remember(recipe) { MakeGoldEngine.summarizeSelfUse(recipe) }
                    val selfUseTint = when (selfUse.verdict) {
                        CraftSelfUseVerdict.CRAFT_CHEAPER -> MaterialTheme.maruColors.dealGreen
                        CraftSelfUseVerdict.BUY_AH_CHEAPER -> MaterialTheme.maruColors.volatilityAmber
                        CraftSelfUseVerdict.BREAK_EVEN, CraftSelfUseVerdict.MISSING_QUOTE -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                        border = BorderStroke(0.75.dp, selfUseTint.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = selfUse.headline,
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = maruTabularFontFamily()),
                                fontWeight = FontWeight.SemiBold,
                                color = selfUseTint,
                                modifier = Modifier.testTag("item_sheet_self_use_${recipe.spec.finishedItemId}")
                            )
                            Text(
                                text = selfUse.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            selfUse.cashOutlayLine?.let { outlay ->
                                Text(
                                    text = outlay,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }

                recipe.reagents.forEach { mat ->
                    val marked = mat.ownedQty > 0
                    val isVendor = mat.buySource == "Vendor" || MakeGoldEngine.isVendorSourcedItem(mat.itemId)
                    val unitPrice = if (isVendor) {
                        MakeGoldEngine.vendorPriceFor(mat.itemId) ?: mat.unitBuyoutCopper
                    } else if (marked || mat.isPresenceOnly) {
                        mat.auctionUnit ?: mat.unitBuyoutCopper
                    } else {
                        mat.unitBuyoutCopper
                    }
                    val priceText = unitPrice?.let { "${formatGoldCompact(it)} ea" } ?: "Missing (#${mat.itemId})"
                    val sourceTag = when {
                        isVendor && marked -> "Vendor · ${mat.ownedQty}/${mat.requiredQty} owned"
                        isVendor -> "Vendor (NPC)"
                        marked -> "${mat.ownedQty}/${mat.requiredQty} owned"
                        mat.isPresenceOnly -> "Present · qty unknown"
                        else -> mat.buySource
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .then(
                                if (context.onInspectReagent != null) {
                                    Modifier.clickable { context.onInspectReagent.invoke(mat.itemId) }
                                } else Modifier
                            )
                            .padding(vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        HearthItemIcon(
                            slot = null,
                            rarity = ItemRarity.COMMON,
                            itemName = mat.itemName,
                            category = "Trade Goods",
                            size = 24.dp,
                            itemId = mat.itemId.takeIf { it > 0 }
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                text = "${mat.requiredQty}× ${mat.itemName}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = sourceTag,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isVendor) {
                                    MaterialTheme.maruColors.dealGreen
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        Text(
                            text = priceText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = maruTabularFontFamily()
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = when {
                                unitPrice == null -> MaterialTheme.maruColors.volatilityAmber
                                context.onInspectReagent != null -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            }
                        )
                    }
                }

                val breakdownParts = buildList {
                    recipe.cachedFallbackAgeLabel?.let { ageLabel ->
                        add("Cached AH quote · $ageLabel")
                    } ?: if (recipe.usesCachedFallbackPrice) {
                        add(recipe.priceBasisLabel)
                    } else Unit
                    recipe.cashOutlayNowCopper?.let { add("Purchases per craft · ${formatGoldCompact(it)}") }
                    recipe.ahFeeCopper?.let { add("Auction fee (5%) · ${formatGoldCompact(it)}") }
                    recipe.estimatedNetProceedsCopper?.let { add("Proceeds after fee · ${formatGoldCompact(it)}") }
                    (recipe.markedMarginPercent ?: recipe.marginPercent)?.let {
                        add("Margin · ${"%.1f".format(Locale.US, it)}%")
                    }
                }
                if (breakdownParts.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("item_sheet_recipe_math_${recipe.spec.finishedItemId}"),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        breakdownParts.forEach { line ->
                            Text(
                                text = line,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (context.onToggleKnownRecipe != null && !context.activeCharacterName.isNullOrBlank()) {
                        val isKnown = recipe.isKnownFromScan || recipe.spec.finishedItemId in context.knownRecipeIds
                        if (isKnown) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Known by ${context.activeCharacterName}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.maruColors.dealGreen,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.testTag("known_by_label_${recipe.spec.finishedItemId}")
                                )
                                if (!recipe.isKnownFromScan) TextButton(
                                    onClick = { context.onToggleKnownRecipe.invoke(recipe.spec.finishedItemId, false) },
                                    modifier = Modifier.testTag("undo_known_recipe_btn_${recipe.spec.finishedItemId}")
                                ) {
                                    Text("Undo")
                                }
                            }
                        } else {
                            OutlinedButton(
                                onClick = { context.onToggleKnownRecipe.invoke(recipe.spec.finishedItemId, true) },
                                modifier = Modifier.testTag("know_recipe_btn_${recipe.spec.finishedItemId}")
                            ) {
                                Text("I know this recipe")
                            }
                        }
                    }
                    if (context.onTogglePinCraft != null) {
                        val isPinned = recipe.spec.finishedItemId in context.pinnedRecipeIds
                        OutlinedButton(
                            onClick = { context.onTogglePinCraft.invoke(recipe) },
                            modifier = Modifier.testTag("item_sheet_pin_craft_${recipe.spec.finishedItemId}")
                        ) {
                            Icon(
                                imageVector = if (isPinned) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isPinned) "Watching" else "Watch",
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    if (context.onOpenCraft != null) {
                        TextButton(
                            onClick = {
                                onCloseSheet()
                                context.onOpenCraft.invoke(recipe)
                            },
                            modifier = Modifier.testTag("item_sheet_open_craft_${recipe.spec.finishedItemId}")
                        ) {
                            Text("Open in Craft")
                        }
                    }
                }
            }
        }

        if (context.unpricedRows.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.55f))
            Text(
                text = "Additional recipe book entries (${context.unpricedRows.size})",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            context.unpricedRows.take(5).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = row.getOrElse(1) { "" },
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = row.lastOrNull().orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.mutedText
                        )
                    }
                    RecipeLearningLink(row.getOrElse(1) { "" })
                }
            }
        }

        val isCraftedOutputSheet = context.recipes.any { it.spec.finishedItemId == itemId }
        if (context.onFindFarm != null && (!isCraftedOutputSheet || hasFarmSource)) {
            TextButton(
                onClick = {
                    onCloseSheet()
                    context.onFindFarm.invoke(itemName)
                },
                modifier = Modifier.testTag("item_sheet_find_farm_button")
            ) {
                Text("Find a farm")
            }
        }
    }
}

@Composable
private fun FarmContextCard(context: ItemFarmContext) {
    val opp = context.opportunity
    val obs = opp.dropObservation
    LedgerFactCard(
        title = "Farming source",
        subtitle = "${obs.sourceName} (${opp.spec.sourceKind.label}) · ${obs.zone}",
        modifier = Modifier.testTag("item_sheet_farm_context")
    ) {
        Text(
            text = "Drop chance: ${MakeGoldEngine.formatDropChanceSummary(obs)}",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = when (obs.basis) {
                DropRateBasis.FOREVER_OBSERVED -> MaterialTheme.maruColors.dealGreen
                DropRateBasis.CLASSIC_ERA_FALLBACK -> MaterialTheme.maruColors.volatilityAmber
                DropRateBasis.FOREVER_UNKNOWN -> MaterialTheme.colorScheme.onSurface
            }
        )
        Text(
            text = "Sales demand: ${opp.demand.evidenceSummary}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "Requirements: ${opp.readinessReason}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        opp.crossProfessionNote?.takeIf { it.isNotBlank() }?.let { note ->
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (context.onOpenDropTable != null) {
                OutlinedButton(
                    onClick = context.onOpenDropTable,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("item_sheet_view_drop_table")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Drop table")
                }
            }
            if (context.onTogglePinFarm != null) {
                Button(
                    onClick = context.onTogglePinFarm,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("item_sheet_pin_farm")
                ) {
                    Icon(
                        imageVector = if (context.isPinned) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (context.isPinned) "Watching" else "Watch",
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun StatsSourceNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("item_sheet_stats_source_note")
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SwapComparisonSheetBody(
    comparison: ItemSwapComparison,
    slotHistory: GearSlotHistorySectionData? = null,
    referenceNowMs: Long = System.currentTimeMillis(),
    onBackToItem: () -> Unit,
    onClose: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("item_sheet_compare_view"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(
                onClick = onBackToItem,
                modifier = Modifier.testTag("item_sheet_back_to_item")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to item details",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Item facts")
            }
            Text(
                text = if (comparison.sketchMemoryHeader != null) "Memory detail" else "Swap comparison",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            IconButton(
                onClick = onClose,
                modifier = Modifier.testTag("item_sheet_close_button")
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = "Close comparison"
                )
            }
        }

        comparison.sketchMemoryHeader?.let { header ->
            SketchbookMemoryDetailCard(
                header = header,
                slotHistory = slotHistory
            )
        }

        // Verdict header card
        val assessment = comparison.assessment
        val verdictAccentColor = when (assessment?.verdict) {
            GearComparisonVerdict.UPGRADE -> MaterialTheme.maruColors.dealGreen
            GearComparisonVerdict.SMALL_GAIN -> MaterialTheme.maruColors.volatilityAmber
            GearComparisonVerdict.SIDEGRADE -> MaterialTheme.maruColors.arcaneBlue
            GearComparisonVerdict.DOWNGRADE -> MaterialTheme.maruColors.alertRed
            GearComparisonVerdict.CANT_TELL -> MaterialTheme.maruColors.volatilityAmber
            null -> MaterialTheme.colorScheme.primary
        }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            border = BorderStroke(1.dp, verdictAccentColor.copy(alpha = 0.45f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = comparison.profileLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )
                    if (assessment != null) {
                        val reliabilityColor = when (assessment.reliability) {
                            GearComparisonReliability.HIGH -> MaterialTheme.maruColors.mutedText
                            GearComparisonReliability.MODERATE -> MaterialTheme.maruColors.volatilityAmber
                            GearComparisonReliability.LOW -> MaterialTheme.maruColors.alertRed
                        }
                        Text(
                            text = assessment.reliability.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (assessment.reliability == GearComparisonReliability.HIGH) FontWeight.Normal else FontWeight.SemiBold,
                            color = reliabilityColor,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.testTag("compare_reliability_label")
                        )
                    }
                }
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (assessment != null) {
                        HearthMetaPill(
                            text = assessment.verdict.label,
                            tint = verdictAccentColor,
                            modifier = Modifier
                                .align(Alignment.CenterVertically)
                                .testTag("compare_verdict_badge")
                        )
                    }
                    val isEmptySlotReplacement = assessment?.isEmptySlot ?: (
                        comparison.replacedName.contains("empty", ignoreCase = true) ||
                            (comparison.replacedRarity == null && (comparison.equippedScore == null || comparison.equippedScore <= 0.0))
                        )
                    val showRelativePercent = !isEmptySlotReplacement &&
                        comparison.equippedScore != null &&
                        comparison.equippedScore > 0.0 &&
                        comparison.gainPercent != null
                    val pctText = if (showRelativePercent) {
                        GearScore.formatGainPercentBadge(comparison.gainPercent!!)
                    } else {
                        null
                    }
                    val deltaText = comparison.deltaPoints?.let { "%+.2f pts".format(Locale.US, it) } ?: "Score unavailable"
                    val headlineText = when {
                        pctText != null && comparison.deltaPoints != null -> "$deltaText ($pctText)"
                        isEmptySlotReplacement && comparison.deltaPoints != null -> "$deltaText · Empty slot"
                        else -> deltaText
                    }
                    Text(
                        text = headlineText,
                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = maruTabularFontFamily()),
                        fontWeight = FontWeight.Bold,
                        color = when {
                            comparison.deltaPoints == null -> MaterialTheme.maruColors.mutedText
                            assessment?.verdict == GearComparisonVerdict.SMALL_GAIN ||
                                assessment?.verdict == GearComparisonVerdict.SIDEGRADE -> MaterialTheme.colorScheme.onSurface
                            comparison.deltaPoints > 0.05 -> MaterialTheme.maruColors.dealGreen
                            comparison.deltaPoints < -0.05 -> MaterialTheme.maruColors.alertRed
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("compare_score_headline")
                    )
                    comparison.gainPerGold?.let { gpg ->
                        val label = if (gpg < 0.01) "<0.01 pts/g" else "${"%.2f".format(Locale.US, gpg)} pts/g"
                        HearthMetaPill(
                            text = label,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.align(Alignment.CenterVertically)
                        )
                    }
                }
                if (comparison.equippedScore != null && comparison.candidateScore != null) {
                    Text(
                        text = "Equipped ${"%.1f".format(Locale.US, comparison.equippedScore)} pts → Candidate ${"%.1f".format(Locale.US, comparison.candidateScore)} pts",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = maruTabularFontFamily()),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("compare_score_breakdown")
                    )
                }
                val explanationText = comparison.mainReason?.takeIf { it.isNotBlank() } ?: assessment?.explanation
                if (!explanationText.isNullOrBlank()) {
                    Text(
                        text = explanationText,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("compare_main_reason")
                    )
                }
                assessment?.pairedSlotNote?.takeIf { it.isNotBlank() }?.let { pairedNote ->
                    Text(
                        text = pairedNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("compare_paired_slot_note")
                    )
                }
                comparison.candidateStatsSourceNote?.let { StatsSourceNote(it) }
                if (assessment != null && assessment.caveats.isNotEmpty()) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("compare_caveats")
                    ) {
                        assessment.caveats.forEach { caveat ->
                            Text(
                                text = "• $caveat",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.maruColors.volatilityAmber
                            )
                        }
                    }
                }
                if (comparison.priceCopper != null && comparison.priceCopper > 0L) {
                    val quoteLine = buildList {
                        add(formatGoldCompact(comparison.priceCopper))
                        add(comparison.marketPoolLabel)
                        comparison.quoteAgeLabel?.takeIf { it.isNotBlank() }?.let { add(it) }
                    }.joinToString(" · ")
                    Text(
                        text = quoteLine,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                comparison.marketComparison?.let { marketCmp ->
                    GearMarketComparisonBreakdown(
                        comparison = marketCmp,
                        referenceNowMs = referenceNowMs,
                        modifier = Modifier.testTag("compare_market_comparison")
                    )
                }
            }
        }

        // 1. Stat trade-offs (prioritized by active specialization, separating missing data from zero)
        LedgerFactCard(
            title = if (assessment != null) "Stat trade-offs" else "Raw stat changes",
            subtitle = if (assessment != null) {
                "Relevant stats for your specialization first (pure item values)"
            } else {
                "Pure item stat deltas (without point weights)"
            },
            modifier = Modifier.testTag("compare_raw_stat_deltas")
        ) {
            if (assessment != null) {
                val relevantRows = assessment.tradeOffRows.filter { it.relevance != GearStatRelevance.UNWEIGHTED }
                val unweightedRows = assessment.tradeOffRows.filter { it.relevance == GearStatRelevance.UNWEIGHTED }
                if (relevantRows.isEmpty() && unweightedRows.isEmpty()) {
                    Text(
                        text = "No stat differences between these items.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    relevantRows.forEach { row ->
                        StatTradeOffRowItem(row = row, muted = false)
                    }
                    if (unweightedRows.isNotEmpty()) {
                        if (relevantRows.isNotEmpty()) {
                            HorizontalDivider(
                                color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.45f),
                                modifier = Modifier.padding(vertical = 2.dp)
                            )
                        }
                        Text(
                            text = "Other item stats (unweighted for this spec)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.mutedText
                        )
                        unweightedRows.forEach { row ->
                            StatTradeOffRowItem(row = row, muted = true)
                        }
                    }
                }
            } else if (comparison.rawStatDeltas.isEmpty()) {
                Text(
                    text = "No fixed stat delta between these items.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                comparison.rawStatDeltas.forEach { rawLine ->
                    val trimmed = rawLine.trimStart()
                    val deltaColor = when {
                        trimmed.startsWith("+") -> MaterialTheme.maruColors.dealGreen
                        trimmed.startsWith("-") -> MaterialTheme.maruColors.alertRed
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    Text(
                        text = rawLine,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (trimmed.startsWith("+") || trimmed.startsWith("-")) FontWeight.Medium else FontWeight.Normal,
                        color = deltaColor
                    )
                }
            }
        }

        // 2. Weighted point contributions (separate from raw stat numbers; omits zero-value rows)
        val nonZeroWeighted = comparison.weightedContributions.filter { abs(it.second) >= 0.05 }
        LedgerFactCard(
            title = "Weighted point contributions",
            subtitle = comparison.scoringAssumptions ?: "Relative fixed-stat points (not combat DPS/HPS)",
            modifier = Modifier.testTag("compare_weighted_contributions")
        ) {
            if (assessment != null && !assessment.canTrustScore) {
                Text(
                    text = "Weighted score breakdown unavailable until missing item information is known.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (nonZeroWeighted.isNotEmpty()) {
                nonZeroWeighted.forEach { (statName, pts) ->
                    val sign = if (pts >= 0.0) "+" else ""
                    Text(
                        text = "$sign${String.format(Locale.US, "%.1f", pts)} pts · $statName",
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            pts > 0.05 -> MaterialTheme.maruColors.dealGreen
                            pts < -0.05 -> MaterialTheme.maruColors.alertRed
                            else -> MaterialTheme.colorScheme.onSurface
                        }
                    )
                }
                comparison.deltaPoints?.let { total ->
                    Text(
                        text = "Net total · ${"%+.2f".format(Locale.US, total)} pts",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            } else if (comparison.scoreNotes.isNotEmpty()) {
                comparison.scoreNotes.forEach { note ->
                    Text(
                        text = "• $note",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            } else {
                Text(
                    text = "No weighted stat difference under this profile.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Exact swap: Candidate vs Replaced
        LedgerFactCard(
            title = "Equipping (${comparison.slot.label})",
            subtitle = buildList {
                if (comparison.candidateItemLevel > 0) add("ilvl ${comparison.candidateItemLevel}")
                comparison.candidateWeaponSpeedSec?.takeIf { it > 0.0 }?.let { spd ->
                    add("${String.format(Locale.US, "%.2f", spd)} spd")
                }
            }.joinToString(" · ").takeIf { it.isNotBlank() }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HearthItemIcon(
                    slot = comparison.slot,
                    rarity = comparison.candidateRarity,
                    itemName = comparison.candidateName,
                    size = 36.dp,
                    itemId = comparison.candidateItemId?.takeIf { it > 0 },
                    iconName = comparison.candidateIconName
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = comparison.candidateName,
                        style = MaterialTheme.typography.titleSmall,
                        color = itemRarityColor(comparison.candidateRarity),
                        fontWeight = FontWeight.SemiBold
                    )
                    val lines = formatItemStatLines(comparison.candidateStats, comparison.slot)
                    if (lines.isNotEmpty()) {
                        Text(
                            text = lines.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (comparison.candidateEffectLines.isEmpty()) {
                        Text(
                            text = "No fixed stats recorded.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.mutedText
                        )
                    }
                    comparison.candidateEffectLines.take(2).forEach { effectLine ->
                        Text(
                            text = normalizeTooltipDurationGrammar(effectLine),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.dealGreen
                        )
                    }
                }
            }
        }

        LedgerFactCard(
            title = "Replacing (${comparison.slot.label})",
            subtitle = buildList {
                comparison.replacedItemLevel?.takeIf { it > 0 }?.let { add("ilvl $it") }
                comparison.replacedWeaponSpeedSec?.takeIf { it > 0.0 }?.let { spd ->
                    add("${String.format(Locale.US, "%.2f", spd)} spd")
                }
            }.joinToString(" · ").takeIf { it.isNotBlank() }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (comparison.replacedItemId != null || comparison.replacedRarity != null) {
                    HearthItemIcon(
                        slot = comparison.slot,
                        rarity = comparison.replacedRarity ?: ItemRarity.COMMON,
                        itemName = comparison.replacedName,
                        size = 36.dp,
                        itemId = comparison.replacedItemId?.takeIf { it > 0 },
                        iconName = comparison.replacedIconName
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = comparison.replacedName,
                        style = MaterialTheme.typography.titleSmall,
                        color = comparison.replacedRarity?.let { itemRarityColor(it) }
                            ?: MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold
                    )
                    comparison.replacedStats?.let { stats ->
                        val lines = formatItemStatLines(stats, comparison.slot)
                        if (lines.isNotEmpty()) {
                            Text(
                                text = lines.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (comparison.replacedEffectLines.isEmpty() && assessment?.isEmptySlot != true) {
                            Text(
                                text = "Stats unavailable offline.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.maruColors.mutedText
                            )
                        }
                    }
                    comparison.replacedEnchantName?.takeIf { it.isNotBlank() }?.let { enchant ->
                        Text(
                            text = "Enchant: $enchant",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.maruColors.arcaneBlue,
                            modifier = Modifier.testTag("compare_replaced_enchant")
                        )
                    }
                    comparison.replacedEffectLines.take(2).forEach { effectLine ->
                        Text(
                            text = normalizeTooltipDurationGrammar(effectLine),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.maruColors.dealGreen
                        )
                    }
                }
            }
            if (!comparison.removedOffhandName.isNullOrBlank()) {
                HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.45f))
                Text(
                    text = "Also unequipping Off Hand: ${comparison.removedOffhandName}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.maruColors.volatilityAmber
                )
                comparison.displacedOffhandStats?.let { ohStats ->
                    val ohLines = formatItemStatLines(ohStats, GearSlot.OFF_HAND)
                    if (ohLines.isNotEmpty()) {
                        Text(
                            text = ohLines.joinToString(" · "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                comparison.displacedOffhandEnchantName?.takeIf { it.isNotBlank() }?.let { ohEnchant ->
                    Text(
                        text = "Off-hand enchant: $ohEnchant",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.arcaneBlue
                    )
                }
                comparison.displacedOffhandEffectLines.take(1).forEach { effectLine ->
                    Text(
                        text = normalizeTooltipDurationGrammar(effectLine),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.maruColors.dealGreen
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onClose,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Text("Close")
        }
    }
}

@Composable
private fun StatTradeOffRowItem(
    row: GearStatTradeOffRow,
    muted: Boolean
) {
    val valueColor = when {
        row.isMissingData -> MaterialTheme.maruColors.volatilityAmber
        muted -> MaterialTheme.colorScheme.onSurfaceVariant
        row.isGain -> MaterialTheme.maruColors.dealGreen
        row.isLoss -> MaterialTheme.maruColors.alertRed
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            Text(
                text = row.statName,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (!muted && (row.isGain || row.isLoss || row.isMissingData)) FontWeight.Medium else FontWeight.Normal,
                color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
            )
            val detail = row.detailNote?.takeIf { it.isNotBlank() }
            if (!muted && detail != null) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.maruColors.mutedText
                )
            }
        }
        Text(
            text = row.rawDeltaText,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = maruTabularFontFamily()),
            fontWeight = if (!muted) FontWeight.SemiBold else FontWeight.Normal,
            color = valueColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun LedgerFactCard(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    content: @Composable () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, MaterialTheme.maruColors.cardBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.maruColors.mutedText
                )
            }
            HorizontalDivider(color = MaterialTheme.maruColors.cardBorder.copy(alpha = 0.65f))
            content()
        }
    }
}

fun formatItemStatLines(stats: CharacterStats, slot: GearSlot? = null): List<String> = buildList {
    if (stats.weaponDps > 0.05) {
        val label = if (slot == GearSlot.RANGED) "Wand / Ranged DPS" else "Weapon DPS"
        add("${"%.1f".format(Locale.US, stats.weaponDps)} $label")
    }
    fun addIntStat(value: Double, label: String) {
        if (abs(value) >= 0.05) {
            val formatted = if (abs(value - value.toInt()) < 0.05) "%+d".format(value.toInt()) else "%+.1f".format(Locale.US, value)
            add("$formatted $label")
        }
    }
    addIntStat(stats.strength, "Strength")
    addIntStat(stats.agility, "Agility")
    addIntStat(stats.stamina, "Stamina")
    addIntStat(stats.intellect, "Intellect")
    addIntStat(stats.spirit, "Spirit")
    addIntStat(stats.attackPower, "Attack Power")
    addIntStat(stats.spellPower, "Spell Power")
    addIntStat(stats.healingPower, "Healing Power")
    if (abs(stats.hitPct) >= 0.05) add("${"%+.1f".format(Locale.US, stats.hitPct)}% Hit")
    if (abs(stats.critPct) >= 0.05) add("${"%+.1f".format(Locale.US, stats.critPct)}% Crit")
    if (abs(stats.hastePct) >= 0.05) add("${"%+.1f".format(Locale.US, stats.hastePct)}% Haste")
    addIntStat(stats.mp5, "MP5")
    if (stats.armor >= 1.0) add("${stats.armor.toInt()} Armor")
    addIntStat(stats.defense, "Defense")
    if (abs(stats.dodgePct) >= 0.05) add("${"%+.1f".format(Locale.US, stats.dodgePct)}% Dodge")
    if (abs(stats.parryPct) >= 0.05) add("${"%+.1f".format(Locale.US, stats.parryPct)}% Parry")
    if (abs(stats.blockPct) >= 0.05) add("${"%+.1f".format(Locale.US, stats.blockPct)}% Block")
    addIntStat(stats.blockValue, "Block Value")
}

/**
 * Builds [MaruItemSheetData] for an AH Gear upgrade candidate (used identically by Campfire
 * "Find me something" and Gear "AH upgrades").
 */
internal fun buildUpgradeOfferSheetData(
    offer: UpgradeCandidateResult,
    character: ForeverCharacter?,
    marketPoolLabel: String,
    observedAtEpochMs: Long?,
    profileLabel: String,
    marketItem: MarketItemSnapshot? = null,
    isOfflineOrCached: Boolean = false,
    scorer: GearScore? = null,
    currentHit: Double? = null,
    priceHistory: ItemPriceHistoryRecord? = null,
    showPriceHistory: Boolean = priceHistory != null,
    nowMs: Long = System.currentTimeMillis(),
    marketComparison: com.example.domain.GearMarketPriceComparison? = null,
    playIntent: CharacterPlayIntent = CharacterPlayIntent.AUTO,
    marketSourceId: MarketPriceSourceId = MarketPriceSourceId.UMBRAL
): MaruItemSheetData {
    val item = offer.item
    val isAhOffer = item.acquireType == com.example.domain.ItemAcquireType.AH_BOE ||
        (offer.ahPriceCopper != null && offer.ahPriceCopper > 0L)
    val dropMeta = if (!isAhOffer) com.example.domain.GearUpgradeBrowser.resolveDropMeta(item) else null
    val resolvedSource = dropMeta?.summaryBadge() ?: item.sourceLocation.ifBlank { "Auction House" }
    val resolvedOfferName = ItemDisplayResolver.displayOfferName(
        offer = offer,
        marketItems = marketItem?.let { mapOf(item.itemId to it) } ?: emptyMap()
    )
    val itemDetails = ItemDisplayResolver.upgradeDbItemDetails(item.itemId)
    val base = HearthItemCatalogIndex.resolveBaseItemFacts(
        itemId = item.itemId,
        fallbackName = resolvedOfferName,
        fallbackSlot = item.slot,
        fallbackRarity = item.rarity,
        fallbackItemLevel = item.itemLevel,
        fallbackRequiredLevel = item.requiredLevel,
        fallbackSource = resolvedSource,
        fallbackStats = item.stats,
        marketItem = marketItem,
        databaseStats = scorer?.let { itemDetails?.scoringStatsFor(it.attackStyle) },
        comparedSlot = item.slot
    ).copy(statsSourceNote = CLASSIC_STATS_NOTE.takeIf { itemDetails?.isClassicEstimate == true })
    val equippedBySlot = character?.equippedItems?.associateBy { it.slot }
    val equipped = equippedBySlot?.get(item.slot)
    val quoteTs = observedAtEpochMs?.takeIf { it > 0L } ?: marketItem?.observedAtEpochMs
    val quoteAge = if (quoteTs != null && quoteTs > 0L) {
        if (isOfflineOrCached) "Cached · ${formatRelativeAge(quoteTs, nowMs)}" else formatRelativeAge(quoteTs, nowMs)
    } else {
        "Quote age unknown"
    }
    val weaponSpeedNote = if (item.weaponSpeedSec != null && item.weaponSpeedSec > 0.0 && item.stats.weaponDps > 0.05) {
        "Weapon speed ${String.format(Locale.US, "%.2f", item.weaponSpeedSec)} sec · ${String.format(Locale.US, "%.1f", item.stats.weaponDps)} DPS"
    } else {
        null
    }
    val eval = com.example.domain.GearUpgradeBrowser.evaluateOffer(
        offer = offer,
        scorer = scorer,
        equipped = equipped,
        currentHit = currentHit,
        candidateStatsOverride = base.stats,
        equippedBySlot = equippedBySlot
    )
    val assessment = com.example.domain.GearUpgradeBrowser.assessOffer(
        offer = offer,
        scorer = scorer,
        equipped = equipped,
        currentHit = currentHit,
        equippedBySlot = equippedBySlot,
        character = character,
        playIntent = playIntent,
        candidateStatsOverride = base.stats,
        candidateEffectLines = base.effectLines,
        candidateWeaponSpeedOverride = base.weaponSpeedSec,
        precomputedEval = eval
    )
    val estimatedSuffixNote = if (offer.isEstimatedSuffixStats && !offer.longevityLabel.contains("Estimated", ignoreCase = true)) {
        "Estimated suffix stats · ${if (offer.isStaleListing) "saved" else "live"} AH price"
    } else {
        null
    }
    val notes = (offer.longevityLabel
        .lineSequence()
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .toList() + listOfNotNull(estimatedSuffixNote, weaponSpeedNote)).distinct()
    val removedOffhand = eval.removedOffhandName
        ?: notes
            .firstOrNull { it.startsWith("Also removes ", ignoreCase = true) }
            ?.removePrefix("Also removes ")
            ?.trim()
    val replacedName = equipped?.let { ItemDisplayResolver.displayName(it) }
        ?: ItemDisplayResolver.displayName(0, offer.currentItemName)
    val recoveredReplacedStats = eval.resolvedEquipped?.stats ?: equipped?.stats
    val oldStats = eval.combinedReplacedStats ?: (recoveredReplacedStats ?: CharacterStats())
    val rawStatDeltas = computeRawStatDeltaLines(oldStats, base.stats, item.slot)
    val resolvedDelta = if (assessment.canTrustScore) eval.deltaPoints else null
    val resolvedEquippedScore = if (assessment.canTrustScore) eval.equippedScore else null
    val resolvedCandidateScore = if (assessment.canTrustScore) eval.candidateScore else null
    val resolvedGainPercent = if (assessment.canTrustScore) eval.gainPercent else null
    val resolvedGainPerGold = if (!assessment.canTrustScore || offer.isRandomSuffixRollEstimate) {
        null
    } else {
        eval.ptsPerGold
    }
    val resolvedProfileLabel = scorer?.profile?.displayName ?: profileLabel.ifBlank { "Character gear profile" }
    val assumptions = character?.let { scorer?.talentDisclosure(it) } ?: scorer?.profile?.assumptionsNote
    val mainReason = assessment.explanation
    val includeMarketQuote = isAhOffer || offer.ahPriceCopper != null || marketItem?.hasObservedQuote == true
    val resolvedQuoteSourceId = marketItem?.sourceId ?: marketSourceId
    val resolvedMarketComparison = marketComparison ?: if (includeMarketQuote && character != null && priceHistory != null) {
        com.example.domain.GearMarketComparison.evaluateForOffer(
            offer = offer,
            region = character.region,
            ruleset = character.ruleset,
            faction = character.faction,
            marketItem = marketItem,
            history = priceHistory,
            currentObservedAtMs = quoteTs,
            nowMs = nowMs,
            sourceId = resolvedQuoteSourceId
        )
    } else {
        null
    }

    return MaruItemSheetData(
        baseItem = base,
        equippedInstance = EquippedInstanceFacts(
            slot = item.slot,
            equippedItem = equipped,
            isViewingEquippedItem = false
        ),
        marketQuote = if (includeMarketQuote) {
            ItemMarketQuoteFacts(
                historyCoverage = com.example.domain.priceHistoryCoverage(item.itemId, resolvedQuoteSourceId),
                minBuyoutCopper = offer.ahPriceCopper ?: marketItem?.minBuyoutCopper,
                marketPoolLabel = marketPoolLabel,
                observedAtEpochMs = quoteTs,
                quoteAgeLabel = quoteAge,
                quantity = offer.listedQuantity ?: marketItem?.quantity,
                isOfflineOrCached = isOfflineOrCached || marketItem?.isStale == true,
                sourceLabel = marketItem?.sourceLabel?.takeIf { it.isNotBlank() } ?: resolvedQuoteSourceId.displayName,
                marketAvg7dCopper = marketItem?.marketAvg7dCopper,
                hasActiveDealOrSpike = hasActiveDealOrSpike(marketItem),
                marketComparison = resolvedMarketComparison,
                sourceId = resolvedQuoteSourceId
            )
        } else null,
        swapComparison = ItemSwapComparison(
            slot = item.slot,
            candidateName = base.name,
            candidateRarity = base.rarity,
            candidateItemLevel = base.itemLevel,
            candidateStats = base.stats,
            replacedName = replacedName,
            replacedRarity = equipped?.rarity,
            replacedItemLevel = equipped?.itemLevel,
            replacedStats = recoveredReplacedStats,
            removedOffhandName = removedOffhand,
            candidateItemId = item.itemId.takeIf { it > 0 },
            replacedItemId = equipped?.itemId?.takeIf { it > 0 },
            replacedIconName = equipped?.iconName,
            profileLabel = resolvedProfileLabel,
            deltaPoints = resolvedDelta,
            gainPercent = resolvedGainPercent,
            equippedScore = resolvedEquippedScore,
            candidateScore = resolvedCandidateScore,
            gainPerGold = resolvedGainPerGold,
            priceCopper = offer.ahPriceCopper,
            marketPoolLabel = marketPoolLabel,
            quoteAgeLabel = if (includeMarketQuote) quoteAge else dropMeta?.summaryBadge(),
            scoreNotes = notes,
            rawStatDeltas = rawStatDeltas,
            weightedContributions = assessment.filteredWeightedContributions,
            mainReason = mainReason,
            scoringAssumptions = assumptions,
            marketComparison = resolvedMarketComparison,
            assessment = assessment,
            replacedEnchantName = equipped?.enchantName?.takeIf { it.isNotBlank() },
            replacedWeaponSpeedSec = eval.resolvedEquipped?.weaponSpeedSec?.takeIf { it > 0.0 },
            candidateWeaponSpeedSec = eval.candidateWeaponSpeedSec.takeIf { it > 0.0 }
                ?: base.weaponSpeedSec?.takeIf { it > 0.0 },
            replacedEffectLines = eval.resolvedEquipped?.effectLines.orEmpty(),
            candidateEffectLines = base.effectLines,
            displacedOffhandStats = eval.resolvedOffHand?.stats?.takeIf { it != CharacterStats() },
            displacedOffhandEnchantName = eval.resolvedOffHand?.equipped?.enchantName?.takeIf { it.isNotBlank() },
            displacedOffhandEffectLines = eval.resolvedOffHand?.effectLines.orEmpty(),
            candidateStatsSourceNote = base.statsSourceNote
        ),
        priceHistory = priceHistory,
        referenceNowMs = nowMs,
        showPriceHistory = showPriceHistory
    )
}

/**
 * Builds [MaruItemSheetData] for an equipped item (used by Armory gear sheet and Campfire
 * "What did I accomplish?" gear milestones).
 */
fun buildEquippedItemSheetData(
    equipped: EquippedSlotItem,
    replacedItem: EquippedSlotItem? = null,
    marketPoolLabel: String,
    marketItem: MarketItemSnapshot? = null,
    profileLabel: String = "",
    deltaPoints: Double? = null,
    scoreNotes: List<String> = emptyList(),
    recipeContext: ItemRecipeContext? = null,
    farmContext: ItemFarmContext? = null,
    priceHistory: ItemPriceHistoryRecord? = null,
    showPriceHistory: Boolean = priceHistory != null,
    nowMs: Long = System.currentTimeMillis(),
    slotHistory: GearSlotHistorySectionData? = null,
    marketSourceId: MarketPriceSourceId = MarketPriceSourceId.UMBRAL
): MaruItemSheetData {
    val base = HearthItemCatalogIndex.resolveBaseItemFacts(
        itemId = equipped.itemId,
        fallbackName = equipped.name,
        fallbackSlot = equipped.slot,
        fallbackRarity = equipped.rarity,
        fallbackItemLevel = equipped.itemLevel,
        fallbackSource = "Equipped character gear",
        fallbackStats = equipped.stats,
        marketItem = marketItem,
        comparedSlot = equipped.slot
    )
    val quoteTs = marketItem?.observedAtEpochMs
    val quoteAge = if (quoteTs != null && quoteTs > 0L) formatRelativeAge(quoteTs, nowMs) else "No saved quote"
    val resolvedQuoteSourceId = marketItem?.sourceId ?: marketSourceId
    return MaruItemSheetData(
        baseItem = base,
        equippedInstance = EquippedInstanceFacts(
            slot = equipped.slot,
            equippedItem = equipped,
            isViewingEquippedItem = true
        ),
        marketQuote = ItemMarketQuoteFacts(
            historyCoverage = com.example.domain.priceHistoryCoverage(equipped.itemId, resolvedQuoteSourceId),
            minBuyoutCopper = marketItem?.takeIf { it.hasObservedQuote }?.minBuyoutCopper,
            marketPoolLabel = marketPoolLabel,
            observedAtEpochMs = quoteTs,
            quoteAgeLabel = quoteAge,
            quantity = marketItem?.quantity,
            isOfflineOrCached = marketItem?.isStale == true,
            sourceLabel = marketItem?.sourceLabel?.takeIf { it.isNotBlank() } ?: resolvedQuoteSourceId.displayName,
            marketAvg7dCopper = marketItem?.takeIf { it.hasObservedQuote }?.marketAvg7dCopper,
            bidCopper = marketItem?.bidCopper,
            hasObservedBuyout = marketItem?.hasObservedQuote == true,
            hasActiveDealOrSpike = hasActiveDealOrSpike(marketItem),
            sourceId = resolvedQuoteSourceId
        ),
        swapComparison = if (replacedItem != null || scoreNotes.isNotEmpty() || deltaPoints != null) {
            ItemSwapComparison(
                slot = equipped.slot,
                candidateName = base.name,
                candidateRarity = base.rarity,
                candidateItemLevel = base.itemLevel,
                candidateStats = base.stats,
                replacedName = replacedItem?.let { ItemDisplayResolver.displayName(it) } ?: "Previously unrecorded",
                replacedRarity = replacedItem?.rarity,
                replacedItemLevel = replacedItem?.itemLevel,
                replacedStats = replacedItem?.stats,
                candidateItemId = equipped.itemId.takeIf { it > 0 },
                candidateIconName = equipped.iconName,
                replacedItemId = replacedItem?.itemId?.takeIf { it > 0 },
                replacedIconName = replacedItem?.iconName,
                profileLabel = profileLabel.ifBlank { "Relative gear score" },
                deltaPoints = deltaPoints,
                gainPerGold = null,
                priceCopper = null,
                marketPoolLabel = marketPoolLabel,
                quoteAgeLabel = null,
                scoreNotes = scoreNotes
            )
        } else null,
        recipeContext = recipeContext,
        farmContext = farmContext,
        priceHistory = priceHistory,
        referenceNowMs = nowMs,
        showPriceHistory = showPriceHistory,
        slotHistory = slotHistory
    )
}

/**
 * Unified offline item sheet builder shared across Market, Gold (Farms, Crafting, Materials, Pinned),
 * Quick Price Check, and Armory. Resolves canonical base identity via [HearthItemCatalogIndex] and
 * layers contextual equipped stats, observed price history, crafting recipes, or farm drop facts.
 */
fun buildUnifiedItemSheetData(
    itemId: Int,
    uiState: MaruUiState,
    fallbackName: String = "",
    fallbackCategory: String = "",
    focusCraft: CraftGoldOpportunity? = null,
    focusFarm: FarmGoldOpportunity? = null,
    recipeContextOverride: ItemRecipeContext? = null,
    onToggleWatch: ((Int, String, com.example.domain.WatchSourceKind, String?) -> Unit)? = null,
    onTogglePinCraft: ((CraftGoldOpportunity) -> Unit)? = null,
    onOpenCraft: ((CraftGoldOpportunity) -> Unit)? = null,
    onFindFarm: ((String) -> Unit)? = null,
    onInspectReagent: ((Int) -> Unit)? = null,
    onOpenDropTable: ((FarmGoldOpportunity) -> Unit)? = null,
    onTogglePinFarm: ((FarmGoldOpportunity) -> Unit)? = null,
    onToggleKnownRecipe: ((Int, Boolean) -> Unit)? = null,
    isOffline: Boolean = false,
    priceHistory: ItemPriceHistoryRecord? = null,
    showPriceHistory: Boolean = true,
    nowMs: Long = System.currentTimeMillis()
): MaruItemSheetData {
    val marketItem = uiState.marketItems[itemId]
    val marketPoolLabel = "${uiState.region.code} ${uiState.ruleset.apiName} · ${uiState.faction.label}"
    val activeHero = uiState.activeCharacter
    val wornExact = activeHero?.equippedItems?.firstOrNull { it.itemId == itemId }
    val matchingUpgrade = uiState.ahUpgradeScan?.allRankedOffers?.firstOrNull { it.item.itemId == itemId }
        ?: uiState.ahUpgradeScan?.offers?.firstOrNull { it.item.itemId == itemId }

    val base = HearthItemCatalogIndex.resolveBaseItemFacts(
        itemId = itemId,
        fallbackName = fallbackName.ifBlank {
            wornExact?.name
                ?: focusCraft?.spec?.name
                ?: focusFarm?.spec?.primaryItemName
                ?: ""
        },
        fallbackSlot = wornExact?.slot,
        fallbackRarity = wornExact?.rarity,
        fallbackCategory = fallbackCategory,
        fallbackItemLevel = wornExact?.itemLevel ?: 0,
        fallbackStats = wornExact?.stats ?: CharacterStats(),
        marketItem = marketItem,
        comparedSlot = wornExact?.slot ?: matchingUpgrade?.item?.slot
    )

    val equippedInstance = when {
        wornExact != null -> EquippedInstanceFacts(
            slot = wornExact.slot,
            equippedItem = wornExact,
            isViewingEquippedItem = true
        )
        base.slot != null && activeHero != null -> EquippedInstanceFacts(
            slot = base.slot,
            equippedItem = activeHero.equippedItems.firstOrNull { it.slot == base.slot },
            isViewingEquippedItem = false
        )
        else -> null
    }

    val hasBuyoutQuote = marketItem?.hasObservedQuote == true || matchingUpgrade?.ahPriceCopper != null
    val isBidOnly = marketItem?.isBidOnlyListing == true
    val quoteTs = marketItem?.observedAtEpochMs ?: uiState.marketLastSyncedMs.takeIf { it > 0L }
    val quoteAge = when {
        hasBuyoutQuote && quoteTs != null && quoteTs > 0L -> {
            if (isOffline || marketItem?.isStale == true) "Cached · ${formatRelativeAge(quoteTs, nowMs)}"
            else formatRelativeAge(quoteTs, nowMs)
        }
        isBidOnly && quoteTs != null && quoteTs > 0L -> "Bid only · ${formatRelativeAge(quoteTs, nowMs)}"
        else -> "No saved quote"
    }

    val resolvedUnifiedSourceId = marketItem?.sourceId ?: uiState.marketSourceId
    val marketQuote = ItemMarketQuoteFacts(
        historyCoverage = com.example.domain.priceHistoryCoverage(itemId, resolvedUnifiedSourceId),
        minBuyoutCopper = marketItem?.takeIf { it.hasObservedQuote }?.minBuyoutCopper
            ?: matchingUpgrade?.ahPriceCopper,
        marketPoolLabel = marketPoolLabel,
        observedAtEpochMs = quoteTs,
        quoteAgeLabel = quoteAge,
        quantity = marketItem?.quantity,
        isOfflineOrCached = isOffline || marketItem?.isStale == true,
        sourceLabel = marketItem?.sourceLabel?.takeIf { it.isNotBlank() } ?: resolvedUnifiedSourceId.displayName,
        marketAvg7dCopper = marketItem?.takeIf { it.hasObservedQuote }?.marketAvg7dCopper,
        vendorPriceCopper = MakeGoldEngine.vendorPriceFor(itemId),
        bidCopper = marketItem?.bidCopper,
        hasObservedBuyout = hasBuyoutQuote,
        hasActiveDealOrSpike = hasActiveDealOrSpike(marketItem),
        sourceId = resolvedUnifiedSourceId
    )

    val resolvedFarm = focusFarm
        ?: uiState.farmGoldOpportunities.firstOrNull { it.spec.primaryItemId == itemId }
        ?: MakeGoldEngine.defaultFarmSpecs
            .filter { it.primaryItemId == itemId }
            .takeIf { it.isNotEmpty() }
            ?.let { matchingSpecs ->
                MakeGoldEngine.evaluateFarms(
                    character = activeHero,
                    profile = uiState.activeProfessionProfile,
                    marketMap = uiState.marketItems,
                    region = uiState.region,
                    ruleset = uiState.ruleset,
                    specs = matchingSpecs
                ).firstOrNull()
            }
    val watchedIds = uiState.watchedItemIds + uiState.marketRadarPrefs.pinnedItemIds
    val farmCtx = resolvedFarm?.let { farmOpp ->
        val isWatchedFarm = farmOpp.spec.primaryItemId in watchedIds
        ItemFarmContext(
            opportunity = farmOpp,
            isPinned = isWatchedFarm,
            onOpenDropTable = onOpenDropTable?.let { cb -> { cb(farmOpp) } },
            onTogglePinFarm = onTogglePinFarm?.let { cb -> { cb(farmOpp) } }
        )
    }

    val relatedRecipes = rememberOrComputeRelatedRecipes(itemId, focusCraft, uiState.craftGoldOpportunities)
    val rawRecipeCtx = recipeContextOverride ?: if (relatedRecipes.isNotEmpty()) {
        val isCraftedOutput = relatedRecipes.any { it.spec.finishedItemId == itemId }
        ItemRecipeContext(
            heading = if (isCraftedOutput) "Crafting recipe" else "Used in crafting",
            recipes = relatedRecipes,
            pinnedRecipeIds = watchedIds,
            activeCharacterName = activeHero?.name,
            knownRecipeIds = uiState.activeProfessionProfile?.knownRecipeIds.orEmpty(),
            onToggleKnownRecipe = onToggleKnownRecipe,
            onTogglePinCraft = onTogglePinCraft,
            onOpenCraft = onOpenCraft,
            onFindFarm = onFindFarm?.takeIf { !isCraftedOutput || resolvedFarm != null },
            onInspectReagent = onInspectReagent
        )
    } else null
    val recipeCtx = rawRecipeCtx?.copy(
        recipes = rawRecipeCtx.recipes.map { recipe ->
            val resolvedEffect = resolveCraftRecipeEffectText(recipe)
            if (resolvedEffect != null && resolvedEffect != recipe.effectSummary) {
                recipe.copy(effectSummary = resolvedEffect)
            } else {
                recipe
            }
        }
    )

    val swapComparison = matchingUpgrade?.let { offer ->
        // Same scoring inputs as Gear and Campfire, so the item gets the same verdict here.
        val matchingSaved = activeHero?.let { matchingScoreProfile(it, uiState.savedArmoryProfile) }
        buildUpgradeOfferSheetData(
            offer = offer,
            character = activeHero,
            marketPoolLabel = marketPoolLabel,
            observedAtEpochMs = uiState.ahUpgradeScan?.observed,
            profileLabel = uiState.ahUpgradeScan?.profileLabel.orEmpty(),
            marketItem = marketItem,
            isOfflineOrCached = isOffline,
            scorer = activeHero?.let {
                gearScoreFor(
                    character = it,
                    config = uiState.simConfig,
                    saved = matchingSaved,
                    intent = uiState.activePlayIntent,
                    poisePackage = uiState.poisePackage,
                    poiseSelection = uiState.activePoiseSelection
                )
            },
            currentHit = matchingSaved?.reportedStats?.hitPct,
            nowMs = nowMs,
            playIntent = uiState.activePlayIntent,
            marketSourceId = uiState.marketSourceId
        ).swapComparison
    }

    val slotHistory = if (wornExact != null && activeHero != null) {
        val activeKey = CampfireMemory.key(activeHero)
        GearSlotHistoryResolver.resolveForCharacterSlot(
            character = activeHero,
            slot = wornExact.slot,
            sketchbookMemories = uiState.sketchbookMemories,
            campfireMemory = uiState.campfireMemoriesByKey[activeKey] ?: uiState.campfireMemory,
            marketItems = uiState.marketItems
        )
    } else null

    val watchSourceKind = when {
        resolvedFarm != null -> com.example.domain.WatchSourceKind.FARM
        focusCraft != null || relatedRecipes.any { it.spec.finishedItemId == itemId } -> com.example.domain.WatchSourceKind.CRAFT
        matchingUpgrade != null || base.slot != null -> com.example.domain.WatchSourceKind.GEAR
        else -> com.example.domain.WatchSourceKind.MARKET
    }
    val watchSourceNote = when {
        resolvedFarm != null -> "${resolvedFarm.dropObservation.sourceName} · ${resolvedFarm.dropObservation.zone}"
        focusCraft != null -> focusCraft.spec.profession
        else -> null
    }

    return MaruItemSheetData(
        baseItem = base,
        equippedInstance = equippedInstance,
        marketQuote = marketQuote,
        swapComparison = swapComparison,
        recipeContext = recipeCtx,
        farmContext = farmCtx,
        priceHistory = priceHistory,
        referenceNowMs = nowMs,
        showPriceHistory = showPriceHistory,
        slotHistory = slotHistory,
        isWatched = itemId in watchedIds,
        onToggleWatch = onToggleWatch?.let { cb ->
            { cb(itemId, base.name, watchSourceKind, watchSourceNote) }
        }
    )
}

private fun rememberOrComputeRelatedRecipes(
    itemId: Int,
    focusCraft: CraftGoldOpportunity?,
    allCrafts: List<CraftGoldOpportunity>
): List<CraftGoldOpportunity> {
    val matching = allCrafts.filter { opp ->
        opp.spec.finishedItemId == itemId || opp.reagents.any { it.itemId == itemId }
    }
    return if (focusCraft != null) {
        (listOf(focusCraft) + matching.filterNot { it.spec.finishedItemId == focusCraft.spec.finishedItemId })
    } else {
        matching
    }
}
