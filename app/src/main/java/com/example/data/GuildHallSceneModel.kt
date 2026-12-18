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
 * Extensible interactive achievement props anchored in the unified Guild Hall room using
 * normalized `(anchorX, anchorY)` room coordinates. Future PNG/WebP prop assets can drop into
 * the renderer by ID without changing any anchor layout or unlock logic.
 */
enum class GuildHallAchievementId(
    val title: String,
    val propName: String,
    val roomSpot: String,
    val anchorX: Float,
    val anchorY: Float,
    val isFutureMilestone: Boolean = false
) {
    FIRST_LEDGER_SYNC(
        title = "First Ledger Sync",
        propName = "Wax-Sealed Ledger",
        roomSpot = "War Table",
        anchorX = 0.81f,
        anchorY = 0.80f
    ),
    FOUNDING_PACK(
        title = "Founding Pack",
        propName = "Guild Pennant",
        roomSpot = "Back Stone Wall",
        anchorX = 0.73f,
        anchorY = 0.29f
    ),
    MASTER_CRAFTER(
        title = "Master Crafter",
        propName = "Alchemist's Flask",
        roomSpot = "Table Edge",
        anchorX = 0.56f,
        anchorY = 0.80f
    ),
    FIRST_MILESTONE(
        title = "First Milestone",
        propName = "Hearth Candle",
        roomSpot = "Fireplace Mantle",
        anchorX = 0.37f,
        anchorY = 0.28f
    ),
    DUNGEON_CREW(
        title = "Dungeon Crew",
        propName = "Bounty Notice",
        roomSpot = "Timber Pillar",
        anchorX = 0.14f,
        anchorY = 0.34f,
        isFutureMilestone = true
    ),
    LEVEL_60_TRAILBLAZER(
        title = "Level 60 Trailblazer",
        propName = "Crossed Blades",
        roomSpot = "Hearth Crest",
        anchorX = 0.52f,
        anchorY = 0.24f,
        isFutureMilestone = true
    ),
    HEALTHY_COFFERS(
        title = "Healthy Coffers",
        propName = "Coin Pouch",
        roomSpot = "Oak Bench",
        anchorX = 0.21f,
        anchorY = 0.78f,
        isFutureMilestone = true
    ),
    ARTISAN_GUILD(
        title = "Artisan Guild",
        propName = "Jeweled Chalice",
        roomSpot = "Tavern Shelf",
        anchorX = 0.91f,
        anchorY = 0.29f,
        isFutureMilestone = true
    )
}

/**
 * Resolved interactive achievement prop for the Guild Hall room overlay.
 */
