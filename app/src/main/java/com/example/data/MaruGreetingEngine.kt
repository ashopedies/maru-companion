package com.example.data

import com.example.domain.ForeverCharacter
import com.example.domain.GearSlot
import com.example.domain.MarketItemSnapshot
import com.example.domain.WowClass
import com.example.domain.formatGoldCompact
import org.json.JSONArray
import org.json.JSONObject

enum class MaruGreetingTrigger {
    QUIET_AMBIENT,
    QUIET_SYNC_ARMORY,
    QUIET_MEMORY
}

/**
 * The one bounded local memory of everything Maru has said at the Campfire, silent pauses included.
 * Small talk is shared across characters so he never repeats himself; events in [presentations] have an owner.
 */
data class MaruGreetingMemory(
    val recentLineIds: List<String> = emptyList(),
    val recentIdeaGroups: List<String> = emptyList(),
    val lastShownEpochByLineId: Map<String, Long> = emptyMap(),
    val quietVisitsSinceSilence: Int = 0,
    val recentEventKeys: List<String> = emptyList(),
    /** What Maru has said, per event and wording. See [MaruPresentationRecord]. */
    val presentations: List<MaruPresentationRecord> = emptyList(),
    /** The current sitting on this device; never taken over from a transfer. */
    val visit: MaruVisitState? = null,
    /** When recent visits began, oldest first. Only [MaruRoutines] reads this. */
    val recentVisits: List<Long> = emptyList()
) {
    /** The app came to the front: the same sitting goes on, or a new one is written down. */
    fun resumed(nowMs: Long, fallbackPreviousMs: Long?): MaruGreetingMemory {
        val next = MaruVisitState.resume(visit, nowMs, fallbackPreviousMs)
        return when {
            next == visit -> this
            next.startedAtEpochMs == visit?.startedAtEpochMs -> copy(visit = next)
            else -> copy(visit = next, recentVisits = (recentVisits + next.startedAtEpochMs).takeLast(MAX_RECENT_VISITS))
        }
    }

    fun recordShown(
        lineId: String?,
        ideaGroup: String?,
        isSilence: Boolean,
        epochMs: Long,
        countsTowardAmbientSilence: Boolean = true,
        eventKey: String? = null
    ): MaruGreetingMemory {
        if (isSilence) {
            return copy(quietVisitsSinceSilence = 0)
        }
        if (lineId.isNullOrBlank() || ideaGroup.isNullOrBlank()) return this

        val nextRecentLines = (recentLineIds.filterNot { it == lineId } + lineId)
            .takeLast(MAX_RECENT_LINE_IDS)
        val nextRecentIdeas = (recentIdeaGroups + ideaGroup)
            .takeLast(MAX_RECENT_IDEA_GROUPS)
        val resolvedEventKey = eventKey?.takeIf { it.isNotBlank() }
            ?: MaruRemembersEngine.canonicalEventKeyForLineId(lineId)
        val nextRecentEvents = if (resolvedEventKey != null) {
            (recentEventKeys.filterNot { it == resolvedEventKey } + resolvedEventKey)
                .takeLast(MAX_RECENT_EVENT_KEYS)
        } else {
            recentEventKeys
        }
        val normalizedTs = epochMs.coerceAtLeast(1L)
        val nextLastShown = (lastShownEpochByLineId + (lineId to normalizedTs))
            .entries
            .sortedByDescending { it.value }
            .take(MAX_LAST_SHOWN_ENTRIES)
            .associate { it.key to it.value }
        val nextVisitsSinceSilence = if (countsTowardAmbientSilence) {
            (quietVisitsSinceSilence + 1).coerceAtMost(AMBIENT_VISITS_BEFORE_SILENCE + 1)
        } else {
            quietVisitsSinceSilence
        }

        return copy(
            recentLineIds = nextRecentLines,
            recentIdeaGroups = nextRecentIdeas,
            lastShownEpochByLineId = nextLastShown,
            quietVisitsSinceSilence = nextVisitsSinceSilence,
            recentEventKeys = nextRecentEvents
        )
    }

    /** Records a line that was really on screen. Quiet lines also feed the cadence and repetition lists above. */
    fun recordPresentation(shown: MaruPresentationRecord): MaruGreetingMemory {
        val updated = MaruPresentations.add(presentations, shown)
        if (updated == presentations) return this
        val withCadence = when (shown.kind) {
            MaruPresentationKind.AMBIENT,
            MaruPresentationKind.SILENCE,
            MaruPresentationKind.CALLBACK,
            MaruPresentationKind.SYNC_REPLY -> recordShown(
                lineId = shown.variantId,
                ideaGroup = shown.ideaGroup,
                isSilence = shown.kind == MaruPresentationKind.SILENCE,
                epochMs = shown.shownAtEpochMs,
                countsTowardAmbientSilence = shown.kind != MaruPresentationKind.SYNC_REPLY
            )
            else -> this
        }
        return withCadence.copy(
            presentations = updated,
            visit = visit?.let { it.copy(lastActiveEpochMs = maxOf(it.lastActiveEpochMs, shown.shownAtEpochMs)) }
        )
    }

    fun acknowledgePresentation(rawKey: String, nowMs: Long): MaruGreetingMemory =
        copy(presentations = MaruPresentations.acknowledge(presentations, rawKey, nowMs))

    fun lastShownAt(variantId: String): Long = maxOf(
        lastShownEpochByLineId[variantId] ?: 0L,
        presentations.filter { it.variantId == variantId }.maxOfOrNull { it.shownAtEpochMs } ?: 0L
    )

    companion object {
        const val MAX_RECENT_LINE_IDS = 24
        const val MAX_RECENT_IDEA_GROUPS = 10
        const val MAX_RECENT_EVENT_KEYS = 12
        const val MAX_LAST_SHOWN_ENTRIES = 32
        const val AMBIENT_VISITS_BEFORE_SILENCE = 4
        const val MAX_RECENT_VISITS = 120
    }
}

