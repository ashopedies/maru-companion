local _, ns = ...

-- A scale is a named set of stat weights for one spec. The defaults live
-- in Defaults.lua; what the player changes is stored as overrides on top.
local Scales = ns:NewModule("Scales")
local L = ns.L

local NONE = { key = "NONE", name = L["No scale"], weights = {}, note = L["No default weights for this class."] }

function Scales:List()
    return ns.defaultScales[ns.class] or {}
end

local function Find(key)
    for _, scale in ipairs(Scales:List()) do
        if scale.key == key then
            return scale
        end
    end
    return nil
end

local function PlayerLevel()
    local level = tonumber(ns.Plain(UnitLevel("player"))) or 60
    return math.min(math.max(level, 1), 60)
end

------------------------------------------------------------------------
-- Talents
--
-- Forever gives each class a single "specialization"; its three trees are
-- node groups inside one trait tree, each with its own count of points
-- spent. The tree with the most points is the spec. Individual talents
-- are looked up by name for the weights that depend on them: the English
-- name, or one the client's language says it goes by (see Locale.lua).
------------------------------------------------------------------------

local talents -- { trees = { { name, spent } }, ranks = { [name] = rank } }; false when unreadable

local function ReadTalents()
    local traits, class = C_Traits, C_ClassTalents
    if not (traits and class and class.GetActiveConfigID and traits.GetConfigInfo) then
        return false
    end
    local configID = ns.Plain(class.GetActiveConfigID())
    local config = configID and traits.GetConfigInfo(configID)
    local treeID = type(config) == "table" and type(config.treeIDs) == "table" and config.treeIDs[1]
    if not treeID then
        return false -- not loaded yet; an event will bring us back
    end

    local result = { trees = {}, ranks = {} }

    local displays = traits.GetGroupDisplayInfoByTreeID and traits.GetGroupDisplayInfoByTreeID(treeID) or {}
    local groupIDs, spent = {}, {}
    for i, display in ipairs(displays) do
        groupIDs[i] = display.groupID
    end
    if #groupIDs > 0 and traits.GetGroupCurrencyInfo then
        for _, group in ipairs(traits.GetGroupCurrencyInfo(configID, groupIDs) or {}) do
            local currency = type(group.currencyInfos) == "table" and group.currencyInfos[1]
            spent[group.traitNodeGroupID] = currency and tonumber(ns.Plain(currency.spent)) or 0
        end
    end
    for i, display in ipairs(displays) do
        local name = ns.Plain(display.displayName)
        result.trees[i] = { name = type(name) == "string" and ns.Lower(name) or "", spent = spent[display.groupID] or 0 }
    end

    for _, nodeID in ipairs(traits.GetTreeNodes and traits.GetTreeNodes(treeID) or {}) do
        local node = traits.GetNodeInfo(configID, nodeID)
        local rank = type(node) == "table" and tonumber(ns.Plain(node.ranksPurchased)) or 0
        if rank > 0 then
            local entryID = type(node.activeEntry) == "table" and node.activeEntry.entryID
                or (type(node.entryIDs) == "table" and node.entryIDs[1])
            local entry = entryID and traits.GetEntryInfo(configID, entryID)
            local definition = type(entry) == "table" and entry.definitionID and traits.GetDefinitionInfo(entry.definitionID)
            local name
            if type(definition) == "table" then
                name = ns.Plain(definition.overrideName)
                if not name and definition.spellID and C_Spell and C_Spell.GetSpellName then
                    name = ns.Plain(C_Spell.GetSpellName(definition.spellID))
                end
            end
            if type(name) == "string" then
                result.ranks[ns.Lower(name)] = rank
            end
        end
    end
    return result
end

local function LoadTalents()
    local ok, result = pcall(ReadTalents)
    if not ok then
        ns.Report(result)
        result = false
    end
    talents = result
end

