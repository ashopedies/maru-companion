package com.example.data

import com.example.domain.ForeverCharacter
import com.example.domain.WowClass
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Two cohesive base visual states for Maru's Guild Hall scene.
 */
enum class GuildHallActivityState {
    /** No recent guild sync, level-up, or roster event; calm banked hearth and unhurried focus. */
    QUIET,

    /** Recent guild sync, level-up, or roster/profile activity; warmer hearth/lantern and lively work. */
    ACTIVE
}

enum class GuildHallActivityReason(val caption: String) {
    SYNCING("Checking notices…"),
    LEVEL_UP("Recent level-up"),
    ROSTER_MILESTONE("Roster update"),
    RECENT_MEMBER_ACTIVITY("Fresh Armory notes"),
    RECENT_SYNC("Fresh ledger sync"),
    QUIET("Calm hearth")
}

/**
 * Two cohesive visual frames for the unified Guild Hall illustration (featuring Tank, Healer, DPS,
 * and 1 sleeping dog in a single painting, swapped smoothly via Crossfade).
 */
enum class GuildHallMood {
    /** Calm tavern baseline (sleeping hearth dog + relaxed crew). */
    IDLE,

    /** Brief lively reaction frame (~2s) triggered by tapping the background scene or a guild event. */
    EVENT_AWAKE
}

/**
 * Guild Hall achievements surfaced via the compact Guild Ledger pill and sheet.
 * Each entry optionally declares a diegetic painted prop drawable (`guild_prop_*`) and normalized
 * `(anchorX, anchorY)` position so unlocked milestones can enrich the room painting automatically
 * when matching PNG/WebP assets are added to `res/drawable/`—rendering nothing when absent.
 */
enum class GuildHallAchievementId(
    val title: String,
    val propName: String,
    val roomSpot: String,
    val drawableName: String? = null,
    val anchorX: Float = 0.5f,
    val anchorY: Float = 0.5f,
    val propWidthFraction: Float = 0.11f,
    val isFutureMilestone: Boolean = false
) {
    FIRST_LEDGER_SYNC(
        title = "First Ledger Sync",
        propName = "Wax-Sealed Ledger",
        roomSpot = "War Table",
        drawableName = "guild_prop_scroll",
        anchorX = 0.48f,
        anchorY = 0.60f,
        propWidthFraction = 0.13f
    ),
    FOUNDING_PACK(
        title = "Founding Pack",
        propName = "Guild Pennant",
        roomSpot = "Back Stone Wall",
        drawableName = "guild_prop_pennant",
        anchorX = 0.30f,
        anchorY = 0.34f,
        propWidthFraction = 0.12f
    ),
    MASTER_CRAFTER(
        title = "Master Crafter",
        propName = "Alchemist's Flask",
        roomSpot = "Right Desk",
        drawableName = "guild_prop_flask",
        anchorX = 0.79f,
        anchorY = 0.77f,
        propWidthFraction = 0.10f
    ),
    FIRST_MILESTONE(
        title = "First Milestone",
        propName = "Hearth Candle",
        roomSpot = "Window Ledge",
        drawableName = "guild_prop_candle",
        anchorX = 0.15f,
        anchorY = 0.48f,
        propWidthFraction = 0.10f
    ),
    CORE_LEVEL_20(
        title = "Core at Lv 20",
        propName = "Hearth Charm",
        roomSpot = "Map Table",
        drawableName = "guild_prop_lantern_charm",
        anchorX = 0.55f,
        anchorY = 0.56f,
        propWidthFraction = 0.10f
    ),
    CORE_LEVEL_40(
        title = "Core at Lv 40",
        propName = "War Horn",
        roomSpot = "Timber Pillar",
        drawableName = "guild_prop_horn",
        anchorX = 0.26f,
        anchorY = 0.45f,
        propWidthFraction = 0.11f
    ),
    LEVEL_60_TRAILBLAZER(
        title = "Level 60 Trailblazer",
        propName = "Crossed Blades Plaque",
        roomSpot = "Archway Pillar",
        drawableName = "guild_prop_shield_plaque",
        anchorX = 0.72f,
        anchorY = 0.35f,
        propWidthFraction = 0.13f
    ),
    CORE_LEVEL_60(
        title = "Core at Lv 60",
        propName = "War-Host Crest",
        roomSpot = "Stone Arch",
        drawableName = "guild_prop_war_crest",
        anchorX = 0.58f,
        anchorY = 0.28f,
        propWidthFraction = 0.14f
    ),
    FULL_ROSTER_SYNCED(
        title = "Full Roster Synced",
        propName = "Brass Inkwell",
        roomSpot = "Right Desk",
        drawableName = "guild_prop_inkwell",
        anchorX = 0.88f,
        anchorY = 0.80f,
        propWidthFraction = 0.11f
    ),
    GUILD_CENTURY(
        title = "Guild Century",
        propName = "Century Hourglass",
        roomSpot = "Center Table",
        drawableName = "guild_prop_hourglass",
        anchorX = 0.42f,
        anchorY = 0.58f,
        propWidthFraction = 0.10f
    ),
    HEALTHY_COFFERS(
        title = "Healthy Coffers",
        propName = "Coin Pouch",
        roomSpot = "Oak Bench",
        drawableName = "guild_prop_coin_pouch",
        anchorX = 0.36f,
        anchorY = 0.72f,
        propWidthFraction = 0.11f,
        isFutureMilestone = true
    ),
    ARTISAN_GUILD(
        title = "Artisan Guild",
        propName = "Jeweled Chalice",
        roomSpot = "Archive Shelf",
        drawableName = "guild_prop_chalice",
        anchorX = 0.92f,
        anchorY = 0.44f,
        propWidthFraction = 0.10f
    )
}

/**
 * Resolved Guild Hall achievement displayed in the Guild Ledger sheet, with optional diegetic
 * prop metadata (`drawableName`, `anchorX`, `anchorY`) kept separate from UI chrome.
 */
data class GuildHallAchievement(
    val id: GuildHallAchievementId,
    val title: String = id.title,
    val propName: String = id.propName,
    val roomSpot: String = id.roomSpot,
    val isUnlocked: Boolean,
    val isFutureMilestone: Boolean = id.isFutureMilestone,
    val statusLabel: String,
    val detailText: String,
    val progressLabel: String? = null,
    val progressCurrent: Int? = null,
    val progressTarget: Int? = null,
    val progressDetail: String? = null,
    val unlockedAtEpochMs: Long? = null,
    val drawableName: String? = id.drawableName,
    val anchorX: Float = id.anchorX,
    val anchorY: Float = id.anchorY,
    val propWidthFraction: Float = id.propWidthFraction
) {
    val progressFraction: Float?
        get() = if (progressCurrent != null && progressTarget != null && progressTarget > 0) {
            (progressCurrent.toFloat() / progressTarget.toFloat()).coerceIn(0f, 1f)
        } else {
            null
        }
}

enum class GuildLedgerEntryKind {
    LEVEL_UP,
    HIT_MAX_LEVEL,
    RANK_CHANGE,
    JOINED,
    LEFT,
    ROSTER_COUNT,
    PROFESSION_MASTERY,
    SYNC
}

/**
 * One chronological entry in the Guild Ledger's Recent Ledger Entries timeline.
 */
data class GuildLedgerEntry(
    val id: String,
    val kind: GuildLedgerEntryKind,
    val title: String,
    val subtitle: String,
    val badgeLabel: String,
    val timestampEpochMs: Long? = null
)

/**
 * Snapshot and timeline payload backing the Guild Ledger bottom sheet (Guild's counterpart to
 * Campfire's Sketchbook), derived purely from cached guild, milestone, roster, and profession data.
 */
data class GuildLedgerSummary(
    val guildName: String? = null,
    val realmMetaLine: String? = null,
    val lastSyncedAtEpochMs: Long? = null,
    val syncCount: Int = 0,
    val maxedProfessionCount: Int = 0,
    val coveredPrimaryProfessionCount: Int = 0,
    val totalPrimaryProfessionCount: Int = 9,
    val nowMs: Long = 0L,
    val recentEntries: List<GuildLedgerEntry> = emptyList(),
    val permanentHistoryEntries: List<GuildChronicleDisplayEntry> = emptyList(),
    val totalPermanentHistoryCount: Int = 0,
    /** The story the oak footer tells right now, if any. */
    val story: GuildStory? = null
)

/**
 * Bounded Guild Lv 60 milestone tiers upgrading a single hall banner / brazier state
 * instead of spawning per-member clutter as the guild grows.
 */
enum class GuildSixtyMilestoneTier(
    val label: String,
    val bannerPropTitle: String,
    val brazierWarmth: Float,
    val bannerGlowAlpha: Float
) {
    /** 0 Lv 60 members: unlit timber hall banner. */
    NONE(
        label = "Timber Hall",
        bannerPropTitle = "Plain Timber Banner",
        brazierWarmth = 0.0f,
        bannerGlowAlpha = 0.0f
    ),

    /** 1–4 Lv 60 members: lit bronze brazier and warm hearth crest. */
    VANGUARD(
        label = "Vanguard",
        bannerPropTitle = "Bronze Brazier",
        brazierWarmth = 0.35f,
        bannerGlowAlpha = 0.14f
    ),

    /** 5–14 Lv 60 members: burnished gold raid-core banner. */
    RAID_CORE(
        label = "Raid Core",
        bannerPropTitle = "Gilded Raid Banner",
        brazierWarmth = 0.68f,
        bannerGlowAlpha = 0.24f
    ),

    /** 15+ Lv 60 members: radiant war-host banner and full brazier glow. */
    WAR_HOST(
        label = "War Host",
        bannerPropTitle = "Radiant War-Host Standard",
        brazierWarmth = 1.0f,
        bannerGlowAlpha = 0.34f
    );

    companion object {
        fun fromMaxLevelCount(maxLevelCount: Int): GuildSixtyMilestoneTier = when {
            maxLevelCount >= 15 -> WAR_HOST
            maxLevelCount >= 5 -> RAID_CORE
            maxLevelCount >= 1 -> VANGUARD
            else -> NONE
        }
    }
}

