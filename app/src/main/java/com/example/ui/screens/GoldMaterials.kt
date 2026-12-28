package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.CraftGoldOpportunity
import com.example.domain.ForeverCatalog
import com.example.domain.RecipeStatus
import com.example.domain.formatGoldCompact
import com.example.ui.components.CraftGainMicroValue
import com.example.ui.components.RecipeStatusIcon
import com.example.ui.theme.maruColors
import com.example.ui.theme.maruTabularFontFamily

internal enum class MaterialOrder(val label: String) {
    RECOMMENDED("Recommended"), GAIN("Extra gold per craft"), MARGIN("Margin %"), NAME("Name")
}

internal enum class MaterialRecipeFilter(val label: String) {
    ALL("All"), LEARNED("Learned"), UNLEARNED("Unlearned")
}

internal enum class MaterialVerdict(val label: String) {
    KEEP("Keep for crafting"), SELL("Better to sell"), CLOSE("Too close to call"), UNKNOWN("Needs AH quote")
}

internal fun filterMaterialDecisionsByRecipeStatus(
    rows: List<MaterialDecision>,
    filter: MaterialRecipeFilter
): List<MaterialDecision> = when (filter) {
    MaterialRecipeFilter.ALL -> rows
    MaterialRecipeFilter.LEARNED -> rows.filter { it.best != null && !it.best.shouldShowUnlearnedBadge }
    MaterialRecipeFilter.UNLEARNED -> rows.filter { it.best != null && it.best.shouldShowUnlearnedBadge }
}

internal fun materialStatusLabel(row: MaterialDecision, showVerdict: Boolean): String {
    val best = row.best
    val cachedAge = best?.cachedFallbackAgeLabel
    val hint = when (row.verdict) {
        MaterialVerdict.SELL -> buildString {
            append("Selling beats the ${row.pricedCount} priced recipe(s)")
            if (!cachedAge.isNullOrBlank()) append(" · $cachedAge")
        }
        MaterialVerdict.UNKNOWN -> when {
            row.totalCount == 0 -> when {
                row.isKnownVendorOrCoal && row.otherProfessions.isNotEmpty() ->
                    "Vendor reagent · Used by ${row.otherProfessions.joinToString(", ")}"
                row.otherProfessions.isNotEmpty() ->
                    "Used by ${row.otherProfessions.joinToString(", ")} · Not your profession"
                row.isKnownVendorOrCoal ->
                    "Vendor reagent · No known recipe"
                else -> "No crafting recipe"
            }
            row.isSkillGatedOnly -> {
                val top = row.unpriced.first()
                "${top[1]} · ${top.last()}"
            }
            else -> {
                val recipeName = best?.spec?.name ?: row.unpriced.firstOrNull()?.getOrNull(1)
                if (!recipeName.isNullOrBlank()) "$recipeName · Needs AH quote"
                else "Needs AH quote · ${row.coverage}"
            }
        }
        else -> buildString {
            append(best?.spec?.name.orEmpty())
            if (!cachedAge.isNullOrBlank()) append(" · $cachedAge")
        }
    }
    return when {
        row.verdict == MaterialVerdict.UNKNOWN -> hint
        showVerdict -> "${row.verdict.label} · $hint"
        else -> hint
    }
}

internal fun missingQuoteDetailLabel(row: MaterialDecision): String? =
    com.example.domain.MakeGoldEngine.formatMissingQuoteHint(row.recipes)

