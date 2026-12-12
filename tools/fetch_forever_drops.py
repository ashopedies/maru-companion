#!/usr/bin/env python3
"""
Fetches open crowdsourced WoW: Forever drop-rate data from:
  1. DropTables (https://github.com/valcheffnet/DropTables, DropTables_Data/Data.lua, CC BY-SA 4.0)
  2. wow-forever-kb (https://gblaku.github.io/wow-forever-kb/api/item_sources.json)

Outputs app/src/main/assets/forever_drop_rates.tsv with columns:
  itemId \t sourceName \t dropPct \t sampleKills \t sourceTag

sourceTag is either:
  - "Forever"      (crowdsourced WoW: Forever kill/skin logs from DropTables)
  - "Classic est." (baseline/object estimates from wow-forever-kb when no Forever kill log exists yet)
"""

from __future__ import annotations

import json
import os
import sys
import urllib.request
from collections import defaultdict
from pathlib import Path
from typing import Any

DROPTABLES_URLS = [
    "https://raw.githubusercontent.com/valcheffnet/DropTables/main/DropTables_Data/Data.lua",
    "https://raw.githubusercontent.com/valcheffnet/DropTables/master/DropTables_Data/Data.lua",
]
KB_ITEM_SOURCES_URL = "https://gblaku.github.io/wow-forever-kb/api/item_sources.json"
USER_AGENT = "MaruCompanion/1.0 (+https://github.com/ashopedies/maru-wow-forever)"
ATTRIBUTION_COMMENT = "# Drop data: Drop Tables contributors (CC BY-SA 4.0) & wow-forever-kb"

# Keep top N sources per item so farm cards can match a specific creature/node when present
# while keeping the bundled Android asset compact and fast to parse on Dispatchers.IO.
MAX_FOREVER_SOURCES_PER_ITEM = 3
MAX_KB_SOURCES_PER_ITEM = 2

# Minimum sample size to prefer higher-confidence mob sources when ranking multiple mobs for an item.
MIN_CONFIDENT_SAMPLE = 20

# Built-in Maru Farm target item IDs to guarantee coverage even if remote sources omit a gathering node.
BUILTIN_FARM_FALLBACKS: dict[int, tuple[str, float, int, str]] = {
    7067: ("Rock Elemental / Rumbling Exile", 11.4, 0, "Classic est."),
    14256: ("Jadefire Satyr / Jadefire Felsworn", 13.5, 0, "Classic est."),
    7080: ("Toxic Horror / Water Elemental", 4.2, 0, "Classic est."),
    12811: ("Crimson Elite / Scarlet Crusade", 9.0, 0, "Classic est."),
    13467: ("Icecap herb node", 100.0, 0, "Classic est."),
    13466: ("Plaguebloom herb node", 100.0, 0, "Classic est."),
    13468: ("Black Lotus herb node", 100.0, 0, "Classic est."),
    13463: ("Dreamfoil herb node", 100.0, 0, "Classic est."),
    8845: ("Ghost Mushroom node", 100.0, 0, "Classic est."),
    12363: ("Rich Thorium Vein", 3.0, 0, "Classic est."),
    8170: ("Un'Goro Beasts (Skinning)", 75.0, 0, "Classic est."),
    13422: ("Stonescale Eel Swarm", 28.0, 0, "Classic est."),
    7078: ("Fire Elemental", 4.5, 0, "Classic est."),
    7082: ("Air Elemental", 4.5, 0, "Classic est."),
    7076: ("Earth Elemental", 4.5, 0, "Classic est."),
    20520: ("Scholomance Necromancers", 12.0, 0, "Classic est."),
}


def fetch_text(url: str, timeout: int = 30) -> str:
    req = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return resp.read().decode("utf-8", errors="replace")