data class MaruPhrase(
    val id: String,
    val trigger: MaruGreetingTrigger,
    val ideaGroup: String,
    val text: String,
    val specificity: Int = 0,
    val isEligible: (MaruGreetingContext) -> Boolean = { true },
    val textFor: ((MaruGreetingContext) -> String)? = null
) {
    fun renderText(ctx: MaruGreetingContext): String = textFor?.invoke(ctx) ?: text
}

data class MaruGreetingContext(
    val activeHero: ForeverCharacter?,
    val armoryOutcome: SyncSourceOutcome = SyncSourceOutcome.NOT_ATTEMPTED,
    val hasExistingBaseline: Boolean = false,
    val hasVerifiedWand: Boolean = hasVerifiedEquippedWand(activeHero),
    val hasVerifiedMainHand: Boolean = hasVerifiedEquippedMainHand(activeHero),
    val luaOutcome: SyncSourceOutcome = SyncSourceOutcome.NOT_ATTEMPTED,
    val hasExistingLuaBaseline: Boolean = false,
    val hasSyncedSyndicator: Boolean = false,
    val syndicatorMailItemCount: Int = 0,
    val syndicatorMoneyCopper: Long? = null,
    val hasSyncedTrainerSpells: Boolean = false,
    val memory: MaruGreetingMemory = MaruGreetingMemory(),
    val visitSeed: String = "",
    val sketchbookMemories: List<SketchbookMemoryRecord> = emptyList(),
    val hearthKeepsakes: List<HearthKeepsakeRecord> = emptyList(),
    val baseline: CharacterHearthBaseline? = null,
    val nowMs: Long = 0L,
    val previousVisitEpochMs: Long? = null,
    val marketItems: Map<Int, MarketItemSnapshot> = emptyMap(),
    val hasSyncError: Boolean = false,
    /** Memory and event keys that are still pending or were mentioned recently, so nothing is told twice. */
    val withheldEventKeys: Set<String> = emptySet(),
    val ease: MaruEase = MaruEase.NEW_HERE
) {
    val isVerifiedUnchangedArmory: Boolean
        get() = armoryOutcome == SyncSourceOutcome.SUCCEEDED_UNCHANGED && hasExistingBaseline

    val isVerifiedUnchangedWand: Boolean
        get() = isVerifiedUnchangedArmory && hasVerifiedWand

    val isVerifiedUnchangedMainHand: Boolean
        get() = isVerifiedUnchangedArmory && hasVerifiedMainHand

    val isVerifiedUnchangedLua: Boolean
        get() = luaOutcome == SyncSourceOutcome.SUCCEEDED_UNCHANGED && hasExistingLuaBaseline

    val isVerifiedUnchangedSyndicator: Boolean
        get() = isVerifiedUnchangedLua && hasSyncedSyndicator

    val isVerifiedUnchangedTrainerSpells: Boolean
        get() = isVerifiedUnchangedLua && hasSyncedTrainerSpells
}

data class MaruGreetingSelection(
    val trigger: MaruGreetingTrigger,
    val lineId: String?,
    val ideaGroup: String?,
    val text: String?,
    val isSilence: Boolean,
    val suggestEarPeek: Boolean = false,
    val linkedMemoryId: String? = null,
    val linkedKeepsakeId: String? = null
) {
    val hasInteractiveDetail: Boolean
        get() = !isSilence && (!linkedMemoryId.isNullOrBlank() || !linkedKeepsakeId.isNullOrBlank())
}

