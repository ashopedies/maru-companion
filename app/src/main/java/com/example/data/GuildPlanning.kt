package com.example.data

import com.example.domain.CharacterProfessionProfile
import com.example.domain.ForeverCharacter
import com.example.domain.ItemDisplayResolver
import com.example.domain.WowClass
import com.example.domain.WowRegion
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Local guild-planning role for two-player group coordination.
 * Strictly isolated from Gear's [com.example.domain.CharacterPlayIntent] scoring preference:
 * changing a character's guild role never alters Gear rankings or recommendations.
 */
enum class GuildPlanningRole(
    val label: String,
    val alsoLabel: String,
    val shortChipLabel: String
) {
    HEALER(label = "Healer", alsoLabel = "Also heals", shortChipLabel = "Healer"),
    TANK(label = "Tank", alsoLabel = "Also tanks", shortChipLabel = "Tank"),
    DAMAGE(label = "Damage", alsoLabel = "Also deals damage", shortChipLabel = "Damage")
}

/**
 * Explicit, user-assigned ownership tag for characters in a small friend guild.
 * Never inferred automatically.
 */
enum class GuildMemberOwner(val label: String) {
    MINE("Mine"),
    FRIEND("Friend's")
}

/**
 * Local planning note attached to a guild member.
 * Always presented as the user's own local note, never as the friend's declaration,
 * and preserved across Armory and guild roster refreshes.
 */
data class GuildMemberPlanningNote(
    val memberKey: String,
    val owner: GuildMemberOwner? = null,
    val usualRole: GuildPlanningRole? = null,
    val secondaryRole: GuildPlanningRole? = null,
    val updatedAtEpochMs: Long = 0L
) {
    val isEmpty: Boolean
        get() = owner == null && usualRole == null && secondaryRole == null

    val hasAnyRoleNote: Boolean
        get() = usualRole != null || secondaryRole != null

    fun coversRole(role: GuildPlanningRole): Boolean =
        usualRole == role || secondaryRole == role
}

/**
 * Per-active-character pairing preference within a guild, plus an optional short
 * "Next time we play" planning note.
 */
data class GuildCharacterPairing(
    val guildKey: String,
    val activeCharacterId: String,
    val partnerMemberSlug: String? = null,
    val nextPlayNote: String = "",
    val updatedAtEpochMs: Long = 0L
) {
    val isEmpty: Boolean
        get() = partnerMemberSlug.isNullOrBlank() && nextPlayNote.isBlank()
}

/**
 * Cached public Forever Armory profile snapshot for a guildmate.
 * Saved independently per member so partial refreshes or failed fetches preserve prior verified data.
 */
data class CachedGuildMemberProfile(
    val memberKey: String,
    val characterSlug: String,
    val region: WowRegion,
    val name: String,
    val level: Int? = null,
    val wowClass: WowClass? = null,
    val verifiedSpec: String? = null,
    val isSpecAmbiguous: Boolean = false,
    val talentsSummary: String? = null,
    val talentTrees: List<ArmoryTalentTree> = emptyList(),
    val professions: List<ArmoryProfessionSnapshot> = emptyList(),
    val blizzardLastUpdatedIso: String? = null,
    val lastCheckedAtEpochMs: Long = 0L,
    val lastObservedBuildOrSkillChangeMs: Long? = null,
    val armoryUrl: String? = null,
    val locale: String = "en-us"
) {
    val normalizedSlug: String
        get() = characterSlug.trim().lowercase(Locale.ROOT)
}

/**
 * Spec resolution result keeping verified spec, ambiguity, and source-reported vs spec-inferred roles distinct.
 */
data class ResolvedSpecState(
    val canonicalSpec: String? = null,
    val isAmbiguous: Boolean = false,
    val splitLabel: String? = null,
    val inferredRole: GuildPlanningRole? = null,
    val sourceRole: GuildPlanningRole? = null
)

/**
 * Resolved view model of a single guild roster member combining:
 * 1) Verified guild roster identity
 * 2) Fresh own-character profile or cached guildmate Armory profile
 * 3) User's local planning note (ownership + usual/secondary roles)
 */
data class ResolvedGuildMember(
    val member: GuildRosterMemberSnapshot,
    val memberKey: String,
    val isOwnActiveCharacter: Boolean,
    val hasProfileData: Boolean,
    val verifiedSpec: String?,
    val isSpecAmbiguous: Boolean,
    val specSplitLabel: String?,
    val inferredRole: GuildPlanningRole?,
    val sourceRole: GuildPlanningRole? = null,
    val planningNote: GuildMemberPlanningNote?,
    val professions: List<ArmoryProfessionSnapshot>,
    val blizzardLastUpdatedIso: String?,
    val profileLastCheckedAtEpochMs: Long?,
    val lastObservedChangeMs: Long?
) {
    val owner: GuildMemberOwner?
        get() = planningNote?.owner

    val localUsualRole: GuildPlanningRole?
        get() = planningNote?.usualRole

    val localSecondaryRole: GuildPlanningRole?
        get() = planningNote?.secondaryRole

    val hasLocalRoleNote: Boolean
        get() = planningNote?.hasAnyRoleNote == true

    val hasAnyKnownRole: Boolean
        get() = hasLocalRoleNote || sourceRole != null || inferredRole != null

    /**
     * Verified spec + class text (Armory fact only, never mixed with local planning role).
     * Examples: "Shadow Priest", "Restoration Shaman", "Priest (21/20/10 split)", "Priest".
     */
    val specAndClassLabel: String
        get() {
            val className = member.wowClass?.displayName
            return when {
                !verifiedSpec.isNullOrBlank() && className != null -> "$verifiedSpec $className"
                !verifiedSpec.isNullOrBlank() -> verifiedSpec
                isSpecAmbiguous && !specSplitLabel.isNullOrBlank() && className != null ->
                    "$className ($specSplitLabel split)"
                isSpecAmbiguous && className != null -> "$className (Hybrid split)"
                className != null -> className
                else -> "Class unknown"
            }
        }

    /**
     * Concise, scannable combined line keeping verified Armory spec and local/source/inferred role distinct.
     * Examples:
     * - "Shadow Priest · Also heals"
     * - "Shadow Priest · Usually Healer"
     * - "Restoration Shaman · Healer (Armory)" (explicit source role)
     * - "Restoration Shaman · Likely healer" (spec-inferred only)
     * - "Priest · Role unknown" (insufficient evidence)
     */
    val compactSpecAndRoleLine: String
        get() {
            val base = specAndClassLabel
            val usual = localUsualRole
            val secondary = localSecondaryRole?.takeIf { it != usual }
            return when {
                usual != null && secondary != null -> {
                    if (inferredRole == usual || sourceRole == usual) {
                        "$base · ${usual.label} · ${secondary.alsoLabel}"
                    } else {
                        "$base · Usually ${usual.label} · ${secondary.alsoLabel}"
                    }
                }
                usual != null -> {
                    if (inferredRole == usual || sourceRole == usual) {
                        "$base · ${usual.label}"
                    } else {
                        "$base · Usually ${usual.label}"
                    }
                }
                secondary != null -> "$base · ${secondary.alsoLabel}"
                sourceRole != null -> "$base · ${sourceRole.label} (Armory)"
                inferredRole != null -> "$base · Likely ${inferredRole.label.lowercase(Locale.ROOT)}"
                else -> "$base · Role unknown"
            }
        }

    /** Short attribution text explaining whether the role comes from the user's note, Armory role field, or Armory spec. */
    val roleProvenanceLabel: String?
        get() = when {
            hasLocalRoleNote -> "Your note"
            sourceRole != null -> "Reported by Armory"
            inferredRole != null -> "Likely from Armory spec"
            else -> null
        }

    fun isProfileStale(nowMs: Long): Boolean =
        GuildPlanning.isProfileStale(profileLastCheckedAtEpochMs, nowMs)

    fun cachedAgeLabel(nowMs: Long): String? =
        GuildPlanning.formatCachedAge(profileLastCheckedAtEpochMs, nowMs)
}

