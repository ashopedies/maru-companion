package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import com.example.R
import com.example.data.HearthKeepsakeKind
import com.example.domain.WowClass

enum class MaruMascotScene {
    AVATAR,
    CAMPFIRE_HERO,
    ARMORY,
    MERCHANT
}

@Immutable
data class MaruMascotContext(
    val activeClass: WowClass? = null,
    val matchClassLook: Boolean = false
)

val LocalMaruMascot = staticCompositionLocalOf { MaruMascotContext() }

object MaruMascotResolver {
    fun hasCustomArtworkFor(scene: MaruMascotScene, wowClass: WowClass?) = wowClass != null

    /**
     * All 9 WoW Classic classes now have a dedicated wide Campfire tavern illustration
     * (`img_maru_campfire_<class>`), as does Original Hearth Maru when class-matched artwork is off.
     */
    fun hasDedicatedWideScene(
        scene: MaruMascotScene,
        wowClass: WowClass?,
        matchClassLook: Boolean = true
    ): Boolean {
        if (scene != MaruMascotScene.CAMPFIRE_HERO) return false
        return true
    }

    /** Dog-free tavern hearth backdrop retained for fallback compositions. */
    @DrawableRes
    fun hearthFallbackBackdropRes(): Int = R.drawable.img_maru_campfire_hearth_bg

    /**
     * Returns the pixel-aligned closed-eye blink drawable matching the exact open-eye artwork
     * for scenes with dedicated blink frames (Shaman, Priest, Original), or null for classes
     * that use subtle hearth highlight acknowledgement on tap.
     */
    @DrawableRes
    fun resolveBlinkDrawableRes(
        scene: MaruMascotScene,
        activeClass: WowClass?,
        matchClassLook: Boolean
    ): Int? {
        if (scene != MaruMascotScene.CAMPFIRE_HERO) return null
        if (!matchClassLook || activeClass == null) return R.drawable.img_maru_campfire_original_blink
        return when (activeClass) {
            WowClass.SHAMAN -> R.drawable.img_maru_campfire_shaman_blink
            WowClass.PRIEST -> R.drawable.img_maru_campfire_priest_blink
            else -> null
        }
    }

    @DrawableRes
    fun quietSleepDrawableRes(): Int = R.drawable.img_maru_campfire_quiet_sleep

    @DrawableRes
    fun quietPeekDrawableRes(): Int = R.drawable.img_maru_campfire_quiet_peek

    /**
     * Returns the exact-canvas (1280x714) transparent left-hearth class prop overlay aligned
     * strictly to [quietSleepDrawableRes] and [quietPeekDrawableRes], leaving Maru and the
     * foreground-right keepsake table untouched.
     */
    @DrawableRes
    fun quietSleepClassOverlayRes(wowClass: WowClass): Int = when (wowClass) {
        WowClass.WARRIOR -> R.drawable.overlay_sleep_class_warrior
        WowClass.PALADIN -> R.drawable.overlay_sleep_class_paladin
        WowClass.HUNTER -> R.drawable.overlay_sleep_class_hunter
        WowClass.ROGUE -> R.drawable.overlay_sleep_class_rogue
        WowClass.PRIEST -> R.drawable.overlay_sleep_class_priest
        WowClass.SHAMAN -> R.drawable.overlay_sleep_class_shaman
        WowClass.MAGE -> R.drawable.overlay_sleep_class_mage
        WowClass.WARLOCK -> R.drawable.overlay_sleep_class_warlock
        WowClass.DRUID -> R.drawable.overlay_sleep_class_druid
    }

    /**
     * Reuses the existing hand-painted full-canvas (`1280×714`) WebP overlays already present in
     * `res/drawable/` for milestones that do not yet have a standalone cutout sprite in
     * `res/drawable-nodpi/keepsake_<id>.webp`. Returns `null` when no painted raster exists so
     * the Quiet Sleep tavern painting stays completely clean (zero flat icons or vector stickers).
     */
    @DrawableRes
    fun legacyQuietKeepsakeOverlayRes(kind: HearthKeepsakeKind): Int? = when (kind) {
        HearthKeepsakeKind.LEVEL_40_BRIDLE -> R.drawable.overlay_keepsake_mount
        HearthKeepsakeKind.LEVEL_60_CREST -> R.drawable.overlay_keepsake_level60
        HearthKeepsakeKind.PROF_ALCHEMY_300 -> R.drawable.overlay_keepsake_alchemy
        else -> null
    }