fun hasVerifiedEquippedWand(hero: ForeverCharacter?): Boolean {
    if (hero == null) return false
    val ranged = hero.equippedItems.firstOrNull { it.slot == GearSlot.RANGED && it.itemId > 0 }
        ?: return false
    return hero.wowClass in WAND_CLASSES || ranged.name.contains("wand", ignoreCase = true)
}

fun hasVerifiedEquippedMainHand(hero: ForeverCharacter?): Boolean {
    if (hero == null) return false
    return hero.equippedItems.any { it.slot == GearSlot.MAIN_HAND && it.itemId > 0 }
}

private val WAND_CLASSES = setOf(WowClass.PRIEST, WowClass.MAGE, WowClass.WARLOCK)

object MaruGreetingCatalog {

    /**
     * Slice 1 ambient pool: 20 short lines spanning 12 genuinely distinct ideas.
     * Dry, attentive Shiba humor; offline-safe and free of game-state claims.
     */
    val ambientLines: List<MaruPhrase> = listOf(
        // 1. hearth_fire
        MaruPhrase(
            id = "ambient.hearth.pine_knot",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "hearth_fire",
            text = "Pine knot popped. Nearly moved."
        ),
        MaruPhrase(
            id = "ambient.hearth.embers",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "hearth_fire",
            text = "Logs settled. Fire's doing the work."
        ),
        // 2. door_latch
        MaruPhrase(
            id = "ambient.door.latch",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "door_latch",
            text = "Heard the latch. Didn't get up."
        ),
        MaruPhrase(
            id = "ambient.door.draft",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "door_latch",
            text = "Cool draft by the door. Better here."
        ),
        // 3. good_spot
        MaruPhrase(
            id = "ambient.spot.rug",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "good_spot",
            text = "Best corner of the rug is still mine."
        ),
        // 4. shiba_ear
        MaruPhrase(
            id = "ambient.ear.one_up",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "shiba_ear",
            text = "One ear up counts as a greeting."
        ),
        MaruPhrase(
            id = "ambient.ear.tail",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "shiba_ear",
            text = "Tail thumped once. Don't push it."
        ),
        // 5. tavern_sounds
        MaruPhrase(
            id = "ambient.tavern.kettle",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "tavern_sounds",
            text = "Kettle went quiet a while ago."
        ),
        MaruPhrase(
            id = "ambient.tavern.floorboard",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "tavern_sounds",
            text = "Same creaky floorboard by the bar."
        ),
        // 6. pack_boots
        MaruPhrase(
            id = "ambient.gear.boots",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "pack_boots",
            text = "Boots are dry, at least."
        ),
        MaruPhrase(
            id = "ambient.gear.pack",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "pack_boots",
            text = "Your pack's still leaning where you left it."
        ),
        // 7. window_road
        MaruPhrase(
            id = "ambient.window.outside",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "window_road",
            text = "Checked the window. Still looks like work out there."
        ),
        MaruPhrase(
            id = "ambient.window.lantern",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "window_road",
            text = "Quiet road past the lantern."
        ),
        // 8. ledger_calm
        MaruPhrase(
            id = "ambient.ledger.closed",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "ledger_calm",
            text = "Ledger's closed. Nothing's on fire."
        ),
        MaruPhrase(
            id = "ambient.ledger.ink",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "ledger_calm",
            text = "Ink's dry. No news to chase."
        ),
        // 9. nap_schedule
        MaruPhrase(
            id = "ambient.nap.behind",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "nap_schedule",
            text = "Very busy here. Two naps behind schedule."
        ),
        MaruPhrase(
            id = "ambient.nap.eyes",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "nap_schedule",
            text = "Eyes closed doesn't mean I missed you."
        ),
        // 10. snack_hope
        MaruPhrase(
            id = "ambient.snack.jerky",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "snack_hope",
            text = "If that's boar jerky in your pocket, speak up."
        ),
        // 11. polite_nod
        MaruPhrase(
            id = "ambient.nod.there",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "polite_nod",
            text = "Ah. There you are."
        ),
        // 12. hearth_company
        MaruPhrase(
            id = "ambient.company.stool",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "hearth_company",
            text = "Pull up a stool if you're staying."
        )
    )