/**
 * Role filter partition separating locally recorded/reported roles from spec-inferred possibilities.
 */
data class GuildRoleFilterResult(
    val filter: GuildPlanningRole?,
    val recordedMatches: List<ResolvedGuildMember>,
    val specInferredMatches: List<ResolvedGuildMember>,
    val unknownRoleCount: Int,
    val totalConsideredCount: Int
) {
    val allMatches: List<ResolvedGuildMember>
        get() = recordedMatches + specInferredMatches

    val isEmpty: Boolean
        get() = recordedMatches.isEmpty() && specInferredMatches.isEmpty()
}

data class GuildProfessionHolder(
    val resolvedMember: ResolvedGuildMember,
    val canonicalProfessionName: String,
    val skillPoints: Int,
    val maxSkillPoints: Int,
    val isPrimary: Boolean
) {
    val formattedSkill: String
        get() = GuildPlanning.formatProfessionSkill(skillPoints, maxSkillPoints)
}

data class GuildProfessionGroup(
    val canonicalName: String,
    val isPrimary: Boolean,
    val holders: List<GuildProfessionHolder>
) {
    val topHolder: GuildProfessionHolder
        get() = holders.first()
}

data class GuildProfessionDirectory(
    val groups: List<GuildProfessionGroup>,
    val profilesAvailableCount: Int,
    val totalMemberCount: Int,
    val missingProfileMembers: List<ResolvedGuildMember>
) {
    val isPartialCoverage: Boolean
        get() = totalMemberCount > 0 && profilesAvailableCount < totalMemberCount

    val highestSkillLabel: String
        get() = if (isPartialCoverage) "Highest known skill" else "Highest skill"

    val coverageLabel: String
        get() = if (totalMemberCount > 0) {
            "$profilesAvailableCount of $totalMemberCount profiles"
        } else {
            "No members cached"
        }
}

object GuildPlanning {
    const val MAX_PROFILE_REFRESH_BATCH = 60
    const val PROFILE_STALE_MS = 6L * 60L * 60L * 1000L // 6 hours

    /** Guilds up to this size refresh roster and member profiles with a single "Sync guild" tap. */
    const val SMALL_GUILD_MAX_MEMBERS = 10
    const val SMALL_GUILD_PROFILE_STALE_MS = 10L * 60L * 1000L // 10 minutes

    fun isSmallGuild(snapshot: GuildSnapshot?): Boolean =
        snapshot != null && snapshot.members.isNotEmpty() &&
            maxOf(snapshot.memberCount, snapshot.members.size) <= SMALL_GUILD_MAX_MEMBERS

    fun isProfileStale(lastCheckedAtEpochMs: Long?, nowMs: Long): Boolean =
        lastCheckedAtEpochMs == null || lastCheckedAtEpochMs <= 0L || (nowMs - lastCheckedAtEpochMs) >= PROFILE_STALE_MS

    fun formatCachedAge(lastCheckedAtEpochMs: Long?, nowMs: Long): String? {
        val ts = lastCheckedAtEpochMs?.takeIf { it > 0L } ?: return null
        return "Cached ${com.example.domain.formatRelativeAge(ts, nowMs)}"
    }

    fun parseSourceReportedRole(raw: String?): GuildPlanningRole? {
        val clean = raw?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return null
        return when {
            clean == "HEALER" || clean == "HEAL" || clean == "HEALING" -> GuildPlanningRole.HEALER
            clean == "TANK" || clean == "TANKING" -> GuildPlanningRole.TANK
            clean == "DAMAGE" || clean == "DPS" || clean == "DAMAGE_DEALER" || clean == "DAMAGER" -> GuildPlanningRole.DAMAGE
            else -> null
        }
    }

    fun memberKey(region: WowRegion, characterSlug: String): String =
        "${region.code}|${characterSlug.trim().lowercase(Locale.ROOT)}"

    fun pairingKey(guildKey: String, activeCharacterId: String): String =
        "${guildKey.trim().lowercase(Locale.ROOT)}|${activeCharacterId.trim()}"

    fun isOwnedCharacterMatch(
        memberName: String?,
        memberSlug: String?,
        guildRegion: WowRegion?,
        ownedCharacters: List<ForeverCharacter>
    ): Boolean {
        val cleanName = memberName?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        val cleanSlug = memberSlug?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
        if (cleanName == null && cleanSlug == null) return false
        return ownedCharacters.any { owned ->
            val regionMatches = guildRegion == null || owned.region == guildRegion
            if (!regionMatches) return@any false
            val ownedName = owned.name.trim().lowercase(Locale.ROOT)
            val ownedSlug = ownedName.replace(' ', '-')
            (cleanName != null && cleanName == ownedName) ||
                (cleanSlug != null && (cleanSlug == ownedSlug || cleanSlug == ownedName))
        }
    }

    /** "Pair with" is for other players; a character the user owns can only be unpaired. */
    fun canPairWith(
        member: GuildRosterMemberSnapshot,
        region: WowRegion,
        ownedCharacters: List<ForeverCharacter>,
        planningNote: GuildMemberPlanningNote? = null
    ): Boolean = planningNote?.owner != GuildMemberOwner.MINE &&
        !isOwnedCharacterMatch(member.name, member.normalizedSlug, region, ownedCharacters)