    /** Dedicated square class portrait (`maru_portrait_<class>.webp`) for all 9 WoW classes. */
    @DrawableRes
    fun portraitDrawableRes(wowClass: WowClass): Int = when (wowClass) {
        WowClass.WARRIOR -> R.drawable.maru_portrait_warrior
        WowClass.PALADIN -> R.drawable.maru_portrait_paladin
        WowClass.HUNTER -> R.drawable.maru_portrait_hunter
        WowClass.ROGUE -> R.drawable.maru_portrait_rogue
        WowClass.PRIEST -> R.drawable.maru_portrait_priest
        WowClass.SHAMAN -> R.drawable.maru_portrait_shaman
        WowClass.MAGE -> R.drawable.maru_portrait_mage
        WowClass.WARLOCK -> R.drawable.maru_portrait_warlock
        WowClass.DRUID -> R.drawable.maru_portrait_druid
    }

    /** Dedicated wide Campfire illustration (`img_maru_campfire_<class>.webp`) for all 9 WoW classes. */
    @DrawableRes
    fun campfireClassDrawableRes(wowClass: WowClass): Int = when (wowClass) {
        WowClass.WARRIOR -> R.drawable.img_maru_campfire_warrior
        WowClass.PALADIN -> R.drawable.img_maru_campfire_paladin
        WowClass.HUNTER -> R.drawable.img_maru_campfire_hunter
        WowClass.ROGUE -> R.drawable.img_maru_campfire_rogue
        WowClass.PRIEST -> R.drawable.img_maru_campfire_priest
        WowClass.SHAMAN -> R.drawable.img_maru_campfire_shaman
        WowClass.MAGE -> R.drawable.img_maru_campfire_mage
        WowClass.WARLOCK -> R.drawable.img_maru_campfire_warlock
        WowClass.DRUID -> R.drawable.img_maru_campfire_druid
    }

    @DrawableRes
    fun resolveDrawableRes(scene: MaruMascotScene, activeClass: WowClass?, matchClassLook: Boolean): Int {
        if (!matchClassLook || activeClass == null) return originalDrawableRes(scene)
        if (scene == MaruMascotScene.CAMPFIRE_HERO) {
            return campfireClassDrawableRes(activeClass)
        }
        if (scene == MaruMascotScene.MERCHANT) {
            if (activeClass == WowClass.WARRIOR) return R.drawable.img_maru_merchant_warrior_1796561418038
            if (activeClass == WowClass.MAGE) return R.drawable.img_maru_merchant_mage_1796561426886
        }
        return portraitDrawableRes(activeClass)
    }

    @DrawableRes
    fun originalDrawableRes(scene: MaruMascotScene): Int = when (scene) {
        MaruMascotScene.AVATAR -> R.drawable.ic_maru_anime_icon_1796557521353
        MaruMascotScene.CAMPFIRE_HERO -> R.drawable.img_maru_anime_hero_1796557522390
        MaruMascotScene.ARMORY -> R.drawable.img_maru_anime_armory_1796557524106
        MaruMascotScene.MERCHANT -> R.drawable.img_maru_anime_merchant_1796557522819
    }

    fun contentDescription(
        scene: MaruMascotScene,
        activeClass: WowClass?,
        matchClassLook: Boolean
    ): String {
        if (matchClassLook && scene == MaruMascotScene.CAMPFIRE_HERO && activeClass != null) {
            return when (activeClass) {
                WowClass.WARRIOR -> "Warrior Maru resting by the hearth in iron plate beside a broadsword and shield"
                WowClass.PALADIN -> "Paladin Maru resting by the hearth in gold-trimmed steel beside a golden warhammer"
                WowClass.HUNTER -> "Hunter Maru resting by the hearth in a forest cloak beside a longbow and hawk"
                WowClass.ROGUE -> "Rogue Maru resting by the hearth in a shadowed hood beside twin curved daggers"
                WowClass.PRIEST -> "Priest Maru resting by the tavern hearth in white and gold vestments"
                WowClass.SHAMAN -> "Shaman Maru resting by the hearth with a lightning totem"
                WowClass.MAGE -> "Mage Maru resting by the hearth in arcane blue robes beside a glowing crystal staff"
                WowClass.WARLOCK -> "Warlock Maru resting by the hearth in shadowcloth robes beside a glowing soul shard"
                WowClass.DRUID -> "Druid Maru resting by the hearth in mossy Cenarion bark armor beside a moon-staff"
            }
        }
        if (!matchClassLook || activeClass == null || !hasCustomArtworkFor(scene, activeClass)) {
            return when (scene) {
                MaruMascotScene.MERCHANT -> "Original Merchant Maru at his auction desk"
                MaruMascotScene.CAMPFIRE_HERO -> "Original Maru beside the tavern hearth"
                MaruMascotScene.ARMORY -> "Original Armory Maru inspecting gear"
                MaruMascotScene.AVATAR -> "Original Maru mascot"
            }
        }
        return "${activeClass.displayName} Maru"
    }
}