class LuaTableParser:
    """Minimal, fast recursive-descent parser for Lua table literals used in DropTables Data.lua."""

    def __init__(self, text: str) -> None:
        self.text = text
        self.n = len(text)
        self.pos = 0

    def skip_ws(self) -> None:
        text = self.text
        n = self.n
        pos = self.pos
        while pos < n:
            ch = text[pos]
            if ch in " \t\r\n":
                pos += 1
            elif ch == "-" and pos + 1 < n and text[pos + 1] == "-":
                nl = text.find("\n", pos + 2)
                pos = n if nl == -1 else nl + 1
            else:
                break
        self.pos = pos

    def parse_string(self) -> str:
        text = self.text
        quote = text[self.pos]
        self.pos += 1
        out: list[str] = []
        n = self.n
        pos = self.pos
        while pos < n:
            ch = text[pos]
            if ch == "\\":
                pos += 1
                if pos < n:
                    esc = text[pos]
                    if esc == "n":
                        out.append("\n")
                    elif esc == "t":
                        out.append("\t")
                    elif esc == "r":
                        out.append("\r")
                    else:
                        out.append(esc)
                    pos += 1
            elif ch == quote:
                pos += 1
                break
            else:
                out.append(ch)
                pos += 1
        self.pos = pos
        return "".join(out)

    def parse_number(self) -> int | float:
        text = self.text
        n = self.n
        start = self.pos
        pos = start
        if pos < n and text[pos] == "-":
            pos += 1
        is_float = False
        while pos < n and text[pos].isdigit():
            pos += 1
        if pos < n and text[pos] == ".":
            is_float = True
            pos += 1
            while pos < n and text[pos].isdigit():
                pos += 1
        if pos < n and text[pos] in "eE":
            is_float = True
            pos += 1
            if pos < n and text[pos] in "+-":
                pos += 1
            while pos < n and text[pos].isdigit():
                pos += 1
        self.pos = pos
        raw = text[start:pos]
        return float(raw) if is_float else int(raw)

    def parse_ident(self) -> str:
        text = self.text
        n = self.n
        start = self.pos
        pos = start
        while pos < n and (text[pos].isalnum() or text[pos] == "_"):
            pos += 1
        self.pos = pos
        return text[start:pos]

    def parse_value(self) -> Any:
        self.skip_ws()
        if self.pos >= self.n:
            return None
        ch = self.text[self.pos]
        if ch == "{":
            return self.parse_table()
        if ch in ('"', "'"):
            return self.parse_string()
        if ch == "-" or ch.isdigit():
            return self.parse_number()
        ident = self.parse_ident()
        if ident == "true":
            return True
        if ident == "false":
            return False
        if ident == "nil":
            return None
        return ident

    def parse_table(self) -> dict[Any, Any]:
        # Consume '{'
        self.pos += 1
        result: dict[Any, Any] = {}
        array_index = 1
        text = self.text
        n = self.n
        while True:
            self.skip_ws()
            if self.pos >= n:
                break
            ch = text[self.pos]
            if ch == "}":
                self.pos += 1
                break
            if ch == "[":
                self.pos += 1
                key = self.parse_value()
                self.skip_ws()
                if self.pos < n and text[self.pos] == "]":
                    self.pos += 1
                self.skip_ws()
                if self.pos < n and text[self.pos] == "=":
                    self.pos += 1
                val = self.parse_value()
                result[key] = val
            else:
                saved = self.pos
                if ch.isalpha() or ch == "_":
                    ident = self.parse_ident()
                    self.skip_ws()
                    if self.pos < n and text[self.pos] == "=":
                        self.pos += 1
                        result[ident] = self.parse_value()
                    else:
                        self.pos = saved
                        result[array_index] = self.parse_value()
                        array_index += 1
                else:
                    result[array_index] = self.parse_value()
                    array_index += 1
            self.skip_ws()
            if self.pos < n and text[self.pos] in (",", ";"):
                self.pos += 1
        return result


