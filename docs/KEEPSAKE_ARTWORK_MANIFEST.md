# Hearth Keepsakes Artwork Manifest

This manifest tracks the visual asset status for all **33** `HearthKeepsakeKind` entries in Maru Companion (32 active + 1 retired legacy keepsake).

## Auto-Discovery Rules

`resolveSketchbookKeepsakeAsset(context, kind)` in `app/src/main/java/com/example/ui/components/HearthKeepsakeArtwork.kt` resolves Sketchbook thumbnails and detail previews independently of Campfire room decorations:

1. **Dedicated Sketchbook illustration** — `app/src/main/res/drawable-nodpi/keepsake_thumb_<id>.webp` (transparent `256×256` WebP). Dropping any missing file here is discovered automatically with **zero Kotlin edits** and **never** places the asset into the Campfire room environment.
2. **Standalone room sprite** — `app/src/main/res/drawable-nodpi/keepsake_<id>.webp` (only used when Campfire room placement, scale, and lighting have been deliberately verified).
3. **Reused painted full-canvas overlay crop** — cropped from `app/src/main/res/drawable/overlay_keepsake_*.webp` and cached as a small cropped `ImageBitmap` in an `LruCache`.
4. **Temporary distinct thematic vector icon** — per-keepsake Material icon in `thematicFallbackIconFor(kind)` until painted WebP artwork is added.

---

## Asset Summary

| Status | Count | Notes |
| --- | ---: | --- |
| **Standalone WebP illustrations** | **11** | `256×256` transparent WebPs in `res/drawable-nodpi/keepsake_thumb_*.webp` (9–23 KB each): **8 previously existing** (`LEVEL_10_SIGNPOST`, `LEVEL_20_SATCHEL`, `LEVEL_30_LANTERN`, `LEVEL_50_ASTROLABE`, `LEVEL_55_PENNANT`, `PROF_HERBALISM_300`, `CRAFT_TRACKER_FIRST`, `EPIC_GEAR_TOME`) plus **3 newly generated** (`COFFERS_100G`, `PROF_SKILL_150`, `RECIPE_COLLECTOR_10`). Every keepsake category now has illustrated artwork. |
| **Reused existing painted overlays** | **4** | Cropped from existing `1280×714` painted overlays in `res/drawable/` (`overlay_keepsake_mount`, `overlay_keepsake_level60`, `overlay_keepsake_alchemy`, and Sketchbook-only reuse of previously unused `overlay_keepsake_mug` for `HEARTH_STREAK_7D`). |
| **Missing illustrations (temporary thematic icons)** | **18** | Clean per-keepsake Material vector icons (17 active + 1 retired `SUFFIX_SCAVENGER`), ready to auto-upgrade as soon as matching `keepsake_thumb_<id>.webp` files are added. |

---

## Complete 33-Keepsake Inventory

### Level Milestones (10 – 60) — 7 / 7 Illustrated

| Keepsake Kind | Title | Current Status | Active Asset / Fallback | Expected Future Filename (`res/drawable-nodpi/`) |
| --- | --- | --- | --- | --- |
| `LEVEL_10_SIGNPOST` | Trailblazer's Road Signpost | **Existing WebP** | `keepsake_thumb_level_10_signpost.webp` | _(present)_ |
| `LEVEL_20_SATCHEL` | Adventurer's Satchel & Bronze Compass | **Existing WebP** | `keepsake_thumb_level_20_satchel.webp` | _(present)_ |
| `LEVEL_30_LANTERN` | Wayfarer's Brass Lantern | **Existing WebP** | `keepsake_thumb_level_30_lantern.webp` | _(present)_ |
| `LEVEL_40_BRIDLE` | Braided Leather Bridle & Brass Stirrup | **Reused Overlay** | `overlay_keepsake_mount.webp` (cropped) | `keepsake_thumb_level_40_bridle.webp` _(optional override)_ |
| `LEVEL_50_ASTROLABE` | Veteran's Sunken Astrolabe | **Existing WebP** | `keepsake_thumb_level_50_astrolabe.webp` | _(present)_ |
| `LEVEL_55_PENNANT` | Blackrock Vanguard Pennant | **Existing WebP** | `keepsake_thumb_level_55_pennant.webp` | _(present)_ |
| `LEVEL_60_CREST` | Gilded Dragonkin Crest | **Reused Overlay** | `overlay_keepsake_level60.webp` (cropped) | `keepsake_thumb_level_60_crest.webp` _(optional override)_ |

