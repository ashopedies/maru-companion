package com.example.data

import com.example.domain.ForeverCharacter
import com.example.domain.WowRegion
import com.example.domain.WowRuleset

/**
 * Direct Battle.net OAuth is intentionally disabled so Maru Forever never requires
 * embedded client secrets or API keys. Armory lookups use public Blizzard Armory pages
 * via [ForeverArmoryLinkClient] and Auction House pricing uses public AHledger snapshots
 * plus local 7-day history caching.
 */
class BlizzardApiClient {
    fun hasConfiguredCredentials(): Boolean = false

    suspend fun fetchCharacterFromArmory(
        name: String,
        region: WowRegion,
        ruleset: WowRuleset
    ): Result<ForeverCharacter> = Result.failure(
        IllegalStateException("Import a /simc or WoWSims profile.")
    )

    suspend fun fetchRulesetAuctionPrices(
        region: WowRegion,
        ruleset: WowRuleset
    ): Result<Map<Int, Pair<Long, Int>>> = Result.failure(
        IllegalStateException("Direct Blizzard OAuth is disabled; use public AHledger and local history cache.")
    )
}