    /**
     * Strict skill formatting rule:
     * - Both skill & max known -> "225/300"
     * - Only current skill known -> "225"
     * - Only profession name known -> "Skill unknown"
     */
    fun formatProfessionSkill(skillPoints: Int, maxSkillPoints: Int): String = when {
        skillPoints > 0 && maxSkillPoints > 0 -> "$skillPoints/$maxSkillPoints"
        skillPoints > 0 -> "$skillPoints"
        else -> "Skill unknown"
    }

    /**
     * Normalizes English and German profession names so German-locale and English-locale Armory
     * profiles group cleanly together in "Our professions".
     */
    fun canonicalProfessionName(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return ""
        val lower = trimmed.lowercase(Locale.ROOT)
            .replace("ä", "ae")
            .replace("ö", "oe")
            .replace("ü", "ue")
            .replace("ß", "ss")
        return when {
            lower == "alchemy" || lower == "alchemie" -> "Alchemy"
            lower == "herbalism" || lower == "kraeuterkunde" -> "Herbalism"
            lower == "tailoring" || lower == "schneiderei" -> "Tailoring"
            lower == "enchanting" || lower == "verzauberkunst" -> "Enchanting"
            lower == "engineering" || lower == "ingenieurskunst" -> "Engineering"
            lower == "blacksmithing" || lower == "schmiedekunst" -> "Blacksmithing"
            lower == "mining" || lower == "bergbau" -> "Mining"
            lower == "leatherworking" || lower == "lederverarbeitung" -> "Leatherworking"
            lower == "skinning" || lower == "kuerschnerei" -> "Skinning"
            lower == "cooking" || lower == "kochkunst" -> "Cooking"
            lower == "first aid" || lower == "erste hilfe" -> "First Aid"
            lower == "fishing" || lower == "angeln" -> "Fishing"
            else -> trimmed
        }
    }

    fun isSecondaryProfession(canonicalName: String): Boolean =
        canonicalName.equals("Cooking", ignoreCase = true) ||
            canonicalName.equals("First Aid", ignoreCase = true) ||
            canonicalName.equals("Fishing", ignoreCase = true)

    /**
     * Resolves verified specialization and unambiguous role suggestion from talent trees or spec string.
     *
     * Rules:
     * 1. Localized specs (e.g. German "Wiederherstellung", "Schatten") normalize via stable ID / canonical map.
     * 2. If talent trees are tied (e.g. 20/20/0) or closely split hybrid (e.g. 21/20/10), mark ambiguous and
     *    do NOT infer a single spec or role.
     * 3. Infer a role suggestion ONLY when the Forever spec mapping is unambiguous:
     *    - Restoration (Shaman/Druid), Holy (Priest/Paladin) -> HEALER
     *    - Protection (Warrior/Paladin) -> TANK
     *    - Pure DPS specs -> DAMAGE
     *    - Discipline (Priest), Feral (Druid), ambiguous splits, or class-only with no spec -> null (unknown).
     */
    fun resolveSpecState(
        wowClass: WowClass?,
        rawSpec: String?,
        talentTrees: List<ArmoryTalentTree>
    ): ResolvedSpecState {
        val totalTreePoints = talentTrees.sumOf { it.spent.coerceAtLeast(0) }
        if (talentTrees.isNotEmpty() && totalTreePoints > 0) {
            val splitLabel = talentTrees.joinToString("/") { it.spent.coerceAtLeast(0).toString() }
            val sorted = talentTrees.sortedByDescending { it.spent }
            val top = sorted[0]
            val second = sorted.getOrNull(1)
            val isTied = second != null && top.spent == second.spent
            val isCloseHybrid = second != null && second.spent >= 10 && (top.spent - second.spent) <= 3
            if (isTied || isCloseHybrid) {
                return ResolvedSpecState(
                    canonicalSpec = null,
                    isAmbiguous = true,
                    splitLabel = splitLabel,
                    inferredRole = null
                )
            }
            val canonical = ItemDisplayResolver.canonicalSpecName(top.id, top.name)
                .takeIf { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) && !it.equals("Hybrid", ignoreCase = true) }
            return ResolvedSpecState(
                canonicalSpec = canonical,
                isAmbiguous = false,
                splitLabel = splitLabel,
                inferredRole = inferUnambiguousRole(wowClass, canonical)
            )
        }

        val cleanedRaw = rawSpec?.trim()?.takeIf {
            it.isNotBlank() && !it.equals("Unknown", ignoreCase = true)
        } ?: return ResolvedSpecState()

        if (cleanedRaw.equals("Hybrid", ignoreCase = true) || cleanedRaw.contains("Hybrid", ignoreCase = true)) {
            return ResolvedSpecState(
                canonicalSpec = null,
                isAmbiguous = true,
                splitLabel = null,
                inferredRole = null
            )
        }

