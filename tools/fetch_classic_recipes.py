#!/usr/bin/env python3
"""
Fetch official World of Warcraft Classic Era DB2 CSV tables from wago.tools
and generate app/src/main/assets/profession_recipes.tsv.

Tables used (product=wow_classic_era):
  - SkillLineAbility
  - SpellReagents
  - SpellEffect
  - SpellName

Output TSV columns:
  recipeId\tprofession\trecipeName\trequiredSkill\tcraftedItemId\tcraftedQty\treagents
where reagents is a comma-separated list of itemId:qty pairs.
"""

from __future__ import annotations

import csv
import io
import os
import sys
import urllib.request
from pathlib import Path

BASE_URL = "https://wago.tools/db2/{table}/csv?product=wow_classic_era"

SKILL_LINES = {
    171: "Alchemy",
    164: "Blacksmithing",
    185: "Cooking",
    333: "Enchanting",
    202: "Engineering",
    129: "First Aid",
    165: "Leatherworking",
    186: "Mining",
    197: "Tailoring",
}

# SpellEffect.Effect values in WoW DB2
EFFECT_CREATE_ITEM = 24
EFFECT_ENCHANT_ITEM = 53
EFFECT_ENCHANT_ITEM_TEMPORARY = 54
EFFECT_CREATE_ITEM_2 = 157


def fetch_csv(table: str) -> list[dict[str, str]]:
    url = BASE_URL.format(table=table)
    req = urllib.request.Request(url, headers={"User-Agent": "maru-wow-forever/1.0"})
    with urllib.request.urlopen(req, timeout=60) as resp:
        text = resp.read().decode("utf-8", errors="replace")
    return list(csv.DictReader(io.StringIO(text)))


def parse_int(val: str | None, default: int = 0) -> int:
    if not val:
        return default
    try:
        return int(float(val))
    except ValueError:
        return default


def main() -> int:
    repo_root = Path(__file__).resolve().parent.parent
    out_path = repo_root / "app" / "src" / "main" / "assets" / "profession_recipes.tsv"

    print("Fetching SpellName...", file=sys.stderr)
    spell_names: dict[int, str] = {}
    for row in fetch_csv("SpellName"):
        sid = parse_int(row.get("ID"))
        name = (row.get("Name_lang") or "").strip()
        if sid > 0 and name:
            spell_names[sid] = name

    print("Fetching SkillLineAbility...", file=sys.stderr)
    # Map spell_id -> (profession, min_skill)
    abilities: dict[int, tuple[str, int]] = {}
    for row in fetch_csv("SkillLineAbility"):
        skill_line = parse_int(row.get("SkillLine"))
        profession = SKILL_LINES.get(skill_line)
        if not profession:
            continue
        spell_id = parse_int(row.get("Spell"))
        if spell_id <= 0:
            continue
        min_skill = max(1, parse_int(row.get("MinSkillLineRank"), 1))
        existing = abilities.get(spell_id)
        if existing is None or min_skill < existing[1]:
            abilities[spell_id] = (profession, min_skill)

    print(f"Found {len(abilities)} profession abilities.", file=sys.stderr)

    print("Fetching SpellReagents...", file=sys.stderr)
    reagents_by_spell: dict[int, list[tuple[int, int]]] = {}
    for row in fetch_csv("SpellReagents"):
        spell_id = parse_int(row.get("SpellID"))
        if spell_id not in abilities:
            continue
        pairs: list[tuple[int, int]] = []
        for idx in range(8):
            item_id = parse_int(row.get(f"Reagent_{idx}"))
            qty = parse_int(row.get(f"ReagentCount_{idx}"))
            if item_id > 0 and qty > 0:
                pairs.append((item_id, qty))
        if pairs:
            reagents_by_spell[spell_id] = pairs

    print("Fetching SpellEffect...", file=sys.stderr)
    # Map spell_id -> (crafted_item_id, crafted_qty)
    crafted_by_spell: dict[int, tuple[int, int]] = {}
    enchant_spells: set[int] = set()
    for row in fetch_csv("SpellEffect"):
        spell_id = parse_int(row.get("SpellID"))
        if spell_id not in abilities:
            continue
        effect = parse_int(row.get("Effect"))
        item_type = parse_int(row.get("EffectItemType"))
        if effect in (EFFECT_CREATE_ITEM, EFFECT_CREATE_ITEM_2) and item_type > 0:
            base_pts = parse_int(row.get("EffectBasePoints"))
            qty = max(1, base_pts + 1)
            # Prefer the primary effect index 0 if multiple exist
            if spell_id not in crafted_by_spell or parse_int(row.get("EffectIndex")) == 0:
                crafted_by_spell[spell_id] = (item_type, qty)
        elif effect in (EFFECT_ENCHANT_ITEM, EFFECT_ENCHANT_ITEM_TEMPORARY):
            enchant_spells.add(spell_id)

    rows_out: list[tuple[int, str, str, int, int, int, str]] = []
    seen_dedup_keys: set[tuple[str, int, str]] = set()

    for spell_id in sorted(abilities.keys()):
        profession, min_skill = abilities[spell_id]
        reagents = reagents_by_spell.get(spell_id)
        if not reagents:
            continue
        name = spell_names.get(spell_id, "").strip()
        if not name or "(OLD)" in name or "Test" in name or "DEPRECATED" in name.upper():
            continue

        crafted = crafted_by_spell.get(spell_id)
        if crafted is not None:
            crafted_item_id, crafted_qty = crafted
        elif profession == "Enchanting" and spell_id in enchant_spells:
            crafted_item_id, crafted_qty = 0, 1
        else:
            # Skip spells without a crafted item (unless Enchanting item-enchant)
            continue

        reagent_str = ",".join(f"{item_id}:{qty}" for item_id, qty in reagents)
        # Deduplicate identical recipes (e.g. duplicate spell IDs for same crafted item & reagents, or same enchant name)
        dedup_id = crafted_item_id if crafted_item_id > 0 else -spell_id
        dedup_key = (profession, dedup_id, reagent_str)
        if dedup_key in seen_dedup_keys:
            continue
        seen_dedup_keys.add(dedup_key)

        rows_out.append((
            spell_id,
            profession,
            name.replace("\t", " "),
            min_skill,
            crafted_item_id,
            crafted_qty,
            reagent_str,
        ))

    # Sort by profession, requiredSkill, recipeName, recipeId
    rows_out.sort(key=lambda r: (r[1], r[3], r[2], r[0]))

    os.makedirs(out_path.parent, exist_ok=True)
    with out_path.open("w", encoding="utf-8", newline="\n") as f:
        f.write("recipeId\tprofession\trecipeName\trequiredSkill\tcraftedItemId\tcraftedQty\treagents\n")
        for r in rows_out:
            f.write(f"{r[0]}\t{r[1]}\t{r[2]}\t{r[3]}\t{r[4]}\t{r[5]}\t{r[6]}\n")

    by_prof: dict[str, int] = {}
    for r in rows_out:
        by_prof[r[1]] = by_prof.get(r[1], 0) + 1
    print(f"Wrote {len(rows_out)} recipes to {out_path}:", file=sys.stderr)
    for prof in sorted(by_prof):
        print(f"  {prof}: {by_prof[prof]}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