### Professions & Crafting — 5 / 17 Illustrated, 12 Missing

| Keepsake Kind | Title | Current Status | Active Asset / Fallback | Expected Future Filename (`res/drawable-nodpi/`) |
| --- | --- | --- | --- | --- |
| `PROF_SKILL_150` | Journeyman's Brass Calipers | **Newly Generated WebP** | `keepsake_thumb_prof_skill_150.webp` | _(present)_ |
| `PROF_SKILL_225` | Artisan's Stamped Guild Seal | Missing (Temp Icon) | `Icons.Filled.WorkspacePremium` | `keepsake_thumb_prof_skill_225.webp` |
| `PROF_DUAL_300` | Twin Masterwork Seals | Missing (Temp Icon) | `Icons.Filled.MilitaryTech` | `keepsake_thumb_prof_dual_300.webp` |
| `RECIPE_COLLECTOR_10` | Bound Recipe Folio | **Newly Generated WebP** | `keepsake_thumb_recipe_collector_10.webp` | _(present)_ |
| `CRAFT_TRACKER_FIRST` | Apothecary's Balance Scale | **Existing WebP** | `keepsake_thumb_craft_tracker_first.webp` | _(present)_ |
| `PROF_ALCHEMY_300` | Ornate Crystal Alembic & Golden Flask | **Reused Overlay** | `overlay_keepsake_alchemy.webp` (cropped) | `keepsake_thumb_prof_alchemy_300.webp` _(optional override)_ |
| `PROF_HERBALISM_300` | Dried Black Lotus & Golden Sansam Bundle | **Existing WebP** | `keepsake_thumb_prof_herbalism_300.webp` | _(present)_ |
| `PROF_MINING_300` | Arcanite Bar & Thorium Geode | Missing (Temp Icon) | `Icons.Filled.Diamond` | `keepsake_thumb_prof_mining_300.webp` |
| `PROF_BLACKSMITHING_300` | Dwarven Anvil & Arcanite Hammer | Missing (Temp Icon) | `Icons.Filled.Hardware` | `keepsake_thumb_prof_blacksmithing_300.webp` |
| `PROF_ENGINEERING_300` | Brass Gyroscope & Tinkered Repair Bot | Missing (Temp Icon) | `Icons.Filled.PrecisionManufacturing` | `keepsake_thumb_prof_engineering_300.webp` |
| `PROF_ENCHANTING_300` | Floating Runed Rod & Brilliant Shard | Missing (Temp Icon) | `Icons.Filled.AutoFixHigh` | `keepsake_thumb_prof_enchanting_300.webp` |
| `PROF_TAILORING_300` | Embroidered Mooncloth Tapestry | Missing (Temp Icon) | `Icons.Filled.Checkroom` | `keepsake_thumb_prof_tailoring_300.webp` |
| `PROF_LEATHERWORKING_300` | Cured Devilsaur Hide Rug | Missing (Temp Icon) | `Icons.Filled.Shield` | `keepsake_thumb_prof_leatherworking_300.webp` |
| `PROF_SKINNING_300` | Curved Skinner's Knife & Stitched Pelt Roll | Missing (Temp Icon) | `Icons.Filled.ContentCut` | `keepsake_thumb_prof_skinning_300.webp` |
| `PROF_COOKING_300` | Simmering Cast-Iron Kettle | Missing (Temp Icon) | `Icons.Filled.SoupKitchen` | `keepsake_thumb_prof_cooking_300.webp` |
| `PROF_FISHING_300` | Master Angler's Bamboo Rod & Creel | Missing (Temp Icon) | `Icons.Filled.Phishing` | `keepsake_thumb_prof_fishing_300.webp` |
| `PROF_FIRST_AID_300` | Linen Medic Satchel & Runecloth Bandages | Missing (Temp Icon) | `Icons.Filled.MedicalServices` | `keepsake_thumb_prof_first_aid_300.webp` |

### Epic Gear — 1 / 1 Illustrated