        val canonical = ItemDisplayResolver.canonicalSpecName(cleanedRaw, cleanedRaw)
            .takeIf { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }
        return ResolvedSpecState(
            canonicalSpec = canonical,
            isAmbiguous = false,
            splitLabel = null,
            inferredRole = inferUnambiguousRole(wowClass, canonical)
        )
    }

    /**
     * Returns a suggested role ONLY when the WoW Forever specialization unambiguously implies one.
     * Class alone, Discipline Priest, Feral Druid, or missing/ambiguous spec always returns null.
     */
    fun inferUnambiguousRole(wowClass: WowClass?, canonicalSpec: String?): GuildPlanningRole? {
        val spec = canonicalSpec?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return when (spec) {
            "Restoration" -> if (wowClass == null || wowClass == WowClass.SHAMAN || wowClass == WowClass.DRUID) {
                GuildPlanningRole.HEALER
            } else null

            "Holy" -> if (wowClass == null || wowClass == WowClass.PRIEST || wowClass == WowClass.PALADIN) {
                GuildPlanningRole.HEALER
            } else null

            "Protection" -> if (wowClass == null || wowClass == WowClass.WARRIOR || wowClass == WowClass.PALADIN) {
                GuildPlanningRole.TANK
            } else null

            // Ambiguous Classic/Forever trees: Discipline can heal/support, Feral can tank or melee DPS
            "Discipline", "Feral" -> null

            // Clear damage specs
            "Shadow",
            "Elemental",
            "Enhancement",
            "Balance",
            "Arms",
            "Fury",
            "Retribution",
            "Arcane",
            "Fire",
            "Frost",
            "Assassination",
            "Combat",
            "Subtlety",
            "Beast Mastery",
            "Marksmanship",
            "Survival",
            "Affliction",
            "Demonology",
            "Destruction" -> GuildPlanningRole.DAMAGE

            else -> null
        }
    }

    /**
     * Converts a fresh [ArmoryProfilePreview] into a [CachedGuildMemberProfile] and merges with any
     * prior cached snapshot so [lastObservedBuildOrSkillChangeMs] updates only when build or skill changed.
     */
    fun toCachedMemberProfile(
        member: GuildRosterMemberSnapshot,
        region: WowRegion,
        preview: ArmoryProfilePreview,
        existing: CachedGuildMemberProfile? = null,
        checkedAtEpochMs: Long = preview.fetchedAtEpochMs
    ): CachedGuildMemberProfile {
        val key = memberKey(region, member.normalizedSlug)
        val specState = resolveSpecState(
            wowClass = preview.character.wowClass,
            rawSpec = preview.character.spec,
            talentTrees = preview.talentTrees
        )
        val incoming = CachedGuildMemberProfile(
            memberKey = key,
            characterSlug = member.normalizedSlug,
            region = region,
            name = preview.character.name.ifBlank { member.name },
            level = preview.character.level.takeIf { it in 1..60 } ?: member.level.takeIf { it in 1..60 },
            wowClass = preview.character.wowClass,
            verifiedSpec = specState.canonicalSpec,
            isSpecAmbiguous = specState.isAmbiguous,
            talentsSummary = preview.character.talentsSummary,
            talentTrees = preview.talentTrees,
            professions = preview.professions,
            blizzardLastUpdatedIso = preview.blizzardLastUpdatedIso,
            lastCheckedAtEpochMs = checkedAtEpochMs,
            lastObservedBuildOrSkillChangeMs = existing?.lastObservedBuildOrSkillChangeMs,
            armoryUrl = preview.armoryUrl.ifBlank { member.armoryUrl },
            locale = preview.locale
        )
        return mergeCachedProfile(existing, incoming)
    }

    /**
     * What the user already saved about their own [hero] (Armory import, Lua and manual professions),
     * joined with the [cached] guild profile, fresher source first. For display only: never store it as
     * a guild profile, because it does not come from one single check.
     */
    fun ownCharacterProfile(
        member: GuildRosterMemberSnapshot,
        region: WowRegion,
        hero: ForeverCharacter,
        saved: SavedArmoryProfileRecord?,
        professionProfile: CharacterProfessionProfile?,
        cached: CachedGuildMemberProfile?
    ): CachedGuildMemberProfile {
        val ownImportMs = saved?.lastSuccessfulImportMs ?: 0L
        val cachedCheckMs = cached?.lastCheckedAtEpochMs ?: 0L
        val ownFirst = cached == null || ownImportMs >= cachedCheckMs
        val ownTrees = saved?.talentTrees.orEmpty()
        val cachedTrees = cached?.talentTrees.orEmpty()
        val talentTrees = if (ownFirst) ownTrees.ifEmpty { cachedTrees } else cachedTrees.ifEmpty { ownTrees }
        val ownSpec = hero.spec.takeIf { it.isNotBlank() && !it.equals("Unknown", true) }
        val specState = resolveSpecState(
            wowClass = hero.wowClass,
            rawSpec = if (ownFirst) ownSpec ?: cached?.verifiedSpec else cached?.verifiedSpec ?: ownSpec,
            talentTrees = talentTrees
        )
        val ownProfs = saved?.professions.orEmpty()
        val cachedProfs = cached?.professions.orEmpty()
        return CachedGuildMemberProfile(
            memberKey = memberKey(region, member.normalizedSlug),
            characterSlug = member.normalizedSlug,
            region = region,
            name = hero.name,
            level = reconcileVerifiedLevel(cached?.level, cachedCheckMs, hero.level, ownImportMs),
            wowClass = hero.wowClass,
            verifiedSpec = specState.canonicalSpec,
            isSpecAmbiguous = specState.isAmbiguous,
            talentsSummary = if (ownFirst) hero.talentsSummary ?: cached?.talentsSummary else cached?.talentsSummary,
            talentTrees = talentTrees,
            professions = mergeProfessionsForMember(
                if (ownFirst) ownProfs.ifEmpty { cachedProfs } else cachedProfs.ifEmpty { ownProfs },
                professionProfile?.professions.orEmpty()
            ),
            blizzardLastUpdatedIso = if (ownFirst) {
                saved?.blizzardLastUpdatedIso ?: cached?.blizzardLastUpdatedIso
            } else {
                cached?.blizzardLastUpdatedIso ?: saved?.blizzardLastUpdatedIso
            },
            lastCheckedAtEpochMs = maxOf(ownImportMs, cachedCheckMs),
            lastObservedBuildOrSkillChangeMs = cached?.lastObservedBuildOrSkillChangeMs,
            armoryUrl = saved?.armoryUrl?.takeIf { it.isNotBlank() } ?: cached?.armoryUrl ?: member.armoryUrl,
            locale = saved?.locale ?: cached?.locale ?: "en-us"
        )
    }

    /**
     * Reconciles a member's verified level across a guild roster snapshot and an individual
     * Armory profile snapshot. Prefers non-regressing verified progress (Lv 42 never drops
     * back to a stale Lv 41 roster cache) and prefers the fresher observation timestamp when
     * valid levels differ.
     */
    fun reconcileVerifiedLevel(
        rosterLevel: Int?,
        rosterObservedAtMs: Long,
        profileLevel: Int?,
        profileObservedAtMs: Long
    ): Int? {
        val validRoster = rosterLevel?.takeIf { it in 1..60 }
        val validProfile = profileLevel?.takeIf { it in 1..60 }
        return when {
            validRoster == null -> validProfile
            validProfile == null -> validRoster
            else -> maxOf(validRoster, validProfile)
        }
    }

    fun mergeCachedProfile(
        existing: CachedGuildMemberProfile?,
        incoming: CachedGuildMemberProfile
    ): CachedGuildMemberProfile {
        if (existing == null) return incoming
        if (existing.lastCheckedAtEpochMs > 0L &&
            incoming.lastCheckedAtEpochMs > 0L &&
            incoming.lastCheckedAtEpochMs < existing.lastCheckedAtEpochMs
        ) {
            return existing
        }
        val changed = hasBuildOrSkillChanged(existing, incoming)
        val changeTs = when {
            changed -> incoming.lastCheckedAtEpochMs.takeIf { it > 0L } ?: existing.lastObservedBuildOrSkillChangeMs
            else -> existing.lastObservedBuildOrSkillChangeMs ?: incoming.lastObservedBuildOrSkillChangeMs
        }
        val reconciledLevel = reconcileVerifiedLevel(
            rosterLevel = existing.level,
            rosterObservedAtMs = existing.lastCheckedAtEpochMs,
            profileLevel = incoming.level,
            profileObservedAtMs = incoming.lastCheckedAtEpochMs
        )
        return incoming.copy(
            level = reconciledLevel,
            // Preserve previously verified professions/spec if an incoming snapshot unexpectedly omitted them
            verifiedSpec = incoming.verifiedSpec ?: if (!incoming.isSpecAmbiguous) existing.verifiedSpec else null,
            talentTrees = incoming.talentTrees.ifEmpty { existing.talentTrees },
            professions = incoming.professions.ifEmpty { existing.professions },
            blizzardLastUpdatedIso = incoming.blizzardLastUpdatedIso ?: existing.blizzardLastUpdatedIso,
            lastObservedBuildOrSkillChangeMs = changeTs
        )
    }

    private fun hasBuildOrSkillChanged(
        a: CachedGuildMemberProfile,
        b: CachedGuildMemberProfile
    ): Boolean {
        if (a.verifiedSpec != b.verifiedSpec || a.isSpecAmbiguous != b.isSpecAmbiguous) return true
        if (a.talentsSummary != b.talentsSummary) return true
        val profA = a.professions.associate { canonicalProfessionName(it.name) to Pair(it.skillPoints, it.maxSkillPoints) }
        val profB = b.professions.associate { canonicalProfessionName(it.name) to Pair(it.skillPoints, it.maxSkillPoints) }
        return profA != profB
    }

    /**
     * Resolves every member in [guild] by joining:
     * - User's own fresh saved Armory profiles & profession profiles (no redundant network fetch!)
     * - Cached guildmate Armory profiles
     * - Local planning notes (ownership, usual role, secondary role)
     */
    fun resolveGuildMembers(
        guild: FollowedGuildRecord,
        activeCharacterId: String?,
        activeCharacterName: String?,
        activeCharacterSlug: String?,
        savedArmoryProfiles: Map<String, SavedArmoryProfileRecord>,
        professionProfiles: Map<String, CharacterProfessionProfile>,
        cachedMemberProfiles: Map<String, CachedGuildMemberProfile>,
        planningNotes: Map<String, GuildMemberPlanningNote>
    ): List<ResolvedGuildMember> {
        val members = guild.latest?.members.orEmpty()
        if (members.isEmpty()) return emptyList()

        val ownSavedBySlug = buildMap<String, SavedArmoryProfileRecord> {
            savedArmoryProfiles.values.forEach { rec ->
                val ch = rec.cachedCharacter ?: return@forEach
                if (ch.region != guild.region) return@forEach
                val slug = GuildLedger.extractCharacterSlug(
                    rawUrl = rec.armoryUrl,
                    fallbackName = ch.name,
                    region = ch.region
                ).lowercase(Locale.ROOT)
                if (slug.isNotBlank()) {
                    val prev = get(slug)
                    if (prev == null || (rec.lastSuccessfulImportMs ?: 0L) >= (prev.lastSuccessfulImportMs ?: 0L)) {
                        put(slug, rec)
                    }
                }
            }
        }

        return members.map { member ->
            val key = memberKey(guild.region, member.normalizedSlug)
            val ownSaved = ownSavedBySlug[member.normalizedSlug]
            val cached = cachedMemberProfiles[key]
            val note = planningNotes[key]

            val isOwnActive = (activeCharacterSlug != null && member.normalizedSlug == activeCharacterSlug.lowercase(Locale.ROOT)) ||
                (activeCharacterName != null && member.name.equals(activeCharacterName, ignoreCase = true) &&
                    (activeCharacterId == null || ownSaved?.characterId == activeCharacterId || ownSaved == null))

            // Prefer the fresher source between own saved Armory profile and cached guildmate profile
            val ownImportMs = ownSaved?.lastSuccessfulImportMs ?: 0L
            val cachedCheckMs = cached?.lastCheckedAtEpochMs ?: 0L
            val useOwnAsPrimary = ownSaved != null && (cached == null || ownImportMs >= cachedCheckMs)

            val rosterObservedMs = guild.latest?.observedAtEpochMs?.takeIf { it > 0L }
                ?: guild.lastCheckedAtEpochMs?.takeIf { it > 0L }
                ?: 0L
            val ownValidLevel = ownSaved?.cachedCharacter?.level?.takeIf { it in 1..60 }
            val cachedValidLevel = cached?.level?.takeIf { it in 1..60 }
            val bestProfileLevelAndTs = when {
                ownValidLevel == null && cachedValidLevel == null -> null
                ownValidLevel == null -> cachedValidLevel to cachedCheckMs
                cachedValidLevel == null -> ownValidLevel to ownImportMs
                else -> {
                    val reconciledProfileLevel = reconcileVerifiedLevel(
                        rosterLevel = cachedValidLevel,
                        rosterObservedAtMs = cachedCheckMs,
                        profileLevel = ownValidLevel,
                        profileObservedAtMs = ownImportMs
                    )
                    val chosenTs = if (reconciledProfileLevel == ownValidLevel && (ownValidLevel > cachedValidLevel || ownImportMs >= cachedCheckMs)) {
                        ownImportMs
                    } else {
                        cachedCheckMs
                    }
                    reconciledProfileLevel to chosenTs
                }
            }
            val reconciledLevel = reconcileVerifiedLevel(
                rosterLevel = member.level,
                rosterObservedAtMs = rosterObservedMs,
                profileLevel = bestProfileLevelAndTs?.first,
                profileObservedAtMs = bestProfileLevelAndTs?.second ?: 0L
            )

            val talentTrees = when {
                useOwnAsPrimary -> ownSaved?.talentTrees.orEmpty().ifEmpty { cached?.talentTrees.orEmpty() }
                else -> cached?.talentTrees.orEmpty().ifEmpty { ownSaved?.talentTrees.orEmpty() }
            }
            val rawSpec = when {
                useOwnAsPrimary -> ownSaved?.cachedCharacter?.spec
                    ?.takeIf { it.isNotBlank() && !it.equals("Unknown", true) }
                    ?: cached?.verifiedSpec
                    ?: member.rosterSpecName
                else -> cached?.verifiedSpec
                    ?: ownSaved?.cachedCharacter?.spec?.takeIf { it.isNotBlank() && !it.equals("Unknown", true) }
                    ?: member.rosterSpecName
            }
            val wowClass = member.wowClass
                ?: ownSaved?.cachedCharacter?.wowClass
                ?: cached?.wowClass

            val specState = resolveSpecState(
                wowClass = wowClass,
                rawSpec = rawSpec,
                talentTrees = talentTrees
            )

            // Professions: NEVER filter out secondary professions or apply user's levelingSelections!
            val armoryProfs = when {
                useOwnAsPrimary -> ownSaved?.professions.orEmpty().ifEmpty { cached?.professions.orEmpty() }
                else -> cached?.professions.orEmpty().ifEmpty { ownSaved?.professions.orEmpty() }
            }
            val manualOwnProfs = ownSaved?.characterId?.let { professionProfiles[it]?.professions }.orEmpty()
            val mergedProfs = mergeProfessionsForMember(armoryProfs, manualOwnProfs)

            val hasProfile = ownSaved != null || cached != null || mergedProfs.isNotEmpty()
            val lastChecked = maxOf(ownImportMs, cachedCheckMs).takeIf { it > 0L }
            val blizzardIso = if (useOwnAsPrimary) {
                ownSaved?.blizzardLastUpdatedIso ?: cached?.blizzardLastUpdatedIso
            } else {
                cached?.blizzardLastUpdatedIso ?: ownSaved?.blizzardLastUpdatedIso
            }

            val sourceRole = parseSourceReportedRole(member.rosterRoleRaw)
            val resolvedSpecState = specState.copy(sourceRole = sourceRole)
            val effectiveMember = member.copy(
                level = reconciledLevel ?: member.level,
                wowClass = member.wowClass ?: wowClass
            )

            ResolvedGuildMember(
                member = effectiveMember,
                memberKey = key,
                isOwnActiveCharacter = isOwnActive,
                hasProfileData = hasProfile,
                verifiedSpec = resolvedSpecState.canonicalSpec,
                isSpecAmbiguous = resolvedSpecState.isAmbiguous || (cached?.isSpecAmbiguous == true && resolvedSpecState.canonicalSpec == null),
                specSplitLabel = resolvedSpecState.splitLabel,
                inferredRole = resolvedSpecState.inferredRole,
                sourceRole = resolvedSpecState.sourceRole,
                planningNote = note?.takeUnless { it.isEmpty },
                professions = mergedProfs,
                blizzardLastUpdatedIso = blizzardIso,
                profileLastCheckedAtEpochMs = lastChecked,
                lastObservedChangeMs = cached?.lastObservedBuildOrSkillChangeMs
            )
        }
    }

    private fun mergeProfessionsForMember(
        armoryProfs: List<ArmoryProfessionSnapshot>,
        manualEntries: List<com.example.domain.CharacterProfessionEntry>
    ): List<ArmoryProfessionSnapshot> = mergeHigherSkills(
        armoryProfs,
        manualEntries.map { entry ->
            ArmoryProfessionSnapshot(
                name = entry.name,
                skillPoints = entry.skillLevel.coerceAtLeast(0),
                maxSkillPoints = 0, // Manual entry only stores current skill, never invent max
                isPrimary = !isSecondaryProfession(canonicalProfessionName(entry.name))
            )
        }
    )

    /**
     * Joins two sources of the same character's professions. Skill never goes down in game, so the higher
     * one is the newer one. A maximum below that skill is outdated and becomes unknown (0).
     */
    fun mergeHigherSkills(
        first: List<ArmoryProfessionSnapshot>,
        second: List<ArmoryProfessionSnapshot>
    ): List<ArmoryProfessionSnapshot> {
        val byCanonical = linkedMapOf<String, ArmoryProfessionSnapshot>()
        (first + second).forEach { snap ->
            val canon = canonicalProfessionName(snap.name)
            if (canon.isBlank()) return@forEach
            val existing = byCanonical[canon]
            byCanonical[canon] = when {
                existing == null -> snap.copy(
                    name = canon,
                    isPrimary = !isSecondaryProfession(canon) && snap.isPrimary
                )
                snap.skillPoints > existing.skillPoints -> existing.copy(
                    skillPoints = snap.skillPoints,
                    maxSkillPoints = maxOf(snap.maxSkillPoints, existing.maxSkillPoints)
                        .takeIf { it >= snap.skillPoints } ?: 0
                )
                else -> existing
            }
        }
        return byCanonical.values.toList()
    }

    /**
     * Filters guild members by role while keeping locally recorded & source-reported roles
     * strictly distinct from Armory spec-inferred possibilities.
     */
    fun filterByRole(
        members: List<ResolvedGuildMember>,
        role: GuildPlanningRole?
    ): GuildRoleFilterResult {
        val unknownCount = members.count { !it.hasAnyKnownRole }
        if (role == null) {
            return GuildRoleFilterResult(
                filter = null,
                recordedMatches = members,
                specInferredMatches = emptyList(),
                unknownRoleCount = unknownCount,
                totalConsideredCount = members.size
            )
        }
        val recorded = members.filter { m ->
            m.planningNote?.coversRole(role) == true ||
                (m.localUsualRole == null && m.sourceRole == role)
        }
        val recordedKeys = recorded.map { it.memberKey }.toSet()
        // Spec-inferred possibilities: only members whose verified spec unambiguously implies this role
        // AND who were not already recorded or reported with a primary role.
        val inferred = members.filter { m ->
            m.memberKey !in recordedKeys &&
                m.inferredRole == role &&
                m.localUsualRole == null &&
                m.sourceRole == null
        }
        return GuildRoleFilterResult(
            filter = role,
            recordedMatches = recorded,
            specInferredMatches = inferred,
            unknownRoleCount = unknownCount,
            totalConsideredCount = members.size
        )
    }

    /**
     * Builds the "Our professions" directory grouped by canonical profession name,
     * showing highest confirmed skill first and including secondary professions regardless of
     * personal leveling reminder preferences.
     */
    fun buildProfessionDirectory(
        resolvedMembers: List<ResolvedGuildMember>
    ): GuildProfessionDirectory {
        val grouped = linkedMapOf<String, MutableList<GuildProfessionHolder>>()
        resolvedMembers.forEach { resolved ->
            resolved.professions.forEach { prof ->
                val canon = canonicalProfessionName(prof.name)
                if (canon.isBlank()) return@forEach
                grouped.getOrPut(canon) { mutableListOf() } += GuildProfessionHolder(
                    resolvedMember = resolved,
                    canonicalProfessionName = canon,
                    skillPoints = prof.skillPoints.coerceAtLeast(0),
                    maxSkillPoints = prof.maxSkillPoints.coerceAtLeast(0),
                    isPrimary = !isSecondaryProfession(canon)
                )
            }
        }

        val groups = grouped.map { (name, holders) ->
            val sortedHolders = holders.sortedWith(
                compareByDescending<GuildProfessionHolder> { it.skillPoints > 0 }
                    .thenByDescending { it.skillPoints }
                    .thenByDescending { it.maxSkillPoints }
                    .thenBy { it.resolvedMember.member.name.lowercase(Locale.ROOT) }
            )
            GuildProfessionGroup(
                canonicalName = name,
                isPrimary = !isSecondaryProfession(name),
                holders = sortedHolders
            )
        }.sortedWith(
            compareByDescending<GuildProfessionGroup> { it.isPrimary }
                .thenByDescending { it.topHolder.skillPoints }
                .thenBy { it.canonicalName.lowercase(Locale.ROOT) }
        )

        val missing = resolvedMembers.filter { !it.hasProfileData }
        val covered = resolvedMembers.size - missing.size
        return GuildProfessionDirectory(
            groups = groups,
            profilesAvailableCount = covered,
            totalMemberCount = resolvedMembers.size,
            missingProfileMembers = missing
        )
    }

    /**
     * Selects a bounded list of guild members whose profiles should be refreshed on demand.
     * Skips members without a public [GuildRosterMemberSnapshot.armoryUrl] and skips fresh
     * own-character profiles or fresh cached guildmate profiles (unless [forceAll] is true).
     * A profile is fresh until it is [staleAfterMs] old.
     */
    fun selectMembersNeedingProfileRefresh(
        guild: FollowedGuildRecord,
        resolvedMembers: List<ResolvedGuildMember>,
        nowMs: Long,
        forceAll: Boolean = false,
        maxBatch: Int = MAX_PROFILE_REFRESH_BATCH,
        staleAfterMs: Long = PROFILE_STALE_MS
    ): List<GuildRosterMemberSnapshot> {
        return resolvedMembers
            .asSequence()
            .filter { it.member.hasPublicArmoryProfile }
            .filter { resolved ->
                if (forceAll) return@filter true
                val lastChecked = resolved.profileLastCheckedAtEpochMs ?: 0L
                !resolved.hasProfileData || (nowMs - lastChecked) >= staleAfterMs
            }
            .sortedWith(
                compareBy<ResolvedGuildMember> { it.hasProfileData } // missing profiles first
                    .thenBy { it.profileLastCheckedAtEpochMs ?: 0L } // oldest checked next
                    .thenByDescending { it.member.level }
            )
            .take(maxBatch.coerceAtLeast(1))
            .map { it.member }
            .toList()
    }
}