/**
 * Distinct, painterly Shiba Inu coat varieties assigned across the Guild Hall pack
 * so each dog feels like an individual guildmate rather than duplicated clones.
 */
enum class GuildShibaCoat(
    val label: String,
    val primaryHex: Long,
    val highlightHex: Long,
    val shadowHex: Long,
    val urajiroHex: Long,
    val muzzleMaskHex: Long,
    val innerEarHex: Long,
    val browPipHex: Long
) {
    RED_ORANGE(
        label = "Red",
        primaryHex = 0xFFD97E34,
        highlightHex = 0xFFF2A858,
        shadowHex = 0xFF8E4518,
        urajiroHex = 0xFFF8E5C4,
        muzzleMaskHex = 0xFFF8E5C4,
        innerEarHex = 0xFFE5A472,
        browPipHex = 0xFFFAEBD1
    ),
    BLACK_AND_TAN(
        label = "Black & Tan",
        primaryHex = 0xFF352F2C,
        highlightHex = 0xFF564B44,
        shadowHex = 0xFF1C1816,
        urajiroHex = 0xFFE5BA84,
        muzzleMaskHex = 0xFFDEAE72,
        innerEarHex = 0xFFC88F5A,
        browPipHex = 0xFFE8B574
    ),
    CREAM_WHITE(
        label = "Cream",
        primaryHex = 0xFFEBD9BC,
        highlightHex = 0xFFFAF0DC,
        shadowHex = 0xFFB89B75,
        urajiroHex = 0xFFFFF8EB,
        muzzleMaskHex = 0xFFFFF6E6,
        innerEarHex = 0xFFDAB48E,
        browPipHex = 0xFFFFFAF0
    ),
    SESAME(
        label = "Sesame",
        primaryHex = 0xFFA66638,
        highlightHex = 0xFFCC8950,
        shadowHex = 0xFF4D2E1B,
        urajiroHex = 0xFFEAD4B0,
        muzzleMaskHex = 0xFF5A3E2D,
        innerEarHex = 0xFFBD8258,
        browPipHex = 0xFFF0D8B2
    )
}

/**
 * In-world body postures & activities for Guild Hall Shibas.
 * Every posture focuses the dog's gaze on their work, prop, map, lantern, or hearth
 * rather than staring straight at the camera.
 */
enum class GuildShibaPosture(
    val activityLabel: String,
    val reactionHint: String,
    val isPosingForCamera: Boolean = false
) {
    STUDYING_WAR_MAP(
        activityLabel = "studying the war map and brass compass",
        reactionHint = "turns an ear and glances up from the war map"
    ),
    TENDING_CLASS_GEAR(
        activityLabel = "tending class gear on the oak bench",
        reactionHint = "gives its curled tail one short wag on the oak bench"
    ),
    WRITING_BY_LANTERN(
        activityLabel = "jotting ledger notes beside the brass lantern",
        reactionHint = "dips a paw to start two crisp ink strokes across the guild ledger"
    ),
    CURLED_BY_HEARTH(
        activityLabel = "curled up peacefully on the braided hearth rug",
        reactionHint = "flicks an ear sleepily in the warm firelight"
    )
}

/**
 * Fixed 3 prominent in-world activity stations around the Guild Hall oak war table & bench.
 * Coordinates use normalized 16:9 anchors calibrated to the clean dog-free tavern hall backdrop
 * so 3x roster growth never crowds the room.
 */
enum class GuildHallAnchorSlot(
    val slotIndex: Int,
    val spotLabel: String,
    val posture: GuildShibaPosture,
    val defaultCoat: GuildShibaCoat,
    val xFraction: Float,
    val yFraction: Float,
    val heightFraction: Float,
    val mirrorHorizontally: Boolean
) {
    MAP_TABLE(
        slotIndex = 0,
        spotLabel = "War Map Table",
        posture = GuildShibaPosture.STUDYING_WAR_MAP,
        defaultCoat = GuildShibaCoat.RED_ORANGE,
        xFraction = 0.658f,
        yFraction = 0.708f,
        heightFraction = 0.365f,
        mirrorHorizontally = false
    ),
    CRAFT_BENCH(
        slotIndex = 1,
        spotLabel = "Hearthside Bench",
        posture = GuildShibaPosture.TENDING_CLASS_GEAR,
        defaultCoat = GuildShibaCoat.BLACK_AND_TAN,
        xFraction = 0.228f,
        yFraction = 1.000f,
        heightFraction = 0.505f,
        mirrorHorizontally = false
    ),
    LANTERN_SIDE(
        slotIndex = 2,
        spotLabel = "Lantern Ledger",
        posture = GuildShibaPosture.WRITING_BY_LANTERN,
        defaultCoat = GuildShibaCoat.CREAM_WHITE,
        xFraction = 0.892f,
        yFraction = 0.775f,
        heightFraction = 0.380f,
        mirrorHorizontally = false
    );

    val glowCenterYFraction: Float
        get() = (yFraction - heightFraction * 0.42f).coerceIn(0.18f, 0.88f)
}

/**
 * Bounded background hearth Shiba seat (strictly capped at 1) resting on the braided rug
 * in front of the stone fireplace so larger rosters feel cozy without crowding the table.
 */
enum class GuildHearthBackgroundSeat(
    val seatIndex: Int,
    val spotLabel: String,
    val posture: GuildShibaPosture,
    val defaultCoat: GuildShibaCoat,
    val xFraction: Float,
    val yFraction: Float,
    val heightFraction: Float,
    val mirrorHorizontally: Boolean
) {
    HEARTH_RUG(
        seatIndex = 0,
        spotLabel = "Hearth Rug",
        posture = GuildShibaPosture.CURLED_BY_HEARTH,
        defaultCoat = GuildShibaCoat.SESAME,
        xFraction = 0.492f,
        yFraction = 0.675f,
        heightFraction = 0.195f,
        mirrorHorizontally = false
    )
}

/**
 * One subtle background Shiba resting near the stone hearth (strictly capped at 1).
 */
data class GuildHallBackgroundShiba(
    val seat: GuildHearthBackgroundSeat,
    val coat: GuildShibaCoat,
    val posture: GuildShibaPosture = seat.posture
)

/**
 * Per-anchor progression tier occupying the exact same anchor spot with a richer glow at Lv 60.
 */
enum class GuildAnchorPropTier {
    LEVELING,
    ENDGAME_60
}

/**
 * Subtle, in-world painterly prop identity and light palette for each Classic class.
 */
data class GuildClassPropSpec(
    val wowClass: WowClass,
    val levelingPropName: String,
    val endgamePropName: String,
    val coreHex: Long,
    val rimHex: Long
) {
    fun propNameFor(tier: GuildAnchorPropTier): String = when (tier) {
        GuildAnchorPropTier.LEVELING -> levelingPropName
        GuildAnchorPropTier.ENDGAME_60 -> endgamePropName
    }
}

/**
 * One member selected into one of the 3 fixed Guild Hall activity stations.
 */
data class GuildHallAnchorMember(
    val slot: GuildHallAnchorSlot,
    val member: GuildRosterMemberSnapshot,
    val resolvedMember: ResolvedGuildMember?,
    val wowClass: WowClass?,
    val propTier: GuildAnchorPropTier,
    val propName: String,
    val verifiedLevel: Int,
    val syncLevelDelta: Int,
    val recentActivityEpochMs: Long,
    val gearProgressionScore: Int,
    val effectiveRankOrder: Int,
    val coat: GuildShibaCoat = GuildShibaCoat.RED_ORANGE,
    val posture: GuildShibaPosture = slot.posture,
    /** What the ledger holds on them, shown when the plaque is tapped. */
    val familiarFact: String? = null
) {
    val shortName: String
        get() = member.name.trim().substringBefore(' ').ifBlank { member.name }

    val levelBadge: String
        get() = if (verifiedLevel in 1..60) "Lv $verifiedLevel" else "Lv ?"
}

/**
 * Local time-of-day ambient lighting mood for the Guild Hall window and hearth.
 */
enum class GuildHallTimeAmbience(
    val label: String,
    val windowCoolness: Float,
    val hearthWarmthBoost: Float
) {
    DAWN(label = "Dawn", windowCoolness = 0.22f, hearthWarmthBoost = 0.18f),
    DAY(label = "Day", windowCoolness = 0.08f, hearthWarmthBoost = 0.06f),
    DUSK_EVENING(label = "Evening", windowCoolness = 0.28f, hearthWarmthBoost = 0.26f),
    LATE_NIGHT(label = "Late night", windowCoolness = 0.62f, hearthWarmthBoost = 0.14f)
}

/**
 * Complete reactive UI model for the multi-layered Guild Hall visual scene.
 * Strictly bounded to [GuildHallSceneResolver.MAX_ANCHORS] (3) prominent class-styled anchor
 * Shibas plus at most [GuildHallSceneResolver.MAX_BACKGROUND_HEARTH_SHIBAS] (1) subtle background
 * hearth Shiba regardless of roster size.
 */
