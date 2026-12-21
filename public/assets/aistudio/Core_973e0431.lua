local ADDON, ns = ...
_G.Poise = ns

ns.name = ADDON
ns.version = (C_AddOns and C_AddOns.GetAddOnMetadata and C_AddOns.GetAddOnMetadata(ADDON, "Version")) or "1.0.0"

-- Bumped whenever anything that feeds an item's verdict changes (gear,
-- weights, scale, level). Cached verdicts from an older generation are stale.
ns.generation = 1

-- Bumped whenever the bags change. A weapon's verdict can depend on what
-- it could be paired with from the bags, so this makes verdicts stale too.
ns.bagGeneration = 1

------------------------------------------------------------------------
-- Secret values
--
-- The Forever client can hand addons "secret" values. Item data is not
-- normally secret, but anything read from the client goes through Plain
-- before it is compared or parsed, so a secret is skipped, not an error.
------------------------------------------------------------------------

local issecretvalue = _G.issecretvalue

function ns.Plain(value)
    if issecretvalue and issecretvalue(value) then
        return nil
    end
    return value
end

------------------------------------------------------------------------
-- Output
------------------------------------------------------------------------

-- Loaded before Locale.lua, so the translations are looked up when a line is
-- printed, not here.
local PREFIX = "|cff33ff99Poise|r: "

function ns.Print(...)
    local parts = {}
    for i = 1, select("#", ...) do
        parts[i] = tostring((select(i, ...)))
    end
    DEFAULT_CHAT_FRAME:AddMessage(PREFIX .. table.concat(parts, " "))
end

------------------------------------------------------------------------
-- Errors
--
-- The client hides Lua errors unless told otherwise, so a failure in here
-- would just look like the addon doing nothing. Everything the client
-- calls into goes through Call or Safe: the first error is printed, and
-- this session's errors are kept in the saved variables for /pf status.
------------------------------------------------------------------------

ns.errors = {}