// ---------- JSON serialization helpers shared by LocalPersonalStore & PhoneTransferCodec ----------

internal fun encodeGuildMemberPlanningNoteJson(note: GuildMemberPlanningNote): JSONObject =
    JSONObject()
        .put("memberKey", note.memberKey)
        .put("owner", note.owner?.name ?: JSONObject.NULL)
        .put("usualRole", note.usualRole?.name ?: JSONObject.NULL)
        .put("secondaryRole", note.secondaryRole?.name ?: JSONObject.NULL)
        .put("updatedAtEpochMs", note.updatedAtEpochMs)

internal fun decodeGuildMemberPlanningNoteJson(obj: JSONObject?): GuildMemberPlanningNote? {
    if (obj == null) return null
    val memberKey = obj.optString("memberKey").takeIf { it.isNotBlank() && it != "null" } ?: return null
    val owner = if (obj.isNull("owner")) null else obj.optString("owner")
        .takeIf { it.isNotBlank() && it != "null" }
        ?.let { runCatching { GuildMemberOwner.valueOf(it) }.getOrNull() }
    val usual = if (obj.isNull("usualRole")) null else obj.optString("usualRole")
        .takeIf { it.isNotBlank() && it != "null" }
        ?.let { runCatching { GuildPlanningRole.valueOf(it) }.getOrNull() }
    val secondary = if (obj.isNull("secondaryRole")) null else obj.optString("secondaryRole")
        .takeIf { it.isNotBlank() && it != "null" }
        ?.let { runCatching { GuildPlanningRole.valueOf(it) }.getOrNull() }
    val note = GuildMemberPlanningNote(
        memberKey = memberKey,
        owner = owner,
        usualRole = usual,
        secondaryRole = secondary?.takeIf { it != usual },
        updatedAtEpochMs = obj.optLong("updatedAtEpochMs", 0L)
    )
    return note.takeUnless { it.isEmpty }
}

