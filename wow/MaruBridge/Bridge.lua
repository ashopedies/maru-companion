local _, bridge = ...
local digits = "0123456789abcdefghijklmnopqrstuvwxyz"

local function base36(n)
    if n == 0 then return "0" end
    local out = {}
    while n > 0 do
        local r = n % 36
        out[#out + 1] = digits:sub(r + 1, r + 1)
        n = math.floor(n / 36)
    end
    local s = {}
    for i = #out, 1, -1 do s[#s + 1] = out[i] end
    return table.concat(s)
end

local function addItem(items, id)
    if type(id) == "number" and id > 0 then
        items[math.floor(id)] = true
    end
end

local function scanBag(items, bag)
    local getNumSlots = (C_Container and C_Container.GetContainerNumSlots) or GetContainerNumSlots
    local getItemID = (C_Container and C_Container.GetContainerItemID) or GetContainerItemID
    if not getNumSlots or not getItemID then return end
    local count = getNumSlots(bag) or 0
    for slot = 1, count do
        addItem(items, getItemID(bag, slot))
    end
end

local function scanSyndicator(items)
    if not Syndicator or not Syndicator.API then return false end
    local key = Syndicator.API.GetCurrentCharacter and Syndicator.API.GetCurrentCharacter()
    if not key then return false end
    local data = Syndicator.API.GetByCharacterFullName and Syndicator.API.GetByCharacterFullName(key)
    if not data then return false end
    local found = false
    local function scanList(containers)
        if type(containers) ~= "table" then return end
        for _, bag in pairs(containers) do
            if type(bag) == "table" then
                for _, entry in pairs(bag) do
                    if type(entry) == "table" and entry.itemID then
                        addItem(items, entry.itemID)
                        found = true
                    end
                end
            end
        end
    end
    scanList(data.bags)
    scanList(data.bank)
    return found
end

local function collectItems()
    local items = {}
    -- Always scan player bags
    for bag = 0, 4 do
        scanBag(items, bag)
    end
    -- Scan open bank frame bags if open
    local bankOpen = (BankFrame and BankFrame:IsShown()) or false
    if bankOpen then
        scanBag(items, -1)
        for bag = 5, 11 do
            scanBag(items, bag)
        end
    end
    -- Read cached bank & bags from Syndicator so /marubank works anywhere
    local hadSyndicator = scanSyndicator(items)
    local sorted = {}
    for id in pairs(items) do
        sorted[#sorted + 1] = id
    end
    table.sort(sorted)
    return sorted, bankOpen or hadSyndicator
end

local function currentRegion()
    local name = GetCurrentRegionName and GetCurrentRegionName()
    if name == "EU" or name == "US" then return name end
    local idx = GetCurrentRegion and GetCurrentRegion()
    if idx == 3 then return "EU" end
    return "US"
end

local function buildPages(sorted)
    local region = currentRegion()
    local name = (UnitName and UnitName("player")) or "Unknown"
    local faction = (UnitFactionGroup and UnitFactionGroup("player")) or "Horde"
    local capacity = bridge.capacity or 858

    -- Encode sorted item IDs as dot-separated base36 deltas starting from 0
    local deltas = {}
    local prev = 0
    for i = 1, #sorted do
        deltas[i] = base36(sorted[i] - prev)
        prev = sorted[i]
    end

    -- First try fitting everything on a single page; otherwise split across pages respecting bridge.capacity
    local totalEstimate = 1
    local pages
    for _ = 1, 4 do
        pages = {}
        local idx = 1
        while idx <= #deltas or (idx == 1 and #deltas == 0) do
            local pageNum = #pages + 1
            local head = "MB2|" .. region .. "|" .. name .. "|" .. faction .. "|" .. pageNum .. "/" .. totalEstimate .. "|"
            local parts = {}
            local used = #head
            while idx <= #deltas do
                local token = deltas[idx]
                local extra = (#parts == 0) and #token or (#token + 1)
                if used + extra > capacity then
                    if #parts == 0 then
                        idx = idx + 1
                    end
                    break
                end
                parts[#parts + 1] = token
                used = used + extra
                idx = idx + 1
            end
            pages[pageNum] = head .. table.concat(parts, ".")
            if #deltas == 0 then break end
        end
        if #pages == totalEstimate then break end
        totalEstimate = #pages
    end
    return pages, name, region, faction
end

local frame, titleText, subText, qrHolder, prevBtn, nextBtn, pageText
local qrCells = {}
local activePages = {}
local currentPage = 1

local function renderQr(text)
    local matrix, size = bridge.encode(text)
    local quiet = 4
    local total = size + quiet * 2
    local holderSize = 360
    local cellSize = math.floor(holderSize / total)
    local boardSize = cellSize * total
    local offset = math.floor((holderSize - boardSize) / 2)

    for i = 1, #qrCells do
        qrCells[i]:Hide()
    end
    local used = 0
    for y = 0, size - 1 do
        local row = matrix[y]
        for x = 0, size - 1 do
            if row and row[x] then
                used = used + 1
                local tex = qrCells[used]
                if not tex then
                    tex = qrHolder:CreateTexture(nil, "ARTWORK")
                    tex:SetColorTexture(0, 0, 0, 1)
                    qrCells[used] = tex
                end
                tex:ClearAllPoints()
                tex:SetSize(cellSize, cellSize)
                tex:SetPoint("TOPLEFT", qrHolder, "TOPLEFT", offset + (x + quiet) * cellSize, -(offset + (y + quiet) * cellSize))
                tex:Show()
            end
        end
    end
end

local function updatePageDisplay()
    if #activePages == 0 then return end
    if currentPage < 1 then currentPage = 1 end
    if currentPage > #activePages then currentPage = #activePages end
    renderQr(activePages[currentPage])
    pageText:SetText("Page " .. currentPage .. " / " .. #activePages)
    if #activePages > 1 then
        prevBtn:Show()
        nextBtn:Show()
        prevBtn:SetEnabled(currentPage > 1)
        nextBtn:SetEnabled(currentPage < #activePages)
    else
        prevBtn:Hide()
        nextBtn:Hide()
    end
end

local function ensureFrame()
    if frame then return frame end
    frame = CreateFrame("Frame", "MaruBankBridgeFrame", UIParent, "BasicFrameTemplateWithInset")
    frame:SetSize(412, 470)
    frame:SetPoint("CENTER")
    frame:SetMovable(true)
    frame:EnableMouse(true)
    frame:RegisterForDrag("LeftButton")
    frame:SetScript("OnDragStart", frame.StartMoving)
    frame:SetScript("OnDragStop", frame.StopMovingOrSizing)
    frame:SetFrameStrata("DIALOG")
    tinsert(UISpecialFrames, "MaruBankBridgeFrame")

    titleText = frame:CreateFontString(nil, "OVERLAY", "GameFontHighlight")
    titleText:SetPoint("TOP", frame, "TOP", 0, -6)
    titleText:SetText("Maru Bank Bridge")

    subText = frame:CreateFontString(nil, "OVERLAY", "GameFontNormalSmall")
    subText:SetPoint("TOP", frame, "TOP", 0, -32)
    subText:SetText("")

    qrHolder = CreateFrame("Frame", nil, frame)
    qrHolder:SetSize(360, 360)
    qrHolder:SetPoint("TOP", frame, "TOP", 0, -54)
    local bg = qrHolder:CreateTexture(nil, "BACKGROUND")
    bg:SetAllPoints()
    bg:SetColorTexture(1, 1, 1, 1)

    pageText = frame:CreateFontString(nil, "OVERLAY", "GameFontNormal")
    pageText:SetPoint("BOTTOM", frame, "BOTTOM", 0, 18)

    prevBtn = CreateFrame("Button", nil, frame, "UIPanelButtonTemplate")
    prevBtn:SetSize(84, 24)
    prevBtn:SetPoint("BOTTOMLEFT", frame, "BOTTOMLEFT", 24, 14)
    prevBtn:SetText("Prev")
    prevBtn:SetScript("OnClick", function()
        currentPage = currentPage - 1
        updatePageDisplay()
    end)

    nextBtn = CreateFrame("Button", nil, frame, "UIPanelButtonTemplate")
    nextBtn:SetSize(84, 24)
    nextBtn:SetPoint("BOTTOMRIGHT", frame, "BOTTOMRIGHT", -24, 14)
    nextBtn:SetText("Next")
    nextBtn:SetScript("OnClick", function()
        currentPage = currentPage + 1
        updatePageDisplay()
    end)

    return frame
end

local function showBankQr()
    local sorted, hasBank = collectItems()
    local pages, name, region, faction = buildPages(sorted)
    ensureFrame()
    activePages = pages
    currentPage = 1
    local scope = hasBank and "bags + bank" or "bags only (open bank or install Syndicator)"
    subText:SetText(name .. " (" .. region .. " " .. faction .. ") · " .. #sorted .. " items · " .. scope)
    updatePageDisplay()
    frame:Show()
end

SLASH_MARUBANK1 = "/marubank"
SLASH_MARUBANK2 = "/maru"
SlashCmdList["MARUBANK"] = showBankQr

local function parseItemId(link)
    if type(link) ~= "string" then return 0 end
    local id = link:match("item:(%d+)")
    return (id and tonumber(id)) or 0
end

local function ensureCharacterDb()
    MaruBridgeDB = MaruBridgeDB or {}
    local name = (UnitName and UnitName("player")) or "Unknown"
    local realm = (GetRealmName and GetRealmName()) or "Unknown"
    local region = currentRegion()
    local faction = (UnitFactionGroup and UnitFactionGroup("player")) or "Horde"
    local key = name .. "-" .. realm
    local entry = MaruBridgeDB[key]
    if type(entry) ~= "table" then
        entry = {}
        MaruBridgeDB[key] = entry
    end
    entry.name = name
    entry.realm = realm
    entry.region = region
    entry.faction = faction
    entry.updatedAt = (time and time()) or 0
    if type(entry.recipes) ~= "table" then
        entry.recipes = {}
    end
    return entry
end

local function scheduleAfter(delaySec, fn)
    if C_Timer and C_Timer.After then
        C_Timer.After(delaySec, fn)
        return
    end
    local waitFrame = bridge._delayFrame or CreateFrame("Frame")
    bridge._delayFrame = waitFrame
    local elapsed = 0
    waitFrame:SetScript("OnUpdate", function(self, dt)
        elapsed = elapsed + (dt or 0)
        if elapsed >= delaySec then
            self:SetScript("OnUpdate", nil)
            fn()
        end
    end)
end

local function saveRecipeScan(profName, skill, maxSkill, entries, filtered)
    local charDb = ensureCharacterDb()
    local previous = charDb.recipes[profName]
    if filtered and type(previous) == "table" and type(previous.entries) == "table" then
        -- A filtered list can omit recipes that were captured in a previous scan.
        local scannedIds, scannedNames = {}, {}
        for _, recipe in ipairs(entries) do
            if recipe.recipeId then scannedIds[recipe.recipeId] = true end
            if recipe.name then scannedNames[recipe.name] = true end
        end
        for _, recipe in ipairs(previous.entries) do
            if (recipe.recipeId and not scannedIds[recipe.recipeId])
                or (not recipe.recipeId and recipe.name and not scannedNames[recipe.name]) then
                entries[#entries + 1] = recipe
            end
        end
    end

    local learnedCount = 0
    for _, recipe in ipairs(entries) do
        if recipe.learned then
            learnedCount = learnedCount + 1
        end
    end
    local unlearnedCount = #entries - learnedCount
    charDb.recipes[profName] = {
        skill = (type(skill) == "number" and skill) or 0,
        maxSkill = (type(maxSkill) == "number" and maxSkill) or 0,
        scannedAt = (time and time()) or 0,
        learnedCount = learnedCount,
        unlearnedCount = unlearnedCount,
        entries = entries
    }
    return profName, #entries, learnedCount, unlearnedCount, filtered and "filtered" or nil
end

local function scanLegacyTradeSkill()
    if not GetTradeSkillLine or not GetNumTradeSkills or not GetTradeSkillInfo then
        return nil, 0, 0, 0
    end
    local profName, skill, maxSkill = GetTradeSkillLine()
    if not profName or profName == "" or profName == "UNKNOWN" then
        return nil, 0, 0, 0
    end
    if ExpandTradeSkillSubClass then
        ExpandTradeSkillSubClass(0)
    end
    local entries = {}
    local total = GetNumTradeSkills() or 0
    for i = 1, total do
        local recipeName, difficulty = GetTradeSkillInfo(i)
        if recipeName and difficulty ~= "header" and difficulty ~= "subheader" then
            local learned = (difficulty == "optimal" or difficulty == "medium" or difficulty == "easy" or difficulty == "trivial")
            local craftedLink = GetTradeSkillItemLink and GetTradeSkillItemLink(i) or nil
            local craftedItemId = parseItemId(craftedLink)
            local minMade, maxMade = 1, 1
            if GetTradeSkillNumMade then
                local a, b = GetTradeSkillNumMade(i)
                if type(a) == "number" and a > 0 then
                    minMade = math.floor(a)
                    maxMade = (type(b) == "number" and b >= a) and math.floor(b) or minMade
                end
            end
            local reagents = {}
            local numReagents = (GetTradeSkillNumReagents and GetTradeSkillNumReagents(i)) or 0
            for r = 1, numReagents do
                local rName, _, rCount = GetTradeSkillReagentInfo(i, r)
                local rLink = GetTradeSkillReagentItemLink and GetTradeSkillReagentItemLink(i, r) or nil
                local rId = parseItemId(rLink)
                if rName or rId > 0 then
                    reagents[#reagents + 1] = {
                        id = rId,
                        name = rName or "",
                        count = (type(rCount) == "number" and rCount > 0) and math.floor(rCount) or 1
                    }
                end
            end
            entries[#entries + 1] = {
                name = recipeName,
                learned = learned,
                difficulty = difficulty or "unavailable",
                craftedItemId = craftedItemId,
                minMade = minMade,
                maxMade = maxMade,
                reagents = reagents
            }
        end
    end
    return saveRecipeScan(profName, skill, maxSkill, entries)
end

local recipeDifficulties = { [0] = "optimal", "medium", "easy", "trivial" }

local function scanModernTradeSkill(api)
    if ProfessionsFrame and not ProfessionsFrame:IsShown() then
        return nil, 0, 0, 0
    end
    if (api.IsTradeSkillLinked and api.IsTradeSkillLinked())
        or (api.IsTradeSkillGuild and api.IsTradeSkillGuild())
        or (api.IsTradeSkillGuildMember and api.IsTradeSkillGuildMember())
        or (api.IsNPCCrafting and api.IsNPCCrafting()) then
        return nil, 0, 0, 0, "other"
    end
    if (api.IsTradeSkillReady and not api.IsTradeSkillReady())
        or (api.IsDataSourceChanging and api.IsDataSourceChanging()) then
        return nil, 0, 0, 0, "waiting"
    end

    local base = api.GetBaseProfessionInfo()
    local info = api.GetChildProfessionInfo and api.GetChildProfessionInfo()
    if not info or (info.professionID or 0) == 0 then info = base end
    if not info or (info.professionID or 0) == 0 then return nil, 0, 0, 0 end
    local profName = base and base.professionName
    if not profName or profName == "" then profName = info.professionName end
    if not profName or profName == "" then return nil, 0, 0, 0 end

    local recipeIds = api.GetAllRecipeIDs and api.GetAllRecipeIDs()
    local filtered = not recipeIds or #recipeIds == 0
    if filtered then
        recipeIds = api.GetFilteredRecipeIDs and api.GetFilteredRecipeIDs()
    end

    local entries, seen = {}, {}
    local basicReagentType = Enum and Enum.CraftingReagentType and Enum.CraftingReagentType.Basic
    local getItemName = (C_Item and C_Item.GetItemNameByID) or GetItemInfo
    for _, recipeId in ipairs(recipeIds or {}) do
        local recipe = not seen[recipeId] and api.GetRecipeInfo(recipeId)
        if recipe and recipe.name and not recipe.isDummyRecipe and not recipe.isGatheringRecipe then
            local schematic = api.GetRecipeSchematic(recipeId, false)
            if not schematic then return nil, 0, 0, 0, "waiting" end
            local reagents = {}
            for _, slot in ipairs(schematic.reagentSlotSchematics or {}) do
                local reagent = slot.reagents and slot.reagents[1]
                local isBasic = (basicReagentType and slot.reagentType == basicReagentType)
                    or (not basicReagentType and slot.required)
                if isBasic and reagent and (reagent.itemID or 0) > 0 and (slot.quantityRequired or 0) > 0 then
                    reagents[#reagents + 1] = {
                        id = reagent.itemID,
                        name = (getItemName and getItemName(reagent.itemID)) or "",
                        count = slot.quantityRequired
                    }
                end
            end
            local minMade = math.max(1, schematic.quantityMin or 1)
            entries[#entries + 1] = {
                recipeId = recipeId,
                name = recipe.name,
                learned = recipe.learned == true,
                difficulty = (recipe.learned and recipeDifficulties[recipe.relativeDifficulty]) or "unavailable",
                craftedItemId = schematic.outputItemID or 0,
                minMade = minMade,
                maxMade = math.max(minMade, schematic.quantityMax or minMade),
                reagents = reagents
            }
            seen[recipeId] = true
        elseif recipe == nil then
            return nil, 0, 0, 0, "waiting"
        end
    end

    if #entries == 0 then return nil, 0, 0, 0, "empty" end
    return saveRecipeScan(profName, info.skillLevel, info.maxSkillLevel, entries, filtered)
end

function MaruBridge_ScanTradeSkill()
    local api = C_TradeSkillUI
    if api and api.GetBaseProfessionInfo and api.GetRecipeInfo and api.GetRecipeSchematic
        and (api.GetAllRecipeIDs or api.GetFilteredRecipeIDs) then
        return scanModernTradeSkill(api)
    end
    return scanLegacyTradeSkill()
end

local eventFrame = CreateFrame("Frame")
eventFrame:RegisterEvent("ADDON_LOADED")
eventFrame:RegisterEvent("TRADE_SKILL_SHOW")
if C_TradeSkillUI and C_TradeSkillUI.GetRecipeSchematic then
    eventFrame:RegisterEvent("TRADE_SKILL_LIST_UPDATE")
    eventFrame:RegisterEvent("TRADE_SKILL_DATA_SOURCE_CHANGED")
end
local recipeScanScheduled = false
eventFrame:SetScript("OnEvent", function(_, event, arg1)
    if event == "ADDON_LOADED" then
        if arg1 == "MaruBridge" then MaruBridgeDB = MaruBridgeDB or {} end
    elseif not recipeScanScheduled then
        recipeScanScheduled = true
        scheduleAfter(0.3, function()
            recipeScanScheduled = false
            MaruBridge_ScanTradeSkill()
        end)
    end
end)

local function runManualRecipeScan()
    local profName, total, learnedCount, unlearnedCount, status = MaruBridge_ScanTradeSkill()
    if DEFAULT_CHAT_FRAME and DEFAULT_CHAT_FRAME.AddMessage then
        if profName then
            DEFAULT_CHAT_FRAME:AddMessage(
                string.format(
                    "MaruBridge: Saved %d %s recipes (%d learned, %d unlearned).",
                    total, profName, learnedCount, unlearnedCount
                )
            )
            if status == "filtered" then
                DEFAULT_CHAT_FRAME:AddMessage("MaruBridge: Scanned the current recipe list. Clear search and filters to include more recipes.")
            end
        elseif status == "other" then
            DEFAULT_CHAT_FRAME:AddMessage("MaruBridge: Open your own profession window to scan your recipes.")
        elseif status == "waiting" then
            DEFAULT_CHAT_FRAME:AddMessage("MaruBridge: Wait for the recipe list to finish loading, then run /marurecipes again.")
        elseif status == "empty" then
            DEFAULT_CHAT_FRAME:AddMessage("MaruBridge: No recipes found. Clear search and filters or open a crafting profession.")
        else
            DEFAULT_CHAT_FRAME:AddMessage("MaruBridge: Open a profession window first, then run /marurecipes.")
        end
    end
end

SLASH_MARURECIPES1 = "/marurecipes"
SlashCmdList["MARURECIPES"] = runManualRecipeScan