    /**
     * Unchanged-sync pool: 8 Armory lines (5 distinct ideas) + 5 Lua lines (5 distinct ideas).
     * Strictly gated on a verified, successful unchanged Armory and/or Lua comparison.
     */
    val unchangedSyncLines: List<MaruPhrase> = listOf(
        // 1. sync_wand (specificity = 2)
        MaruPhrase(
            id = "sync.wand.respectable",
            trigger = MaruGreetingTrigger.QUIET_SYNC_ARMORY,
            ideaGroup = "sync_wand",
            text = "Same wand. Still respectable.",
            specificity = 2,
            isEligible = { it.isVerifiedUnchangedWand }
        ),
        MaruPhrase(
            id = "sync.wand.loyal",
            trigger = MaruGreetingTrigger.QUIET_SYNC_ARMORY,
            ideaGroup = "sync_wand",
            text = "Still the same wand. At least it's loyal.",
            specificity = 2,
            isEligible = { it.isVerifiedUnchangedWand }
        ),
        // 2. sync_weapon (specificity = 1)
        MaruPhrase(
            id = "sync.weapon.bite",
            trigger = MaruGreetingTrigger.QUIET_SYNC_ARMORY,
            ideaGroup = "sync_weapon",
            text = "Same weapon as last time. I checked.",
            specificity = 1,
            isEligible = { it.isVerifiedUnchangedMainHand }
        ),
        MaruPhrase(
            id = "sync.weapon.familiar",
            trigger = MaruGreetingTrigger.QUIET_SYNC_ARMORY,
            ideaGroup = "sync_weapon",
            text = "Checked the Armory. That weapon looks familiar.",
            specificity = 1,
            isEligible = { it.isVerifiedUnchangedMainHand }
        ),
        // 3. sync_wardrobe (specificity = 0)
        MaruPhrase(
            id = "sync.gear.left_it",
            trigger = MaruGreetingTrigger.QUIET_SYNC_ARMORY,
            ideaGroup = "sync_wardrobe",
            text = "Everything's right where you left it.",
            specificity = 0,
            isEligible = { it.isVerifiedUnchangedArmory }
        ),
        MaruPhrase(
            id = "sync.gear.shopping",
            trigger = MaruGreetingTrigger.QUIET_SYNC_ARMORY,
            ideaGroup = "sync_wardrobe",
            text = "Armory matches. No secret shopping trips.",
            specificity = 0,
            isEligible = { it.isVerifiedUnchangedArmory }
        ),
        // 4. sync_steady (specificity = 0)
        MaruPhrase(
            id = "sync.gear.steady",
            trigger = MaruGreetingTrigger.QUIET_SYNC_ARMORY,
            ideaGroup = "sync_steady",
            text = "Same kit, same level. Steady hand.",
            specificity = 0,
            isEligible = { it.isVerifiedUnchangedArmory }
        ),
        // 5. sync_tally (specificity = 0)
        MaruPhrase(
            id = "sync.gear.tally",
            trigger = MaruGreetingTrigger.QUIET_SYNC_ARMORY,
            ideaGroup = "sync_tally",
            text = "Counted every slot. All accounted for.",
            specificity = 0,
            isEligible = { it.isVerifiedUnchangedArmory }
        ),
        // 6. sync_lua_purse (specificity = 1)
        MaruPhrase(
            id = "sync.lua.syndicator_purse",
            trigger = MaruGreetingTrigger.QUIET_SYNC_ARMORY,
            ideaGroup = "sync_lua_purse",
            text = "Same coin in the purse as last check.",
            specificity = 1,
            isEligible = { it.isVerifiedUnchangedSyndicator && (it.syndicatorMoneyCopper ?: 0L) > 0L },
            textFor = { ctx -> "Same ${formatGoldCompact(ctx.syndicatorMoneyCopper ?: 0L)} in the purse." }
        ),
        // 8. sync_lua_mail (specificity = 1)
        MaruPhrase(
            id = "sync.lua.syndicator_mail",
            trigger = MaruGreetingTrigger.QUIET_SYNC_ARMORY,
            ideaGroup = "sync_lua_mail",
            text = "Mail's still waiting in the box.",
            specificity = 1,
            isEligible = { it.isVerifiedUnchangedSyndicator && it.syndicatorMailItemCount > 0 }
        ),
        // 9. sync_lua_bags (specificity = 0)
        MaruPhrase(
            id = "sync.lua.syndicator_bags",
            trigger = MaruGreetingTrigger.QUIET_SYNC_ARMORY,
            ideaGroup = "sync_lua_bags",
            text = "Bags, bank, and mail match last count.",
            specificity = 0,
            isEligible = { it.isVerifiedUnchangedSyndicator }
        ),
        // 10. sync_lua_recipes (specificity = 0)
        MaruPhrase(
            id = "sync.lua.trainer_spells",
            trigger = MaruGreetingTrigger.QUIET_SYNC_ARMORY,
            ideaGroup = "sync_lua_recipes",
            text = "Spellbook and recipes haven't shifted.",
            specificity = 0,
            isEligible = { it.isVerifiedUnchangedTrainerSpells }
        ),
        // 11. sync_lua_quiet (specificity = 0)
        MaruPhrase(
            id = "sync.lua.quiet",
            trigger = MaruGreetingTrigger.QUIET_SYNC_ARMORY,
            ideaGroup = "sync_lua_quiet",
            text = "Checked the addon files. All quiet.",
            specificity = 0,
            isEligible = { it.isVerifiedUnchangedLua }
        )
    )

