package com.example.domain

/**
 * Decides which item database rows are too unreliable to recommend.
 * Shared by the auction scan and the dungeon drops.
 */
internal object GearDataSafety {
    const val APPROXIMATE_DPS = "Approximate weapon DPS"
    const val UNVERIFIED = "Unverified item data"
    const val RANDOM_SUFFIX = "Random suffix / unfixed stats"

    // Rows with estimated=1 are normal Classic exports, so that flag alone doesn't make a row unsafe.
    fun unreliableRowReason(
        hasApproximateDps: Boolean,
        weaponDps: Double,
        isHidden: Boolean,
        isJunk: Boolean,
        isUnverified: Boolean
    ): String? = when {
        hasApproximateDps && weaponDps > 0.0 -> APPROXIMATE_DPS
        isHidden || isJunk || isUnverified -> UNVERIFIED
        else -> null
    }

    /** An uncommon item with only armor or weapon DPS gets its real stats from a random suffix. */
    fun isMissingRandomSuffix(quality: Int, stats: CharacterStats): Boolean =
        quality == 2 && stats.copy(armor = 0.0, weaponDps = 0.0) == CharacterStats()
}