def parse_droptables_lua(
    lua_text: str,
    npc_name_lookup: dict[int, str] | None = None,
) -> dict[int, list[tuple[str, float, int, str]]]:
    """
    Parses DropTables_Data/Data.lua and returns itemId -> list of
    (sourceName, dropPct, sampleKills, "Forever") tuples sorted by confidence & rate.
    """
    npc_name_lookup = npc_name_lookup or {}
    per_item: dict[int, list[tuple[str, float, int, str]]] = defaultdict(list)
    marker = "add(function() return {"
    search_pos = 0

    while True:
        idx = lua_text.find(marker, search_pos)
        if idx == -1:
            break
        table_start = idx + len(marker) - 1  # points to '{'
        parser = LuaTableParser(lua_text)
        parser.pos = table_start
        chunk = parser.parse_table()
        search_pos = parser.pos

        for npc_id, mob in chunk.items():
            if not isinstance(npc_id, int) or not isinstance(mob, dict):
                continue
            raw_name = mob.get("name")
            if isinstance(raw_name, str) and raw_name.strip():
                mob_name = raw_name.replace("\t", " ").strip()
            else:
                mob_name = npc_name_lookup.get(npc_id, f"NPC #{npc_id}")

            # 1. Creature loot drops (official Api.lua DropTablesData.GetChance formula)
            buckets = mob.get("buckets")
            if isinstance(buckets, dict):
                total_kills = 0
                total_lootable = 0
                total_opened = 0
                item_drops: dict[int, int] = defaultdict(int)

                for bucket in buckets.values():
                    if not isinstance(bucket, dict):
                        continue
                    total_kills += int(bucket.get("kills") or 0)
                    total_lootable += int(bucket.get("lootable") or 0)
                    total_opened += int(bucket.get("opened") or 0)
                    items = bucket.get("items")
                    if isinstance(items, dict):
                        for item_id, entry in items.items():
                            if isinstance(item_id, int) and isinstance(entry, dict):
                                drops = int(entry.get("drops") or 0)
                                if drops > 0:
                                    item_drops[item_id] += drops

                if total_opened > 0 and item_drops:
                    lootable_share = min(1.0, total_lootable / total_kills) if total_kills > 0 else 1.0
                    for item_id, drops in item_drops.items():
                        pct = min(100.0, max(0.0, 100.0 * lootable_share * drops / total_opened))
                        if pct > 0.0:
                            per_item[item_id].append((mob_name, pct, total_opened, "Forever"))

            # 2. Skinning drops (e.g. Rugged Leather)
            skins = mob.get("skins")
            if isinstance(skins, dict):
                skinned = int(skins.get("skinned") or 0)
                skin_items = skins.get("items")
                if skinned > 0 and isinstance(skin_items, dict):
                    for item_id, entry in skin_items.items():
                        if isinstance(item_id, int) and isinstance(entry, dict):
                            drops = int(entry.get("drops") or 0)
                            if drops > 0:
                                pct = min(100.0, max(0.0, 100.0 * drops / skinned))
                                per_item[item_id].append((f"{mob_name} (Skinning)", pct, skinned, "Forever"))

    # Rank each item's crowdsourced sources: prefer confident samples (>= MIN_CONFIDENT_SAMPLE)
    # with higher drop rates and deeper kill logs.
    ranked: dict[int, list[tuple[str, float, int, str]]] = {}
    for item_id, entries in per_item.items():
        entries.sort(
            key=lambda row: (
                1 if row[2] >= MIN_CONFIDENT_SAMPLE else 0,
                row[2] >= 5,
                round(row[1], 1),
                row[2],
            ),
            reverse=True,
        )
        seen_names: set[str] = set()
        selected: list[tuple[str, float, int, str]] = []
        most_logged = max(entries, key=lambda row: row[2])
        for row in entries:
            key = row[0].lower()
            if key in seen_names:
                continue
            seen_names.add(key)
            selected.append(row)
            if len(selected) >= MAX_FOREVER_SOURCES_PER_ITEM:
                break
        if most_logged[0].lower() not in seen_names and most_logged[2] >= MIN_CONFIDENT_SAMPLE:
            selected.append(most_logged)
        ranked[item_id] = selected
    return ranked


def parse_kb_item_sources(
    kb_json_text: str,
) -> tuple[dict[int, list[tuple[str, float, int, str]]], dict[int, str]]:
    """
    Parses wow-forever-kb api/item_sources.json for drop and gathering object entries
    with explicit percentage chances (tagged as "Classic est.") and extracts npcId -> name map.
    """
    raw = json.loads(kb_json_text)
    per_item: dict[int, list[tuple[str, float, int, str]]] = defaultdict(list)
    npc_names: dict[int, str] = {}

    for row in raw:
        if not isinstance(row, dict):
            continue
        kind = row.get("kind")
        name = str(row.get("name") or "").replace("\t", " ").strip()
        source_id = row.get("source_id")
        if kind == "drop" and isinstance(source_id, int) and source_id > 0 and name:
            npc_names.setdefault(source_id, name)
        if kind not in ("drop", "object"):
            continue
        item_id = row.get("item_id")
        chance = row.get("chance")
        if not isinstance(item_id, int) or not name or chance is None:
            continue
        try:
            pct = float(chance)
        except (TypeError, ValueError):
            continue
        if pct <= 0.0 or pct > 100.0:
            continue
        extra = str(row.get("extra") or "").lower()
        is_boss_or_rare = ("boss" in extra) or ("rare" in extra)
        priority_flag = 0 if is_boss_or_rare else 1
        per_item[item_id].append((name, pct, priority_flag, "Classic est."))

    ranked: dict[int, list[tuple[str, float, int, str]]] = {}
    for item_id, entries in per_item.items():
        entries.sort(key=lambda r: (r[2], r[1]), reverse=True)
        seen: set[str] = set()
        selected: list[tuple[str, float, int, str]] = []
        for name, pct, _, tag in entries:
            key = name.lower()
            if key in seen:
                continue
            seen.add(key)
            selected.append((name, pct, 0, tag))
            if len(selected) >= MAX_KB_SOURCES_PER_ITEM:
                break
        if selected:
            ranked[item_id] = selected
    return ranked, npc_names