data class GuildHallSceneState(
    val guildName: String?,
    val activityState: GuildHallActivityState,
    val activityReason: GuildHallActivityReason,
    val statusCaption: String,
    val anchors: List<GuildHallAnchorMember>,
    val backgroundHearthSeats: List<GuildHearthBackgroundSeat> = emptyList(),
    val backgroundShibas: List<GuildHallBackgroundShiba> = emptyList(),
    val maxLevelCount: Int,
    val totalMemberCount: Int,
    val sixtyTier: GuildSixtyMilestoneTier,
    val timeAmbience: GuildHallTimeAmbience,
    val syncFreshness: Float,
    val ambientWarmth: Float,
    val twilightCoolness: Float,
    /** Latest confirmed guildmate level-up in stored history (supplies the single painted ledger bookmark). */
    val latestConfirmedLevelUp: GuildLevelUpEvent? = null,
    /** Independent Guild Hall acknowledgement key so Campfire and Guild Hall never prematurely consume each other. */
    val levelUpSeenKey: String? = null,
    /** True when the latest confirmed level-up is still within the existing celebration freshness window (24h). */
    val isFreshLevelUpForCelebration: Boolean = false,
    /** True only when a fresh confirmed level-up has not yet been seen in the Guild Hall. */
    val hasPendingLevelUpCelebration: Boolean = false,
    /** Interactive achievement milestones surfaced in the Guild Ledger sheet. */
    val achievements: List<GuildHallAchievement> = emptyList(),
    /** Stable token advancing whenever a fresh guild sync completes, used to trigger brief EVENT_AWAKE reaction. */
    val syncEventToken: String? = null,
    /** Snapshot metadata & recent logbook entries backing the Guild Ledger sheet. */
    val ledgerSummary: GuildLedgerSummary = GuildLedgerSummary(),
    /** One quiet ledger note for the oak footer; null without a Chronicle. */
    val familiarLine: String? = null
) {
    val isActiveHall: Boolean
        get() = activityState == GuildHallActivityState.ACTIVE

    /** True whenever cached history holds a confirmed guildmate level-up to mark with a single painted bookmark. */
    val hasLedgerBookmark: Boolean
        get() = latestConfirmedLevelUp != null

    val unlockedAchievementCount: Int
        get() = achievements.count { it.isUnlocked }

    /**
     * Total Shibas rendered in the room:
     * - When anchors are present: up to 3 prominent class-styled Shibas + up to 1 subtle hearth Shiba (max 4).
     * - When no roster is loaded yet: 1 quiet Maru studying the war map at the table.
     */
    val totalShibaCount: Int
        get() = if (anchors.isEmpty()) 1 else anchors.size + backgroundShibas.size
}

object GuildHallSceneResolver {

    const val MAX_ANCHORS = 3
    const val MAX_BACKGROUND_HEARTH_SHIBAS = 1
    const val RECENT_SYNC_ACTIVE_WINDOW_MS = 15 * 60_000L
    const val ACTIVITY_EVENT_WINDOW_MS = 24 * 60 * 60_000L
    /** Reuses the existing 24-hour guild level-up freshness window for live ledger celebrations. */
    const val LEVEL_UP_CELEBRATION_WINDOW_MS = GuildLedger.CAMPFIRE_LEVEL_UP_EXPIRY_MS
    private const val HALL_LEVEL_UP_SEEN_PREFIX = "guild_hall_levelup|"
    private val CLASSIC_PRIMARY_PROFESSIONS = setOf(
        "Alchemy",
        "Blacksmithing",
        "Enchanting",
        "Engineering",
        "Herbalism",
        "Leatherworking",
        "Mining",
        "Skinning",
        "Tailoring"
    )

    /**
     * Stable, Guild-Hall-scoped acknowledgement key derived from [GuildLevelUpEvent.arrivalKey].
     * Kept distinct from Campfire's raw [GuildLevelUpEvent.arrivalKey] so a level-up first noticed
     * on Campfire still celebrates once in the Guild Hall (and vice versa).
     */
    fun guildHallLevelUpSeenKey(event: GuildLevelUpEvent): String =
        "$HALL_LEVEL_UP_SEEN_PREFIX${event.arrivalKey}"

    private val classPropSpecs: Map<WowClass, GuildClassPropSpec> = mapOf(
        WowClass.WARRIOR to GuildClassPropSpec(
            wowClass = WowClass.WARRIOR,
            levelingPropName = "Iron Buckler",
            endgamePropName = "Warlord's Blade",
            coreHex = 0xFFD9B28B,
            rimHex = 0xFFC79C6E
        ),
        WowClass.PALADIN to GuildClassPropSpec(
            wowClass = WowClass.PALADIN,
            levelingPropName = "Silver Libram",
            endgamePropName = "Sanctified Hammer",
            coreHex = 0xFFFFD88A,
            rimHex = 0xFFF58CBA
        ),
        WowClass.HUNTER to GuildClassPropSpec(
            wowClass = WowClass.HUNTER,
            levelingPropName = "Ashwood Quiver",
            endgamePropName = "Stalker's Bow",
            coreHex = 0xFFB5E08A,
            rimHex = 0xFF7FA858
        ),
        WowClass.ROGUE to GuildClassPropSpec(
            wowClass = WowClass.ROGUE,
            levelingPropName = "Dagger Roll",
            endgamePropName = "Shadowfang Blades",
            coreHex = 0xFFFFF08A,
            rimHex = 0xFFD4B546
        ),
        WowClass.PRIEST to GuildClassPropSpec(
            wowClass = WowClass.PRIEST,
            levelingPropName = "Candle Censer",
            endgamePropName = "Benediction Halo",
            coreHex = 0xFFFFF6DC,
            rimHex = 0xFFE6D4A8
        ),
        WowClass.SHAMAN to GuildClassPropSpec(
            wowClass = WowClass.SHAMAN,
            levelingPropName = "Carved Fetish",
            endgamePropName = "Stormcall Totem",
            coreHex = 0xFF66C8FF,
            rimHex = 0xFF1F7AE0
        ),
        WowClass.MAGE to GuildClassPropSpec(
            wowClass = WowClass.MAGE,
            levelingPropName = "Spell Scroll",
            endgamePropName = "Arcane Focus",
            coreHex = 0xFF7FD9FF,
            rimHex = 0xFF3FA6E8
        ),
        WowClass.WARLOCK to GuildClassPropSpec(
            wowClass = WowClass.WARLOCK,
            levelingPropName = "Tattered Grimoire",
            endgamePropName = "Bound Soul Shard",
            coreHex = 0xFFB89EFF,
            rimHex = 0xFF7E66D4
        ),
        WowClass.DRUID to GuildClassPropSpec(
            wowClass = WowClass.DRUID,
            levelingPropName = "Moonleaf Sprig",
            endgamePropName = "Cenarion Staff",
            coreHex = 0xFFFFAD5C,
            rimHex = 0xFFD97222
        )
    )

    fun propSpecFor(wowClass: WowClass): GuildClassPropSpec =
        classPropSpecs.getValue(wowClass)

    fun resolveTimeAmbience(
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): GuildHallTimeAmbience {
        val hour = Calendar.getInstance(timeZone).apply { timeInMillis = nowMs }.get(Calendar.HOUR_OF_DAY)
        return when (hour) {
            in 5..8 -> GuildHallTimeAmbience.DAWN
            in 9..16 -> GuildHallTimeAmbience.DAY
            in 17..21 -> GuildHallTimeAmbience.DUSK_EVENING
            else -> GuildHallTimeAmbience.LATE_NIGHT
        }
    }

    /**
     * Smoothly decays freshness in `0f..1f` over 24 hours from the last verified guild check.
     */
    fun computeSyncFreshness(lastCheckedAtEpochMs: Long?, nowMs: Long): Float {
        if (lastCheckedAtEpochMs == null || lastCheckedAtEpochMs <= 0L) return 0f
        val ageMs = (nowMs - lastCheckedAtEpochMs).coerceAtLeast(0L)
        return when {
            ageMs <= 5 * 60_000L -> 1.0f
            ageMs <= 60 * 60_000L -> 0.85f - 0.25f * ((ageMs - 5 * 60_000L).toFloat() / (55 * 60_000L))
            ageMs <= 6 * 60 * 60_000L -> 0.60f - 0.30f * ((ageMs - 60 * 60_000L).toFloat() / (5 * 60 * 60_000L))
            ageMs <= 24 * 60 * 60_000L -> 0.30f - 0.22f * ((ageMs - 6 * 60 * 60_000L).toFloat() / (18 * 60 * 60_000L))
            else -> 0.06f
        }.coerceIn(0f, 1f)
    }

    /**
     * Deterministic preferred coat affinity per WoW class so each member feels tailored,
     * while the pack selector guarantees every visible Shiba wears a distinct coat color.
     */
    internal fun preferredCoatFor(wowClass: WowClass?, memberSlug: String): GuildShibaCoat = when (wowClass) {
        WowClass.SHAMAN, WowClass.DRUID, WowClass.HUNTER -> GuildShibaCoat.RED_ORANGE
        WowClass.ROGUE, WowClass.WARLOCK, WowClass.WARRIOR -> GuildShibaCoat.BLACK_AND_TAN
        WowClass.PRIEST, WowClass.PALADIN, WowClass.MAGE -> GuildShibaCoat.CREAM_WHITE
        null -> {
            val entries = GuildShibaCoat.entries
            entries[Math.floorMod(memberSlug.hashCode(), entries.size)]
        }
    }

