package com.example.data

import java.util.Locale

/** What the Chronicle can honestly say about one guild member. */
data class GuildMemberHistory(
    val member: GuildChronicleMemberState,
    /** Lowest to highest level seen during the current stay, only when a gain was seen. */
    val levelsSeen: Pair<Int, Int>?,
    /** The same per profession. */
    val skillsSeen: List<GuildSkillGain>,
    val isBackOnRoster: Boolean,
    /** Newest first. */
    val entries: List<GuildChronicleDisplayEntry>
)

data class GuildSkillGain(val profession: String, val from: Int, val to: Int)

/**
 * Reads the stored [GuildChronicleGuildRecord] back as short ledger notes. It only reads.
 *
 * A gain counts only when both ends were seen while the member was on the roster. The Chronicle can hold gains that span
 * an absence, for example a skill first checked again long after a return, so those are left out here.
 */
object GuildFamiliarity {
    const val MAX_ENTRIES = 5
    private const val RECENT_MS = 7L * 24L * 3_600_000L
    private const val ONE_DAY_MS = 24L * 3_600_000L

    internal class Gain(val event: GuildChronicleEvent, val track: String, val from: Int, val to: Int)

    internal class Witnessed(
        val events: List<GuildChronicleEvent>,
        val gains: List<Gain>,
        val currentStay: List<Gain>,
        val isBack: Boolean
    )

    fun memberHistory(record: GuildChronicleGuildRecord?, slug: String): GuildMemberHistory? {
        val cleanSlug = slug.trim().lowercase(Locale.ROOT)
        val member = record?.members?.get(cleanSlug) ?: return null
        val witnessed = witnessed(record.events.filter { it.characterSlug == cleanSlug })
        val levels = witnessed.currentStay.filter { it.track == LEVEL }
        val skills = witnessed.currentStay.filter { it.track != LEVEL }.groupBy { it.track }.map { (_, gains) ->
            GuildSkillGain(gains.last().event.professionName.orEmpty(), gains.minOf { it.from }, gains.maxOf { it.to })
        }
        return GuildMemberHistory(
            member = member,
            levelsSeen = if (levels.isEmpty()) null else levels.minOf { it.from } to levels.maxOf { it.to },
            skillsSeen = skills.sortedByDescending { it.to },
            isBackOnRoster = witnessed.isBack && member.isCurrentlyInRoster,
            entries = GuildChronicle.buildDisplayEntries(record.copy(events = witnessed.events)).take(MAX_ENTRIES)
        )
    }

    /** The one fact shown when a member's plaque is tapped. The plaque already says the name, and the line has to fit a phone. */
    fun plaqueFact(record: GuildChronicleGuildRecord?, slug: String, shortName: String): String? {
        if (record == null) return null
        val history = memberHistory(record, slug) ?: return "Nothing in the ledger on $shortName yet. I'll get to it."
        val member = history.member
        val gain = history.levelsSeen?.let { (from, to) -> "Lv $from → $to" }
            ?: history.skillsSeen.firstOrNull()?.let { "${it.profession} ${it.from} → ${it.to}" }
        val noted = member.highestObservedProfessionSkills.maxByOrNull { it.value }?.let { (key, skill) ->
            "${member.professionNamesByKey[key] ?: key.replaceFirstChar { it.titlecase(Locale.ROOT) }} $skill on record"
        } ?: member.firstSeenLevel?.let { "first level on record $it" }
        return listOfNotNull(gain ?: noted, since(member.firstSeenEpochMs)?.let { "noted since $it" })
            .joinToString(" · ")
    }