def fetch_and_merge() -> tuple[dict[int, list[tuple[str, float, int, str]]], dict[str, int]]:
    stats = {"forever_items": 0, "kb_supplement_items": 0, "fallback_items": 0}
    forever_map: dict[int, list[tuple[str, float, int, str]]] = {}
    kb_map: dict[int, list[tuple[str, float, int, str]]] = {}
    npc_names: dict[int, str] = {}

    try:
        kb_text = fetch_text(KB_ITEM_SOURCES_URL, timeout=45)
        print(f"Fetched wow-forever-kb item_sources.json ({len(kb_text):,} bytes)")
        kb_map, npc_names = parse_kb_item_sources(kb_text)
        print(f"Parsed {len(kb_map):,} items and {len(npc_names):,} NPC names from wow-forever-kb")
    except Exception as exc:
        print(f"Warning: failed to fetch {KB_ITEM_SOURCES_URL}: {exc}", file=sys.stderr)

    lua_text = None
    for url in DROPTABLES_URLS:
        try:
            lua_text = fetch_text(url, timeout=45)
            print(f"Fetched DropTables Data.lua from {url} ({len(lua_text):,} bytes)")
            break
        except Exception as exc:
            print(f"Warning: failed to fetch {url}: {exc}", file=sys.stderr)

    if lua_text:
        forever_map = parse_droptables_lua(lua_text, npc_name_lookup=npc_names)
        stats["forever_items"] = len(forever_map)
        print(f"Parsed {len(forever_map):,} items from DropTables Data.lua")

    merged: dict[int, list[tuple[str, float, int, str]]] = {}
    for item_id, rows in forever_map.items():
        merged[item_id] = list(rows)

    for item_id, rows in kb_map.items():
        if item_id not in merged:
            merged[item_id] = list(rows)
            stats["kb_supplement_items"] += 1

    # Ensure all built-in Farm targets have at least a baseline entry if absent from both live datasets
    for item_id, fallback_row in BUILTIN_FARM_FALLBACKS.items():
        if item_id not in merged:
            merged[item_id] = [fallback_row]
            stats["fallback_items"] += 1

    return merged, stats


def write_tsv(out_path: Path, merged: dict[int, list[tuple[str, float, int, str]]]) -> int:
    out_path.parent.mkdir(parents=True, exist_ok=True)
    row_count = 0
    with out_path.open("w", encoding="utf-8", newline="\n") as fh:
        fh.write(f"{ATTRIBUTION_COMMENT}\n")
        fh.write("itemId\tsourceName\tdropPct\tsampleKills\tsourceTag\n")
        for item_id in sorted(merged.keys()):
            for source_name, drop_pct, sample_kills, source_tag in merged[item_id]:
                clean_name = source_name.replace("\t", " ").replace("\n", " ").strip()
                fh.write(f"{item_id}\t{clean_name}\t{drop_pct:.2f}\t{sample_kills}\t{source_tag}\n")
                row_count += 1
    return row_count


def main() -> int:
    repo_root = Path(__file__).resolve().parent.parent
    out_path = repo_root / "app" / "src" / "main" / "assets" / "forever_drop_rates.tsv"
    if len(sys.argv) > 1:
        out_path = Path(sys.argv[1])

    merged, stats = fetch_and_merge()
    row_count = write_tsv(out_path, merged)
    size_kb = os.path.getsize(out_path) / 1024.0
    print(
        f"Wrote {row_count:,} rows ({len(merged):,} unique items, {size_kb:.1f} KB) to {out_path} "
        f"[Forever={stats['forever_items']}, KB={stats['kb_supplement_items']}, Fallback={stats['fallback_items']}]"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