internal fun encodeGuildCharacterPairingJson(pairing: GuildCharacterPairing): JSONObject =
    JSONObject()
        .put("guildKey", pairing.guildKey)
        .put("activeCharacterId", pairing.activeCharacterId)
        .put("partnerMemberSlug", pairing.partnerMemberSlug ?: JSONObject.NULL)
        .put("nextPlayNote", pairing.nextPlayNote)
        .put("updatedAtEpochMs", pairing.updatedAtEpochMs)

internal fun decodeGuildCharacterPairingJson(obj: JSONObject?): GuildCharacterPairing? {
    if (obj == null) return null
    val guildKey = obj.optString("guildKey").takeIf { it.isNotBlank() && it != "null" } ?: return null
    val activeCharId = obj.optString("activeCharacterId").takeIf { it.isNotBlank() && it != "null" } ?: return null
    val partner = if (obj.isNull("partnerMemberSlug")) null else obj.optString("partnerMemberSlug")
        .takeIf { it.isNotBlank() && it != "null" }
    val note = obj.optString("nextPlayNote", "").takeUnless { it == "null" }.orEmpty()
    val pairing = GuildCharacterPairing(
        guildKey = guildKey,
        activeCharacterId = activeCharId,
        partnerMemberSlug = partner,
        nextPlayNote = note,
        updatedAtEpochMs = obj.optLong("updatedAtEpochMs", 0L)
    )
    return pairing.takeUnless { it.isEmpty }
}