    /**
     * The quiet line under the plaques. [alreadyShown] is the level-up the Guild screen shows right below the Hall, so it
     * isn't said twice.
     */
    fun hallLine(
        record: GuildChronicleGuildRecord?,
        activeCharacterName: String?,
        alreadyShown: GuildLevelUpEvent?,
        nowMs: Long
    ): String? {
        if (record == null) return null
        val gains = record.events.filter { it.characterSlug != null }.groupBy { it.characterSlug }
            .flatMap { (_, events) -> witnessed(events).gains }
        val self = activeCharacterName?.trim()?.takeIf { it.isNotEmpty() }
        val recent = gains.asSequence()
            .filter { it.event.observedAtEpochMs > 0L && nowMs - it.event.observedAtEpochMs in 0L until RECENT_MS }
            .filter { record.members[it.event.characterSlug]?.isCurrentlyInRoster == true }
            .filterNot { self != null && (it.event.characterName.equals(self, true) || it.event.characterSlug == GuildLedger.slugify(self)) }
            .filterNot { it.track == LEVEL && it.event.characterSlug == alreadyShown?.characterSlug && it.to == alreadyShown?.toLevel }
            .map { it.event }
            .maxWithOrNull(compareBy({ it.observedAtEpochMs }, { it.evidence.strength }, { it.id }))
        if (recent != null) {
            val isDateKnown = recent.evidence != GuildChronicleEvidenceKind.DISCOVERED_LATER
            return recent.headline.removeSuffix(" (300/300)") + if (isDateKnown) "" else " · date unknown"
        }

        val since = since(record.firstObservedEpochMs)
        val first60 = GuildChronicle.firstRecordedLevel60Event(record)
        // Counted per level, so two phones' notes on the same climb aren't added up.
        val levels = gains.filter { it.track == LEVEL }
            .flatMapTo(HashSet()) { gain -> (gain.from + 1..gain.to).map { gain.event.characterSlug to it } }.size
        return when {
            first60 != null && (levels == 0 || nowMs / ONE_DAY_MS % 2L == 0L) ->
                "First Lv 60 in the ledger: ${first60.characterName}, noted ${HearthCompanion.formatHearthShortDate(first60.observedAtEpochMs)}"
            levels > 0 -> listOfNotNull(
                since?.let { "In Maru's ledger since $it" }, "$levels ${if (levels == 1) "level" else "levels"} gained"
            ).joinToString(" · ")
            else -> {
                val count = record.members.values.count { it.isCurrentlyInRoster }
                listOfNotNull(since?.let { "First page $it" }, "$count noted")
                    .joinToString(" · ") + ". Room for more."
            }
        }
    }

    private fun since(epochMs: Long): String? = HearthCompanion.formatHearthShortDate(epochMs).ifBlank { null }

    /** One member's events, without the gains that reach across an absence. */
    internal fun witnessed(events: List<GuildChronicleEvent>): Witnessed {
        val gains = mutableListOf<Gain>()
        val currentStay = mutableListOf<Gain>()
        val dropped = HashSet<String>()
        val verdicts = HashMap<String, Boolean>()
        // After a return: the last value seen per track since then. A gain has to start from one of these.
        val seenSinceReturn = HashMap<String, Int>()
        var isPresent = true
        var isBack = false
        events.sortedWith(compareBy({ it.observedAtEpochMs }, { membershipOrder(it.kind) }, { it.toLevel ?: it.toSkill ?: 0 }))
            .forEach { event ->
                when (event.kind) {
                    GuildChronicleEventKind.MEMBER_LEFT -> {
                        isPresent = false
                        currentStay.clear()
                        seenSinceReturn.clear()
                    }
                    GuildChronicleEventKind.MEMBER_JOINED -> if (!isPresent) {
                        isPresent = true
                        isBack = true
                        event.toLevel?.let { seenSinceReturn[LEVEL] = it }
                    }
                    else -> gainOf(event)?.let { gain ->
                        // One climb can be several events: a crossed milestone and the level itself.
                        val climb = "${gain.track}|${gain.from}|${gain.to}|${event.observedAtEpochMs}"
                        val isWitnessed = verdicts.getOrPut(climb) {
                            val seen = isPresent && (!isBack || seenSinceReturn[gain.track] == gain.from)
                            if (isPresent) seenSinceReturn[gain.track] = gain.to
                            seen
                        }
                        if (isWitnessed) {
                            gains += gain
                            currentStay += gain
                        } else {
                            dropped += event.id
                        }
                    }
                }
            }
        return Witnessed(events.filterNot { it.id in dropped }, gains, currentStay, isBack && isPresent)
    }

    private fun membershipOrder(kind: GuildChronicleEventKind): Int = when (kind) {
        GuildChronicleEventKind.MEMBER_LEFT -> 0
        GuildChronicleEventKind.MEMBER_JOINED -> 1
        else -> 2
    }

    private fun gainOf(event: GuildChronicleEvent): Gain? {
        if (event.evidence == GuildChronicleEvidenceKind.BASELINE_OBSERVED) return null
        val profession = event.professionName?.takeIf { it.isNotBlank() }
        val from = (if (profession == null) event.fromLevel else event.fromSkill) ?: return null
        val to = (if (profession == null) event.toLevel else event.toSkill) ?: return null
        return if (to > from) Gain(event, profession?.lowercase(Locale.ROOT) ?: LEVEL, from, to) else null
    }

    internal const val LEVEL = "level"
}