data class GuildHallAchievement(
    val id: GuildHallAchievementId,
    val title: String = id.title,
    val propName: String = id.propName,
    val roomSpot: String = id.roomSpot,
    val anchorX: Float = id.anchorX,
    val anchorY: Float = id.anchorY,
    val isUnlocked: Boolean,
    val isFutureMilestone: Boolean = id.isFutureMilestone,
    val statusLabel: String,
    val detailText: String,
    val progressLabel: String? = null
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
    val posture: GuildShibaPosture = slot.posture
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
    /** Interactive achievement props anchored in the unified Guild Hall room. */
    val achievements: List<GuildHallAchievement> = emptyList(),
    /** Stable token advancing whenever a fresh guild sync completes, used to trigger brief EVENT_AWAKE reaction. */
    val syncEventToken: String? = null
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
        acknowledgedArrivalKeys: Set<String> = emptySet()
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
                    totalMemberCount = 0,
                    maxLevelCount = 0,
                    latestConfirmedLevelUp = null,
                    lastCheckedMs = null
                ),
                syncEventToken = null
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
        val selected = selectBoundedDiverseAnchors(rankedCandidates)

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
        val latestConfirmedLevelUp = GuildLedger.latestGuildmateLevelUp(
            guild = guild,
            nowMs = nowMs,
            activeCharacterName = activeCharacterName,
            maxAgeMs = GuildLedger.MILESTONE_EXPIRY_MS
        )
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
            totalMemberCount = totalMemberCount,
            maxLevelCount = maxLevelCount,
            latestConfirmedLevelUp = latestConfirmedLevelUp,
            lastCheckedMs = lastCheckedMs
        )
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
            syncEventToken = syncEventToken
        )
    }

    internal fun resolveAchievements(
        guild: FollowedGuildRecord?,
        resolvedMembers: List<ResolvedGuildMember>,
        totalMemberCount: Int,
        maxLevelCount: Int,
        latestConfirmedLevelUp: GuildLevelUpEvent?,
        lastCheckedMs: Long?
    ): List<GuildHallAchievement> {
        // 1. First Ledger Sync (wired to real guild sync history)
        val hasSynced = guild != null && (guild.syncCount >= 1 || (lastCheckedMs != null && lastCheckedMs > 0L))
        val syncsLogged = if (hasSynced) maxOf(guild?.syncCount ?: 0, 1) else 0
        val firstLedgerSync = GuildHallAchievement(
            id = GuildHallAchievementId.FIRST_LEDGER_SYNC,
            isUnlocked = hasSynced,
            statusLabel = if (hasSynced) "Unlocked" else "Locked",
            progressLabel = if (hasSynced) "$syncsLogged sync${if (syncsLogged == 1) "" else "s"} logged" else "0 / 1 sync",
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
            detailText = if (hasFoundingPack) {
                "$totalMemberCount guildmates gathered beneath the hanging hall pennant."
            } else {
                "Gather at least 3 members in your guild roster to hang the pennant on the stone wall."
            }
        )

        // 3. Master Crafter (wired to any confirmed 300/300 profession across resolved members)
        val maxedProfessions = mutableListOf<Pair<String, String>>()
        val maxedPrimaryNames = mutableSetOf<String>()
        var highestSkill = 0
        resolvedMembers.forEach { resolved ->
            val memberName = resolved.member.name.trim().ifBlank { resolved.member.normalizedSlug }
            resolved.professions.forEach { prof ->
                val canon = GuildPlanning.canonicalProfessionName(prof.name).ifBlank { prof.name.trim() }
                if (prof.skillPoints > highestSkill) {
                    highestSkill = prof.skillPoints
                }
                if (prof.skillPoints >= 300 && canon.isNotBlank()) {
                    maxedProfessions += memberName to canon
                    if (canon in CLASSIC_PRIMARY_PROFESSIONS) {
                        maxedPrimaryNames += canon
                    }
                }
            }
        }
        val sortedMaxed = maxedProfessions.sortedWith(compareBy<Pair<String, String>> { it.first.lowercase(Locale.ROOT) }.thenBy { it.second })
        val hasMasterCrafter = sortedMaxed.isNotEmpty()
        val masterCrafter = GuildHallAchievement(
            id = GuildHallAchievementId.MASTER_CRAFTER,
            isUnlocked = hasMasterCrafter,
            statusLabel = if (hasMasterCrafter) "Unlocked" else "Locked",
            progressLabel = if (hasMasterCrafter) "${sortedMaxed.size} at 300/300" else "$highestSkill / 300 max",
            detailText = if (hasMasterCrafter) {
                val (crafterName, profName) = sortedMaxed.first()
                if (sortedMaxed.size == 1) {
                    "$crafterName reached 300/300 $profName, placing the glowing flask on the table edge."
                } else {
                    "${sortedMaxed.size} guild professions at 300/300 (led by $crafterName's $profName)."
                }
            } else {
                "Reach 300/300 in any profession on a guild member and refresh their Armory profile."
            }
        )

        // 4. First Milestone (wired to first recorded level-up milestone)
        val anyLevelUpMilestone: GuildMilestone? = guild?.lastMilestones?.firstOrNull {
            it.kind == GuildMilestoneKind.LEVEL_UP || it.kind == GuildMilestoneKind.HIT_MAX_LEVEL
        }
        val hasFirstMilestone = latestConfirmedLevelUp != null || anyLevelUpMilestone != null
        val firstMilestone = GuildHallAchievement(
            id = GuildHallAchievementId.FIRST_MILESTONE,
            isUnlocked = hasFirstMilestone,
            statusLabel = if (hasFirstMilestone) "Unlocked" else "Locked",
            progressLabel = when {
                latestConfirmedLevelUp != null -> latestConfirmedLevelUp.levelChangeLabel
                anyLevelUpMilestone != null -> "Level-up logged"
                else -> "0 / 1 level-up"
            },
            detailText = when {
                latestConfirmedLevelUp != null -> "Hearth candle lit for ${latestConfirmedLevelUp.memberName} (${latestConfirmedLevelUp.levelChangeLabel})."
                anyLevelUpMilestone != null -> "Hearth candle lit: ${anyLevelUpMilestone.headline}."
                else -> "Record your guild's first confirmed level-up between roster syncs to light the hearth candle."
            }
        )

        // 5–8. Near / Far future milestones (scaffolded & locked for now, showing helpful real progress)
        val coveredRolesAt45Plus = mutableSetOf<GuildPlanningRole>()
        resolvedMembers.forEach { resolved ->
            val level = resolved.member.level
            if (level >= 45) {
                resolved.localUsualRole?.let { coveredRolesAt45Plus += it }
                resolved.localSecondaryRole?.let { coveredRolesAt45Plus += it }
                resolved.sourceRole?.let { coveredRolesAt45Plus += it }
                resolved.inferredRole?.let { coveredRolesAt45Plus += it }
            }
        }
        val dungeonCrew = GuildHallAchievement(
            id = GuildHallAchievementId.DUNGEON_CREW,
            isUnlocked = false,
            isFutureMilestone = true,
            statusLabel = "Locked · Upcoming",
            progressLabel = "${coveredRolesAt45Plus.size} / 3 roles at Lv 45+",
            detailText = "Cover Tank, Healer, and DPS at Lv 45+ across your guild to pin the dungeon bounty notice."
        )

        val level60Trailblazer = GuildHallAchievement(
            id = GuildHallAchievementId.LEVEL_60_TRAILBLAZER,
            isUnlocked = false,
            isFutureMilestone = true,
            statusLabel = "Locked · Upcoming",
            progressLabel = if (maxLevelCount > 0) "$maxLevelCount Lv 60 ready" else "0 / 1 Lv 60",
            detailText = "Celebrate your guild's first Level 60 member to mount crossed blades above the hearth."
        )

        val healthyCoffers = GuildHallAchievement(
            id = GuildHallAchievementId.HEALTHY_COFFERS,
            isUnlocked = false,
            isFutureMilestone = true,
            statusLabel = "Locked · Upcoming",
            progressLabel = "Gold milestone upcoming",
            detailText = "Reach a shared guild gold or crafting milestone to place the stacked coin pouch on the bench."
        )

        val artisanGuild = GuildHallAchievement(
            id = GuildHallAchievementId.ARTISAN_GUILD,
            isUnlocked = false,
            isFutureMilestone = true,
            statusLabel = "Locked · Upcoming",
            progressLabel = "${maxedPrimaryNames.size} / ${CLASSIC_PRIMARY_PROFESSIONS.size} primary at 300",
            detailText = "Reach 300/300 across all 9 Classic primary professions as a guild to place the jeweled chalice."
        )

        return listOf(
            firstLedgerSync,
            foundingPack,
            masterCrafter,
            firstMilestone,
            dungeonCrew,
            level60Trailblazer,
            healthyCoffers,
            artisanGuild
        )
    }

    private fun selectBoundedDiverseAnchors(
        ranked: List<RankedHallCandidate>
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