internal fun encodeCachedGuildMemberProfileJson(profile: CachedGuildMemberProfile): JSONObject =
    JSONObject()
        .put("memberKey", profile.memberKey)
        .put("characterSlug", profile.characterSlug)
        .put("region", profile.region.code)
        .put("name", profile.name)
        .put("level", profile.level ?: JSONObject.NULL)
        .put("wowClass", profile.wowClass?.name ?: JSONObject.NULL)
        .put("verifiedSpec", profile.verifiedSpec ?: JSONObject.NULL)
        .put("isSpecAmbiguous", profile.isSpecAmbiguous)
        .put("talentsSummary", profile.talentsSummary ?: JSONObject.NULL)
        .put("talentTrees", JSONArray().apply {
            profile.talentTrees.forEach { tree ->
                put(
                    JSONObject()
                        .put("id", tree.id)
                        .put("name", tree.name)
                        .put("spentPoints", tree.spent)
                        .put("talents", JSONArray().apply {
                            tree.talents.forEach { t ->
                                put(JSONObject().put("id", t.id).put("name", t.name).put("rank", t.rank))
                            }
                        })
                )
            }
        })
        .put("professions", JSONArray().apply {
            profile.professions.forEach { p ->
                put(
                    JSONObject()
                        .put("name", p.name)
                        .put("skillPoints", p.skillPoints)
                        .put("maxSkillPoints", p.maxSkillPoints)
                        .put("isPrimary", p.isPrimary)
                )
            }
        })
        .put("blizzardLastUpdatedIso", profile.blizzardLastUpdatedIso ?: JSONObject.NULL)
        .put("lastCheckedAtEpochMs", profile.lastCheckedAtEpochMs)
        .put("lastObservedBuildOrSkillChangeMs", profile.lastObservedBuildOrSkillChangeMs ?: JSONObject.NULL)
        .put("armoryUrl", profile.armoryUrl ?: JSONObject.NULL)
        .put("locale", profile.locale)