function ns.Report(err)
    local errors = ns.errors
    if #errors < 20 then
        errors[#errors + 1] = tostring(err)
    end
    if #errors == 1 then
        ns.Print(ns.L["|cffff4040error|r %s - please report it (/pf status)."]:format(tostring(err)))
    end
end

local function Guard(ok, ...)
    if ok then
        return ...
    end
    ns.Report((...))
    return nil
end

function ns.Call(fn, ...)
    return Guard(pcall(fn, ...))
end

function ns.Safe(fn)
    return function(...)
        return Guard(pcall(fn, ...))
    end
end

function ns.After(delay, fn)
    C_Timer.After(delay, ns.Safe(fn))
end

------------------------------------------------------------------------
-- Events and internal messages
------------------------------------------------------------------------

local eventFrame = CreateFrame("Frame")
local eventHandlers = {}
local messageHandlers = {}

local function Dispatch(list, ...)
    for i = 1, #list do
        ns.Call(list[i], ...)
    end
end

eventFrame:SetScript("OnEvent", function(_, event, ...)
    local list = eventHandlers[event]
    if list then
        Dispatch(list, ...)
    end
end)

-- Event names differ between clients; an unknown one is skipped, not fatal.
local function EventExists(event)
    if C_EventUtils and C_EventUtils.IsEventValid then
        return C_EventUtils.IsEventValid(event)
    end
    return true
end

function ns:RegisterEvent(event, fn)
    if not EventExists(event) then
        return false
    end
    local list = eventHandlers[event]
    if not list then
        list = {}
        eventHandlers[event] = list
        if not pcall(eventFrame.RegisterEvent, eventFrame, event) then
            return false
        end
    end
    list[#list + 1] = fn
    return true
end

function ns:On(message, fn)
    local list = messageHandlers[message]
    if not list then
        list = {}
        messageHandlers[message] = list
    end
    list[#list + 1] = fn
end

function ns:Fire(message, ...)
    local list = messageHandlers[message]
    if list then
        Dispatch(list, ...)
    end
end

------------------------------------------------------------------------
-- Refresh
--
-- Changed() marks every cached verdict stale and schedules one REFRESH for
-- the modules that draw them. Bursts of events collapse into one refresh.
------------------------------------------------------------------------

local refreshPending = false

function ns:Changed()
    self.generation = self.generation + 1
    if refreshPending or not self.ready then
        return
    end
    refreshPending = true
    ns.After(0.1, function()
        refreshPending = false
        ns:Fire("REFRESH")
    end)
end

------------------------------------------------------------------------
-- Saved variables
------------------------------------------------------------------------

ns.defaults = {
    bagArrows = true, -- green arrow on upgrades in bags, quest rewards, trainer recipes and the dungeon journal; coin on the best-selling reward
    tooltip = true, -- score line on item tooltips
    scoreAll = false, -- ...on every item, with how much worse a downgrade is, and not just on upgrades and what is worn
    blankLine = false, -- ...with an empty line above it
    announce = true, -- chat line when an upgrade lands in a bag
    bisAlert = true, -- call out a pre-BiS or BiS item the character lacks when it drops (Bis.lua)
    bisScreen = true, -- ...in the middle of the screen, as well as in chat
    bisSound = true, -- ...with the raid warning sound
    bisTooltip = true, -- pre-BiS / BiS line on item tooltips
    bankTooltip = true, -- how many of an item are in the bank, on its tooltip (as the bank was last seen)
    bankIcon = true, -- a bank icon on bag slots whose item is also in the bank (as the bank was last seen)
}

local function ApplyDefaults(dst, src)
    for k, v in pairs(src) do
        if dst[k] == nil then
            dst[k] = v
        end
    end
    return dst
end

------------------------------------------------------------------------
-- Settings from before the rename
--
-- The addon had another name until late 2026. The client keeps an addon's
-- settings in a file named after its folder, so under the new name there
-- are none to begin with. The old folder is still shipped, holding nothing
-- but the name of those settings and loaded only on demand: loading it has
-- the client read the old file, and what it holds is copied. That happens
-- once, when there are no settings under the new name yet, and again when
-- asked for with /pf import. The old file itself is never written to.
------------------------------------------------------------------------

local OLD_ADDON, OLD_SETTINGS = "PawnForever", "PawnForeverDB"
ns.RENAME_NOTICE_DELAY = 6 -- seconds after login
local NOTICE_COLOR = "|cffffb000" -- amber: not the white of every other line the addon prints

local function Copy(value)
    if type(value) ~= "table" then
        return value
    end
    local copy = {}
    for k, v in pairs(value) do
        copy[k] = Copy(v)
    end
    return copy
end

local function OldSettings()
    if type(_G[OLD_SETTINGS]) ~= "table" then
        local load = (C_AddOns and C_AddOns.LoadAddOn) or _G.LoadAddOn
        if type(load) == "function" then
            pcall(load, OLD_ADDON)
        end
    end
    local old = _G[OLD_SETTINGS]
    return type(old) == "table" and next(old) ~= nil and old or nil
end

-- Returns true when the old settings were copied in. force: also when
-- there are settings under the new name, which are then replaced.
function ns:ImportOld(force)
    if not force and type(PoiseDB) == "table" and next(PoiseDB) ~= nil then
        return false
    end
    local old = OldSettings()
    if not old then
        return false
    end
    PoiseDB = Copy(old)
    return true
end

function ns:InitDB()
    self.importedOld = self:ImportOld()
    if type(PoiseDB) ~= "table" then
        PoiseDB = {}
    end
    local db = PoiseDB
    db.options = ApplyDefaults(type(db.options) == "table" and db.options or {}, self.defaults)
    -- weights[class][scale key][stat] = number; only values the player has
    -- changed are stored, so updated defaults still reach untouched stats.
    db.weights = type(db.weights) == "table" and db.weights or {}
    db.chars = type(db.chars) == "table" and db.chars or {}
    -- sets[set ID or name] = { pieces each bonus needs }, as last seen on a tooltip (Stats.lua)
    db.sets = type(db.sets) == "table" and db.sets or {}

    -- Forever characters have surnames that UnitName leaves out, so two
    -- characters can share "Screen - Realm"; the GUID tells them apart.
    local name = (tostring(ns.Plain(UnitName("player")) or "Unknown")) .. " - " .. (tostring(ns.Plain(GetRealmName()) or "Realm"))
    local guid = UnitGUID and ns.Plain(UnitGUID("player"))
    local key = type(guid) == "string" and guid or name
    local known = type(db.chars[key]) == "table"
    db.chars[key] = known and db.chars[key] or {}
    local char = db.chars[key]
    char.name, char.class = name, self.class
    if char.scale == nil then
        char.scale = "auto" -- follow the talent spec
    end
    -- char.defaults: the revision of the default weights (Defaults.lua) this
    -- character last played with. New defaults never touch db.weights, so
    -- the player's own values carry over; this is only for telling them so.
    local revision = self.defaultsRevision or 1
    self.defaultsWere = known and (tonumber(char.defaults) or 1) or revision
    char.defaults = revision
    -- char.second, char.third: the keys of the other scales to track, if any
    char.colors = type(char.colors) == "table" and char.colors or {} -- { main, second, third } = colour key
    -- [scale key] = { id, name }: the Equipment Manager set a scale is compared against (GearSets.lua)
    char.gearSets = type(char.gearSets) == "table" and char.gearSets or {}

    db.errors = self.errors -- this session's only

    self.db = db
    self.options = db.options
    self.char = db.chars[key]
end

------------------------------------------------------------------------
-- Startup
------------------------------------------------------------------------

ns.modules = {}

function ns:NewModule(name)
    local module = { name = name }
    self.modules[#self.modules + 1] = module
    self[name] = module
    return module
end

ns:RegisterEvent("PLAYER_LOGIN", function()
    ns.class = select(2, UnitClass("player"))
    ns:InitDB()
    for _, module in ipairs(ns.modules) do
        if module.Init then
            ns.Call(module.Init, module) -- one module failing must not stop the rest
        end
    end
    ns.ready = true
    ns:Fire("REFRESH")
    ns.Call(ns.Scales.AnnounceDefaults, ns.Scales)
    if not ns.db.renamed then
        -- The new name, said once per account, and a few seconds in: at
        -- login it would be lost among everything else addons print.
        ns.After(ns.RENAME_NOTICE_DELAY, function()
            ns.db.renamed = true
            local text = ns.L["Poise is the new name of your gear-upgrade addon (the one behind /pf)."] .. " "
                .. (ns.importedOld and ns.L["Your weights and settings were carried over. If anything is missing, type /pf import."] or ns.L["If your old weights and settings are missing, type /pf import."])
            -- in a colour of its own, with the command to type picked out in white
            text = text:gsub("/pf import", "|cffffffff%0|r" .. NOTICE_COLOR)
            ns.Print(NOTICE_COLOR .. text .. "|r")
        end)
    end
end)

ns:RegisterEvent("PLAYER_EQUIPMENT_CHANGED", function()
    ns:Changed()
end)

-- A new level or a newly trained skill can make red (unusable) items usable.
local function Relearned()
    if ns.Stats then
        ns.Stats:Wipe()
    end
    ns:Changed()
end
ns:RegisterEvent("PLAYER_LEVEL_UP", function()
    -- UnitLevel still reports the old level while this event runs.
    ns.After(1, Relearned)
end)
-- whichever of these the client has: a new weapon skill, or dual wield
for _, event in ipairs({ "SKILL_LINES_CHANGED", "LEARNED_SPELL_IN_SKILL_LINE", "LEARNED_SPELL_IN_TAB" }) do
    ns:RegisterEvent(event, Relearned)
end

-- Talents: points moved between trees, a talent the weights depend on
-- taken or dropped, or the talent data arriving after login.
for _, event in ipairs({ "TRAIT_CONFIG_UPDATED", "TRAIT_CONFIG_LIST_UPDATED", "TRAIT_TREE_CURRENCY_INFO_UPDATED",
    "ACTIVE_COMBAT_CONFIG_CHANGED", "ACTIVE_TALENT_GROUP_CHANGED", "PLAYER_TALENT_UPDATE" }) do
    ns:RegisterEvent(event, function()
        if ns.ready then
            ns.Scales:TalentsChanged()
            ns:Changed()
        end
    end)
end

------------------------------------------------------------------------
-- Slash commands
------------------------------------------------------------------------

-- /pf status: is everything wired up, and what does it make of the bags?
-- In English whatever the client's language (see Locale.lua).
local function Status()
    local scale, others = ns.Scales:Main(), {}
    local function Against(tracked)
        local set = ns.GearSets:For(tracked)
        return set and (" against gear set " .. set.name) or ""
    end
    for i, tracked in ipairs(ns.Scales:Tracked()) do
        if i > 1 then
            others[#others + 1] = tracked.name .. Against(tracked)
        end
    end
    ns.Print(("v%s on interface %s - %s level %s, scale %s (%s)%s%s"):format(ns.version, tostring((select(4, GetBuildInfo()))),
        tostring(ns.class), tostring(ns.Plain(UnitLevel("player"))), scale.name,
        ns.char.scale == "auto" and "following talents" or "picked by hand", Against(scale),
        #others > 0 and (", also tracking " .. table.concat(others, " and ")) or ""))
    ns.Print(("gear sets: %s"):format(not ns.GearSets:Available() and "no Equipment Manager on this client"
        or ("%d saved"):format(#ns.GearSets:List())))
    local schoolHit = ns.Scales:SchoolHit()
    ns.Print(("talents: %s  |  %s hit %s%%%s of a %d%% cap"):format(ns.Scales:TalentSummary(), ns.Scales:HitKind(),
        ns.Format(ns.Upgrades:Hit()), schoolHit > 0 and (" (+%s%% for one school from talents)"):format(ns.Format(schoolHit)) or "",
        ns.Scales:HitCap()))
    ns.Print("bags: " .. ns.Bags:Status())
    ns.Print("quest rewards: " .. ns.Bags:QuestStatus() .. "  |  trainer list: " .. ns.Bags:TrainerStatus()
        .. "  |  dungeon journal: " .. ns.Bags:JournalStatus() .. "  |  loot rolls: " .. ns.Bags:RollStatus()
        .. "  |  tooltips: " .. ns.Tooltip:Status())
    ns.Print("export: " .. ns.Export:Status())
    ns.Print("pre-BiS/BiS lists (" .. tostring(ns.BisData and ns.BisData.updated) .. "): " .. ns.Bis:Status())
    if #ns.errors == 0 then
        ns.Print("no errors this session.")
    else
        ns.Print(("|cffff4040%d error%s this session:|r"):format(#ns.errors, #ns.errors == 1 and "" or "s"))
        for _, err in ipairs(ns.errors) do
            ns.Print("  " .. err)
        end
    end
end

SLASH_POISE1 = "/poise"
SLASH_POISE2 = "/pf"
SlashCmdList.POISE = ns.Safe(function(msg)
    if not ns.ready then
        ns.Print(ns.L["did not finish starting up."])
        for _, err in ipairs(ns.errors) do
            ns.Print("  " .. err)
        end
        return
    end
    msg = msg or ""
    local cmd, rest = msg:match("^(%S*)%s*(.-)$")
    cmd = cmd:lower()
    if cmd == "scan" then
        ns.Bags:Report()
    elseif cmd == "debug" then
        ns.Stats:Debug(rest)
    elseif cmd == "status" then
        Status()
    elseif cmd == "quest" then
        ns.Bags:QuestReport()
    elseif cmd == "dump" then
        ns.Stats:Dump()
    elseif cmd == "export" then
        ns.Export:Open()
    elseif cmd == "bis" then
        ns.Bis:Report(rest)
    elseif cmd == "import" then
        -- what is in use now stays in use until the reload; only what is saved changes
        if ns:ImportOld(true) then
            PoiseDB.renamed = true -- no need to say it again after the reload
            ns.Print(ns.L["settings from before the rename copied over what you had. Type /reload to use them."])
        else
            ns.Print(ns.L["no settings from before the rename were found."])
        end
    elseif cmd == "refresh" then
        ns.Stats:Wipe()
        ns:Changed()
        ns.Print(ns.L["item data re-read."])
    elseif cmd == "help" then
        ns.Print(ns.L["/pf - options  |  /pf scan - list bag upgrades  |  /pf debug [item link] - how an item is read  |  /pf status - self-check  |  /pf quest - check the open quest's rewards  |  /pf dump - save what is read from your gear for troubleshooting  |  /pf refresh  |  /pf export - copy all your gear (worn, bags, bank) for an AI to build PvE and PvP sets"])
        ns.Print(ns.L["/pf bis [spec] - your pre-BiS and BiS list, and what you still need"])
        ns.Print(ns.L["/pf import - bring back the settings from before the addon was renamed"])

    else
        ns.Options:Toggle()
    end
end)
