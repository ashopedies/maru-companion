package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backpack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Brightness2
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flare
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pets
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.GuildPlanningRole
import com.example.domain.RecipeStatus
import com.example.domain.WowClass
import com.example.ui.theme.maruColors

/**
 * Shared 14dp–16dp Material Rounded micro-icon system used across Gold, Gear, and Guild tabs
 * so cards remain single-line, compact, and accessible without wide repetitive text pills.
 */

@Composable
fun RecipeStatusIcon(
    status: RecipeStatus,
    modifier: Modifier = Modifier,
    iconSize: Dp = 15.dp
) {
    when (status) {
        RecipeStatus.Learned -> {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                contentDescription = "Learned recipe",
                tint = MaterialTheme.maruColors.dealGreen,
                modifier = modifier.size(iconSize)
            )
        }
        RecipeStatus.Unlearned -> {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = "Unlearned recipe",
                tint = MaterialTheme.maruColors.volatilityAmber,
                modifier = modifier.size(iconSize)
            )
        }
        is RecipeStatus.SkillRequired -> {
            Row(
                modifier = modifier.semantics(mergeDescendants = true) {
                    contentDescription = "Requires skill ${status.requiredSkill}"
                },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.maruColors.mutedText,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = status.requiredSkill.toString(),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.maruColors.mutedText,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

enum class ItemInventoryLocation(val label: String) {
    EQUIPPED("Equipped"),
    IN_BAGS("In bags"),
    IN_BANK("In bank")
}

@Composable
fun InventoryLocationIcon(
    location: ItemInventoryLocation,
    modifier: Modifier = Modifier,
    iconSize: Dp = 15.dp
) {
    val (icon, tint) = when (location) {
        ItemInventoryLocation.EQUIPPED -> Icons.Rounded.CheckCircle to MaterialTheme.maruColors.dealGreen
        ItemInventoryLocation.IN_BAGS -> Icons.Rounded.Backpack to MaterialTheme.colorScheme.primary
        ItemInventoryLocation.IN_BANK -> Icons.Rounded.Inventory2 to MaterialTheme.colorScheme.secondary
    }
    Icon(
        imageVector = icon,
        contentDescription = location.label,
        tint = tint,
        modifier = modifier.size(iconSize)
    )
}

@Composable
fun SourceIconBadge(
    sourceLabel: String,
    modifier: Modifier = Modifier,
    iconSize: Dp = 15.dp
) {
    val lower = sourceLabel.lowercase()
    val (icon, tint, description) = when {
        lower.contains("auction") || lower == "ah" || lower.contains("ahledger") ->
            Triple(Icons.Rounded.Sell, MaterialTheme.maruColors.coinGold, "Auction House")
        lower.contains("vendor") || lower.contains("npc") ->
            Triple(Icons.Rounded.Storefront, MaterialTheme.maruColors.dealGreen, "Vendor")
        lower.contains("quest") ->
            Triple(Icons.AutoMirrored.Rounded.Assignment, MaterialTheme.colorScheme.secondary, "Quest")
        lower.contains("dungeon") || lower.contains("raid") || lower.contains("boss") || lower.contains("drop") ->
            Triple(Icons.Rounded.Explore, MaterialTheme.maruColors.arcaneBlue, "Dungeon")
        lower.contains("craft") || lower.contains("alchemy") || lower.contains("smith") ||
            lower.contains("leather") || lower.contains("tailor") || lower.contains("engineer") ||
            lower.contains("enchant") || lower.contains("cook") ->
            Triple(Icons.Rounded.Handyman, MaterialTheme.maruColors.volatilityAmber, "Crafted")
        else ->
            Triple(Icons.Rounded.LocalOffer, MaterialTheme.colorScheme.onSurfaceVariant, sourceLabel.ifBlank { "Source" })
    }
    Icon(
        imageVector = icon,
        contentDescription = description,
        tint = tint,
        modifier = modifier.size(iconSize)
    )
}

@Composable
fun TrendDeltaBadge(
    deltaText: String,
    isPositive: Boolean,
    modifier: Modifier = Modifier,
    isNeutral: Boolean = false
) {
    val tint = when {
        isNeutral -> MaterialTheme.colorScheme.onSurfaceVariant
        isPositive -> MaterialTheme.maruColors.dealGreen
        else -> MaterialTheme.maruColors.alertRed
    }
    val container = when {
        isNeutral -> MaterialTheme.colorScheme.surfaceVariant
        isPositive -> MaterialTheme.maruColors.dealGreenContainer
        else -> MaterialTheme.maruColors.alertRedContainer
    }
    val cleanLabel = deltaText
        .replace(Regex("(?i)\\s*upgrade\\b"), "")
        .replace(Regex("(?i)\\s*downgrade\\b"), "")
        .trim()
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = container,
        border = BorderStroke(0.75.dp, tint.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (!isNeutral) {
                Icon(
                    imageVector = if (isPositive) Icons.AutoMirrored.Rounded.TrendingUp else Icons.AutoMirrored.Rounded.TrendingDown,
                    contentDescription = if (isPositive) "Upgrade" else "Compare",
                    tint = tint,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                text = cleanLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = com.example.ui.theme.maruTabularFontFamily()
                ),
                fontWeight = FontWeight.Bold,
                color = tint,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

enum class SpecMicroIconTone {
    ARCANE,
    DEAL_GREEN,
    AMBER,
    GOLD,
    PRIMARY
}

data class SpecMicroIconSpec(
    val icon: ImageVector,
    val tone: SpecMicroIconTone,
    val contentDescription: String
)

/**
 * Deterministic spec-to-icon mapping covering all 27 WoW Classic specs across all 9 classes.
 */
fun specMicroIconSpec(specName: String?, wowClass: WowClass? = null): SpecMicroIconSpec {
    val lower = specName.orEmpty().lowercase()
    return when {
        // Shaman
        lower.contains("enhance") ->
            SpecMicroIconSpec(Icons.Rounded.Bolt, SpecMicroIconTone.ARCANE, "Enhancement spec")
        lower.contains("elemental") ->
            SpecMicroIconSpec(Icons.Rounded.Whatshot, SpecMicroIconTone.AMBER, "Elemental spec")
        // Restoration (Shaman / Druid)
        lower.contains("resto") || lower.contains("restoration") ->
            SpecMicroIconSpec(
                icon = if (wowClass == WowClass.DRUID) Icons.Rounded.Eco else Icons.Rounded.WaterDrop,
                tone = SpecMicroIconTone.DEAL_GREEN,
                contentDescription = "Restoration spec"
            )
        // Priest & Paladin Healers
        lower.contains("disc") ->
            SpecMicroIconSpec(Icons.Rounded.Security, SpecMicroIconTone.DEAL_GREEN, "Discipline spec")
        lower.contains("holy") || lower.contains("heal") ->
            SpecMicroIconSpec(Icons.Rounded.Favorite, SpecMicroIconTone.DEAL_GREEN, "${specName ?: "Holy"} spec")
        lower.contains("shadow") ->
            SpecMicroIconSpec(Icons.Rounded.Brightness2, SpecMicroIconTone.PRIMARY, "Shadow spec")
        // Tanks (Protection Warrior / Protection Paladin / Bear Druid)
        lower.contains("prot") || lower.contains("tank") || lower.contains("bear") || lower.contains("guardian") ->
            SpecMicroIconSpec(Icons.Rounded.Shield, SpecMicroIconTone.ARCANE, "${specName ?: "Protection"} spec")
        // Warrior DPS
        lower.contains("arms") ->
            SpecMicroIconSpec(Icons.Rounded.Gavel, SpecMicroIconTone.AMBER, "Arms spec")
        lower.contains("fury") ->
            SpecMicroIconSpec(Icons.Rounded.FlashOn, SpecMicroIconTone.AMBER, "Fury spec")
        // Paladin DPS
        lower.contains("retrib") ->
            SpecMicroIconSpec(Icons.Rounded.WbSunny, SpecMicroIconTone.GOLD, "Retribution spec")
        // Hunter
        lower.contains("marks") ->
            SpecMicroIconSpec(Icons.Rounded.GpsFixed, SpecMicroIconTone.DEAL_GREEN, "Marksmanship spec")
        lower.contains("beast") ->
            SpecMicroIconSpec(Icons.Rounded.Pets, SpecMicroIconTone.AMBER, "Beast Mastery spec")
        lower.contains("surviv") ->
            SpecMicroIconSpec(Icons.Rounded.Terrain, SpecMicroIconTone.DEAL_GREEN, "Survival spec")
        // Rogue
        lower.contains("assassin") ->
            SpecMicroIconSpec(Icons.Rounded.Flare, SpecMicroIconTone.AMBER, "Assassination spec")
        lower.contains("combat") ->
            SpecMicroIconSpec(Icons.Rounded.FlashOn, SpecMicroIconTone.GOLD, "Combat spec")
        lower.contains("subtle") ->
            SpecMicroIconSpec(Icons.Rounded.VisibilityOff, SpecMicroIconTone.PRIMARY, "Subtlety spec")
        // Mage
        lower.contains("frost") ->
            SpecMicroIconSpec(Icons.Rounded.AcUnit, SpecMicroIconTone.ARCANE, "Frost spec")
        lower.contains("fire") ->
            SpecMicroIconSpec(Icons.Rounded.Whatshot, SpecMicroIconTone.AMBER, "Fire spec")
        lower.contains("arcane") ->
            SpecMicroIconSpec(Icons.Rounded.AutoAwesome, SpecMicroIconTone.ARCANE, "Arcane spec")
        // Warlock
        lower.contains("afflict") ->
            SpecMicroIconSpec(Icons.Rounded.Brightness2, SpecMicroIconTone.PRIMARY, "Affliction spec")
        lower.contains("demon") ->
            SpecMicroIconSpec(Icons.Rounded.Security, SpecMicroIconTone.PRIMARY, "Demonology spec")
        lower.contains("destruct") ->
            SpecMicroIconSpec(Icons.Rounded.Whatshot, SpecMicroIconTone.AMBER, "Destruction spec")
        // Druid
        lower.contains("balance") ->
            SpecMicroIconSpec(Icons.Rounded.WbSunny, SpecMicroIconTone.GOLD, "Balance spec")
        lower.contains("feral") ->
            SpecMicroIconSpec(Icons.Rounded.Pets, SpecMicroIconTone.AMBER, "Feral spec")
        // Class-level fallbacks when spec is blank
        wowClass == WowClass.SHAMAN ->
            SpecMicroIconSpec(Icons.Rounded.Bolt, SpecMicroIconTone.ARCANE, "Shaman spec")
        wowClass == WowClass.WARRIOR ->
            SpecMicroIconSpec(Icons.Rounded.Gavel, SpecMicroIconTone.AMBER, "Warrior spec")
        wowClass == WowClass.PALADIN ->
            SpecMicroIconSpec(Icons.Rounded.WbSunny, SpecMicroIconTone.GOLD, "Paladin spec")
        wowClass == WowClass.HUNTER ->
            SpecMicroIconSpec(Icons.Rounded.GpsFixed, SpecMicroIconTone.DEAL_GREEN, "Hunter spec")
        wowClass == WowClass.ROGUE ->
            SpecMicroIconSpec(Icons.Rounded.VisibilityOff, SpecMicroIconTone.GOLD, "Rogue spec")
        wowClass == WowClass.MAGE ->
            SpecMicroIconSpec(Icons.Rounded.AcUnit, SpecMicroIconTone.ARCANE, "Mage spec")
        wowClass == WowClass.WARLOCK ->
            SpecMicroIconSpec(Icons.Rounded.Brightness2, SpecMicroIconTone.PRIMARY, "Warlock spec")
        wowClass == WowClass.DRUID ->
            SpecMicroIconSpec(Icons.Rounded.Eco, SpecMicroIconTone.DEAL_GREEN, "Druid spec")
        else ->
            SpecMicroIconSpec(Icons.Rounded.AutoAwesome, SpecMicroIconTone.PRIMARY, specName?.takeIf { it.isNotBlank() } ?: "Spec")
    }
}

@Composable
fun SpecMicroIcon(
    specName: String?,
    wowClass: WowClass? = null,
    modifier: Modifier = Modifier,
    iconSize: Dp = 15.dp
) {
    val spec = specMicroIconSpec(specName, wowClass)
    val tint = when (spec.tone) {
        SpecMicroIconTone.ARCANE -> MaterialTheme.maruColors.arcaneBlue
        SpecMicroIconTone.DEAL_GREEN -> MaterialTheme.maruColors.dealGreen
        SpecMicroIconTone.AMBER -> MaterialTheme.maruColors.volatilityAmber
        SpecMicroIconTone.GOLD -> MaterialTheme.maruColors.coinGold
        SpecMicroIconTone.PRIMARY -> MaterialTheme.colorScheme.primary
    }
    Icon(
        imageVector = spec.icon,
        contentDescription = spec.contentDescription,
        tint = tint,
        modifier = modifier.size(iconSize)
    )
}

@Composable
fun GuildRoleIcon(
    role: GuildPlanningRole,
    modifier: Modifier = Modifier,
    iconSize: Dp = 15.dp,
    tintOverride: Color? = null
) {
    val (icon, defaultTint) = when (role) {
        GuildPlanningRole.TANK -> Icons.Rounded.Shield to MaterialTheme.maruColors.arcaneBlue
        GuildPlanningRole.HEALER -> Icons.Rounded.Favorite to MaterialTheme.maruColors.dealGreen
        GuildPlanningRole.DAMAGE -> Icons.Rounded.FlashOn to MaterialTheme.maruColors.volatilityAmber
    }
    Icon(
        imageVector = icon,
        contentDescription = role.label,
        tint = tintOverride ?: defaultTint,
        modifier = modifier.size(iconSize)
    )
}

fun guildRankIconSpec(rankId: Int, rankName: String?): Pair<ImageVector, String>? {
    val lower = rankName.orEmpty().lowercase()
    return when {
        rankId == 0 || lower.contains("guild master") || lower == "gm" || lower.contains("leader") ->
            Icons.Rounded.WorkspacePremium to (rankName?.takeIf { it.isNotBlank() } ?: "Guild Master")
        rankId == 1 || lower.contains("officer") ->
            Icons.Rounded.Star to (rankName?.takeIf { it.isNotBlank() } ?: "Officer")
        else -> null
    }
}

@Composable
fun GuildRankIcon(
    rankId: Int,
    rankName: String? = null,
    modifier: Modifier = Modifier,
    iconSize: Dp = 15.dp
) {
    val spec = guildRankIconSpec(rankId, rankName) ?: return
    val tint = if (rankId == 0 || spec.first == Icons.Rounded.WorkspacePremium) {
        MaterialTheme.maruColors.coinGold
    } else {
        MaterialTheme.colorScheme.primary
    }
    Icon(
        imageVector = spec.first,
        contentDescription = spec.second,
        tint = tint,
        modifier = modifier.size(iconSize)
    )
}

@Composable
fun CompactExternalLinkButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    IconButton(
        onClick = onClick,
        modifier = modifier
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )
    }
}

@Composable
fun CooldownMicroBadge(
    cooldownMinutes: Int,
    modifier: Modifier = Modifier
) {
    val label = if (cooldownMinutes % 60 == 0) "${cooldownMinutes / 60}h" else "${cooldownMinutes}m"
    Row(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = "Cooldown $label"
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Schedule,
            contentDescription = null,
            tint = MaterialTheme.maruColors.volatilityAmber,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.maruColors.volatilityAmber,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun CraftGainMicroValue(
    gainText: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Handyman,
            contentDescription = "Craft profit",
            tint = tint.copy(alpha = 0.85f),
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = gainText,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = tint,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun CompactListingMeta(
    listedCount: Int?,
    ageLabel: String?,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val metaText = listOfNotNull(
        listedCount?.toString(),
        ageLabel?.takeIf { it.isNotBlank() }
    ).joinToString(" · ")
    if (metaText.isBlank()) return
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Inventory2,
            contentDescription = "Listings",
            tint = tint,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = metaText,
            style = MaterialTheme.typography.bodySmall,
            color = tint,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun PriceHistoryMicroIcon(
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary
) {
    Icon(
        imageVector = Icons.AutoMirrored.Rounded.ShowChart,
        contentDescription = "Price history",
        tint = tint,
        modifier = modifier.size(16.dp)
    )
}

@Composable
fun OnlinePresenceIndicator(
    zoneName: String?,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = if (!zoneName.isNullOrBlank()) "Online in $zoneName" else "Online"
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(MaterialTheme.maruColors.dealGreen)
        )
        if (!zoneName.isNullOrBlank()) {
            Icon(
                imageVector = Icons.Rounded.LocationOn,
                contentDescription = null,
                tint = MaterialTheme.maruColors.dealGreen,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = zoneName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.maruColors.dealGreen,
                maxLines = 1
            )
        }
    }
}

@Composable
fun OfflineAgeIndicator(
    compactAge: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.semantics(mergeDescendants = true) {
            contentDescription = "Offline $compactAge ago"
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Schedule,
            contentDescription = null,
            tint = MaterialTheme.maruColors.mutedText,
            modifier = Modifier.size(14.dp)
        )
        Text(
            text = compactAge,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.maruColors.mutedText,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun MilestoneTrophyIcon(
    modifier: Modifier = Modifier,
    iconSize: Dp = 15.dp
) {
    Icon(
        imageVector = Icons.Rounded.EmojiEvents,
        contentDescription = "Milestone",
        tint = MaterialTheme.maruColors.coinGold,
        modifier = modifier.size(iconSize)
    )
}