internal fun decodeCachedGuildMemberProfileJson(obj: JSONObject?): CachedGuildMemberProfile? {
    if (obj == null) return null
    val memberKey = obj.optString("memberKey").takeIf { it.isNotBlank() && it != "null" } ?: return null
    val slug = obj.optString("characterSlug").takeIf { it.isNotBlank() && it != "null" } ?: return null
    val name = obj.optString("name").takeIf { it.isNotBlank() && it != "null" } ?: return null
    val region = WowRegion.fromCode(obj.optString("region"))
    val wowClass = if (obj.isNull("wowClass")) null else obj.optString("wowClass")
        .takeIf { it.isNotBlank() && it != "null" }
        ?.let { runCatching { WowClass.valueOf(it) }.getOrNull() }
    val trees = mutableListOf<ArmoryTalentTree>()
    obj.optJSONArray("talentTrees")?.let { arr ->
        for (i in 0 until arr.length()) {
            val tObj = arr.optJSONObject(i) ?: continue
            val talents = mutableListOf<ArmoryTalent>()
            tObj.optJSONArray("talents")?.let { talArr ->
                for (j in 0 until talArr.length()) {
                    val tal = talArr.optJSONObject(j) ?: continue
                    talents += ArmoryTalent(
                        id = tal.optInt("id", 0),
                        name = tal.optString("name"),
                        rank = tal.optInt("rank", 0)
                    )
                }
            }
            trees += ArmoryTalentTree(
                id = tObj.optString("id"),
                name = tObj.optString("name"),
                spent = tObj.optInt("spentPoints", 0),
                talents = talents
            )
        }
    }
    val profs = mutableListOf<ArmoryProfessionSnapshot>()
    obj.optJSONArray("professions")?.let { arr ->
        for (i in 0 until arr.length()) {
            val pObj = arr.optJSONObject(i) ?: continue
            val pName = pObj.optString("name").takeIf { it.isNotBlank() && it != "null" } ?: continue
            profs += ArmoryProfessionSnapshot(
                name = pName,
                skillPoints = pObj.optInt("skillPoints", 0).coerceAtLeast(0),
                maxSkillPoints = pObj.optInt("maxSkillPoints", 0).coerceAtLeast(0),
                isPrimary = pObj.optBoolean("isPrimary", true)
            )
        }
    }
    return CachedGuildMemberProfile(
        memberKey = memberKey,
        characterSlug = slug,
        region = region,
        name = name,
        level = if (obj.isNull("level")) null else obj.optInt("level", 0).takeIf { it in 1..60 },
        wowClass = wowClass,
        verifiedSpec = if (obj.isNull("verifiedSpec")) null else obj.optString("verifiedSpec").takeIf { it.isNotBlank() && it != "null" },
        isSpecAmbiguous = obj.optBoolean("isSpecAmbiguous", false),
        talentsSummary = if (obj.isNull("talentsSummary")) null else obj.optString("talentsSummary").takeIf { it.isNotBlank() && it != "null" },
        talentTrees = trees,
        professions = profs,
        blizzardLastUpdatedIso = if (obj.isNull("blizzardLastUpdatedIso")) null else obj.optString("blizzardLastUpdatedIso").takeIf { it.isNotBlank() && it != "null" },
        lastCheckedAtEpochMs = obj.optLong("lastCheckedAtEpochMs", 0L),
        lastObservedBuildOrSkillChangeMs = if (obj.isNull("lastObservedBuildOrSkillChangeMs")) null else obj.optLong("lastObservedBuildOrSkillChangeMs", 0L).takeIf { it > 0L },
        armoryUrl = if (obj.isNull("armoryUrl")) null else obj.optString("armoryUrl").takeIf { it.isNotBlank() && it != "null" },
        locale = obj.optString("locale", "en-us").ifBlank { "en-us" }
    )
}

enum class ClassicDungeonBracket(
    val label: String,
    val minLevel: Int,
    val maxLevel: Int
) {
    EARLY_LOW("RFC / WC / Deadmines", 13, 24),
    MID_LOW("SFK / BFD / Stockades", 22, 30),
    SCARLET_MONASTERY("Scarlet Monastery / RFD", 30, 42),
    ZUL_FARRAK("Uldaman / Zul'Farrak", 42, 49),
    MARAUDON_ST("Maraudon / Sunken Temple", 48, 55),
    BLACKROCK("BRD / LBRS", 52, 60),
    ENDGAME_5MAN("Scholo / Strat / UBRS / DM", 57, 60)
}

data class GuildDungeonGroupMatch(
    val bracket: ClassicDungeonBracket,
    val members: List<ResolvedGuildMember>,
    val tankCount: Int,
    val healerCount: Int,
    val dpsCount: Int,
    val includesActiveHero: Boolean
)

fun matchDungeonBrackets(
    members: List<ResolvedGuildMember>,
    activeLevel: Int?
): List<GuildDungeonGroupMatch> = ClassicDungeonBracket.entries.mapNotNull { bracket ->
    val inBracket = members.filter { m ->
        val lvl = m.member.level.takeIf { it in 1..60 } ?: return@filter false
        lvl in bracket.minLevel..bracket.maxLevel
    }
    if (inBracket.isEmpty()) return@mapNotNull null
    var tanks = 0
    var healers = 0
    var dps = 0
    inBracket.forEach { m ->
        when (m.localUsualRole ?: m.sourceRole ?: m.inferredRole) {
            GuildPlanningRole.TANK -> tanks++
            GuildPlanningRole.HEALER -> healers++
            GuildPlanningRole.DAMAGE, null -> dps++
        }
    }
    GuildDungeonGroupMatch(
        bracket = bracket,
        members = inBracket,
        tankCount = tanks,
        healerCount = healers,
        dpsCount = dps,
        includesActiveHero = activeLevel != null && activeLevel in bracket.minLevel..bracket.maxLevel
    )
}