    /**
     * Builds the deterministic, bounded Guild Hall visual scene state from the current guild record,
     * resolved roster members, and clock.
     */
    fun resolve(
        guild: FollowedGuildRecord?,
        resolvedMembers: List<ResolvedGuildMember>,
        ownedCharacters: List<ForeverCharacter> = emptyList(),
        isSyncingGuild: Boolean = false,
        nowMs: Long,
        timeZone: TimeZone = TimeZone.getDefault(),
        activeCharacterName: String? = null,
        acknowledgedArrivalKeys: Set<String> = emptySet(),
        guildChronicle: GuildChronicleGuildRecord? = null,
        pairedMemberSlug: String? = null,
        /** False for a guild that was only picked by hand: its pages are there to read, but it gets no stories. */
        isActiveCharactersGuild: Boolean = true
    ): GuildHallSceneState {
        val timeAmbience = resolveTimeAmbience(nowMs, timeZone)
        val lastCheckedMs = guild?.lastCheckedAtEpochMs ?: guild?.latest?.observedAtEpochMs
        val syncFreshness = if (isSyncingGuild) 1.0f else computeSyncFreshness(lastCheckedMs, nowMs)

        if (guild == null) {
            return GuildHallSceneState(
                guildName = null,
                activityState = GuildHallActivityState.QUIET,
                activityReason = GuildHallActivityReason.QUIET,
                statusCaption = "Quiet Hall · ${timeAmbience.label}",
                anchors = emptyList(),
                backgroundHearthSeats = emptyList(),
                backgroundShibas = emptyList(),
                maxLevelCount = 0,
                totalMemberCount = 0,
                sixtyTier = GuildSixtyMilestoneTier.NONE,
                timeAmbience = timeAmbience,
                syncFreshness = 0f,
                ambientWarmth = (0.30f + timeAmbience.hearthWarmthBoost * 0.4f).coerceIn(0f, 1f),
                twilightCoolness = (timeAmbience.windowCoolness + 0.20f).coerceIn(0f, 1f),
                achievements = resolveAchievements(
                    guild = null,
                    resolvedMembers = emptyList(),
                    rosterMembers = emptyList(),
                    coreAnchors = emptyList(),
                    totalMemberCount = 0,
                    maxLevelCount = 0,
                    latestConfirmedLevelUp = null,
                    lastCheckedMs = null
                ),
                syncEventToken = null,
                ledgerSummary = GuildLedgerSummary(
                    totalPrimaryProfessionCount = CLASSIC_PRIMARY_PROFESSIONS.size,
                    nowMs = nowMs
                )
            )
        }

        val latestSnapshot = guild.latest
        val previousBySlug = guild.previous?.members.orEmpty().associateBy { it.normalizedSlug }
        val resolvedBySlug = resolvedMembers.associateBy { it.member.normalizedSlug }
        val ownedByLowerName = ownedCharacters.associateBy { it.name.trim().lowercase(Locale.ROOT) }

        val recentMilestones24h = guild.recentMilestones(nowMs, maxAgeMs = ACTIVITY_EVENT_WINDOW_MS)
        val recentMilestones7d = guild.recentMilestones(nowMs)

        val latestMilestoneBySlug = mutableMapOf<String, GuildMilestone>()
        recentMilestones7d.forEach { milestone ->
            val slug = milestone.characterSlug?.trim()?.lowercase(Locale.ROOT).orEmpty()
            if (slug.isBlank()) return@forEach
            val existing = latestMilestoneBySlug[slug]
            val newTs = milestone.detectedAtMillis ?: 0L
            val oldTs = existing?.detectedAtMillis ?: -1L
            if (existing == null || newTs > oldTs) {
                latestMilestoneBySlug[slug] = milestone
            }
        }

        // Source member list: prefer reconciled resolvedMembers, fall back to latest snapshot members.
        val rosterMembers: List<GuildRosterMemberSnapshot> = when {
            resolvedMembers.isNotEmpty() -> resolvedMembers.map { it.member }
            latestSnapshot != null -> latestSnapshot.members
            else -> emptyList()
        }

        // Deterministic 5-tier candidate ranking
        val rankedCandidates = rosterMembers.map { member ->
            val slug = member.normalizedSlug
            val resolved = resolvedBySlug[slug]
            val ownedMatch = ownedByLowerName[member.name.trim().lowercase(Locale.ROOT)]
            val verifiedLevel = member.level.takeIf { it in 1..60 }
                ?: ownedMatch?.level?.takeIf { it in 1..60 }
                ?: 0

            // Tier 2: recent activity / sync delta
            val prevLevel = previousBySlug[slug]?.level?.takeIf { it in 1..60 }
            val snapshotDelta = if (verifiedLevel in 1..60 && prevLevel != null && verifiedLevel > prevLevel) {
                verifiedLevel - prevLevel
            } else 0
            val milestone = latestMilestoneBySlug[slug]
            val milestoneDelta = if (milestone?.fromLevel != null && milestone.toLevel != null && milestone.toLevel > milestone.fromLevel) {
                milestone.toLevel - milestone.fromLevel
            } else 0
            val syncLevelDelta = maxOf(snapshotDelta, milestoneDelta)

            val milestoneTs = milestone?.detectedAtMillis?.takeIf { it > 0L } ?: 0L
            val profileChangeTs = resolved?.lastObservedChangeMs?.takeIf { it > 0L } ?: 0L
            val lastSeenTs = member.lastSeenEpochMs?.takeIf { it > 0L } ?: 0L
            val recentActivityEpochMs = maxOf(milestoneTs, profileChangeTs, lastSeenTs)

            // Tier 3: equipped gear progression / Armory score
            val ilvl = member.averageItemLevel?.takeIf { it > 0 }
                ?: ownedMatch?.averageItemLevel?.takeIf { it > 0 }
                ?: 0
            val maxProfSkill = resolved?.professions?.maxOfOrNull { it.skillPoints } ?: 0
            val specBonus = if (!resolved?.verifiedSpec.isNullOrBlank()) 50 else 0
            val armoryBonus = if (member.hasPublicArmoryProfile) 10 else 0
            val gearProgressionScore = (ilvl * 1000) + maxProfSkill + specBonus + armoryBonus

            // Tier 4: guild rank (0 = Guild Master highest; unknown < 0 sorted last)
            val effectiveRankOrder = if (member.rankId >= 0) member.rankId else Int.MAX_VALUE

            RankedHallCandidate(
                member = member,
                resolved = resolved,
                verifiedLevel = verifiedLevel,
                syncLevelDelta = syncLevelDelta,
                recentActivityEpochMs = recentActivityEpochMs,
                isOnline = member.isOnline == true,
                gearProgressionScore = gearProgressionScore,
                effectiveRankOrder = effectiveRankOrder
            )
        }.sortedWith(
            compareByDescending<RankedHallCandidate> { it.verifiedLevel }
                .thenByDescending { it.syncLevelDelta }
                .thenByDescending { it.recentActivityEpochMs }
                .thenByDescending { if (it.isOnline) 1 else 0 }
                .thenByDescending { it.gearProgressionScore }
                .thenBy { it.effectiveRankOrder }
                .thenBy { it.member.name.trim().lowercase(Locale.ROOT) }
                .thenBy { it.member.normalizedSlug }
        )

        // Bounded 3-slot assignment: #1 overall in Slot 1, then distinct-class preference for Slots 2 & 3
        val topThree = selectBoundedDiverseAnchors(rankedCandidates)
        // The paired partner gets a seat while they're on this roster.
        val partnerSlug = pairedMemberSlug?.trim()?.lowercase(Locale.ROOT)
            ?.takeIf { slug -> guildChronicle?.members?.get(slug)?.isCurrentlyInRoster != false }
        val selected = (if (partnerSlug == null) topThree else selectBoundedDiverseAnchors(rankedCandidates, partnerSlug))
            .map { anchor ->
                anchor.copy(
                    familiarFact = GuildFamiliarity.plaqueFact(guildChronicle, anchor.member.normalizedSlug, anchor.shortName)
                )
            }

        val maxLevelCount = rosterMembers.count { it.hasVerifiedLevel && it.level >= 60 }
        val totalMemberCount = maxOf(latestSnapshot?.memberCount ?: 0, rosterMembers.size)
        val sixtyTier = GuildSixtyMilestoneTier.fromMaxLevelCount(maxLevelCount)

        // Quiet Hall vs. Active Hall determination
        val hasRecentLevelUp = recentMilestones24h.any {
            it.kind == GuildMilestoneKind.LEVEL_UP || it.kind == GuildMilestoneKind.HIT_MAX_LEVEL
        }
        val hasRecentRosterEvent = recentMilestones24h.isNotEmpty()
        val hasRecentMemberChange = resolvedMembers.any { r ->
            val ts = r.lastObservedChangeMs
            ts != null && ts > 0L && (nowMs - ts) in 0L..ACTIVITY_EVENT_WINDOW_MS
        }
        val hasRecentSync = lastCheckedMs != null &&
            lastCheckedMs > 0L &&
            (nowMs - lastCheckedMs) in 0L..RECENT_SYNC_ACTIVE_WINDOW_MS &&
            guild.syncCount >= 1

        val activityReason = when {
            isSyncingGuild -> GuildHallActivityReason.SYNCING
            hasRecentLevelUp -> GuildHallActivityReason.LEVEL_UP
            hasRecentRosterEvent -> GuildHallActivityReason.ROSTER_MILESTONE
            hasRecentMemberChange -> GuildHallActivityReason.RECENT_MEMBER_ACTIVITY
            hasRecentSync -> GuildHallActivityReason.RECENT_SYNC
            else -> GuildHallActivityReason.QUIET
        }
        val activityState = if (activityReason == GuildHallActivityReason.QUIET) {
            GuildHallActivityState.QUIET
        } else {
            GuildHallActivityState.ACTIVE
        }

        val statusCaption = when (activityState) {
            GuildHallActivityState.ACTIVE -> {
                if (activityReason == GuildHallActivityReason.LEVEL_UP) {
                    "Active Hall · ${timeAmbience.label}"
                } else {
                    "Active Hall · ${activityReason.caption}"
                }
            }
            GuildHallActivityState.QUIET -> "Quiet Hall · ${timeAmbience.label}"
        }

        val baseWarmth = if (activityState == GuildHallActivityState.ACTIVE) 0.74f else 0.34f
        val ambientWarmth = (
            baseWarmth +
                syncFreshness * 0.14f +
                timeAmbience.hearthWarmthBoost * 0.35f +
                sixtyTier.brazierWarmth * 0.12f
            ).coerceIn(0.20f, 1.0f)

        val staleCooling = (1.0f - syncFreshness) * 0.28f
        val quietBoost = if (activityState == GuildHallActivityState.QUIET) 0.14f else 0.0f
        val twilightCoolness = (timeAmbience.windowCoolness + staleCooling + quietBoost).coerceIn(0.05f, 0.85f)

        val backgroundCount = if (totalMemberCount >= 4) MAX_BACKGROUND_HEARTH_SHIBAS else 0
        val backgroundHearthSeats = GuildHearthBackgroundSeat.entries.take(backgroundCount)
        val usedCoats = selected.mapTo(mutableSetOf()) { it.coat }
        val backgroundShibas = backgroundHearthSeats.map { seat ->
            val bgCoat = if (seat.defaultCoat !in usedCoats) {
                seat.defaultCoat
            } else {
                GuildShibaCoat.entries.firstOrNull { it !in usedCoats } ?: seat.defaultCoat
            }
            usedCoats += bgCoat
            GuildHallBackgroundShiba(
                seat = seat,
                coat = bgCoat,
                posture = seat.posture
            )
        }

        // Latest confirmed guildmate level-up from stored history (works for any guildmate, even
        // one without a visible dog or detected on Campfire first).
        val recentConfirmedLevelUp = GuildLedger.latestGuildmateLevelUp(
            guild = guild,
            nowMs = nowMs,
            activeCharacterName = activeCharacterName,
            maxAgeMs = GuildLedger.MILESTONE_EXPIRY_MS
        )
        val latestConfirmedLevelUp = recentConfirmedLevelUp
            ?: guildChronicle?.let { GuildChronicle.latestConfirmedGuildmateLevelUp(it, activeCharacterName) }
        val levelUpSeenKey = latestConfirmedLevelUp?.let(::guildHallLevelUpSeenKey)
        val isFreshLevelUpForCelebration = latestConfirmedLevelUp != null &&
            latestConfirmedLevelUp.observedAtEpochMs > 0L &&
            (nowMs - latestConfirmedLevelUp.observedAtEpochMs) in 0L..LEVEL_UP_CELEBRATION_WINDOW_MS
        val hasPendingLevelUpCelebration = isFreshLevelUpForCelebration &&
            levelUpSeenKey != null &&
            levelUpSeenKey !in acknowledgedArrivalKeys

        val achievements = resolveAchievements(
            guild = guild,
            resolvedMembers = resolvedMembers,
            rosterMembers = rosterMembers,
            // Not the seated three: a lower-level partner must not take back a "core" achievement.
            coreAnchors = topThree,
            totalMemberCount = totalMemberCount,
            maxLevelCount = maxLevelCount,
            latestConfirmedLevelUp = latestConfirmedLevelUp,
            lastCheckedMs = lastCheckedMs,
            guildChronicle = guildChronicle
        )
        val story = if (isActiveCharactersGuild) {
            GuildStories.storyFor(guildChronicle, activeCharacterName, recentConfirmedLevelUp, nowMs, timeZone)
        } else {
            null
        }
        val ledgerSummary = resolveLedgerSummary(
            guild = guild,
            resolvedMembers = resolvedMembers,
            totalMemberCount = totalMemberCount,
            lastCheckedMs = lastCheckedMs,
            nowMs = nowMs,
            guildChronicle = guildChronicle
        ).copy(story = story)
        val syncEventToken = if (guild.syncCount >= 1 || (lastCheckedMs != null && lastCheckedMs > 0L)) {
            "${guild.guildKey}|${guild.syncCount}|${lastCheckedMs ?: 0L}"
        } else {
            null
        }

        return GuildHallSceneState(
            guildName = guild.name,
            activityState = activityState,
            activityReason = activityReason,
            statusCaption = statusCaption,
            anchors = selected,
            backgroundHearthSeats = backgroundHearthSeats,
            backgroundShibas = backgroundShibas,
            maxLevelCount = maxLevelCount,
            totalMemberCount = totalMemberCount,
            sixtyTier = sixtyTier,
            timeAmbience = timeAmbience,
            syncFreshness = syncFreshness,
            ambientWarmth = ambientWarmth,
            twilightCoolness = twilightCoolness,
            latestConfirmedLevelUp = latestConfirmedLevelUp,
            levelUpSeenKey = levelUpSeenKey,
            isFreshLevelUpForCelebration = isFreshLevelUpForCelebration,
            hasPendingLevelUpCelebration = hasPendingLevelUpCelebration,
            achievements = achievements,
            syncEventToken = syncEventToken,
            ledgerSummary = ledgerSummary,
            familiarLine = story?.line
                ?: GuildFamiliarity.hallLine(guildChronicle, activeCharacterName, recentConfirmedLevelUp, nowMs)
        )
    }