internal fun materialDecisionSummary(row: MaterialDecision): String {
    val best = row.best
    val cachedAge = best?.cachedFallbackAgeLabel
    val staleCue = when {
        !cachedAge.isNullOrBlank() -> " · $cachedAge"
        best?.isStale == true -> " · Stale quote"
        else -> ""
    }
    return when (row.verdict) {
        MaterialVerdict.KEEP -> {
            val gain = best?.markedGain
            if (best != null && gain != null && gain > 0L) {
                "Craft ${best.spec.name} for ${formatGoldCompact(gain)} more$staleCue"
            } else if (best != null && row.isPresenceOnly && best.estimatedEconomicMarginCopper != null) {
                "Craft ${best.spec.name} · qty unknown (batch +${formatGoldCompact(best.estimatedEconomicMarginCopper)})$staleCue"
            } else {
                "Craft ${best?.spec?.name.orEmpty()}$staleCue".trim()
            }
        }
        MaterialVerdict.SELL -> {
            if (row.isPresenceOnly && best?.markedGain == null) {
                "Sell the materials · qty unknown$staleCue"
            } else {
                "Sell the materials$staleCue"
            }
        }
        MaterialVerdict.CLOSE -> {
            val recipe = best?.spec?.name
            if (!recipe.isNullOrBlank()) "Break even on $recipe — compare$staleCue"
            else "Break even — compare$staleCue"
        }
        MaterialVerdict.UNKNOWN -> when {
            row.totalCount == 0 || row.isSkillGatedOnly -> materialStatusLabel(row, showVerdict = false)
            best != null && best.outputPerBatch == null -> "Missing output yield · ${best.spec.name}"
            best != null && best.finishedUnitBuyoutCopper == null -> "Missing output price · ${best.spec.name}"
            best != null && best.reagents.any { it.unitBuyoutCopper == null } -> "Missing reagent price · ${best.spec.name}"
            else -> materialStatusLabel(row, showVerdict = false)
        }
    }
}

internal data class MaterialDecision(
    val id: Int,
    val name: String,
    val recipes: List<CraftGoldOpportunity>,
    val best: CraftGoldOpportunity?,
    val verdict: MaterialVerdict,
    val unpriced: List<List<String>>,
    val otherProfessions: List<String> = emptyList(),
    val isVendorReagent: Boolean = false,
    val isPresenceOnly: Boolean = false
) {
    val pricedCount get() = recipes.count { it.markedGain != null || (isPresenceOnly && it.estimatedEconomicMarginCopper != null) }
    val totalCount get() = recipes.size + unpriced.size
    val coverage get() = "$pricedCount of $totalCount recipes priced"
    val isSkillGatedOnly: Boolean
        get() = recipes.isEmpty() &&
            unpriced.isNotEmpty() &&
            unpriced.all { it.lastOrNull()?.startsWith("Requires ") == true }
    val isKnownVendorOrCoal: Boolean
        get() = isVendorReagent ||
            id == 3857 ||
            name.equals("Coal", ignoreCase = true) ||
            com.example.domain.MakeGoldEngine.vendorPriceFor(id) != null
    val isOtherProfessionOrVendorOnly: Boolean
        get() = totalCount == 0 && (otherProfessions.isNotEmpty() || isKnownVendorOrCoal)
}