    /** Everything he may say on a quiet visit: the shared pool, plus lines he only uses with people he knows. */
    internal fun quietLines(ctx: MaruGreetingContext): List<MaruPhrase> =
        ambientLines.filter { it.isEligible(ctx) } + MaruDialogue.quietPhrases(ctx.ease)

    private const val ONE_HOUR_MS: Long = 3_600_000L
    private const val OVERNIGHT_GAP_MS: Long = 18L * ONE_HOUR_MS
    private const val MULTI_DAY_GAP_MS: Long = 3L * 24L * ONE_HOUR_MS
    private const val LONG_ABSENCE_GAP_MS: Long = 14L * 24L * ONE_HOUR_MS

    internal fun visitGapMs(ctx: MaruGreetingContext): Long {
        val prev = ctx.previousVisitEpochMs ?: return 0L
        return if (prev > 0L && ctx.nowMs > prev) ctx.nowMs - prev else 0L
    }

    /**
     * Separate absence-return pool used strictly when [MaruGreetingContext.previousVisitEpochMs]
     * confirms an overnight (>=18h), multi-day (>=3d), or long (>=14d) gap between Hearth visits.
     * Kept separate from [ambientLines] so ordinary visit variety and catalog contracts stay exact.
     * Warm, dry Shiba humor with zero guilt and no assumption the player stopped playing WoW.
     */
    val absenceReturnLines: List<MaruPhrase> = listOf(
        // Overnight (>= 18h)
        MaruPhrase(
            id = "ambient.return.spot_warm",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "return_warmth",
            text = "There you are. Your spot's warm. I was using it.",
            specificity = 1,
            isEligible = { visitGapMs(it) >= OVERNIGHT_GAP_MS }
        ),
        MaruPhrase(
            id = "ambient.return.boots_step",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "return_sound",
            text = "Thought I heard boots on the step. One ear was right.",
            specificity = 1,
            isEligible = { visitGapMs(it) >= OVERNIGHT_GAP_MS }
        ),
        // Multi-day (>= 3d)
        MaruPhrase(
            id = "ambient.return.barely_moved",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "return_warmth",
            text = "Back by the fire? I barely moved.",
            specificity = 2,
            isEligible = { visitGapMs(it) >= MULTI_DAY_GAP_MS }
        ),
        MaruPhrase(
            id = "ambient.return.rug_warm",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "return_rug",
            text = "Good timing—the best rug corner just warmed up.",
            specificity = 2,
            isEligible = { visitGapMs(it) >= MULTI_DAY_GAP_MS }
        ),
        MaruPhrase(
            id = "ambient.return.hearth_steady",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "return_hearth",
            text = "Been keeping the hearth steady while you were off.",
            specificity = 2,
            isEligible = { visitGapMs(it) >= MULTI_DAY_GAP_MS }
        ),
        MaruPhrase(
            id = "ambient.return.nap_count",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "return_nap",
            text = "A few quiet days. Caught up on three naps. Roughly.",
            specificity = 2,
            isEligible = { visitGapMs(it) >= MULTI_DAY_GAP_MS }
        ),
        // Long absence (>= 14d)
        MaruPhrase(
            id = "ambient.return.dust_embers",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "return_long",
            text = "Oh. You're back. Fire's still going.",
            specificity = 3,
            isEligible = { visitGapMs(it) >= LONG_ABSENCE_GAP_MS }
        ),
        MaruPhrase(
            id = "ambient.return.saved_stool",
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            ideaGroup = "return_long",
            text = "Still saved your stool by the fire. Didn't even let the kettle take it.",
            specificity = 3,
            isEligible = { visitGapMs(it) >= LONG_ABSENCE_GAP_MS }
        )
    )
}

object MaruGreetingSelector {

    /** He has noticed, and that is all. */
    internal fun silence() = MaruGreetingSelection(
        trigger = MaruGreetingTrigger.QUIET_AMBIENT,
        lineId = null,
        ideaGroup = null,
        text = null,
        isSilence = true,
        suggestEarPeek = true
    )

    private const val AMBIENT_IDEA_COOLDOWN_WINDOW = 6
    private const val SYNC_EXHAUSTION_IDEA_WINDOW = 2

    /**
     * Selects a quiet Campfire reaction for an ordinary visit with no higher-priority arrival,
     * guild celebration, or sync error:
     * 1. Respects the natural silent/ear-lift nap cadence.
     * 2. Occasionally reminisces about a verified past adventure via [MaruRemembersEngine]
     *    (never back-to-back, never on failed syncs, never from baseline sightings).
     * 3. Otherwise chooses a quiet ambient remark via [selectQuietAmbient].
     */
    fun selectQuietVisit(ctx: MaruGreetingContext): MaruGreetingSelection {
        if (ctx.memory.quietVisitsSinceSilence >= MaruGreetingMemory.AMBIENT_VISITS_BEFORE_SILENCE) {
            return selectQuietAmbient(ctx)
        }
        return MaruRemembersEngine.selectQuietMemoryIfEligible(ctx) ?: selectQuietAmbient(ctx)
    }