    internal fun resolveAchievements(
        guild: FollowedGuildRecord?,
        resolvedMembers: List<ResolvedGuildMember>,
        rosterMembers: List<GuildRosterMemberSnapshot> = resolvedMembers.map { it.member },
        coreAnchors: List<GuildHallAnchorMember> = emptyList(),
        totalMemberCount: Int,
        maxLevelCount: Int,
        latestConfirmedLevelUp: GuildLevelUpEvent?,
        lastCheckedMs: Long?,
        guildChronicle: GuildChronicleGuildRecord? = null
    ): List<GuildHallAchievement> {
        val latestObservedEpochMs = guild?.latest?.observedAtEpochMs?.takeIf { it > 0L }
            ?: lastCheckedMs?.takeIf { it > 0L }

        // 1. First Ledger Sync (wired to real guild sync history)
        val hasSynced = guild != null && (guild.syncCount >= 1 || (lastCheckedMs != null && lastCheckedMs > 0L) || guildChronicle != null)
        val syncsLogged = if (hasSynced) maxOf(guild?.syncCount ?: 0, 1) else 0
        val firstSyncEpochMs = if (hasSynced) {
            listOfNotNull(
                guildChronicle?.firstObservedEpochMs?.takeIf { it > 0L },
                guild?.baseline?.observedAtEpochMs?.takeIf { it > 0L },
                guild?.followedAtEpochMs?.takeIf { it > 0L },
                lastCheckedMs?.takeIf { it > 0L }
            ).minOrNull()
        } else {
            null
        }
        val firstLedgerSync = GuildHallAchievement(
            id = GuildHallAchievementId.FIRST_LEDGER_SYNC,
            isUnlocked = hasSynced,
            statusLabel = if (hasSynced) "Unlocked" else "Locked",
            progressLabel = if (hasSynced) "$syncsLogged sync${if (syncsLogged == 1) "" else "s"} logged" else "0 / 1 sync",
            progressCurrent = if (hasSynced) 1 else 0,
            progressTarget = 1,
            unlockedAtEpochMs = firstSyncEpochMs,
            detailText = if (hasSynced) {
                "Wax-sealed ledger placed on the war table after $syncsLogged verified guild sync${if (syncsLogged == 1) "" else "s"}."
            } else {
                "Sync your followed guild once to place the wax-sealed ledger on the war table."
            }
        )

        // 2. Founding Pack (wired to real guild roster count >= 3)
        val hasFoundingPack = totalMemberCount >= 3
        val foundingPack = GuildHallAchievement(
            id = GuildHallAchievementId.FOUNDING_PACK,
            isUnlocked = hasFoundingPack,
            statusLabel = if (hasFoundingPack) "Unlocked" else "Locked",
            progressLabel = if (hasFoundingPack) "$totalMemberCount members" else "$totalMemberCount / 3 members",
            progressCurrent = totalMemberCount.coerceIn(0, 3),
            progressTarget = 3,
            unlockedAtEpochMs = if (hasFoundingPack) latestObservedEpochMs else null,
            detailText = if (hasFoundingPack) {
                "$totalMemberCount guildmates gathered beneath the hanging hall pennant."
            } else {
                "Gather at least 3 members in your guild roster to hang the pennant on the stone wall."
            }
        )

        // 3. Master Crafter (wired to confirmed 300/300 professions across resolved members and permanent chronicle)
        val maxedByMemberAndProf = LinkedHashMap<Pair<String, String>, Pair<String, String>>()
        val maxedPrimaryNames = mutableSetOf<String>()
        var highestSkill = 0
        var earliestCrafterMasteredMs: Long? = null
        resolvedMembers.forEach { resolved ->
            val memberName = resolved.member.name.trim().ifBlank { resolved.member.normalizedSlug }
            val memberSlug = resolved.member.normalizedSlug.ifBlank { memberName.lowercase(Locale.ROOT) }
            var memberHasMaxed = false
            resolved.professions.forEach { prof ->
                val canon = GuildPlanning.canonicalProfessionName(prof.name).ifBlank { prof.name.trim() }
                if (prof.skillPoints > highestSkill) {
                    highestSkill = prof.skillPoints
                }
                if (prof.skillPoints >= 300 && canon.isNotBlank()) {
                    memberHasMaxed = true
                    maxedByMemberAndProf[memberSlug to canon.lowercase(Locale.ROOT)] = memberName to canon
                    if (canon in CLASSIC_PRIMARY_PROFESSIONS) {
                        maxedPrimaryNames += canon
                    }
                }
            }
            if (memberHasMaxed) {
                val ts = resolved.profileLastCheckedAtEpochMs?.takeIf { it > 0L }
                if (ts != null && (earliestCrafterMasteredMs == null || ts < earliestCrafterMasteredMs!!)) {
                    earliestCrafterMasteredMs = ts
                }
            }
        }
        val chronicleMasteries = guildChronicle?.let { GuildChronicle.masteredProfessionEvents(it) }.orEmpty()
        chronicleMasteries.forEach { ev ->
            val rawProf = ev.professionName?.takeIf { it.isNotBlank() } ?: return@forEach
            val canon = GuildPlanning.canonicalProfessionName(rawProf).ifBlank { rawProf.trim() }
            val memberName = ev.characterName?.takeIf { it.isNotBlank() }
                ?: ev.characterSlug?.takeIf { it.isNotBlank() }
                ?: return@forEach
            val memberSlug = ev.characterSlug?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
                ?: memberName.lowercase(Locale.ROOT)
            val key = memberSlug to canon.lowercase(Locale.ROOT)
            if (key !in maxedByMemberAndProf) {
                maxedByMemberAndProf[key] = memberName to canon
            }
            if (canon in CLASSIC_PRIMARY_PROFESSIONS) {
                maxedPrimaryNames += canon
            }
            val ts = ev.observedAtEpochMs.takeIf { it > 0L }
            if (ts != null && (earliestCrafterMasteredMs == null || ts < earliestCrafterMasteredMs!!)) {
                earliestCrafterMasteredMs = ts
            }
        }
        val sortedMaxed = maxedByMemberAndProf.values.sortedWith(
            compareBy<Pair<String, String>> { it.first.lowercase(Locale.ROOT) }.thenBy { it.second }
        )
        val hasMasterCrafter = sortedMaxed.isNotEmpty()
        val masterCrafter = GuildHallAchievement(
            id = GuildHallAchievementId.MASTER_CRAFTER,
            isUnlocked = hasMasterCrafter,
            statusLabel = if (hasMasterCrafter) "Unlocked" else "Locked",
            progressLabel = if (hasMasterCrafter) "${sortedMaxed.size} at 300/300" else "$highestSkill / 300 max",
            progressCurrent = if (hasMasterCrafter) 300 else highestSkill.coerceIn(0, 300),
            progressTarget = 300,
            unlockedAtEpochMs = if (hasMasterCrafter) (earliestCrafterMasteredMs ?: lastCheckedMs?.takeIf { it > 0L }) else null,
            detailText = if (hasMasterCrafter) {
                val (crafterName, profName) = sortedMaxed.first()
                if (sortedMaxed.size == 1) {
                    "$crafterName reached 300/300 $profName, placing the glowing flask on the desk."
                } else {
                    "${sortedMaxed.size} guild professions at 300/300 (led by $crafterName's $profName)."
                }
            } else {
                "Reach 300/300 in any profession on a guild member and refresh their Armory profile."
            }
        )

        // 4. First Milestone (wired to first recorded non-baseline level-up milestone)
        val anyLevelUpMilestone: GuildMilestone? = guild?.lastMilestones?.firstOrNull {
            it.kind == GuildMilestoneKind.LEVEL_UP || it.kind == GuildMilestoneKind.HIT_MAX_LEVEL
        }
        val earliestChronicleLevel = guildChronicle?.let { GuildChronicle.earliestConfirmedLevelUpEvent(it) }
        val hasFirstMilestone = latestConfirmedLevelUp != null || anyLevelUpMilestone != null || earliestChronicleLevel != null
        val firstMilestoneEpochMs = earliestChronicleLevel?.observedAtEpochMs?.takeIf { it > 0L }
            ?: latestConfirmedLevelUp?.observedAtEpochMs?.takeIf { it > 0L }
            ?: anyLevelUpMilestone?.effectiveDetectedAtMillis(guild?.lastMilestonesObservedAtEpochMs ?: lastCheckedMs)
        val firstMilestone = GuildHallAchievement(
            id = GuildHallAchievementId.FIRST_MILESTONE,
            isUnlocked = hasFirstMilestone,
            statusLabel = if (hasFirstMilestone) "Unlocked" else "Locked",
            progressLabel = when {
                latestConfirmedLevelUp != null -> latestConfirmedLevelUp.levelChangeLabel
                earliestChronicleLevel?.fromLevel != null && earliestChronicleLevel.toLevel != null ->
                    "Lv ${earliestChronicleLevel.fromLevel} → ${earliestChronicleLevel.toLevel}"
                anyLevelUpMilestone != null || earliestChronicleLevel != null -> "Level-up logged"
                else -> "0 / 1 level-up"
            },
            progressCurrent = if (hasFirstMilestone) 1 else 0,
            progressTarget = 1,
            unlockedAtEpochMs = if (hasFirstMilestone) firstMilestoneEpochMs else null,
            detailText = when {
                latestConfirmedLevelUp != null -> "Hearth candle lit for ${latestConfirmedLevelUp.memberName} (${latestConfirmedLevelUp.levelChangeLabel})."
                earliestChronicleLevel != null -> "Hearth candle lit: ${earliestChronicleLevel.headline}."
                anyLevelUpMilestone != null -> "Hearth candle lit: ${anyLevelUpMilestone.headline}."
                else -> "Record your guild's first confirmed level-up between roster syncs to light the hearth candle."
            }
        )

        // Core 3 crew members (top 3 distinct-class hall anchors, or top 3 verified roster members)
        val coreCrew: List<Pair<String, Int>> = if (coreAnchors.isNotEmpty()) {
            coreAnchors.take(MAX_ANCHORS).map { anchor ->
                anchor.shortName to anchor.verifiedLevel.coerceIn(0, 60)
            }
        } else {
            rosterMembers
                .filter { it.hasVerifiedLevel }
                .sortedWith(
                    compareByDescending<GuildRosterMemberSnapshot> { it.level }
                        .thenBy { it.name.trim().lowercase(Locale.ROOT) }
                )
                .take(MAX_ANCHORS)
                .map { m ->
                    (m.name.trim().substringBefore(' ').ifBlank { m.name }) to m.level.coerceIn(0, 60)
                }
        }
        val coreCrewSummary = if (coreCrew.isNotEmpty()) {
            coreCrew.joinToString(" · ") { (name, level) -> "$name Lv $level" }
        } else {
            null
        }

        // 5. Core at Lv 20 (all 3 core roles Lv 20+)
        val coreAt20Count = coreCrew.count { it.second >= 20 }.coerceIn(0, MAX_ANCHORS)
        val hasCoreAt20 = coreCrew.size >= MAX_ANCHORS && coreAt20Count >= MAX_ANCHORS
        val coreLevel20 = GuildHallAchievement(
            id = GuildHallAchievementId.CORE_LEVEL_20,
            isUnlocked = hasCoreAt20,
            statusLabel = if (hasCoreAt20) "Unlocked" else "Locked",
            progressLabel = "$coreAt20Count / 3 at Lv 20+",
            progressCurrent = coreAt20Count,
            progressTarget = MAX_ANCHORS,
            progressDetail = coreCrewSummary,
            unlockedAtEpochMs = if (hasCoreAt20) latestObservedEpochMs else null,
            detailText = if (hasCoreAt20) {
                "All 3 core crew members reached Lv 20+ (${coreCrewSummary ?: "3 / 3 ready"})."
            } else {
                "Bring all 3 core crew members to Lv 20+ to earn the early-dungeon hearth charm."
            }
        )

        // 6. Core at Lv 40 (all 3 core roles Lv 40+ — mounts / mid-tier dungeons)
        val coreAt40Count = coreCrew.count { it.second >= 40 }.coerceIn(0, MAX_ANCHORS)
        val hasCoreAt40 = coreCrew.size >= MAX_ANCHORS && coreAt40Count >= MAX_ANCHORS
        val coreLevel40 = GuildHallAchievement(
            id = GuildHallAchievementId.CORE_LEVEL_40,
            isUnlocked = hasCoreAt40,
            statusLabel = if (hasCoreAt40) "Unlocked" else "Locked",
            progressLabel = "$coreAt40Count / 3 at Lv 40+",
            progressCurrent = coreAt40Count,
            progressTarget = MAX_ANCHORS,
            progressDetail = coreCrewSummary,
            unlockedAtEpochMs = if (hasCoreAt40) latestObservedEpochMs else null,
            detailText = if (hasCoreAt40) {
                "All 3 core crew members reached Lv 40+ for mounts and mid-tier dungeons (${coreCrewSummary ?: "3 / 3 ready"})."
            } else {
                "Bring all 3 core crew members to Lv 40+ for mounts and mid-tier dungeons."
            }
        )

        // 7. Level 60 Trailblazer (first member hits Lv 60 — retained permanently from Guild Chronicle)
        val highestLevelMember = rosterMembers
            .filter { it.hasVerifiedLevel }
            .maxByOrNull { it.level }
        val highestMemberLevel = highestLevelMember?.level ?: 0
        val chronicleFirst60 = guildChronicle?.let { GuildChronicle.firstRecordedLevel60Event(it) }
        val chronicleAny60 = guildChronicle?.let { GuildChronicle.earliestAnyLevel60Event(it) }
        val recorded60Count = guildChronicle?.events?.count {
            it.kind == GuildChronicleEventKind.FIRST_RECORDED_LEVEL_60 ||
                it.kind == GuildChronicleEventKind.LEVEL_60_ACHIEVED
        } ?: 0
        val hasTrailblazer = maxLevelCount >= 1 || chronicleFirst60 != null || chronicleAny60 != null
        val effective60Count = maxOf(maxLevelCount, recorded60Count)
        val level60Trailblazer = GuildHallAchievement(
            id = GuildHallAchievementId.LEVEL_60_TRAILBLAZER,
            isUnlocked = hasTrailblazer,
            statusLabel = if (hasTrailblazer) "Unlocked" else "Locked",
            progressLabel = if (hasTrailblazer) {
                "$effective60Count Lv 60"
            } else if (highestMemberLevel > 0) {
                "Top Lv $highestMemberLevel / 60"
            } else {
                "0 / 1 Lv 60"
            },
            progressCurrent = if (hasTrailblazer) 60 else highestMemberLevel.coerceIn(0, 60),
            progressTarget = 60,
            progressDetail = when {
                hasTrailblazer -> "$effective60Count guildmate${if (effective60Count == 1) "" else "s"} at Level 60"
                highestLevelMember != null -> "Closest: ${highestLevelMember.name} (Lv ${highestLevelMember.level} / 60)"
                else -> null
            },
            unlockedAtEpochMs = if (hasTrailblazer) {
                chronicleFirst60?.observedAtEpochMs?.takeIf { it > 0L }
                    ?: chronicleAny60?.observedAtEpochMs?.takeIf { it > 0L }
                    ?: latestObservedEpochMs
            } else {
                null
            },
            detailText = when {
                chronicleFirst60 != null ->
                    "${chronicleFirst60.characterName} was the first Level 60 recorded by Maru, mounting crossed blades in the hall."
                hasTrailblazer && guildChronicle?.firstRecordedLevel60Ambiguous == true ->
                    "Level 60 reached in the guild (first order unconfirmed), mounting crossed blades in the hall."
                hasTrailblazer && chronicleAny60?.evidence == GuildChronicleEvidenceKind.BASELINE_OBSERVED ->
                    "Level 60 observed when first recorded by Maru, mounting crossed blades in the hall."
                hasTrailblazer ->
                    "Level 60 guildmate reached max level, mounting crossed blades in the hall."
                else ->
                    "Celebrate your guild's first Level 60 member to mount crossed blades on the archway pillar."
            }
        )

        // 8. Core at Lv 60 (all 3 core roles Lv 60+)
        val coreAt60Count = coreCrew.count { it.second >= 60 }.coerceIn(0, MAX_ANCHORS)
        val hasCoreAt60 = coreCrew.size >= MAX_ANCHORS && coreAt60Count >= MAX_ANCHORS
        val coreLevel60 = GuildHallAchievement(
            id = GuildHallAchievementId.CORE_LEVEL_60,
            isUnlocked = hasCoreAt60,
            statusLabel = if (hasCoreAt60) "Unlocked" else "Locked",
            progressLabel = "$coreAt60Count / 3 at Lv 60+",
            progressCurrent = coreAt60Count,
            progressTarget = MAX_ANCHORS,
            progressDetail = coreCrewSummary,
            unlockedAtEpochMs = if (hasCoreAt60) latestObservedEpochMs else null,
            detailText = if (hasCoreAt60) {
                "All 3 core crew members hit Level 60 (${coreCrewSummary ?: "3 / 3 at 60"})."
            } else {
                "Bring all 3 core crew members to Level 60 to hang the war-host crest beneath the arch."
            }
        )

        // 9. Full Roster Synced (all known roster profiles with professions synced)
        val rosterProfileTarget = maxOf(totalMemberCount, resolvedMembers.size)
        val syncedProfileMembers = resolvedMembers.filter { it.hasProfileData && it.professions.isNotEmpty() }
        val syncedProfileCount = syncedProfileMembers.size.coerceAtMost(rosterProfileTarget)
        val hasFullRosterSynced = rosterProfileTarget > 0 && syncedProfileCount >= rosterProfileTarget
        val missingProfileNames = resolvedMembers
            .filterNot { it.hasProfileData && it.professions.isNotEmpty() }
            .map { it.member.name.trim().substringBefore(' ').ifBlank { it.member.name } }
        val latestProfileSyncMs = syncedProfileMembers
            .mapNotNull { it.profileLastCheckedAtEpochMs?.takeIf { ts -> ts > 0L } }
            .maxOrNull()
        val fullRosterSynced = GuildHallAchievement(
            id = GuildHallAchievementId.FULL_ROSTER_SYNCED,
            isUnlocked = hasFullRosterSynced,
            statusLabel = if (hasFullRosterSynced) "Unlocked" else "Locked",
            progressLabel = if (rosterProfileTarget > 0) {
                "$syncedProfileCount / $rosterProfileTarget profiles synced"
            } else {
                "0 / 0 profiles synced"
            },
            progressCurrent = syncedProfileCount,
            progressTarget = rosterProfileTarget.coerceAtLeast(1),
            progressDetail = when {
                hasFullRosterSynced -> "All $rosterProfileTarget member profiles synced with professions"
                missingProfileNames.isNotEmpty() -> {
                    val preview = missingProfileNames.take(3).joinToString(", ")
                    val suffix = if (missingProfileNames.size > 3) " +${missingProfileNames.size - 3} more" else ""
                    "Pending professions: $preview$suffix"
                }
                rosterProfileTarget > 0 -> "Refresh member Armory profiles to sync professions"
                else -> null
            },
            unlockedAtEpochMs = if (hasFullRosterSynced) (latestProfileSyncMs ?: latestObservedEpochMs) else null,
            detailText = if (hasFullRosterSynced) {
                "All $rosterProfileTarget guild profiles have synced professions in the ledger."
            } else {
                "Sync Armory profiles with professions for every member in your guild roster."
            }
        )

        // 10. Guild Century (combined level of the 3 core members reaches 150)
        val centuryTarget = 150
        val combinedCoreLevels = coreCrew.sumOf { it.second }
        val hasGuildCentury = combinedCoreLevels >= centuryTarget
        val centuryBreakdown = if (coreCrew.isNotEmpty()) {
            coreCrew.joinToString(" + ") { (name, level) -> "$name $level" }
        } else {
            null
        }
        val guildCentury = GuildHallAchievement(
            id = GuildHallAchievementId.GUILD_CENTURY,
            isUnlocked = hasGuildCentury,
            statusLabel = if (hasGuildCentury) "Unlocked" else "Locked",
            progressLabel = "$combinedCoreLevels / $centuryTarget combined levels",
            progressCurrent = combinedCoreLevels.coerceIn(0, centuryTarget),
            progressTarget = centuryTarget,
            progressDetail = centuryBreakdown,
            unlockedAtEpochMs = if (hasGuildCentury) latestObservedEpochMs else null,
            detailText = if (hasGuildCentury) {
                "Your 3 core members reached $combinedCoreLevels combined levels ($centuryBreakdown)."
            } else {
                "Reach $centuryTarget combined levels across your 3 core crew members to place the century hourglass."
            }
        )

        // 11. Healthy Coffers (kept scaffolded/locked until a concrete gold/craft threshold is configured)
        val healthyCoffers = GuildHallAchievement(
            id = GuildHallAchievementId.HEALTHY_COFFERS,
            isUnlocked = false,
            isFutureMilestone = true,
            statusLabel = "Locked · Upcoming",
            progressLabel = "Gold milestone upcoming",
            detailText = "Reach a shared guild gold or crafting milestone to place the stacked coin pouch on the bench."
        )

        // 12. Artisan Guild (all 9 Classic primary professions at 300/300)
        val sortedMaxedPrimary = maxedPrimaryNames.sorted()
        val hasArtisanGuild = maxedPrimaryNames.size >= CLASSIC_PRIMARY_PROFESSIONS.size
        val artisanGuild = GuildHallAchievement(
            id = GuildHallAchievementId.ARTISAN_GUILD,
            isUnlocked = hasArtisanGuild,
            statusLabel = if (hasArtisanGuild) "Unlocked" else "Locked",
            progressLabel = "${maxedPrimaryNames.size} / ${CLASSIC_PRIMARY_PROFESSIONS.size} primary at 300",
            progressCurrent = maxedPrimaryNames.size.coerceIn(0, CLASSIC_PRIMARY_PROFESSIONS.size),
            progressTarget = CLASSIC_PRIMARY_PROFESSIONS.size,
            progressDetail = if (sortedMaxedPrimary.isNotEmpty()) {
                "At 300/300: ${sortedMaxedPrimary.joinToString(", ")}"
            } else {
                null
            },
            unlockedAtEpochMs = if (hasArtisanGuild) (earliestCrafterMasteredMs ?: latestObservedEpochMs) else null,
            detailText = if (hasArtisanGuild) {
                "All ${CLASSIC_PRIMARY_PROFESSIONS.size} Classic primary professions mastered at 300/300 across the guild."
            } else {
                "Reach 300/300 across all ${CLASSIC_PRIMARY_PROFESSIONS.size} Classic primary professions as a guild to place the jeweled chalice."
            }
        )

        return listOf(
            firstLedgerSync,
            foundingPack,
            masterCrafter,
            firstMilestone,
            coreLevel20,
            coreLevel40,
            level60Trailblazer,
            coreLevel60,
            fullRosterSynced,
            guildCentury,
            healthyCoffers,
            artisanGuild
        )
    }