internal fun rankMaterials(ids: Set<Int>, eligible: List<CraftGoldOpportunity>, book: List<List<String>>, profile: com.example.domain.CharacterProfessionProfile?): List<MaterialDecision> {
    val hasOwnedProfessions = profile != null && profile.professions.isNotEmpty()
    val ownedEligible = if (!hasOwnedProfessions) {
        emptyList()
    } else {
        eligible.filter { profile.hasProfession(it.spec.profession) }
    }
    val ownedBook = if (!hasOwnedProfessions) {
        emptyList()
    } else {
        book.filter { row -> row.size >= 4 && profile.hasProfession(row[0]) }
    }
    val names = buildMap<Int, String> {
        profile?.scannedRecipes?.values?.forEach { scannedProf ->
            scannedProf.entries.forEach { entry ->
                if (entry.craftedItemId > 0 && entry.name.isNotBlank()) putIfAbsent(entry.craftedItemId, entry.name)
                entry.reagents.forEach { r -> if (r.id > 0 && r.name.isNotBlank()) putIfAbsent(r.id, r.name) }
            }
        }
        ownedEligible.forEach { craft ->
            put(craft.spec.finishedItemId, craft.spec.name)
            craft.reagents.forEach { mat -> putIfAbsent(mat.itemId, mat.itemName) }
        }
        ForeverCatalog.trackedMarketItems.forEach { put(it.itemId, it.name) }
    }
    val byInput = ownedEligible.flatMap { craft -> craft.reagents.map { it.itemId }.distinct().map { it to craft } }
        .groupBy({ it.first }, { it.second })
    fun key(name: String) = name.trim().replace('’', '\'').lowercase(java.util.Locale.ROOT)
    val scannedRecipeKeysByProf = profile?.scannedRecipes?.values?.associate { scannedProf ->
        com.example.domain.professionKey(scannedProf.profession) to
            scannedProf.entries.map { key(it.name) }.toSet()
    }.orEmpty()
    val byMaterial = ownedBook.flatMap { row ->
        row[3].split(", ").map { part -> key(part.substringAfter("× ")) to row }
    }.groupBy({ it.first }, { it.second })
    return ids.mapNotNull { id ->
        if (com.example.domain.MakeGoldEngine.isVendorSourcedItem(id)) return@mapNotNull null
        val recipes = byInput[id].orEmpty().sortedWith(compareByDescending<CraftGoldOpportunity> { it.markedGain }.thenBy { it.spec.name })
        val material = names[id]
            ?: com.example.domain.ItemDisplayResolver.verifiedEnglishBaseName(id)
            ?: "Item #$id"
        if (material.equals("Coal", ignoreCase = true)) return@mapNotNull null
        val modeled = recipes.flatMap { recipe ->
            val profession = key(recipe.spec.profession)
            val namesForRecipe = listOfNotNull(recipe.spec.name, names[recipe.spec.finishedItemId])
            namesForRecipe.map { profession to key(it) }
        }.toSet()
        val unpriced = byMaterial[key(material)].orEmpty().distinct().filter { row ->
            val pKey = com.example.domain.professionKey(row[0])
            val rKey = key(row[1])
            (key(row[0]) to rKey) !in modeled &&
                rKey !in scannedRecipeKeysByProf[pKey].orEmpty()
        }
        val isPresenceOnly = profile?.isMaterialPresentWithoutExactCount(id) == true
        val bestPriced = com.example.domain.MakeGoldEngine.selectBestPricedMaterialRecipe(recipes)
        val bestEconomicFallback = if (bestPriced == null && isPresenceOnly) {
            recipes.filter { it.estimatedEconomicMarginCopper != null }
                .maxByOrNull { it.estimatedEconomicMarginCopper!! }
        } else null
        val chosen = bestPriced ?: bestEconomicFallback
        val chosenGain = chosen?.markedGain ?: if (isPresenceOnly) chosen?.estimatedEconomicMarginCopper else null
        val verdict = when {
            chosen == null -> MaterialVerdict.UNKNOWN
            (chosenGain ?: Long.MIN_VALUE) > chosen.closeThreshold -> MaterialVerdict.KEEP
            chosenGain?.let { gain -> gain in -chosen.closeThreshold..chosen.closeThreshold } == true -> MaterialVerdict.CLOSE
            else -> MaterialVerdict.SELL
        }
        val reasons = unpriced.map { row ->
            val required = row[2].toIntOrNull()
            val current = profile?.skillFor(row[0]) ?: 0
            val reason = when {
                required == null -> "Required skill unconfirmed"
                required > current -> "Requires ${row[0]} $required · you have $current"
                else -> "Output, yield or ingredients not verified for pricing"
            }
            row + reason
        }
        val otherProfessions = com.example.domain.MakeGoldEngine.recipesForReagent(id)
            .map { it.profession }
            .filter { prof -> profile?.hasProfession(prof) != true }
            .distinct()
            .sorted()
        MaterialDecision(
            id = id,
            name = material,
            recipes = recipes,
            best = chosen ?: recipes.firstOrNull(),
            verdict = verdict,
            unpriced = reasons,
            otherProfessions = otherProfessions,
            isVendorReagent = false,
            isPresenceOnly = isPresenceOnly
        )
    }
}

@Composable
internal fun <T> GoldMenu(label: String, options: List<T>, name: (T) -> String, choose: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) { Text("$label ▾") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(name(option)) }, onClick = { open = false; choose(option) })
            }
        }
    }
}