    /**
     * Selects a quiet ambient greeting (or intentional quiet ear-lift/sleep silence)
     * for an ordinary quiet Campfire visit with no higher-priority personal or guild news.
     */
    fun selectQuietAmbient(ctx: MaruGreetingContext): MaruGreetingSelection {
        if (ctx.memory.quietVisitsSinceSilence >= MaruGreetingMemory.AMBIENT_VISITS_BEFORE_SILENCE) return silence()
        val eligibleReturns = MaruGreetingCatalog.absenceReturnLines.filter { it.isEligible(ctx) }
        val chosen = if (eligibleReturns.isNotEmpty()) {
            val recentLines = ctx.memory.recentLineIds.toSet()
            val spacedIdeas = ctx.memory.recentIdeaGroups.takeLast(AMBIENT_IDEA_COOLDOWN_WINDOW).toSet()
            val topReturnSpec = eligibleReturns
                .filter { it.id !in recentLines && it.ideaGroup !in spacedIdeas }
                .maxOfOrNull { it.specificity }
            val freshReturnPool = if (topReturnSpec != null) {
                eligibleReturns.filter {
                    it.id !in recentLines && it.ideaGroup !in spacedIdeas && it.specificity == topReturnSpec
                }
            } else {
                eligibleReturns.filter { it.id !in recentLines && it.ideaGroup !in spacedIdeas }
            }
            if (freshReturnPool.isNotEmpty()) {
                deterministicPick(freshReturnPool, ctx.visitSeed)
            } else {
                pickFromPool(
                    eligible = MaruGreetingCatalog.quietLines(ctx),
                    memory = ctx.memory,
                    seed = ctx.visitSeed,
                    ideaCooldownWindow = AMBIENT_IDEA_COOLDOWN_WINDOW
                )
            }
        } else {
            pickFromPool(
                eligible = MaruGreetingCatalog.quietLines(ctx),
                memory = ctx.memory,
                seed = ctx.visitSeed,
                ideaCooldownWindow = AMBIENT_IDEA_COOLDOWN_WINDOW
            )
        } ?: return MaruGreetingSelection(
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            lineId = null,
            ideaGroup = null,
            text = null,
            isSilence = true,
            suggestEarPeek = false
        )
        return MaruGreetingSelection(
            trigger = MaruGreetingTrigger.QUIET_AMBIENT,
            lineId = chosen.id,
            ideaGroup = chosen.ideaGroup,
            text = chosen.renderText(ctx),
            isSilence = false,
            suggestEarPeek = false
        )
    }

    /**
     * Selects a grounded unchanged-Armory-sync remark when a deliberate sync has verified
     * `armoryOutcome == SUCCEEDED_UNCHANGED` against an existing baseline.
     *
     * Returns `null` if the Armory comparison was NOT verified unchanged (e.g., failed,
     * incomplete, stale, baseline-only, or offline), so callers never claim gear was unchanged
     * without evidence.
     */
    fun selectUnchangedArmorySync(ctx: MaruGreetingContext): MaruGreetingSelection? {
        if (!ctx.isVerifiedUnchangedArmory && !ctx.isVerifiedUnchangedLua) return null
        val eligible = MaruGreetingCatalog.unchangedSyncLines.filter { it.isEligible(ctx) }
        if (eligible.isEmpty()) return null

        val recentSet = ctx.memory.recentLineIds.toSet()
        val recentTwoIdeas = ctx.memory.recentIdeaGroups.takeLast(SYNC_EXHAUSTION_IDEA_WINDOW).toSet()

        // If every eligible line's idea was just used in the narrow recent window, allow silence/pose.
        val freshIdeaPool = eligible.filter { it.ideaGroup !in recentTwoIdeas }
        if (freshIdeaPool.isEmpty()) {
            return MaruGreetingSelection(
                trigger = MaruGreetingTrigger.QUIET_SYNC_ARMORY,
                lineId = null,
                ideaGroup = null,
                text = null,
                isSilence = true,
                suggestEarPeek = true
            )
        }

        // Prefer unused high-specificity lines (e.g., verified equipped wand for Wita) first.
        val topSpecificity = freshIdeaPool
            .filter { it.id !in recentSet && it.specificity > 0 }
            .maxOfOrNull { it.specificity }
        if (topSpecificity != null) {
            val specificUnused = freshIdeaPool.filter {
                it.id !in recentSet && it.specificity == topSpecificity
            }
            if (specificUnused.isNotEmpty()) {
                val lead = specificUnused.first()
                return MaruGreetingSelection(
                    trigger = MaruGreetingTrigger.QUIET_SYNC_ARMORY,
                    lineId = lead.id,
                    ideaGroup = lead.ideaGroup,
                    text = lead.renderText(ctx),
                    isSilence = false,
                    suggestEarPeek = false
                )
            }
        }

        val chosen = pickFromPool(
            eligible = freshIdeaPool,
            memory = ctx.memory,
            seed = ctx.visitSeed,
            ideaCooldownWindow = 4
        ) ?: return MaruGreetingSelection(
            trigger = MaruGreetingTrigger.QUIET_SYNC_ARMORY,
            lineId = null,
            ideaGroup = null,
            text = null,
            isSilence = true,
            suggestEarPeek = true
        )

        return MaruGreetingSelection(
            trigger = MaruGreetingTrigger.QUIET_SYNC_ARMORY,
            lineId = chosen.id,
            ideaGroup = chosen.ideaGroup,
            text = chosen.renderText(ctx),
            isSilence = false,
            suggestEarPeek = false
        )
    }