    private fun resolveLedgerSummary(
        guild: FollowedGuildRecord,
        resolvedMembers: List<ResolvedGuildMember>,
        totalMemberCount: Int,
        lastCheckedMs: Long?,
        nowMs: Long,
        guildChronicle: GuildChronicleGuildRecord? = null
    ): GuildLedgerSummary {
        val realmMetaLine = buildList {
            add(guild.region.code)
            guild.faction?.label?.let { add(it) }
            guild.ruleset?.apiName?.let { add(it) }
            if (totalMemberCount > 0) {
                add("$totalMemberCount member${if (totalMemberCount == 1) "" else "s"}")
            }
        }.joinToString(" · ").takeIf { it.isNotBlank() }

        val maxedPrimaryNames = mutableSetOf<String>()
        val professionEntries = mutableListOf<GuildLedgerEntry>()
        resolvedMembers.forEach { resolved ->
            val memberName = resolved.member.name.trim().ifBlank { resolved.member.normalizedSlug }
            val checkedTs = resolved.profileLastCheckedAtEpochMs?.takeIf { it > 0L }
                ?: lastCheckedMs?.takeIf { it > 0L }
            resolved.professions.forEach { prof ->
                if (prof.skillPoints >= 300) {
                    val canon = GuildPlanning.canonicalProfessionName(prof.name).ifBlank { prof.name.trim() }
                    if (canon.isNotBlank()) {
                        if (canon in CLASSIC_PRIMARY_PROFESSIONS) {
                            maxedPrimaryNames += canon
                        }
                        val entrySlug = "${resolved.member.normalizedSlug}_${canon.lowercase(Locale.ROOT).replace(" ", "_")}"
                        professionEntries += GuildLedgerEntry(
                            id = "prof_$entrySlug",
                            kind = GuildLedgerEntryKind.PROFESSION_MASTERY,
                            title = "$memberName · $canon ${prof.skillPoints}/${prof.maxSkillPoints.coerceAtLeast(300)}",
                            subtitle = "Artisan mastery confirmed on Armory",
                            badgeLabel = "Profession",
                            timestampEpochMs = checkedTs
                        )
                    }
                }
            }
        }

        val fallbackMilestoneTs = guild.lastMilestonesObservedAtEpochMs?.takeIf { it > 0L }
            ?: lastCheckedMs?.takeIf { it > 0L }
            ?: guild.latest?.observedAtEpochMs?.takeIf { it > 0L }

        val milestoneEntries = guild.recentMilestones(nowMs)
            .mapIndexed { idx, milestone ->
                val ts = milestone.effectiveDetectedAtMillis(fallbackMilestoneTs)
                val kind = when (milestone.kind) {
                    GuildMilestoneKind.HIT_MAX_LEVEL -> GuildLedgerEntryKind.HIT_MAX_LEVEL
                    GuildMilestoneKind.LEVEL_UP -> GuildLedgerEntryKind.LEVEL_UP
                    GuildMilestoneKind.RANK_CHANGE -> GuildLedgerEntryKind.RANK_CHANGE
                    GuildMilestoneKind.JOINED -> GuildLedgerEntryKind.JOINED
                    GuildMilestoneKind.LEFT -> GuildLedgerEntryKind.LEFT
                    GuildMilestoneKind.ROSTER_COUNT -> GuildLedgerEntryKind.ROSTER_COUNT
                }
                val badge = when (milestone.kind) {
                    GuildMilestoneKind.HIT_MAX_LEVEL -> "Lv 60"
                    GuildMilestoneKind.LEVEL_UP -> "Level-up"
                    GuildMilestoneKind.RANK_CHANGE -> "Rank"
                    GuildMilestoneKind.JOINED -> "Joined"
                    GuildMilestoneKind.LEFT -> "Departed"
                    GuildMilestoneKind.ROSTER_COUNT -> "Roster"
                }
                val title = if (
                    (milestone.kind == GuildMilestoneKind.LEVEL_UP || milestone.kind == GuildMilestoneKind.HIT_MAX_LEVEL) &&
                    !milestone.memberName.isNullOrBlank() &&
                    milestone.fromLevel != null &&
                    milestone.toLevel != null
                ) {
                    "${milestone.memberName} · ${milestone.fromLevel} → ${milestone.toLevel}"
                } else {
                    milestone.headline
                }
                val slugPart = milestone.characterSlug?.takeIf { it.isNotBlank() } ?: idx.toString()
                GuildLedgerEntry(
                    id = "milestone_${milestone.kind.name.lowercase(Locale.ROOT)}_${slugPart}_$idx",
                    kind = kind,
                    title = title,
                    subtitle = milestone.detail.ifBlank { milestone.headline },
                    badgeLabel = badge,
                    timestampEpochMs = ts
                )
            }
            .sortedByDescending { it.timestampEpochMs ?: 0L }
            .take(8)

        val syncEntry = if (lastCheckedMs != null && lastCheckedMs > 0L) {
            val syncsLogged = maxOf(guild.syncCount, 1)
            listOf(
                GuildLedgerEntry(
                    id = "sync_latest",
                    kind = GuildLedgerEntryKind.SYNC,
                    title = "Guild ledger synced",
                    subtitle = "$totalMemberCount member${if (totalMemberCount == 1) "" else "s"} checked · $syncsLogged sync${if (syncsLogged == 1) "" else "s"} logged",
                    badgeLabel = "Sync",
                    timestampEpochMs = lastCheckedMs
                )
            )
        } else {
            emptyList()
        }

        val sortedProfEntries = professionEntries
            .sortedWith(
                compareByDescending<GuildLedgerEntry> { it.timestampEpochMs ?: 0L }
                    .thenBy { it.title.lowercase(Locale.ROOT) }
            )
            .take(4)

        val combinedEntries = (milestoneEntries + sortedProfEntries + syncEntry)
            .sortedWith(
                compareByDescending<GuildLedgerEntry> { it.timestampEpochMs ?: 0L }
                    .thenBy { entry ->
                        when (entry.kind) {
                            GuildLedgerEntryKind.HIT_MAX_LEVEL -> 0
                            GuildLedgerEntryKind.LEVEL_UP -> 1
                            GuildLedgerEntryKind.RANK_CHANGE,
                            GuildLedgerEntryKind.JOINED,
                            GuildLedgerEntryKind.LEFT,
                            GuildLedgerEntryKind.ROSTER_COUNT -> 2
                            GuildLedgerEntryKind.PROFESSION_MASTERY -> 3
                            GuildLedgerEntryKind.SYNC -> 4
                        }
                    }
            )
            .take(12)

        val permanentEntries = guildChronicle?.let { GuildChronicle.buildDisplayEntries(it) }.orEmpty()
        return GuildLedgerSummary(
            guildName = guild.name,
            realmMetaLine = realmMetaLine,
            lastSyncedAtEpochMs = lastCheckedMs?.takeIf { it > 0L },
            syncCount = guild.syncCount,
            maxedProfessionCount = professionEntries.size,
            coveredPrimaryProfessionCount = maxedPrimaryNames.size,
            totalPrimaryProfessionCount = CLASSIC_PRIMARY_PROFESSIONS.size,
            nowMs = nowMs,
            recentEntries = combinedEntries,
            permanentHistoryEntries = permanentEntries,
            totalPermanentHistoryCount = guildChronicle?.events?.size ?: 0
        )
    }