-- Points spent in a talent, by its lower-case English name; 0 if unknown.
function Scales:Rank(name)
    if not talents then
        return 0
    end
    local rank = talents.ranks[name]
    local aliases = not rank and ns.locale and ns.locale.talents[name]
    if aliases then
        for _, alias in ipairs(aliases) do
            rank = rank or talents.ranks[alias]
        end
    end
    return rank or 0
end

-- Every talent taken, as { [lower-case name on this client] = rank }, for
-- /pf dump; nil when the talents cannot be read.
function Scales:TalentRanks()
    return talents and talents.ranks or nil
end

-- The trees and the points in each, for /pf status.
function Scales:TalentSummary()
    if not talents then
        return "talents not readable"
    end
    local parts = {}
    for i, tree in ipairs(talents.trees) do
        parts[i] = ("%s %d"):format(tree.name, tree.spent)
    end
    return #parts > 0 and table.concat(parts, ", ") or "no talent trees found"
end

-- The scale for the tree with the most points in it. Matches the tree's
-- name first (in English, or as the client's language has it) and its
-- position second; with no points spent it falls back to the scale flagged
-- as the class's levelling default.

local function Detect()
    local list = Scales:List()
    if talents then
        local best, bestIndex
        for i, tree in ipairs(talents.trees) do
            if tree.spent > 0 and (not best or tree.spent > best.spent) then
                best, bestIndex = tree, i
            end
        end
        if best then
            for _, scale in ipairs(list) do
                if (scale.match and best.name:find(scale.match, 1, true))
                    or (scale.localMatch and best.name:find(scale.localMatch, 1, true)) then
                    return scale
                end
            end
            for _, scale in ipairs(list) do
                if scale.tab == bestIndex then
                    return scale
                end
            end
        end
    end
    for _, scale in ipairs(list) do
        if scale.leveling then
            return scale
        end
    end
    return list[1]
end

local detected

-- Re-reads the talents (spec and individual ranks).
function Scales:TalentsChanged()
    LoadTalents()
    detected = Detect()
end

-- The main scale: picked by hand, or following the talents.
function Scales:Main()
    local choice = ns.char.scale
    if choice ~= "auto" then
        local scale = Find(choice)
        if scale then
            return scale
        end
    end
    if not detected then
        detected = Detect()
    end
    return detected or NONE
end

-- key: a scale key, or "auto" to follow the talent spec.
function Scales:Select(key)
    if key ~= "auto" and not Find(key) then
        return
    end
    ns.char.scale = key
    ns:Changed()
end

------------------------------------------------------------------------
-- The other scales tracked
--
-- A player can track a second and a third scale beside the main one (a
-- healer keeping an eye on gear for their damage spec). Everything below -
-- weights, scores, verdicts - is for the scale in use, which is the main
-- one unless Using says otherwise. Each has its own arrow colour. Which is
-- which goes by name: "main", "second" or "third".
------------------------------------------------------------------------

local using

-- The scale the weights and scores are for right now.
function Scales:Active()
    return using or self:Main()
end

local function Restore(previous, ok, ...)
    using = previous
    if not ok then
        error((...), 0)
    end
    return ...
end

-- Runs fn(...) with `scale` as the scale in use.
function Scales:Using(scale, fn, ...)
    local previous = using
    using = scale
    return Restore(previous, pcall(fn, ...))
end

-- The scales that can be tracked beside the main one, in order. Each is
-- saved under its name in the character's settings.
Scales.extras = { "second", "third" }

-- The scale tracked as `which`, or nil when there is none, or when it is
-- one already tracked before it: the main scale may have moved onto it by
-- following the talents.
function Scales:Get(which)
    if which == "main" then
        return self:Main()
    end
    local key = ns.char[which]
    local scale = key and Find(key)
    if not scale or scale == self:Main() or (which == "third" and scale == self:Get("second")) then
        return nil
    end
    return scale
end

-- which: "second" or "third". key: a scale key, or nil to stop tracking
-- one there. A scale tracked in the other place moves to this one.
function Scales:Track(which, key)
    if key ~= nil and not Find(key) then
        return
    end
    for _, other in ipairs(self.extras) do
        if other ~= which and key ~= nil and ns.char[other] == key then
            ns.char[other] = nil
        end
    end
    ns.char[which] = key
    ns:Changed()
end

-- The scales whose upgrades are shown: the main one, then the others.
function Scales:Tracked()
    local list = { self:Main() }
    for _, which in ipairs(self.extras) do
        list[#list + 1] = self:Get(which)
    end
    return list
end

-- The names of the scales tracked beside `scale`, each in its colour:
-- "Holy, Shadow"; nil when there are none.
function Scales:OthersText(scale)
    local names = {}
    for _, other in ipairs(self:Tracked()) do
        if other ~= scale then
            names[#names + 1] = self:ColorOf(other).hex .. other.name .. "|r"
        end
    end
    return #names > 0 and table.concat(names, ", ") or nil
end

-- Arrow and tooltip colours. The bag arrow is drawn green, so green is the
-- one colour that leaves it as it is.
Scales.colors = {
    { key = "green", name = "Green", r = 0.25, g = 1.00, b = 0.25 },
    { key = "red", name = "Red", r = 1.00, g = 0.25, b = 0.25 },
    { key = "blue", name = "Blue", r = 0.30, g = 0.60, b = 1.00 },
    { key = "yellow", name = "Yellow", r = 1.00, g = 0.85, b = 0.10 },
    { key = "purple", name = "Purple", r = 0.80, g = 0.45, b = 1.00 },
    { key = "orange", name = "Orange", r = 1.00, g = 0.55, b = 0.10 },
}
for _, color in ipairs(Scales.colors) do
    local function Byte(v)
        return math.floor(v * 255 + 0.5)
    end
    color.hex = ("|cff%02x%02x%02x"):format(Byte(color.r), Byte(color.g), Byte(color.b))
end
local DEFAULT_COLOR = { main = "green", second = "red" }
local THIRD_COLORS = { "blue", "yellow", "purple" } -- the first that neither of the others has taken

-- which: "main", "second" or "third".
function Scales:Color(which)
    local key = ns.char.colors[which] or DEFAULT_COLOR[which]
    if which == "third" then
        -- the colour picked for it may since have been given to another
        local main, second = self:Color("main").key, self:Color("second").key
        local choices = { key or THIRD_COLORS[1], THIRD_COLORS[1], THIRD_COLORS[2], THIRD_COLORS[3] }
        for _, choice in ipairs(choices) do
            if choice ~= main and choice ~= second then
                key = choice
                break
            end
        end
    end
    for _, color in ipairs(self.colors) do
        if color.key == key then
            return color
        end
    end
    return self.colors[which == "second" and 2 or which == "third" and 3 or 1]
end

-- The colour of a tracked scale.
function Scales:ColorOf(scale)
    for _, which in ipairs(self.extras) do
        if scale ~= nil and scale == self:Get(which) then
            return self:Color(which)
        end
    end
    return self:Color("main")
end

-- Moves `which` on to the next colour, skipping the other scales'.
function Scales:NextColor(which)
    local current = self:Color(which)
    local taken = {}
    for _, other in ipairs({ "main", "second", "third" }) do
        if other ~= which and (other ~= "third" or self:Get("third")) then
            taken[self:Color(other)] = true
        end
    end
    local count = #self.colors
    local index = 1
    for i, color in ipairs(self.colors) do
        if color == current then
            index = i
        end
    end
    for _ = 1, count do
        index = index % count + 1
        if not taken[self.colors[index]] then
            break
        end
    end
    ns.char.colors[which] = self.colors[index].key
    ns:Changed()
end

------------------------------------------------------------------------
-- Weights
------------------------------------------------------------------------

local function Overrides(scale, create)
    local byClass = ns.db.weights[ns.class]
    if not byClass then
        if not create then
            return nil
        end
        byClass = {}
        ns.db.weights[ns.class] = byClass
    end
    if not byClass[scale.key] and create then
        byClass[scale.key] = {}
    end
    return byClass[scale.key]
end

-- A scale's default weights for this character: the table in Defaults.lua
-- plus what the talents taken add to it (Mental Dexterity makes intellect
-- worth attack power, and so on), in proportion to the ranks taken.
local function DefaultWeights(scale)
    local weights = {}
    for stat, weight in pairs(scale.weights) do
        weights[stat] = weight
    end
    for _, rule in ipairs(ns.talentWeights[ns.class] or {}) do
        local add = rule.add[scale.key]
        local rank = add and Scales:Rank(rule.talent) or 0
        if rank > 0 then
            local share = math.min(rank / rule.ranks, 1)
            for stat, amount in pairs(add) do
                weights[stat] = (weights[stat] or 0) + amount * share
            end
        end
    end
    return weights
end

-- Stats whose weight is written at its level 60 worth.
local LEVEL_SCALED = {
    HIT = true, CRIT = true, EXPERTISE = true, HASTE = true, WEAPON_SKILL = true,
    DEFENSE = true, DODGE = true, PARRY = true, BLOCK = true,
}

-- The share of a level 60 percentage that counts at the player's level.
-- For weapon users it follows level (the level 30 sims come out at half
-- the level 60 figures). Spell damage on gear grows faster than that, so
-- for scales built on spells the share is squared (a quarter at 30, which
-- is what one percent of a level 30 spell is worth next to a level 60 one).
function Scales:LevelShare()
    local share = PlayerLevel() / 60
    if self:Active().spell then
        share = share * share
    end
    return share
end

-- Weapon damage for scales built on spells (see CASTER in Defaults.lua).
-- Main-hand DPS is written at its level 1 worth and wand DPS at its level
-- 60 worth; this is what each counts for at the player's level.
local MELEE_UNTIL = 20 -- a caster's melee damage counts for nothing from this level
local WAND_LEVELLING = 2.5 -- wand DPS up to MELEE_UNTIL, against its level 60 worth
local WAND = 19 -- weapon subclass

function Scales:CasterWeaponShares()
    local level = PlayerLevel()
    local melee = math.max(0, (MELEE_UNTIL - level) / (MELEE_UNTIL - 1))
    if melee > 0 and ns.Upgrades:Wielded()[WAND] then
        melee = 0 -- the wand does the work between spells now
    end
    local levelling = math.min(math.max((60 - level) / (60 - MELEE_UNTIL), 0), 1)
    return melee, 1 + (WAND_LEVELLING - 1) * levelling
end

-- The reference tank the tank scales are written for.
local TANK_HEALTH, TANK_ARMOR = 6000, 6000
local TANK_HEALTH_MAX = 2 -- times TANK_HEALTH: more than that is a cooldown or a raid's buffs
local HEALTH_PER_STAMINA = 15 -- above the first 20 points; 10 until December 1, 2026

-- The armor constant in the damage reduction formula, armor / (armor + K).
local function ArmorConstant(level)
    return level < 60 and (400 + 85 * level) or 5882.5
end

-- What one point of armor is worth in stamina, from effective health:
-- with reduction armor / (armor + K), a point of armor adds health / K to
-- effective health and a point of stamina adds 15 * (armor + K) / K.
local function ArmorWorth(health, armor, level)
    return health / (HEALTH_PER_STAMINA * (armor + ArmorConstant(level)))
end

local lastArmor -- the player's armor when it could last be read

-- Per-stat multipliers for the active scale at this moment.
--
-- Tank scales go further than level: their survival stats are sized from
-- the character's own health and armor. One percent of dodge saves one
-- percent of incoming damage, which is worth more stamina the more health
-- there is; armor is worth what the formula above says.
local function Shares(scale)
    local level = PlayerLevel()
    local share = Scales:LevelShare()
    local shares = {}
    for stat in pairs(LEVEL_SCALED) do
        shares[stat] = share
    end
    if scale.spell then
        shares.MELEE_DPS, shares.RANGED_DPS = Scales:CasterWeaponShares()
    end
    if scale.tank then
        local health = tonumber(ns.Plain(UnitHealthMax("player")))
        -- kept from addons at times (see Upgrades:Hit): then as it last was
        local armor = tonumber(ns.Plain((select(2, UnitArmor("player"))))) or lastArmor
        lastArmor = armor
        if health and health > 0 then
            local survival = math.min(health / TANK_HEALTH, TANK_HEALTH_MAX)
            shares.DODGE, shares.PARRY, shares.BLOCK, shares.DEFENSE = survival, survival, survival, survival
            if armor then
                shares.ARMOR = ArmorWorth(health, armor, level) / ArmorWorth(TANK_HEALTH, TANK_ARMOR, 60)
            end
        end
    end
    return shares
end

local mergedCache, mergedGeneration = {}, nil -- [scale] = { merged, scaled }

local function Merge()
    if mergedGeneration ~= ns.generation then
        mergedCache, mergedGeneration = {}, ns.generation
    end
    local scale = Scales:Active()
    local entry = mergedCache[scale]
    if entry then
        return entry
    end
    local merged = DefaultWeights(scale)
    local custom = Overrides(scale, false)
    if custom then
        for stat, weight in pairs(custom) do
            if type(weight) == "number" then
                merged[stat] = weight
            end
        end
    end
    local shares = Shares(scale)
    local scaled = {}
    for stat, weight in pairs(merged) do
        scaled[stat] = weight * (shares[stat] or 1)
    end
    entry = { merged = merged, scaled = scaled }
    mergedCache[scale] = entry
    return entry
end

-- The active scale's weights with the player's changes applied, as written
-- (percentage stats at their level 60 worth). This is what the editor shows.
function Scales:BaseWeights()
    return Merge().merged
end

-- The same weights as they count for this character now. Scores use these.
function Scales:Weights()
    return Merge().scaled
end

function Scales:IsCustom(stat)
    local custom = Overrides(self:Active(), false)
    return custom ~= nil and custom[stat] ~= nil
end

function Scales:SetWeight(stat, value)
    local scale = self:Active()
    if scale == NONE or not ns.Stats.labels[stat] then
        return
    end
    if value == (DefaultWeights(scale)[stat] or 0) then
        value = nil -- back to the default: drop the override
    end
    local custom = Overrides(scale, value ~= nil)
    if custom and custom[stat] ~= value then
        custom[stat] = value
        ns:Changed()
    end
end

-- Drops every change the player made to the active scale.
function Scales:Reset()
    local byClass = ns.db.weights[ns.class]
    if byClass then
        byClass[self:Active().key] = nil
    end
    ns:Changed()
end

-- How many weights the player has set for this class, over all its scales.
function Scales:CustomCount()
    local count = 0
    for _, scale in ipairs(self:List()) do
        for _, weight in pairs(Overrides(scale, false) or {}) do
            if type(weight) == "number" then
                count = count + 1
            end
        end
    end
    return count
end

-- New default weights replace the old ones underneath the player's own
-- values, which are stored apart and are never touched by an update. Says
-- so, once, to a character who has values of their own and last played
-- with older defaults.
function Scales:AnnounceDefaults()
    local count = self:CustomCount()
    if count > 0 and (ns.defaultsWere or 1) < (ns.defaultsRevision or 1) then
        ns.Print(ns.Count(count, "the default weights were updated for the latest class changes. The %d weight you set yourself was kept - /pf to review.", "the default weights were updated for the latest class changes. The %d weights you set yourself were kept - /pf to review."))
    end
end

------------------------------------------------------------------------
-- Hit
--
-- Hit is only worth something until attacks stop missing. The targets are
-- the ones the Forever guides give for a raid boss at 60 - 8% for weapons
-- and 17% for spells (Method and Icy Veins, November 2026; the beta guides
-- quoted the vanilla 9% and 16%) - and a little over the same-level miss
-- chance while levelling. Past the cap hit is worth nothing - except to
-- melee with two weapons, whose ordinary swings go on missing until 27%
-- (24% against a target of the player's level: the client's own tooltip).
-- Two weapons at a hunter's side do nothing for the shots.
------------------------------------------------------------------------

local DUAL_WIELD_BEYOND = 0.4

-- Talents that give hit to one school of spells only. The client has those
-- down as a change to each spell and not to the character, so they are
-- missing from the hit on the character sheet, and have to be added here.
-- (Talents that say "chance to hit", or "with all spells", are on the
-- sheet, and so are racials.) By scale key: the talent, its percent a rank,
-- and how much of the scale's damage is of that school. Read from the
-- client's spell data, build 1.60.1.71542: these are aura 107, the others 54
-- and 55. Holy Precision is left out: Smite's hit weight is written for a
-- priest who has it. Divine Precision is for a paladin's Holy spells, and
-- paladin scales live by melee hit.
local SCHOOL_HIT = {
    PRIEST = { SHADOW = { talent = "shadow focus", perRank = 1, share = 1 } },
    MAGE = { ARCANE = { talent = "arcane focus", perRank = 1, share = 0.6 } },
}

-- Which of the client's three hit figures the active scale lives by.
function Scales:HitKind()
    local scale = self:Active()
    if scale.spell then
        return "spell"
    end
    return scale.weights.RANGED_HIT and "ranged" or "melee"
end

function Scales:HitCap()
    local sixty = PlayerLevel() >= 60
    if self:HitKind() == "spell" then
        return sixty and 17 or 4
    end
    return sixty and 8 or 6
end

-- The hit the active scale's main spells have on top of what the character
-- sheet shows, and the share of its damage they do; 0 without such a talent.
function Scales:SchoolHit()
    local rules = SCHOOL_HIT[ns.class]
    local rule = rules and rules[self:Active().key]
    if not rule then
        return 0, 0
    end
    return self:Rank(rule.talent) * rule.perRank, rule.share
end

-- What `value` percent of hit adds to a character who has `base` percent
-- without it, in percent that still lands.
function Scales:HitWorth(base, value)
    local cap = self:HitCap()
    local beyond, most = 0, cap
    if self:HitKind() == "melee" and ns.Upgrades:DualWielding() then
        beyond, most = DUAL_WIELD_BEYOND, PlayerLevel() >= 60 and 27 or 24
    end
    local function Lands(hit)
        return math.min(hit, cap) + beyond * math.max(math.min(hit, most) - cap, 0)
    end
    local worth = Lands(base + value) - Lands(base)
    local bonus, share = self:SchoolHit()
    if bonus > 0 then
        worth = (1 - share) * worth + share * (Lands(base + bonus + value) - Lands(base + bonus))
    end
    return worth
end

-- Two items scored each on its own both count the room left below the cap.
-- This is what that comes to too much (zero or less, to be added to the sum
-- of their scores). base: the hit without either.
function Scales:HitOverlap(base, a, b)
    local first, second = a and a.stats.HIT or 0, b and b.stats.HIT or 0
    local weight = self:Weights().HIT or 0
    if first == 0 or second == 0 or weight == 0 then
        return 0
    end
    return weight * (self:HitWorth(base, first + second) - self:HitWorth(base, first) - self:HitWorth(base, second))
end

------------------------------------------------------------------------
-- Flat weapon damage
--
-- "+2 Weapon Damage" on a ring adds 2 to every swing. That makes it the
-- same thing as 2 more damage on each weapon worn: 2 points of average hit,
-- and 2 / speed points of DPS. So it has no weight of its own - a point is
-- worth what the weapon weights make of it with the weapons in hand, and
-- follows the player's changes to those. A wand's bolt is not a weapon
-- swing, and gets nothing.
--
-- In a druid's forms the swing timer is the form's and not the weapon's
-- (one second in cat form, 2.5 in bear form), and flat weapon damage
-- lands on each of those swings (the wowsims Forever sim, tested in game):
-- a scale with a `swing` of its own goes by that.
------------------------------------------------------------------------

local UNARMED_SPEED = 2 -- bare hands
local TYPICAL_SPEED = 2.5 -- a weapon whose tooltip gave no speed

local function SwingSpeed(weapon)
    return weapon.speed and weapon.speed > 0 and weapon.speed or TYPICAL_SPEED
end

-- What one point of flat damage per swing is worth to the active scale:
-- for melee swings, then for ranged ones. info, hand: the item being
-- scored, if it is itself a weapon - it takes its own place in the hands.
function Scales:SwingDamageWorth(info, hand)
    local weights = self:Weights()
    local hands = ns.Upgrades:Hands()
    local main, off, ranged = hands.main, hands.off, hands.ranged
    if info and info.dps then
        if info.ranged then
            ranged = info
        elseif hand == "off" then
            off = info
        else
            main = info
        end
    end
    if main and main.equipLoc == "INVTYPE_2HWEAPON" then
        off = nil
    end

    local form = self:Active().swing
    local melee = (weights.MELEE_DPS or 0) / (form or main and SwingSpeed(main) or UNARMED_SPEED) + (weights.MELEE_HIT or 0)
    if off then
        melee = melee + (weights.OFFHAND_DPS or 0) / SwingSpeed(off)
    end
    local shot = 0
    if ranged and ranged.subclassID ~= WAND then
        shot = (weights.RANGED_DPS or 0) / SwingSpeed(ranged) + (weights.RANGED_HIT or 0)
    end
    return melee, shot
end

------------------------------------------------------------------------
-- Scoring
------------------------------------------------------------------------

-- hand: "main" (default) or "off"; decides which weights the weapon uses.
-- hitBase: the character's hit chance without this item, when known; the
-- item's hit is then only counted as far as it is below the cap.
function Scales:Score(info, hand, hitBase)
    local weights = self:Weights()
    local total = 0
    for stat, value in pairs(info.stats) do
        local weight = weights[stat]
        if weight then
            if stat == "HIT" and hitBase then
                value = self:HitWorth(hitBase, value)
            end
            total = total + weight * value
        end
    end
    if info.dps then
        local key = info.ranged and "RANGED_DPS" or (hand == "off" and "OFFHAND_DPS" or "MELEE_DPS")
        total = total + (weights[key] or 0) * info.dps
    end
    if info.hit and hand ~= "off" then
        total = total + (weights[info.ranged and "RANGED_HIT" or "MELEE_HIT"] or 0) * info.hit
    end
    if info.speed and info.dps then
        -- a straight preference for slow (positive) or fast (negative) weapons
        local key = info.ranged and "RANGED_SPEED" or (hand == "off" and "OFFHAND_SPEED" or "MELEE_SPEED")
        total = total + (weights[key] or 0) * info.speed
    end
    if info.meleeDamage or info.rangedDamage then
        local melee, ranged = self:SwingDamageWorth(info, hand)
        total = total + melee * (info.meleeDamage or 0) + ranged * (info.rangedDamage or 0)
    end
    if info.skills and weights.WEAPON_SKILL then
        -- a weapon skill counts for the weapons in use, and for the item itself if it is that kind of weapon
        local wielded = ns.Upgrades:Wielded()
        for kind, value in pairs(info.skills) do
            if wielded[kind] or (info.classID == ns.Upgrades.WEAPON_CLASS and info.subclassID == kind) then
                total = total + weights.WEAPON_SKILL * value
            end
        end
    end
    return total
end

function Scales:Init()
    self:TalentsChanged()
end