    private fun pickFromPool(
        eligible: List<MaruPhrase>,
        memory: MaruGreetingMemory,
        seed: String,
        ideaCooldownWindow: Int
    ): MaruPhrase? {
        if (eligible.isEmpty()) return null
        val recentLineSet = memory.recentLineIds.toSet()
        val spacedIdeaSet = memory.recentIdeaGroups.takeLast(ideaCooldownWindow).toSet()
        val lastIdea = memory.recentIdeaGroups.lastOrNull()

        // Tier 1: Unused line AND idea not seen in cooldown window
        val tier1 = eligible.filter { it.id !in recentLineSet && it.ideaGroup !in spacedIdeaSet }
        if (tier1.isNotEmpty()) {
            return deterministicPick(tier1, seed)
        }

        // Tier 2: Unused line AND different idea from immediately previous spoken visit
        val tier2 = eligible.filter { it.id !in recentLineSet && it.ideaGroup != lastIdea }
        if (tier2.isNotEmpty()) {
            return deterministicPick(tier2, seed)
        }

        // Tier 3: Least-recently-used line with a different idea from immediately previous spoken visit
        val tier3 = eligible
            .filter { it.ideaGroup != lastIdea }
            .sortedWith(
                compareBy<MaruPhrase> { memory.lastShownEpochByLineId[it.id] ?: 0L }
                    .thenBy { it.id }
            )
        if (tier3.isNotEmpty()) {
            val oldestTs = memory.lastShownEpochByLineId[tier3.first().id] ?: 0L
            val oldestTie = tier3.filter { (memory.lastShownEpochByLineId[it.id] ?: 0L) == oldestTs }
            return deterministicPick(oldestTie, seed)
        }

        return null
    }

    private fun deterministicPick(candidates: List<MaruPhrase>, seed: String): MaruPhrase {
        if (candidates.size == 1) return candidates.first()
        val positiveHash = seed.hashCode() and 0x7fffffff
        return candidates[positiveHash % candidates.size]
    }
}

internal fun encodeMaruGreetingMemoryJson(memory: MaruGreetingMemory): JSONObject {
    val epochsObj = JSONObject()
    memory.lastShownEpochByLineId.forEach { (id, ts) ->
        if (id.isNotBlank() && ts > 0L) epochsObj.put(id, ts)
    }
    return JSONObject()
        .put("recentLineIds", JSONArray(memory.recentLineIds.takeLast(MaruGreetingMemory.MAX_RECENT_LINE_IDS)))
        .put("recentIdeaGroups", JSONArray(memory.recentIdeaGroups.takeLast(MaruGreetingMemory.MAX_RECENT_IDEA_GROUPS)))
        .put("recentEventKeys", JSONArray(memory.recentEventKeys.takeLast(MaruGreetingMemory.MAX_RECENT_EVENT_KEYS)))
        .put("lastShownEpochByLineId", epochsObj)
        .put("quietVisitsSinceSilence", memory.quietVisitsSinceSilence.coerceAtLeast(0))
        .put("presentations", MaruPresentations.encode(memory.presentations))
        .putOpt("visit", memory.visit?.let(MaruPresentations::encodeVisit))
        .put("recentVisits", JSONArray(memory.recentVisits.takeLast(MaruGreetingMemory.MAX_RECENT_VISITS)))
}