    private fun selectBoundedDiverseAnchors(
        ranked: List<RankedHallCandidate>,
        partnerSlug: String? = null
    ): List<GuildHallAnchorMember> {
        if (ranked.isEmpty()) return emptyList()

        val chosen = mutableListOf<RankedHallCandidate>()
        val chosenSlugs = mutableSetOf<String>()
        val usedClasses = mutableSetOf<WowClass>()

        // Slot 1: #1 overall member
        val lead = ranked.first()
        chosen += lead
        chosenSlugs += lead.member.normalizedSlug
        lead.member.wowClass?.let { usedClasses += it }

        // An explicitly paired partner sits next to them
        ranked.firstOrNull { it.member.normalizedSlug == partnerSlug && it !== lead }?.let { partner ->
            chosen += partner
            chosenSlugs += partner.member.normalizedSlug
            partner.member.wowClass?.let { usedClasses += it }
        }

        // Slots 2 & 3: prefer highest-ranked members from distinct classes not yet represented
        while (chosen.size < MAX_ANCHORS && chosen.size < ranked.size) {
            val nextDistinct = ranked.firstOrNull { candidate ->
                candidate.member.normalizedSlug !in chosenSlugs &&
                    candidate.member.wowClass != null &&
                    candidate.member.wowClass !in usedClasses
            }
            val pick = nextDistinct ?: ranked.firstOrNull { candidate ->
                candidate.member.normalizedSlug !in chosenSlugs
            } ?: break

            chosen += pick
            chosenSlugs += pick.member.normalizedSlug
            pick.member.wowClass?.let { usedClasses += it }
        }

        val slots = GuildHallAnchorSlot.entries
        val usedCoats = mutableSetOf<GuildShibaCoat>()
        return chosen.mapIndexed { idx, candidate ->
            val slot = slots[idx]
            val propTier = if (candidate.verifiedLevel >= 60) {
                GuildAnchorPropTier.ENDGAME_60
            } else {
                GuildAnchorPropTier.LEVELING
            }
            val wowClass = candidate.member.wowClass
            val propName = wowClass?.let { propSpecFor(it).propNameFor(propTier) }
                ?: if (propTier == GuildAnchorPropTier.ENDGAME_60) "Veteran Crest" else "Traveler's Token"

            val assignedCoat = if (slot.defaultCoat !in usedCoats) {
                slot.defaultCoat
            } else {
                GuildShibaCoat.entries.firstOrNull { it !in usedCoats } ?: slot.defaultCoat
            }
            usedCoats += assignedCoat

            GuildHallAnchorMember(
                slot = slot,
                member = candidate.member,
                resolvedMember = candidate.resolved,
                wowClass = wowClass,
                propTier = propTier,
                propName = propName,
                verifiedLevel = candidate.verifiedLevel,
                syncLevelDelta = candidate.syncLevelDelta,
                recentActivityEpochMs = candidate.recentActivityEpochMs,
                gearProgressionScore = candidate.gearProgressionScore,
                effectiveRankOrder = candidate.effectiveRankOrder,
                coat = assignedCoat,
                posture = slot.posture
            )
        }
    }

    private data class RankedHallCandidate(
        val member: GuildRosterMemberSnapshot,
        val resolved: ResolvedGuildMember?,
        val verifiedLevel: Int,
        val syncLevelDelta: Int,
        val recentActivityEpochMs: Long,
        val isOnline: Boolean,
        val gearProgressionScore: Int,
        val effectiveRankOrder: Int
    )
}