internal fun LazyListScope.materialRows(
    rows: List<MaterialDecision>,
    order: MaterialOrder,
    onOrder: (MaterialOrder) -> Unit,
    onFarm: (String) -> Unit,
    onInspectMaterial: ((MaterialDecision) -> Unit)? = null,
    observation: com.example.ui.components.MaruSingleObservation? = null,
    onClickObservation: ((com.example.ui.components.MaruSingleObservation) -> Unit)? = null,
    recipeFilter: MaterialRecipeFilter = MaterialRecipeFilter.ALL,
    activeSyndicatorSnapshot: com.example.data.SyndicatorCharacterSnapshot? = null,
    marketSourceId: com.example.domain.MarketPriceSourceId = com.example.domain.MarketPriceSourceId.UMBRAL
) {
    val visibleRows = rows.filterNot {
        it.isKnownVendorOrCoal || com.example.domain.MakeGoldEngine.isVendorSourcedItem(it.id)
    }
    if (visibleRows.isEmpty()) {
        item("empty_materials") {
            Text(
                text = "Link Syndicator.lua or choose Edit materials to compare selling ingredients with crafting.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("gold_materials_empty")
            )
        }
        return
    }
    if (observation != null) {
        item(key = "gold_single_maru_observation") {
            com.example.ui.components.MaruSingleObservationCard(
                observation = observation,
                onClick = onClickObservation?.let { cb -> { cb(observation) } }
            )
        }
    }
    item("material_sort") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            GoldMenu("Sort · ${order.label}", MaterialOrder.entries, { it.label }, onOrder)
            com.example.ui.components.MarketSourceAttributionLink(
                sourceId = marketSourceId,
                compact = true
            )
        }
    }
    val filteredRows = filterMaterialDecisionsByRecipeStatus(visibleRows, recipeFilter)
    if (filteredRows.isEmpty()) {
        item("empty_filtered_materials") {
            Text(
                text = when (recipeFilter) {
                    MaterialRecipeFilter.LEARNED -> "No materials match a learned recipe yet."
                    MaterialRecipeFilter.UNLEARNED -> "No materials are waiting on an unlearned recipe."
                    MaterialRecipeFilter.ALL -> "No matching materials."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("gold_materials_filtered_empty")
            )
        }
        return
    }
    val known = filteredRows.filter { it.verdict != MaterialVerdict.UNKNOWN }
    val alpha = compareBy<MaterialDecision> { it.name.lowercase(java.util.Locale.ROOT) }.thenBy { it.id }
    val learnedFirst = compareBy<MaterialDecision> { row ->
        when {
            row.best != null && !row.best.shouldShowUnlearnedBadge -> 0
            row.best != null && row.best.shouldShowUnlearnedBadge -> 1
            else -> 2
        }
    }
    val byGain = compareByDescending<MaterialDecision> { it.best?.markedGain }.then(alpha)
    val effectiveByGain = if (recipeFilter == MaterialRecipeFilter.ALL) learnedFirst.then(byGain) else byGain
    if (order == MaterialOrder.RECOMMENDED) {
        for (group in listOf(MaterialVerdict.KEEP, MaterialVerdict.SELL, MaterialVerdict.CLOSE)) {
            val groupRows = known.filter { it.verdict == group }.sortedWith(effectiveByGain)
            if (groupRows.isNotEmpty()) {
                item("heading_$group") { Text(group.label, style = MaterialTheme.typography.titleMedium) }
                items(groupRows, key = { "material_${it.id}" }) { MaterialRow(it, false, false, onFarm, onInspectMaterial, activeSyndicatorSnapshot, marketSourceId) }
            }
        }
    } else {
        val baseComparator = when (order) {
            MaterialOrder.NAME -> alpha
            MaterialOrder.MARGIN -> compareByDescending<MaterialDecision> { it.best?.markedMarginPercent }.then(alpha)
            else -> byGain
        }
        val comparator = if (recipeFilter == MaterialRecipeFilter.ALL) learnedFirst.then(baseComparator) else baseComparator
        items(known.sortedWith(comparator), key = { "material_${it.id}" }) { MaterialRow(it, true, order == MaterialOrder.MARGIN, onFarm, onInspectMaterial, activeSyndicatorSnapshot, marketSourceId) }
    }
    val unknown = filteredRows.filter { it.verdict == MaterialVerdict.UNKNOWN }.sortedWith(alpha)
    val needsQuote = unknown.filter { it.totalCount > 0 && !it.isSkillGatedOnly }
    if (needsQuote.isNotEmpty()) item("needs_ah_quote_materials") {
        var open by rememberSaveable { mutableStateOf(false) }
        Column {
            TextButton({ open = !open }) { Text("Needs AH quote (${needsQuote.size}) " + if (open) "▴" else "▾") }
            if (open) needsQuote.forEach { row -> key(row.id) { MaterialRow(row, false, false, onFarm, onInspectMaterial, activeSyndicatorSnapshot, marketSourceId) } }
        }
    }
    val skillGated = unknown.filter { it.isSkillGatedOnly }
    if (skillGated.isNotEmpty()) item("skill_gated_materials") {
        var open by rememberSaveable { mutableStateOf(false) }
        Column {
            TextButton({ open = !open }) { Text("Higher skill needed (${skillGated.size}) " + if (open) "▴" else "▾") }
            if (open) skillGated.forEach { row -> key(row.id) { MaterialRow(row, false, false, onFarm, onInspectMaterial, activeSyndicatorSnapshot, marketSourceId) } }
        }
    }
    val otherOrVendor = unknown.filter { it.isOtherProfessionOrVendorOnly }
    if (otherOrVendor.isNotEmpty()) item("other_profession_or_vendor_materials") {
        var open by rememberSaveable { mutableStateOf(false) }
        Column {
            TextButton({ open = !open }) { Text("Other professions (${otherOrVendor.size}) " + if (open) "▴" else "▾") }
            if (open) otherOrVendor.forEach { row -> key(row.id) { MaterialRow(row, false, false, onFarm, onInspectMaterial, activeSyndicatorSnapshot, marketSourceId) } }
        }
    }
    val noRecipe = unknown.filter { it.totalCount == 0 && !it.isOtherProfessionOrVendorOnly }
    if (noRecipe.isNotEmpty()) item("no_recipe_materials") {
        var open by rememberSaveable { mutableStateOf(false) }
        Column {
            TextButton({ open = !open }) { Text("No crafting recipe (${noRecipe.size}) " + if (open) "▴" else "▾") }
            if (open) noRecipe.forEach { row -> key(row.id) { MaterialRow(row, false, false, onFarm, onInspectMaterial, activeSyndicatorSnapshot, marketSourceId) } }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MaterialRow(
    row: MaterialDecision,
    showVerdict: Boolean,
    showMargin: Boolean,
    onFarm: (String) -> Unit,
    onInspectMaterial: ((MaterialDecision) -> Unit)? = null,
    activeSyndicatorSnapshot: com.example.data.SyndicatorCharacterSnapshot? = null,
    marketSourceId: com.example.domain.MarketPriceSourceId = com.example.domain.MarketPriceSourceId.UMBRAL
) {
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    var details by rememberSaveable(row.id) { mutableStateOf(false) }
    val best = row.best
    val gain = best?.markedGain ?: if (row.isPresenceOnly) best?.estimatedEconomicMarginCopper else null
    val base = com.example.ui.components.HearthItemCatalogIndex.resolveBaseItemFacts(
        itemId = row.id,
        fallbackName = row.name,
        fallbackCategory = "Trade Goods"
    )
    com.example.ui.components.MaruCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)
    ) {
        ListItem(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clickable {
                    if (onInspectMaterial != null) onInspectMaterial(row) else details = true
                }
                .testTag("material_row_${row.id}"),
            colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
            leadingContent = {
                com.example.ui.components.HearthItemIcon(
                    slot = base.slot,
                    rarity = base.rarity,
                    itemName = base.name,
                    category = base.categoryLabel,
                    size = 38.dp,
                    itemId = base.itemId.takeIf { it > 0 }
                )
            },
            headlineContent = {
                com.example.ui.components.ExactTapBounds {
                    Text(
                        text = base.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = com.example.ui.components.itemRarityColor(base.rarity),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = if (row.id > 0) {
                            Modifier.clickable(onClickLabel = "Open ${base.name} on ${marketSourceId.displayName}") {
                                runCatching { uriHandler.openUri(marketSourceId.itemUrl(row.id, base.name)) }
                            }
                        } else {
                            Modifier
                        }
                    )
                }
            },
            supportingContent = {
                val decisionLine = materialDecisionSummary(row)
                val syndicatorStock = activeSyndicatorSnapshot?.stockFor(row.id)
                val stockSummary = syndicatorStock?.let { stock ->
                    val parts = buildList {
                        if (stock.bags > 0) add("${stock.bags} bags")
                        if (stock.bank > 0) add("${stock.bank} bank")
                        if (stock.mail > 0) add("${stock.mail} mail")
                    }
                    "${stock.total} owned · ${parts.joinToString(" · ")}"
                }
                val decisionColor = when (row.verdict) {
                    MaterialVerdict.KEEP -> MaterialTheme.maruColors.dealGreen
                    MaterialVerdict.SELL -> MaterialTheme.colorScheme.onSurface
                    MaterialVerdict.CLOSE -> MaterialTheme.colorScheme.onSurfaceVariant
                    MaterialVerdict.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (best != null) {
                        val recipeStatus = if (best.shouldShowUnlearnedBadge) {
                            RecipeStatus.Unlearned
                        } else {
                            RecipeStatus.Learned
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            RecipeStatusIcon(
                                status = recipeStatus,
                                iconSize = 14.dp,
                                modifier = if (best.shouldShowUnlearnedBadge) {
                                    Modifier.testTag("material_unlearned_badge_${row.id}")
                                } else {
                                    Modifier.testTag("material_learned_badge_${row.id}")
                                }
                            )
                            Text(
                                text = decisionLine,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = maruTabularFontFamily()),
                                fontWeight = if (row.verdict == MaterialVerdict.KEEP || row.verdict == MaterialVerdict.SELL) FontWeight.Medium else FontWeight.Normal,
                                color = decisionColor,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("material_decision_${row.id}")
                            )
                        }
                    } else {
                        Text(
                            text = decisionLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = decisionColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("material_decision_${row.id}")
                        )
                    }
                    if (stockSummary != null) {
                        Text(
                            text = stockSummary,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("material_stock_${row.id}")
                        )
                    }
                }
            },
            trailingContent = {
                if (gain != null && row.verdict != MaterialVerdict.UNKNOWN) {
                    val gainText = (if (gain > 0) "+" else "") + formatGoldCompact(gain)
                    val gainTint = if (gain > 0L) MaterialTheme.maruColors.dealGreen else MaterialTheme.colorScheme.primary
                    Column(horizontalAlignment = Alignment.End) {
                        CraftGainMicroValue(gainText = gainText, tint = gainTint)
                        val marginPct = best?.markedMarginPercent ?: if (row.isPresenceOnly) best?.marginPercent else null
                        if (showMargin && marginPct != null) {
                            Text(
                                text = "%.1f%%".format(marginPct),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = maruTabularFontFamily()),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else Text("›")
            }
        )
    }
    if (details) ModalBottomSheet(onDismissRequest = { details = false }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                com.example.ui.components.HearthItemIcon(
                    slot = null,
                    rarity = com.example.domain.ItemRarity.COMMON,
                    itemName = row.name,
                    category = "Trade Goods",
                    size = 36.dp,
                    itemId = row.id.takeIf { it > 0 }
                )
                Text(
                    text = row.name,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = if (row.id > 0) {
                        Modifier.clickable(onClickLabel = "Open ${row.name} on ${marketSourceId.displayName}") {
                            runCatching { uriHandler.openUri(marketSourceId.itemUrl(row.id, row.name)) }
                        }
                    } else {
                        Modifier
                    }
                )
            }
            com.example.ui.components.MarketSourceAttributionLink(
                sourceId = marketSourceId,
                compact = true
            )
            activeSyndicatorSnapshot?.stockFor(row.id)?.let { stock ->
                val parts = buildList {
                    if (stock.bags > 0) add("${stock.bags} bags")
                    if (stock.bank > 0) add("${stock.bank} bank")
                    if (stock.mail > 0) add("${stock.mail} mail")
                }
                Text(
                    text = "${stock.total} owned · ${parts.joinToString(" · ")}",
                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = maruTabularFontFamily()),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("material_sheet_stock_${row.id}")
                )
            }
            Text(
                when {
                    row.isOtherProfessionOrVendorOnly -> materialStatusLabel(row, showVerdict = false)
                    row.isSkillGatedOnly -> materialStatusLabel(row, showVerdict = false)
                    row.totalCount == 0 -> "No crafting recipe"
                    else -> "${row.verdict.label} · ${row.coverage}"
                }
            )
            if (row.verdict == MaterialVerdict.UNKNOWN && !row.isOtherProfessionOrVendorOnly && !row.isSkillGatedOnly) {
                missingQuoteDetailLabel(row)?.let { missingLabel ->
                    Text(
                        text = missingLabel,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("material_missing_quote_detail")
                    )
                }
            }
            if (row.totalCount == 0) {
                val detailMessage = when {
                    row.isKnownVendorOrCoal && row.otherProfessions.isNotEmpty() ->
                        "Sold by NPC vendors. Used by ${row.otherProfessions.joinToString(", ")}, which this character does not have."
                    row.otherProfessions.isNotEmpty() ->
                        "Used by ${row.otherProfessions.joinToString(", ")}, which this character does not have."
                    row.isKnownVendorOrCoal ->
                        "Standard NPC vendor reagent."
                    else -> "No crafting recipe found for this material."
                }
                Text(detailMessage)
            }
            val ordered = listOfNotNull(best) + row.recipes.filter { it != best }
            ordered.forEachIndexed { index, recipe ->
                var expanded by rememberSaveable(row.id, recipe.spec.finishedItemId) { mutableStateOf(index == 0) }
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    com.example.ui.components.HearthItemIcon(
                        slot = null,
                        rarity = com.example.domain.ItemRarity.COMMON,
                        itemName = recipe.spec.name,
                        category = "Consumable",
                        size = 26.dp,
                        itemId = recipe.spec.finishedItemId.takeIf { it > 0 }
                    )
                    TextButton({ expanded = !expanded }, modifier = Modifier.weight(1f)) {
                        Text(recipe.spec.name + if (expanded) " ▴" else " ▾")
                    }
                    val itemStatus = if (recipe.shouldShowUnlearnedBadge) RecipeStatus.Unlearned else RecipeStatus.Learned
                    RecipeStatusIcon(
                        status = itemStatus,
                        iconSize = 15.dp,
                        modifier = if (recipe.shouldShowUnlearnedBadge) {
                            Modifier.testTag("material_recipe_unlearned_${recipe.spec.finishedItemId}")
                        } else {
                            Modifier.testTag("material_recipe_learned_${recipe.spec.finishedItemId}")
                        }
                    )
                    RecipeLearningLink(recipe.spec.name)
                }
                if (expanded) {
                    Text(recipe.markedGain?.let { "Craft minus selling marked inputs: ${formatGoldCompact(it)} per craft" }
                        ?: com.example.domain.MakeGoldEngine.formatMissingQuoteHint(recipe)
                        ?: recipe.pricingStatusNote
                        ?: "Missing a price for the output or an ingredient.")
                    recipe.cachedFallbackAgeLabel?.let { ageLabel ->
                        Text(
                            "Cached AH fallback · $ageLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    recipe.reagents.forEach { mat ->
                        val marked = mat.ownedQty > 0
                        val isVendor = mat.buySource == "Vendor" ||
                            com.example.domain.MakeGoldEngine.isVendorSourcedItem(mat.itemId)
                        val price = if (isVendor) {
                            com.example.domain.MakeGoldEngine.vendorPriceFor(mat.itemId) ?: mat.unitBuyoutCopper
                        } else if (marked || mat.isPresenceOnly) {
                            mat.auctionUnit ?: mat.unitBuyoutCopper
                        } else {
                            mat.unitBuyoutCopper
                        }
                        val sourceNote = when {
                            isVendor && marked -> "Vendor · bank (${mat.ownedQty} owned · ${mat.toBuyQty} to buy)"
                            isVendor -> "Vendor"
                            marked -> "bank (${mat.ownedQty} owned · ${mat.toBuyQty} to buy)"
                            mat.isPresenceOnly -> "present (qty unknown · ${mat.toBuyQty} to buy)"
                            else -> mat.buySource
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            com.example.ui.components.HearthItemIcon(
                                slot = null,
                                rarity = com.example.domain.ItemRarity.COMMON,
                                itemName = mat.itemName,
                                category = "Trade Goods",
                                size = 22.dp,
                                itemId = mat.itemId.takeIf { it > 0 }
                            )
                            Text(
                                text = "${mat.requiredQty} × ${mat.itemName} · $sourceNote · " +
                                    (price?.let { "${formatGoldCompact(it)} each" } ?: "missing price (#${mat.itemId})"),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    recipe.cashOutlayNowCopper?.let { Text("Purchases per craft · ${formatGoldCompact(it)}") }
                    recipe.ahFeeCopper?.let { Text("Auction fee · ${formatGoldCompact(it)}") }
                    recipe.estimatedNetProceedsCopper?.let { Text("Proceeds after fee · ${formatGoldCompact(it)}") }
                    recipe.markedMarginPercent?.let { Text("Margin · ${"%.1f".format(it)}%") }
                }
            }
            row.unpriced.forEach { reference ->
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(reference[1])
                        Text(reference.last(),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    RecipeLearningLink(reference[1])
                }
            }
            TextButton({ details = false; onFarm(row.name) }) { Text("Find a farm") }
        }
    }
}

@Composable
internal fun UnlearnedRecipeBadge(modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.maruColors.volatilityAmberContainer.copy(alpha = 0.85f),
        border = BorderStroke(0.75.dp, MaterialTheme.maruColors.volatilityAmber.copy(alpha = 0.5f)),
        modifier = modifier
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