internal fun decodeMaruGreetingMemoryJson(json: JSONObject?): MaruGreetingMemory {
    if (json == null) return MaruGreetingMemory()
    val lines = mutableListOf<String>()
    json.optJSONArray("recentLineIds")?.let { arr ->
        for (i in 0 until arr.length()) {
            arr.optString(i).takeIf { it.isNotBlank() }?.let { lines += it }
        }
    }
    val ideas = mutableListOf<String>()
    json.optJSONArray("recentIdeaGroups")?.let { arr ->
        for (i in 0 until arr.length()) {
            arr.optString(i).takeIf { it.isNotBlank() }?.let { ideas += it }
        }
    }
    val events = mutableListOf<String>()
    json.optJSONArray("recentEventKeys")?.let { arr ->
        for (i in 0 until arr.length()) {
            arr.optString(i).takeIf { it.isNotBlank() }?.let { events += it }
        }
    }
    val epochs = mutableMapOf<String, Long>()
    json.optJSONObject("lastShownEpochByLineId")?.let { obj ->
        obj.keys().forEach { key ->
            val ts = obj.optLong(key, 0L)
            if (key.isNotBlank() && ts > 0L) epochs[key] = ts
        }
    }
    val visits = json.optInt("quietVisitsSinceSilence", 0).coerceAtLeast(0)
    val presentations = MaruPresentations.decode(json.optJSONArray("presentations"))
    // Saves from before visits were written down still know when he last spoke.
    val visitStarts = json.optJSONArray("recentVisits")
        ?.let { arr -> (0 until arr.length()).map { arr.optLong(it) } }
        ?: presentations.map { it.visitId }
    return MaruGreetingMemory(
        recentLineIds = lines.takeLast(MaruGreetingMemory.MAX_RECENT_LINE_IDS),
        recentIdeaGroups = ideas.takeLast(MaruGreetingMemory.MAX_RECENT_IDEA_GROUPS),
        lastShownEpochByLineId = epochs.entries
            .sortedByDescending { it.value }
            .take(MaruGreetingMemory.MAX_LAST_SHOWN_ENTRIES)
            .associate { it.key to it.value },
        quietVisitsSinceSilence = visits,
        recentEventKeys = events.takeLast(MaruGreetingMemory.MAX_RECENT_EVENT_KEYS),
        presentations = presentations,
        visit = MaruPresentations.decodeVisit(json.optJSONObject("visit")),
        recentVisits = boundedVisits(visitStarts)
    )
}

private fun boundedVisits(starts: List<Long>): List<Long> =
    starts.filter { it > 0L }.distinct().sorted().takeLast(MaruGreetingMemory.MAX_RECENT_VISITS)

internal fun mergeMaruGreetingMemory(
    current: MaruGreetingMemory,
    incoming: MaruGreetingMemory
): MaruGreetingMemory {
    val mergedEpochs = (current.lastShownEpochByLineId.keys + incoming.lastShownEpochByLineId.keys)
        .associateWith { key ->
            maxOf(
                current.lastShownEpochByLineId[key] ?: 0L,
                incoming.lastShownEpochByLineId[key] ?: 0L
            )
        }
        .filterValues { it > 0L }
        .entries
        .sortedByDescending { it.value }
        .take(MaruGreetingMemory.MAX_LAST_SHOWN_ENTRIES)
        .associate { it.key to it.value }

    val currentMax = current.lastShownEpochByLineId.values.maxOrNull() ?: 0L
    val incomingMax = incoming.lastShownEpochByLineId.values.maxOrNull() ?: 0L
    val newer = if (incomingMax >= currentMax) incoming else current
    val older = if (incomingMax >= currentMax) current else incoming

    val mergedLines = (older.recentLineIds + newer.recentLineIds)
        .filter { it.isNotBlank() }
        .fold(mutableListOf<String>()) { acc, id ->
            acc.remove(id)
            acc.add(id)
            acc
        }
        .takeLast(MaruGreetingMemory.MAX_RECENT_LINE_IDS)

    val mergedIdeas = (older.recentIdeaGroups + newer.recentIdeaGroups)
        .filter { it.isNotBlank() }
        .takeLast(MaruGreetingMemory.MAX_RECENT_IDEA_GROUPS)

    val mergedEvents = (older.recentEventKeys + newer.recentEventKeys)
        .filter { it.isNotBlank() }
        .fold(mutableListOf<String>()) { acc, key ->
            acc.remove(key)
            acc.add(key)
            acc
        }
        .takeLast(MaruGreetingMemory.MAX_RECENT_EVENT_KEYS)

    return MaruGreetingMemory(
        recentLineIds = mergedLines,
        recentIdeaGroups = mergedIdeas,
        lastShownEpochByLineId = mergedEpochs,
        quietVisitsSinceSilence = newer.quietVisitsSinceSilence,
        recentEventKeys = mergedEvents,
        presentations = MaruPresentations.merge(current.presentations, incoming.presentations),
        visit = current.visit,
        recentVisits = boundedVisits(current.recentVisits + incoming.recentVisits)
    )
}
