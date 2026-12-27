package com.example.data

/**
 * How strongly a Sketchbook page supports the event it describes.
 *
 * Only a page holding both sides of a change (the level, skill or item before and after) shows
 * progression between two snapshots. A page with just the result shows something Maru found out
 * later, and notes about banks or friends describe a state rather than progress.
 *
 * Worked out from what each page already stores, so older pages and backups need no migration.
 */
val SketchbookMemoryRecord.evidenceKind: GuildChronicleEvidenceKind
    get() {
        val hasBeforeAndAfter = when (kind) {
            SketchbookMemoryKind.LEVEL_UP -> isIncrease(oldLevel, newLevel)
            SketchbookMemoryKind.PROFESSION_MILESTONE,
            SketchbookMemoryKind.PROFESSION_GAIN -> isIncrease(oldSkill, newSkill)
            SketchbookMemoryKind.GEAR_CHANGE -> incomingItem != null && outgoingItem != null
            SketchbookMemoryKind.BANK_INSIGHT,
            SketchbookMemoryKind.FRIEND_PAIRED -> return GuildChronicleEvidenceKind.BASELINE_OBSERVED
        }
        return if (hasBeforeAndAfter) {
            GuildChronicleEvidenceKind.CONFIRMED_PROGRESSION
        } else {
            GuildChronicleEvidenceKind.DISCOVERED_LATER
        }
    }

private fun isIncrease(before: Int?, after: Int?): Boolean = before != null && after != null && after > before