| Keepsake Kind | Title | Current Status | Active Asset / Fallback | Expected Future Filename (`res/drawable-nodpi/`) |
| --- | --- | --- | --- | --- |
| `EPIC_GEAR_TOME` | Violet-Runed Relic Tome | **Existing WebP** | `keepsake_thumb_epic_gear_tome.webp` | _(present)_ |

### Economy & Auction House — 1 / 5 Illustrated, 4 Missing (1 Retired)

| Keepsake Kind | Title | Current Status | Active Asset / Fallback | Expected Future Filename (`res/drawable-nodpi/`) |
| --- | --- | --- | --- | --- |
| `FIRST_VERIFIED_AH_DEAL` | Auctioneer's Wax Stamp | Missing (Temp Icon) | `Icons.Filled.Gavel` | `keepsake_thumb_first_verified_ah_deal.webp` |
| `COFFERS_100G` | Stitched Purse of 100 Gold | **Newly Generated WebP** | `keepsake_thumb_coffers_100g.webp` | _(present)_ |
| `COFFERS_500G` | Iron-Banded Merchant Strongbox | Missing (Temp Icon) | `Icons.Filled.Savings` | `keepsake_thumb_coffers_500g.webp` |
| `COFFERS_1000G` | Epic Riding Coffer (1,000g) | Missing (Temp Icon) | `Icons.Filled.AccountBalance` | `keepsake_thumb_coffers_1000g.webp` |
| `SUFFIX_SCAVENGER` _(retired)_ | Appraiser's Brass Loupe | Missing (Temp Icon) | `Icons.Filled.Search` | `keepsake_thumb_suffix_scavenger.webp` |

### Habits & Hearth Syncs — 1 / 3 Illustrated, 2 Missing

| Keepsake Kind | Title | Current Status | Active Asset / Fallback | Expected Future Filename (`res/drawable-nodpi/`) |
| --- | --- | --- | --- | --- |
| `FIRST_LUA_IMPORT` | Wax-Sealed SavedVariables Scroll | Missing (Temp Icon) | `Icons.Filled.Description` | `keepsake_thumb_first_lua_import.webp` |
| `FULL_KIT_FRESH` | Four-Seal Hearth Chronometer | Missing (Temp Icon) | `Icons.Filled.Schedule` | `keepsake_thumb_full_kit_fresh.webp` |
| `HEARTH_STREAK_7D` | Seven-Notch Hearth Tally | **Reused Overlay** | `overlay_keepsake_mug.webp` (Sketchbook-only crop) | `keepsake_thumb_hearth_streak_7d.webp` _(optional override)_ |

---

## Consistent Image-Generation Prompt Template (Remaining 18 Assets)

Use this template to generate cohesive painterly illustrations matching the existing 11 standalone WebPs and `img_maru_campfire_quiet_sleep.webp`:

```text
Hand-painted fantasy RPG inventory item illustration of <OBJECT DESCRIPTION>,
warm dark-fantasy tavern lighting, aged brass, worn leather, carved wood,
and rich restrained colors, soft dark-umber (#1A1410) shadows and warm amber
(#E8A44C) specular highlights from the upper-left, three-quarter icon view,
clear isolated silhouette readable at small mobile thumbnail sizes,
centered floating object with generous padding on a solid flat pure-white (#FFFFFF) background,
no wooden table, no surface slab, no flame, no frame, no border, no text, no watermark, no drop-shadow box.
```

> Note: Avoid words like "tabletop" or "firelight" in prompts for metal/parchment items—generators occasionally add a literal wooden slab beneath the object or literal flames on ribbons.

### Post-Processing Spec
1. Remove the pure-white background cleanly (flood-fill edge matte + clean anti-aliased alpha fringe; zero stray specks with `alpha < 16`).
2. Tight-crop to `alpha > 28` bounding box, scale proportionally to fit within `224×224` px, and center on a transparent `256×256` px canvas.
3. Verify corners are fully transparent (`alpha = 0`) and inspect silhouette clarity on dark `#1A1410` card surfaces before committing.
4. Export as WebP (`quality = 90`, `method = 6`, typically 8–22 KB) to `app/src/main/res/drawable-nodpi/keepsake_thumb_<id>.webp`.
