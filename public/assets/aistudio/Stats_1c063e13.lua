local _, ns = ...

-- Reads an item's stats off its tooltip.
--
-- Forever shows most secondary stats as sentences ("Equip: Improves your
-- chance to hit by 1%."), which the item-stat API does not report, so the
-- tooltip text is the source of truth. Matching is done on lower-cased
-- text, with the rules below for English or the ones the client's language
-- brings (see Locale.lua); /pf debug shows what was and was not understood.
local Stats = ns:NewModule("Stats")
local L = ns.L

------------------------------------------------------------------------
-- Stat list (also the layout of the weights editor)
------------------------------------------------------------------------

Stats.groups = {
    { name = L["Attributes"], "STRENGTH", "AGILITY", "STAMINA", "INTELLECT", "SPIRIT" },
    { name = L["Offense"], "ATTACK_POWER", "RANGED_AP", "FERAL_AP", "HIT", "CRIT", "EXPERTISE", "WEAPON_SKILL", "HASTE" },
    { name = L["Weapon damage"], "MELEE_DPS", "MELEE_HIT", "MELEE_SPEED", "OFFHAND_DPS", "OFFHAND_SPEED", "RANGED_DPS",
        "RANGED_HIT", "RANGED_SPEED" },
    { name = L["Spells"], "SPELL_DAMAGE", "HEALING", "ARCANE_DAMAGE", "FIRE_DAMAGE", "FROST_DAMAGE", "NATURE_DAMAGE",
        "SHADOW_DAMAGE", "HOLY_DAMAGE", "MP5", "SPELL_PEN", "SPELL_PIERCE" },
    { name = L["Defense"], "ARMOR", "DEFENSE", "DODGE", "PARRY", "BLOCK", "BLOCK_VALUE", "HP5" },
    { name = L["Resistances"], "ARCANE_RES", "FIRE_RES", "FROST_RES", "NATURE_RES", "SHADOW_RES" },
}

Stats.labels = {
    STRENGTH = L["Strength"], AGILITY = L["Agility"], STAMINA = L["Stamina"], INTELLECT = L["Intellect"], SPIRIT = L["Spirit"],
    ATTACK_POWER = L["Attack power"], RANGED_AP = L["Ranged attack power"], FERAL_AP = L["Feral attack power"],
    HIT = L["Hit %"], CRIT = L["Crit %"], EXPERTISE = L["Expertise %"], WEAPON_SKILL = L["Weapon skill"], HASTE = L["Haste %"],
    MELEE_DPS = L["Main-hand DPS"], MELEE_HIT = L["Main-hand hit damage"], OFFHAND_DPS = L["Off-hand DPS"],
    RANGED_DPS = L["Ranged / wand DPS"], RANGED_HIT = L["Ranged hit damage"],
    -- per second of weapon speed: positive favours slow weapons, negative fast ones
    MELEE_SPEED = L["Main-hand speed"], OFFHAND_SPEED = L["Off-hand speed"], RANGED_SPEED = L["Ranged speed"],
    SPELL_DAMAGE = L["Spell damage"], HEALING = L["Healing"], ARCANE_DAMAGE = L["Arcane damage"], FIRE_DAMAGE = L["Fire damage"],
    FROST_DAMAGE = L["Frost damage"], NATURE_DAMAGE = L["Nature damage"], SHADOW_DAMAGE = L["Shadow damage"],
    HOLY_DAMAGE = L["Holy damage"], MP5 = L["Mana per 5 sec"], SPELL_PEN = L["Spell penetration"],
    -- Forever's "Your spells pierce N Magical Resistance": unlike penetration it goes past zero resistance,
    -- so it adds damage against every target, not just resistant ones
    SPELL_PIERCE = L["Spell piercing"],
    ARMOR = L["Armor"], DEFENSE = L["Defense"], DODGE = L["Dodge %"], PARRY = L["Parry %"], BLOCK = L["Block %"],
    BLOCK_VALUE = L["Block value"], HP5 = L["Health per 5 sec"],
    ARCANE_RES = L["Arcane resistance"], FIRE_RES = L["Fire resistance"], FROST_RES = L["Frost resistance"],
    NATURE_RES = L["Nature resistance"], SHADOW_RES = L["Shadow resistance"],
}

local SCHOOL_DAMAGE = {
    arcane = "ARCANE_DAMAGE", fire = "FIRE_DAMAGE", frost = "FROST_DAMAGE",
    nature = "NATURE_DAMAGE", shadow = "SHADOW_DAMAGE", holy = "HOLY_DAMAGE",
}
local RESISTS = { "ARCANE_RES", "FIRE_RES", "FROST_RES", "NATURE_RES", "SHADOW_RES" }

-- Bonus healing also counts as a third of its value in spell damage.
local HEALING_TO_DAMAGE = 1 / 3

------------------------------------------------------------------------
-- Line rules
------------------------------------------------------------------------

local function Add(stats, key, value)
    value = tonumber(value)
    if value then
        stats[key] = (stats[key] or 0) + value
    end
end

local function AddSpellPower(stats, value)
    Add(stats, "SPELL_DAMAGE", value)
    Add(stats, "HEALING", value)
end

-- A healing-only line. Its spell damage share is kept aside and only used
-- if the item does not spell out a spell damage figure of its own.
local function AddHealing(stats, value)
    value = tonumber(value)
    if value then
        Add(stats, "HEALING", value)
        stats.impliedDamage = (stats.impliedDamage or 0) + value * HEALING_TO_DAMAGE
    end
end

-- Hit, crit and haste are stored as ratings and shown as percentages. If a
-- line ever shows the raw rating, convert it at the level 60 rate.
local RATING_PER_PERCENT = { HIT = 10, CRIT = 14, HASTE = 10 }

local function Rating(key)
    return function(stats, value)
        value = tonumber(value)
        if value then
            Add(stats, key, value / RATING_PER_PERCENT[key])
        end
    end
end

local NUM = "(%d+%.?%d*)"

-- Weapon skills, by the item subclass of the weapon each one is for. A
-- skill bonus only counts while a weapon of that kind is in use, and other
-- "Increased X" lines (Fishing) are not weapon skills at all.
local WEAPON_SKILLS = {
    ["axes"] = 0, ["two-handed axes"] = 1, ["bows"] = 2, ["guns"] = 3, ["maces"] = 4, ["two-handed maces"] = 5,
    ["polearms"] = 6, ["swords"] = 7, ["two-handed swords"] = 8, ["staves"] = 10, ["fist weapons"] = 13,
    ["daggers"] = 15, ["thrown"] = 16, ["crossbows"] = 18,
}

-- Rule target for an "Increased <skill> +N" line: kinds is the table above,
-- or another language's version of it.
local function Skill(kinds)
    return function(stats, name, value)
        local kind = kinds[name]
        if kind then
            stats.skills = stats.skills or {}
            stats.skills[kind] = (stats.skills[kind] or 0) + tonumber(value)
        end
    end
end

local function AllResistances(stats, value)
    for _, key in ipairs(RESISTS) do
        Add(stats, key, value)
    end
end

-- Flat damage on every weapon swing, new in Forever: "+2 Weapon Damage" on
-- a ring lands with melee and ranged weapons alike, "Adds 1 Frost damage to
-- your melee attacks" with melee ones only. It is kept apart from the stats
-- (see Build), because what a point is worth hangs on the speed of the
-- weapons it lands with: Scales.lua works that out from the weapon weights.
local function SwingDamage(melee, ranged)
    return function(stats, value)
        value = tonumber(value)
        if not value then
            return false
        end
        if melee then
            stats.meleeDamage = (stats.meleeDamage or 0) + value
        end
        if ranged then
            stats.rangedDamage = (stats.rangedDamage or 0) + value
        end
    end
end

-- Rule target for hit or crit "with <something>": it counts when that is
-- every spell or every swing, and not when it is an ability or two ("with
-- all Shock spells", "with Taunt and Challenging Shout").
local EVERYTHING = {}
for what in ([[spells|all spells|attacks|all attacks|melee|melee attacks|ranged attacks|melee and ranged attacks|
ranged weapons|missile weapons|melee weapons|spells and attacks|attacks and spells|all spells and attacks|
all attacks and spells|melee attacks and spells|spells and melee attacks|melee and spell attacks]]):gsub("\n", ""):gmatch("[^|]+") do
    EVERYTHING[what] = true
end
local function With(key)
    return function(stats, what, value)
        if not EVERYTHING[what] then
            return false
        end
        Add(stats, key, value)
    end
end

local ATTRIBUTES = { strength = "STRENGTH", agility = "AGILITY", stamina = "STAMINA", intellect = "INTELLECT", spirit = "SPIRIT" }

local UNREAD = {} -- rule target: recognised as something that cannot be valued

-- Sentences. The first rule that matches wins, so the specific wordings
-- come before the general ones. A string target is a stat key; a function
-- target receives (stats, captures...); false means "understood, worth
-- nothing" (procs and conditional bonuses). A line that starts with
-- "Reduces" or "Decreases" takes the stat away, unless the rule's third
-- field says that wording is how the bonus is normally put.
local RULES = {
    -- the plain half of "+12 Attack Power, doubled against Undead targets."
    { "^%+?" .. NUM .. " attack power, doubled against", "ATTACK_POWER" },
    { "when fighting", false }, -- "+30 Attack Power when fighting Undead."
    { " against ", false }, -- "+15 Attack Power against Humanoids."
    { " for %d+ sec", false }, -- procs: "...attack power by 60 for 10 secs."
    { "has a chance", false },
    { "a chance to", false },
    { "chance on ", false },
    { "^chance to trigger", false },

    -- these come first for what they open with; most are set bonuses
    { "^%+?" .. NUM .. " attack power, up to " .. NUM .. " increased damage from spells, and up to " .. NUM .. " increased healing",
        function(stats, power, damage, healing)
            Add(stats, "ATTACK_POWER", power)
            Add(stats, "SPELL_DAMAGE", damage)
            Add(stats, "HEALING", healing)
        end },
    { "^%+?" .. NUM .. " attack power and up to " .. NUM .. " increased healing from spells", function(stats, power, healing)
        Add(stats, "ATTACK_POWER", power)
        Add(stats, "HEALING", healing)
    end },
    { "^increases your (%a+) by " .. NUM .. "%.?$", function(stats, name, value)
        if not ATTRIBUTES[name] then
            return false
        end
        Add(stats, ATTRIBUTES[name], value)
    end },
    -- good only some of the time, or for a pet
    { " while ", UNREAD },
    { "^when ", UNREAD },
    { "^for the ", UNREAD },
    { "pet's ", UNREAD },

    { "block value by " .. NUM .. "%%", UNREAD },
    { "chance to block from ", UNREAD },
    { "block value.-by " .. NUM, "BLOCK_VALUE" },
    { "magical resistances of your spell targets by " .. NUM, "SPELL_PEN", true },
    { "spell penetration.-by " .. NUM, "SPELL_PEN" },
    { "spells pierce " .. NUM .. " magical resistance", "SPELL_PIERCE" }, -- "Your spells pierce 2 Magical Resistance."
    { "adds " .. NUM .. " %a* ?damage to your melee attacks", SwingDamage(true, false) },
    { "ranged attack speed", UNREAD }, -- a quiver's: not haste for everything else
    -- anything else about one spell or school: "...the damage of your Moonfire spell...",
    -- "...critical hit chance of your Holy spells..."
    { " of your ", UNREAD },

    -- for an ability or two: "...the critical strike chance of Lightning Bolt by 1%."
    { "critical %a+ chance of ", UNREAD },
    { "critical strike with (.-) by " .. NUM .. "%%", With("CRIT") },
    { "critical strike chance with (.-) by " .. NUM .. "%%", With("CRIT") },
    { "chance to hit with (.-) by " .. NUM .. "%%", With("HIT") },
    -- hit and crit are one stat each for melee, ranged and spells
    { "chance to get a critical strike.-" .. NUM .. "%%", "CRIT" },
    { "critical strike chance.-" .. NUM .. "%%", "CRIT" },
    { "critical hit chance.-" .. NUM .. "%%", "CRIT" },
    { "chance to hit.-" .. NUM .. "%%", "HIT" },
    { "hit chance.-" .. NUM .. "%%", "HIT" },
    -- the exact wording of the new stat is not settled, so match loosely
    { "dodged or parried.-" .. NUM .. "%%", "EXPERTISE", true },
    { "parried or dodged.-" .. NUM .. "%%", "EXPERTISE", true },
    { "expertise.-by " .. NUM, "EXPERTISE" },

    { "chance to dodge.-by " .. NUM .. "%%", "DODGE" },
    { "chance to parry.-by " .. NUM .. "%%", "PARRY" },
    { "chance to block.-by " .. NUM .. "%%", "BLOCK" },
    { "increased defense %+" .. NUM, "DEFENSE" },
    { "defense.-by " .. NUM, "DEFENSE" },
    { "^increased ([%a%- ]+) %+" .. NUM, Skill(WEAPON_SKILLS) }, -- "Increased Swords +3."
    { "weapon skill.-by " .. NUM, "WEAPON_SKILL" },

    { "healing done by up to " .. NUM .. " and damage done by up to " .. NUM, function(stats, healing, damage)
        Add(stats, "HEALING", healing)
        Add(stats, "SPELL_DAMAGE", damage)
    end },
    { "damage and healing done by magical spells and effects by up to " .. NUM, AddSpellPower },
    { "spell damage and healing by up to " .. NUM, AddSpellPower },
    { "healing done by spells and effects by up to " .. NUM, AddHealing },
    { "healing done by magical spells and effects by up to " .. NUM, AddHealing },
    { "healing done by up to " .. NUM, AddHealing },
    -- "...damage done by Shadow spells..." and "...damage done by magical spells..." (all schools)
    { "damage done by (%a+) spells and effects by up to " .. NUM, function(stats, school, value)
        if school == "magical" then
            Add(stats, "SPELL_DAMAGE", value)
        elseif SCHOOL_DAMAGE[school] then
            Add(stats, SCHOOL_DAMAGE[school], value)
        else
            return false
        end
    end },
    { "(%a+) spell damage by " .. NUM, function(stats, school, value)
        Add(stats, SCHOOL_DAMAGE[school] or "SPELL_DAMAGE", value)
    end },
    { "(%a+) spell power by " .. NUM, function(stats, school, value)
        if SCHOOL_DAMAGE[school] then
            Add(stats, SCHOOL_DAMAGE[school], value)
        else
            AddSpellPower(stats, value)
        end
    end },
    { "spell power by " .. NUM, AddSpellPower },
    { "healing power by " .. NUM, AddHealing },
    { "bonus healing by " .. NUM, AddHealing },
    { "spell damage by up to " .. NUM, "SPELL_DAMAGE" },
    { NUM .. " mana per 5 sec", "MP5" },
    { NUM .. " mana every 5 sec", "MP5" },
    { NUM .. " health per 5 sec", "HP5" },
    { NUM .. " health every 5 sec", "HP5" },

    { NUM .. " attack power in cat", "FERAL_AP" },
    { "attack power by " .. NUM .. " in cat", "FERAL_AP" },
    { NUM .. " ranged attack power", "RANGED_AP" },
    { "ranged attack power by " .. NUM, "RANGED_AP" },
    { "attack power by " .. NUM, "ATTACK_POWER" },

    { "attack and casting speed by " .. NUM .. "%%", "HASTE" },
    { "casting speed by " .. NUM .. "%%", "HASTE" },
    { "attack speed by " .. NUM .. "%%", "HASTE" },
    { "haste.-by " .. NUM .. "%%", "HASTE" },
}

-- Plain "+5 Strength" style pieces, keyed by the text after the number. A
-- key that starts with "% " is for a piece whose number is a percentage,
-- where that means another stat than the bare number does.
local NAMES = {
    ["strength"] = "STRENGTH", ["agility"] = "AGILITY", ["stamina"] = "STAMINA",
    ["intellect"] = "INTELLECT", ["spirit"] = "SPIRIT",
    -- a shield's "52 Block" is what it blocks; an enchantment's "+1% Block" is how often
    ["armor"] = "ARMOR", ["block"] = "BLOCK_VALUE", ["% block"] = "BLOCK", ["block value"] = "BLOCK_VALUE",
    ["block chance"] = "BLOCK",
    ["defense"] = "DEFENSE", ["dodge"] = "DODGE", ["dodge chance"] = "DODGE", ["parry"] = "PARRY",
    ["parry chance"] = "PARRY",
    ["attack power"] = "ATTACK_POWER", ["ranged attack power"] = "RANGED_AP",
    ["weapon damage"] = SwingDamage(true, true), -- "Equip: +2 Weapon Damage."
    ["hit"] = "HIT", ["hit chance"] = "HIT", ["chance to hit"] = "HIT",
    ["crit"] = "CRIT", ["crit chance"] = "CRIT", ["critical strike"] = "CRIT", ["critical strike chance"] = "CRIT",
    ["hit rating"] = Rating("HIT"), ["critical strike rating"] = Rating("CRIT"), ["crit rating"] = Rating("CRIT"),
    ["haste rating"] = Rating("HASTE"),
    ["expertise"] = "EXPERTISE", ["weapon skill"] = "WEAPON_SKILL", ["haste"] = "HASTE",
    ["spell power"] = AddSpellPower, ["spell damage"] = "SPELL_DAMAGE", ["spell damage and healing"] = AddSpellPower,
    ["damage and healing spells"] = AddSpellPower,
    ["healing"] = AddHealing, ["healing power"] = AddHealing, ["bonus healing"] = AddHealing,
    ["healing spells"] = AddHealing,
    ["mana per 5 sec"] = "MP5", ["mana per 5 seconds"] = "MP5", ["mana every 5 sec"] = "MP5", ["mp5"] = "MP5",
    ["mana regen"] = "MP5",
    ["health per 5 sec"] = "HP5", ["health every 5 sec"] = "HP5",
    ["spell penetration"] = "SPELL_PEN",
    ["all resistances"] = AllResistances,
}
for school, key in pairs(SCHOOL_DAMAGE) do
    NAMES[school .. " damage"] = key
    NAMES[school .. " spell damage"] = key
    NAMES[school .. " spell power"] = key
    if school ~= "holy" then
        NAMES[school .. " resistance"] = school:upper() .. "_RES"
    end
end

-- Lines that describe something other than a passive bonus.
local SKIP_PREFIX = { "use:", "chance on hit:", "set:", "requires", "classes:", "races:", "durability", "item level",
    "sell price", "unique", "binds", "soulbound", "\"" }

-- The fixed wording around the stats. Patterns, except also and plus.
local WORDS = {
    equip = "^equip: (.+)$", -- the passive bonus on an "Equip:" line
    classes = "^classes: (.+)$",
    set = "^%(%d+%) set", -- a set bonus
    setBonus = { "set" }, -- what comes before the colon of one, with or without a "(2)" before it
    unique = { "unique" }, -- what "Unique" and "Unique-Equipped: Seal of Battle (1)" start with
    range = { "^" .. NUM .. " %- " .. NUM .. " %a* ?damage" }, -- "12 - 23 Damage", or a wand's "12 - 23 Shadow Damage"
    flat = { "^" .. NUM .. " %a* ?damage$" }, -- a weapon whose damage does not vary: "11 Damage" (a stat has a "+")
    dps = "%(?" .. NUM .. " damage per second",
    speed = "^speed " .. NUM,
    negative = { "^reduces", "^decreases", "^lowers" }, -- a line that takes its stat away
    also = " and your ", -- between two bonuses in one sentence
    plus = " and ", -- between two "+5 strength" pieces
    -- name: a function that tidies the text after a piece's number before it is looked up
    -- looseNumbers: true where "2,60" and "2.60", "1.234" and "1,234" may all be met
    -- tidy: a function that rewrites a line first, where a language spaces it or groups its digits otherwise
}

------------------------------------------------------------------------
-- Other languages
--
-- A language brings rules of its own in place of all of the above, built
-- from the same parts. Its tables have the same shape as the English ones.
------------------------------------------------------------------------

local grammar = ns.locale and ns.locale.grammar
if grammar then
    local own = grammar({
        NUM = NUM, UNREAD = UNREAD, SCHOOL_DAMAGE = SCHOOL_DAMAGE, Add = Add, AddSpellPower = AddSpellPower,
        AddHealing = AddHealing, Rating = Rating, Skill = Skill, AllResistances = AllResistances,
        SwingDamage = SwingDamage,
    })
    RULES, NAMES, SKIP_PREFIX, WORDS = own.rules, own.names, own.skip, own.words
end

local function Literal(text)
    return (text:gsub("%p", "%%%0"))
end
local ALSO, PLUS = "(.-)" .. Literal(WORDS.also), Literal(WORDS.plus)

local function Trim(text)
    return (text:gsub("^%s+", ""):gsub("%s+$", ""))
end

-- Strips colour codes and inline textures, lower-cases, drops thousands
-- separators.
local function Clean(text)
    text = text:gsub("|c%x%x%x%x%x%x%x%x", ""):gsub("|r", ""):gsub("|T.-|t", ""):gsub("|A.-|a", "")
    if WORDS.tidy then
        text = WORDS.tidy(text) -- a language's own spaces and digit groups ("Bloquer : 16", "2 822")
    end
    if WORDS.looseNumbers then
        -- either mark can group thousands or start the decimals: three
        -- digits after it are thousands, fewer are decimals
        text = (text .. " "):gsub("(%d)[.,](%d%d%d)(%D)", "%1%2%3"):gsub("(%d),(%d)", "%1.%2")
    else
        text = text:gsub("(%d),(%d%d%d)", "%1%2")
    end
    return Trim(ns.Lower(text))
end

local function MatchAny(text, patterns)
    for i = 1, #patterns do
        local a, b = text:match(patterns[i])
        if a then
            return a, b
        end
    end
    return nil
end

local function StartsWith(text, prefix)
    return text:sub(1, #prefix) == prefix
end

-- Returns false when a function target turns the line down.
local function ApplyRule(stats, target, ...)
    if type(target) == "function" then
        return target(stats, ...) ~= false
    elseif target then
        Add(stats, target, (...))
    end
    return true
end

-- One "<number> <name>" piece: "+5 strength", "45 armor", "-4 spirit".
local function ParsePiece(stats, piece)
    local sign, value, percent, name = Trim(piece):match("^([+-]?)" .. NUM .. "(%%?) (.+)$")
    if not name then
        return false
    end
    name = Trim(name)
    if WORDS.name then
        name = WORDS.name(name)
    end
    local target = percent == "%" and NAMES["% " .. name] or NAMES[name]
    if not target then
        return false
    end
    ApplyRule(stats, target, tonumber(value) * (sign == "-" and -1 or 1))
    return true
end

-- A whole line of pieces. The line is tried as one piece first, because
-- some names have an "and" of their own ("+12 damage and healing spells");
-- failing that, "+6 intellect and 5 spell power" is two pieces.
local function ParsePieces(stats, text)
    text = text:gsub("%.$", "")
    if ParsePiece(stats, text) then
        return true
    end
    local matched = false
    for piece in text:gsub(PLUS, ","):gmatch("[^,]+") do
        matched = ParsePiece(stats, piece) or matched
    end
    return matched
end

-- One sentence against the rules. Returns true when it was understood.
local function ParseClause(stats, text, negative)
    for i = 1, #RULES do
        local rule = RULES[i]
        local a, b, c = text:match(rule[1])
        if a then
            local target = rule[2]
            if target == UNREAD then
                return false
            end
            if target == false then
                stats.unscored = true -- a proc, or good for some of the time only
            end
            if negative and not rule[3] and type(target) == "string" then
                a = -tonumber(a)
            end
            return ApplyRule(stats, target, a, b, c)
        end
    end
    return ParsePieces(stats, text)
end

-- Returns true when the line was understood.
local function ParseLine(info, text)
    local low, high = MatchAny(text, WORDS.range)
    if not low and not info.minDamage then
        low = MatchAny(text, WORDS.flat)
        high = low
    end
    if low then
        info.minDamage, info.maxDamage = tonumber(low), tonumber(high)
        return true
    end
    local dps = text:match(WORDS.dps)
    if dps then
        info.dps = tonumber(dps)
        return true
    end
    local speed = text:match(WORDS.speed)
    if speed then
        info.speed = tonumber(speed)
        return true
    end

    -- "...critical strike by 1% and your chance to hit by 1%." is two bonuses
    local negative = MatchAny(text, WORDS.negative)
    local understood = false
    for clause in (text .. WORDS.also):gmatch(ALSO) do
        understood = ParseClause(info.stats, clause, negative) or understood
    end
    return understood
end

------------------------------------------------------------------------
-- Reading tooltips
------------------------------------------------------------------------

local function IsRed(r, g, b)
    return r and g and b and r > 0.9 and g < 0.2 and b < 0.2 or false
end

local function ColorIsRed(color)
    if type(color) ~= "table" then
        return false
    end
    return IsRed(ns.Plain(color.r), ns.Plain(color.g), ns.Plain(color.b))
end

local function PlainText(text)
    text = ns.Plain(text)
    if type(text) == "string" and text ~= "" then
        return text
    end
    return nil
end

local scanner

-- Fallback for clients without C_TooltipInfo: a hidden tooltip.
local function ScanLines(itemString)
    if not scanner then
        scanner = CreateFrame("GameTooltip", "PoiseScanTooltip", nil, "GameTooltipTemplate")
    end
    scanner:SetOwner(WorldFrame, "ANCHOR_NONE")
    scanner:ClearLines()
    scanner:SetHyperlink(itemString)
    local lines = {}
    for i = 1, scanner:NumLines() do
        local left, right = _G["PoiseScanTooltipTextLeft" .. i], _G["PoiseScanTooltipTextRight" .. i]
        local leftText = left and PlainText(left:GetText())
        local leftRed = leftText and IsRed(left:GetTextColor()) or false
        local rightRed = right and right:IsShown() and IsRed(right:GetTextColor()) or false
        lines[#lines + 1] = {
            left = leftText,
            right = right and right:IsShown() and PlainText(right:GetText()) or nil,
            red = leftRed or rightRed,
            redRight = rightRed and not leftRed,
            colored = true,
        }
    end
    return #lines > 0 and lines or nil
end

local function ReadLines(itemString)
    if C_TooltipInfo and C_TooltipInfo.GetHyperlink then
        local data = C_TooltipInfo.GetHyperlink(itemString)
        local source = data and ns.Plain(data.lines)
        if type(source) ~= "table" then
            return nil
        end
        local lines = {}
        for i = 1, #source do
            local line = source[i]
            local leftRed = ColorIsRed(line.leftColor)
            local rightRed = PlainText(line.rightText) and ColorIsRed(line.rightColor) or false
            lines[#lines + 1] = {
                left = PlainText(line.leftText),
                right = PlainText(line.rightText),
                red = leftRed or rightRed,
                redRight = rightRed and not leftRed,
                colored = type(line.leftColor) == "table",
            }
        end
        return #lines > 0 and lines or nil
    end
    return ScanLines(itemString)
end

-- An item's tooltip as a list of { left, right, red, redRight, colored },
-- or nil while it is loading. For reading what is not gear: a recipe.
function Stats.Lines(itemString)
    return ReadLines(itemString)
end

------------------------------------------------------------------------
-- Items
------------------------------------------------------------------------

local GetItemInfo = C_Item and C_Item.GetItemInfo or _G.GetItemInfo
local GetItemInfoInstant = C_Item and C_Item.GetItemInfoInstant or _G.GetItemInfoInstant

local RANGED_LOC = { INVTYPE_RANGED = true, INVTYPE_RANGEDRIGHT = true, INVTYPE_THROWN = true }

local cache, cacheSize = {}, 0
local SET_RETRY, SET_TRIES = 1, 5 -- for set bonuses the client shows without their text at first
local setTries = {} -- [item string] = times read again

function Stats:Wipe()
    cache, cacheSize = {}, 0
end

-- The item string out of a link, with the enchant blanked so that an
-- enchanted equipped item is compared on equal terms with a fresh drop.
function Stats.ItemString(link)
    link = ns.Plain(link)
    if type(link) ~= "string" then
        return nil
    end
    local itemString = link:match("|H(item:[^|]+)|h") or link:match("^(item:[%-%d:]+)")
    if not itemString then
        return nil
    end
    local id, rest = itemString:match("^item:(%d+):[^:]*(.*)$")
    if id then
        itemString = "item:" .. id .. ":" .. rest
    end
    return itemString
end

-- The names the player's class may go by on a "Classes:" line: some
-- languages have a male and a female form, and the line uses one of them
-- whoever is reading it.
local function ClassNames()
    local names = {}
    local function Take(name)
        name = ns.Plain(name)
        if type(name) == "string" and name ~= "" then
            names[#names + 1] = ns.Lower(name)
        end
    end
    Take((UnitClass("player")))
    local male, female = _G.LOCALIZED_CLASS_NAMES_MALE, _G.LOCALIZED_CLASS_NAMES_FEMALE
    Take(type(male) == "table" and ns.class and male[ns.class])
    Take(type(female) == "table" and ns.class and female[ns.class])
    return names
end

local function NamesAny(text, names)
    for i = 1, #names do
        if text:find(names[i], 1, true) then
            return true
        end
    end
    return false
end

-- "Requires Level 40", as the client words it. Red, it is the one thing in
-- the way that the player grows out of: see Upgrades:UsableFrom.
local LEVEL_LINE
do
    local format = type(_G.ITEM_MIN_LEVEL) == "string" and _G.ITEM_MIN_LEVEL or "Requires Level %d"
    local head, tail = format:match("^(.-)%%d(.*)$")
    if head then
        LEVEL_LINE = "^%s*" .. Literal(head) .. "(%d+)" .. Literal(tail) .. "%s*$"
    end
end

-- "Unique", "Unique-Equipped", "Unique (2)" or "Unique-Equipped: Seal of
-- Battle (1)": how many can be worn at once, of the item itself or of every
-- item that names the same group. The wording differs between languages only
-- in how the line starts. Returns the group (nil for the item itself) and
-- the number, or nothing when the line is not one of these.
local function ReadUnique(text)
    for _, start in ipairs(WORDS.unique or {}) do
        if StartsWith(text, start) then
            local group, count = text:match(":%s*(.-)%s*%((%d+)%)$")
            count = tonumber(count or text:match("%((%d+)%)$")) or 1
            return group, math.max(count, 1)
        end
    end
    return nil, nil
end

-- Moves what a line added outside the plain stats to where it is kept.
local function Settle(info)
    local stats = info.stats
    if stats.impliedDamage and not stats.SPELL_DAMAGE then
        stats.SPELL_DAMAGE = stats.impliedDamage
    end
    stats.impliedDamage = nil
    info.skills, stats.skills = stats.skills, nil
    info.meleeDamage, stats.meleeDamage = stats.meleeDamage, nil
    info.rangedDamage, stats.rangedDamage = stats.rangedDamage, nil
    info.unscored, stats.unscored = info.unscored or stats.unscored, nil
end

------------------------------------------------------------------------
-- Set bonuses
--
-- "(3) Set: +5 Stamina." is a bonus that takes three pieces and is not
-- active; once it is, the line is "Set: +5 Stamina." and the number is
-- gone. It is then looked up in SetData.lua, by the set's ID and the
-- bonus's place in the list, or else taken from where the same set was
-- last seen with its numbers (db.sets). Each bonus is read like a little
-- item of its own, so that Scales can score it; one that is a proc or
-- changes a single spell has nothing to score and is only ever named.
------------------------------------------------------------------------

-- The client's own wording of both lines, as patterns: in some languages
-- they differ in more than the number ("(2) Bonif.: ..." but "Conjunto:
-- ..."), and the number is not always in front ("Комплект (2 предмета):").
local function FromFormat(format)
    if type(format) ~= "string" or not format:find("%%%d?%$?s") then
        return nil
    end
    -- |4one:few:many; is where the client puts the right form of a noun
    format = ns.Lower(format):gsub("\194\160", " "):gsub("\226\128\175", " "):gsub("%%%d%$", "%%")
        :gsub("|4.-;", "\1"):gsub("%%d", "\2"):gsub("%%s", "\3")
    format = Literal(format):gsub(" ", "%%s*"):gsub("\1", ".-"):gsub("\2", "(%%d+)"):gsub("\3", "(.*)")
    return "^" .. format .. "$"
end
local INACTIVE, ACTIVE = FromFormat(_G.ITEM_SET_BONUS_GRAY), FromFormat(_G.ITEM_SET_BONUS)

-- The number (false when it is not shown) and the text of a set bonus
-- line; nothing when the line is not one.
local function SetBonus(text)
    if INACTIVE then
        local count, bonus = text:match(INACTIVE)
        if bonus then
            return tonumber(count) or false, bonus
        end
    end
    if ACTIVE and text:match(ACTIVE) then
        return false, (text:match(ACTIVE))
    end
    -- without those, or worded as on Wowhead
    local count, rest = text:match("^%((%d+)%)%s*(.*)$")
    rest = rest or text
    for _, word in ipairs(WORDS.setBonus or {}) do
        if StartsWith(rest, word) then
            local bonus = rest:sub(#word + 1):match("^%s*:%s*(.*)$")
            if bonus then
                return tonumber(count) or false, bonus
            end
            count, bonus = rest:sub(#word + 1):match("^%s*%((%d+)[^)]*%)%s*:%s*(.*)$")
            if bonus then
                return tonumber(count), bonus
            end
        end
    end
    return nil
end

-- "Vestments of the Devout (1/8)", as it is shown.
local function SetName(line)
    local text = line and line:gsub("|c%x%x%x%x%x%x%x%x", ""):gsub("|r", "")
    return text and text:match("^%s*(.-)%s*%(%d+/%d+%)%s*$")
end

-- Fills in the numbers the tooltip left out. worn: how many pieces it says
-- are worn, for when nothing else is known: an active bonus takes no more.
local function CountPieces(key, bonuses, worn)
    local known = ns.setPieces and ns.setPieces[key]
    if known and #known ~= #bonuses then
        known = nil -- the set has changed since: its places no longer match
    end
    local seen = ns.db and ns.db.sets
    local last = type(seen) == "table" and seen[key]
    last = type(last) == "table" and #last == #bonuses and last or nil
    local all = true
    for i, bonus in ipairs(bonuses) do
        all = all and bonus.need and true or false
        bonus.need = bonus.need or (last and last[i]) or (known and math.abs(known[i])) or math.max(worn or 1, 1)
        if known and known[i] < 0 then
            bonus.counts = false -- a proc, or good for one ability only, however this language words it
        end
    end
    if all and type(seen) == "table" and #bonuses > 0 then
        local list = {}
        for i, bonus in ipairs(bonuses) do
            list[i] = bonus.need
        end
        seen[key] = list
    end
end

-- What the lines of an effect that has to be used, or that goes off at
-- times, start with, as the client words it.
local EFFECTS = {}
for _, text in ipairs({ _G.ITEM_SPELL_TRIGGER_ONUSE or "Use:", _G.ITEM_SPELL_TRIGGER_ONPROC or "Chance on hit:" }) do
    EFFECTS[#EFFECTS + 1] = type(text) == "string" and text ~= "" and ns.Lower(text) or nil
end

-- info.unscored: it does something beyond what its score says (a proc, an
-- effect to use, a bonus against some enemies only). info.unread: lines
-- that were not understood.
local function Build(itemString, equipLoc, setID)
    local lines = ReadLines(itemString)
    if not lines then
        return nil
    end

    local info = { itemString = itemString, equipLoc = equipLoc, stats = {}, unread = {}, lines = lines }
    local classNames = ClassNames()
    local bonuses, setName, setWorn

    for i = 2, #lines do -- line 1 is the name
        local line = lines[i]
        if line.red then
            local level = LEVEL_LINE and line.left and tonumber(line.left:match(LEVEL_LINE))
            if level and not line.redRight then
                info.needLevel = level -- too low a level, and nothing else
            elseif line.redRight then
                info.kindRed = true -- "Chest   Mail": a kind of armor or weapon not learned
            else
                info.unusable = true
            end
        end
        if line.colored then
            info.colored = true
        end
        local text = line.left and Clean(line.left)
        if text and text ~= "" then
            local classes = text:match(WORDS.classes)
            if classes and #classNames > 0 and not NamesAny(classes, classNames) then
                info.unusable = true
            end

            local group, count = ReadUnique(text)
            if count then
                -- see Upgrades.lua; the item itself goes by its ID
                info.unique = info.unique or {}
                info.unique[group or tonumber(itemString:match("^item:(%d+)")) or itemString] = count
            end

            local need, bonusText = SetBonus(text)
            if bonusText then
                bonuses = bonuses or {}
                local bonus = { need = need, stats = {}, unread = {}, text = bonusText }
                if bonusText == "" then
                    info.setLoading = true -- the client has yet to load what it does
                else
                    ParseLine(bonus, bonusText)
                end
                Settle(bonus)
                bonus.counts = next(bonus.stats) ~= nil or bonus.skills ~= nil or bonus.meleeDamage ~= nil
                    or bonus.rangedDamage ~= nil
                bonuses[#bonuses + 1] = bonus
            elseif SetName(line.left) then
                setName, setWorn = SetName(line.left), tonumber(line.left:match("%((%d+)/%d+%)"))
            end

            for _, start in ipairs(EFFECTS) do
                info.unscored = info.unscored or StartsWith(text, start) or nil
            end

            local equip = text:match(WORDS.equip)
            local skip = bonusText or text:match(WORDS.set)
            for _, prefix in ipairs(SKIP_PREFIX) do
                skip = skip or StartsWith(text, prefix)
            end
            if not skip and not ParseLine(info, equip or text) and equip then
                info.unread[#info.unread + 1] = line.left
            end
        end
        -- weapon speed sits on the right of the damage line
        local right = line.right and Clean(line.right)
        local speed = right and right:match(WORDS.speed)
        if speed then
            info.speed = tonumber(speed)
        end
    end

    if not info.dps and info.minDamage and info.speed and info.speed > 0 then
        info.dps = (info.minDamage + info.maxDamage) / 2 / info.speed
    end
    -- The average hit: what attacks that strike for weapon damage are built
    -- on, and the reason a slow weapon can beat a faster one of higher DPS.
    if info.minDamage then
        info.hit = (info.minDamage + info.maxDamage) / 2
    elseif info.dps and info.speed then
        info.hit = info.dps * info.speed
    end
    Settle(info)
    info.ranged = RANGED_LOC[equipLoc] or false
    if bonuses and (setID or setName) then
        -- sets of different items can share a name, so the ID where there is one
        info.set = { key = setID or setName, name = setName or "?", bonuses = bonuses }
        CountPieces(info.set.key, bonuses, setWorn)
    end
    return info
end

-- Returns the parsed item, false if it is not gear, or nil if the client has
-- not loaded it yet (ask again shortly).
function Stats:Get(link)
    local itemString = self.ItemString(link)
    if not itemString then
        return false
    end
    local info = cache[itemString]
    if info ~= nil then
        return info
    end

    local id, _, _, equipLoc, _, classID, subclassID = GetItemInfoInstant(itemString)
    if not id then
        return false
    end
    if not equipLoc or equipLoc == "" or equipLoc == "INVTYPE_NON_EQUIP_IGNORE" then
        info = false
    else
        local name, _, _, _, minLevel, _, _, _, _, _, _, _, _, _, _, setID = GetItemInfo(itemString)
        if not name then
            if C_Item and C_Item.RequestLoadItemDataByID then
                C_Item.RequestLoadItemDataByID(id)
            end
            return nil
        end
        setID = tonumber(ns.Plain(setID))
        info = Build(itemString, equipLoc, setID and setID > 0 and setID or nil)
        if not info then
            return nil
        end
        info.name = name
        info.id = tonumber(ns.Plain(id))
        info.minLevel = math.max(tonumber(ns.Plain(minLevel)) or 0, info.needLevel or 0)
        info.classID, info.subclassID = classID, subclassID
    end

    if cacheSize > 800 then
        self:Wipe()
    end
    cache[itemString] = info
    cacheSize = cacheSize + 1
    if info and info.setLoading and (setTries[itemString] or 0) < SET_TRIES then
        setTries[itemString] = (setTries[itemString] or 0) + 1
        ns.After(SET_RETRY, function()
            if cache[itemString] == info then
                cache[itemString] = nil
                local again = self:Get(itemString)
                if again and not again.setLoading then
                    ns:Changed() -- verdicts were made without it
                end
            end
        end)
    end
    return info
end

------------------------------------------------------------------------
-- /pf debug [item link]
------------------------------------------------------------------------

function Stats:Debug(link)
    if not link or link == "" then
        link = GetInventoryItemLink("player", 16)
        if not link then
            ns.Print(L["usage: /pf debug [shift-click an item]"])
            return
        end
    end
    local itemString = self.ItemString(link)
    if itemString then
        cache[itemString] = nil
    end
    local info = self:Get(link)
    if not info then
        ns.Print(info == false and L["that is not a piece of gear."] or L["that item is still loading - try again."])
        return
    end

    ns.Print(link, "-", info.equipLoc,
        ns.Upgrades:Usable(info) and L["usable"] or ("|cffff4040" .. L["cannot be used"] .. "|r"))
    for _, group in ipairs(self.groups) do
        for _, key in ipairs(group) do
            if info.stats[key] then
                ns.Print(("  %s: %s"):format(self.labels[key], ns.Format(info.stats[key])))
            end
        end
    end
    if info.dps then
        ns.Print(("  " .. L["weapon DPS: %s, average hit: %s"]):format(ns.Format(info.dps), info.hit and ns.Format(info.hit) or "?"))
    end
    if info.meleeDamage or info.rangedDamage then
        -- what each point comes to with the weapons worn and the scale in use
        local melee, ranged = ns.Scales:SwingDamageWorth(info)
        ns.Print(("  " .. L["flat weapon damage: melee %s (x %s), ranged %s (x %s)"]):format(ns.Format(info.meleeDamage or 0),
            ns.Format(melee), ns.Format(info.rangedDamage or 0), ns.Format(ranged)))
    end
    for kind, value in pairs(info.skills or {}) do
        ns.Print(("  " .. L["weapon skill (weapon type %d): %s"]):format(kind, ns.Format(value)))
    end
    if info.set then
        for _, bonus in ipairs(info.set.bonuses) do
            ns.Print(("  (%d) %s: %s"):format(bonus.need, info.set.name, bonus.counts and "+" .. ns.Format(ns.Scales:Score(bonus))
                or "|cffffa040" .. L["not counted"] .. "|r"), bonus.text)
        end
    end
    for _, text in ipairs(info.unread) do
        ns.Print("  |cffffa040" .. L["not understood:"] .. "|r", text)
    end
    local scale = ns.Scales:Active()
    ns.Print(("  " .. L["%s score: %s"]):format(scale.name, ns.Format(ns.Scales:Score(info))))
    if C_Item and C_Item.GetItemStats then
        local raw = C_Item.GetItemStats(link)
        if type(raw) == "table" then
            for key, value in pairs(raw) do
                ns.Print("  api:", tostring(key), tostring(ns.Plain(value)))
            end
        end
    end
end

------------------------------------------------------------------------
-- /pf dump
--
-- Saves what was read from everything worn and carried - the raw tooltip
-- lines next to the stats made of them - into the saved variables, so a
-- misread item can be looked at outside the game after a /reload. The
-- talents taken go in as the client names them, for the weights that hang
-- on one (see Scales.lua).
------------------------------------------------------------------------

function Stats:Dump()
    local items, seen = {}, {}
    local function Record(link, where, worn)
        local itemString = self.ItemString(link)
        if not itemString or seen[itemString] or #items >= 80 then
            return
        end
        seen[itemString] = true
        local info = self:Get(link)
        if not info then
            return
        end
        local verdict = ns.Upgrades:Check(link)
        local lines = {}
        for i, line in ipairs(info.lines) do
            lines[i] = (line.red and "(red) " or "") .. tostring(line.left) .. (line.right and ("  ||  " .. line.right) or "")
        end
        items[#items + 1] = {
            where = where, item = itemString, name = info.name, equipLoc = info.equipLoc, lines = lines,
            stats = info.stats, skills = info.skills, dps = info.dps, hit = info.hit, unread = info.unread,
            meleeDamage = info.meleeDamage, rangedDamage = info.rangedDamage,
            unusable = not ns.Upgrades:Usable(info), score = verdict and verdict.score or nil,
            upgrade = not worn and verdict and verdict.upgrade or false,
        }
    end

    for slot = 1, 18 do
        local link = ns.Plain(GetInventoryItemLink("player", slot))
        if link then
            Record(link, "slot " .. slot, true)
        end
    end
    for bag = 0, NUM_BAG_SLOTS or 4 do
        for slot = 1, C_Container.GetContainerNumSlots(bag) or 0 do
            local item = C_Container.GetContainerItemInfo(bag, slot)
            local link = item and ns.Plain(item.hyperlink)
            if link then
                Record(link, "bag " .. bag)
            end
        end
    end

    ns.db.dump = {
        class = ns.class, level = ns.Plain(UnitLevel("player")), scale = ns.Scales:Active().key, items = items,
        locale = ns.locale and ns.locale.code or "enUS", talents = ns.Scales:TalentRanks(),
    }
    ns.Print(ns.Count(#items, "saved %d item - /reload to write them to disk.", "saved %d items - /reload to write them to disk."))
end

-- 12 -> "12", 12.345 -> "12.3", 0.02 -> "0.02", 0.5 -> "0.5"
function ns.Format(value)
    if math.abs(value) < 0.005 then
        return "0"
    elseif math.abs(value) < 0.95 then
        -- small scores (plain armor at low level) would all round to 0
        return (("%.2f"):format(value):gsub("0$", ""))
    end
    if math.abs(value - math.floor(value + 0.5)) < 0.05 then
        return ("%d"):format(math.floor(value + 0.5))
    end
    return ("%.1f"):format(value)
end
