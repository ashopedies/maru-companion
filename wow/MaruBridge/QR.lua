local _, bridge = ...
-- Byte mode, correction level L. Choose the smallest supported symbol.
local formats = {
    {version=5, capacity=106, blocks={108}, correction=26, centers={6,30}},
    {version=9, capacity=230, blocks={116,116}, correction=30, centers={6,26,46}, versionBits=0x9a99},
    {version=15, capacity=520, blocks={87,87,87,87,87,88}, correction=22, centers={6,26,48,70}, versionBits=0xf928},
    {version=20, capacity=858, blocks={107,107,107,108,108,108,108,108}, correction=28, centers={6,34,62,90}, versionBits=0x149a6}
}
bridge.capacity = formats[#formats].capacity
local function mul(a, b)
    local value = 0
    while b > 0 do
        if b % 2 == 1 then value = bit.bxor(value, a) end
        a = a * 2
        if a >= 256 then a = bit.bxor(a, 285) end
        b = math.floor(b / 2)
    end
    return value
end

function bridge.encode(text)
    local format
    for _, candidate in ipairs(formats) do
        if #text <= candidate.capacity then format=candidate; break end
    end
    assert(format, "Bank code exceeds maximum capacity")
    local dataBytes = 0
    for _, count in ipairs(format.blocks) do dataBytes = dataBytes + count end
    local bits = {}
    local function append(value, width)
        for i = width - 1, 0, -1 do
            bits[#bits + 1] = math.floor(value / 2^i) % 2
        end
    end
    append(4, 4)
    append(#text, format.version < 10 and 8 or 16)
    for i = 1, #text do append(text:byte(i), 8) end
    append(0, 4)
    local pad = 236
    while #bits < dataBytes * 8 do
        append(pad, 8)
        pad = 253 - pad
    end
    local generator, root = {1}, 1
    for degree = 1, format.correction do
        local nextGen = {}
        for i = 1, #generator + 1 do
            nextGen[i] = bit.bxor(generator[i] or 0, mul(generator[i-1] or 0, root))
        end
        generator, root = nextGen, mul(root, 2)
    end
    local blocks, parity, cursor = {}, {}, 1
    for block, count in ipairs(format.blocks) do
        local bytes, remainder = {}, {}
        for i = 1, format.correction do remainder[i] = 0 end
        for n = 1, count do
            local byte = 0
            for i = cursor, cursor+7 do byte = byte*2 + bits[i] end
            cursor = cursor + 8
            bytes[n] = byte
            local factor = bit.bxor(byte, remainder[1])
            for i = 1, format.correction do
                remainder[i] = bit.bxor(remainder[i+1] or 0, mul(factor, generator[i+1]))
            end
        end
        blocks[block], parity[block] = bytes, remainder
    end
    bits = {}
    for column = 1, format.blocks[#format.blocks] do
        for _, block in ipairs(blocks) do
            if block[column] then append(block[column],8) end
        end
    end
    for column = 1, format.correction do
        for _, block in ipairs(parity) do append(block[column],8) end
    end
    local size, matrix = 17+4*format.version, {}
    for y = 0, size-1 do matrix[y] = {} end
    local function set(x, y, dark)
        if x >= 0 and x < size and y >= 0 and y < size then matrix[y][x] = dark end
    end
    for i = 0, size-1 do set(6,i,i%2==0); set(i,6,i%2==0) end
    local function pattern(cx, cy, radius, finder)
        for dy = -radius,radius do
            for dx = -radius,radius do
                local d = math.max(math.abs(dx), math.abs(dy))
                set(cx+dx,cy+dy, finder and (d==3 or d<=1) or (not finder and d~=1))
            end
        end
    end
    pattern(3,3,4,true); pattern(size-4,3,4,true); pattern(3,size-4,4,true)
    for _,x in ipairs(format.centers) do
        for _,y in ipairs(format.centers) do
            if not ((x==6 and (y==6 or y==size-7)) or (x==size-7 and y==6)) then
                pattern(x,y,2,false)
            end
        end
    end
    if format.versionBits then
        for i=0,17 do
            local dark = math.floor(format.versionBits/2^i)%2==1
            local a,b = size-11+i%3,math.floor(i/3)
            set(a,b,dark); set(b,a,dark)
        end
    end
    local function fmt(i) return math.floor(0x77C4 / 2^i) % 2 == 1 end
    for i=0,5 do set(8,i,fmt(i)) end
    set(8,7,fmt(6)); set(8,8,fmt(7)); set(7,8,fmt(8))
    for i=9,14 do set(14-i,8,fmt(i)) end
    for i=0,7 do set(size-1-i,8,fmt(i)) end
    for i=8,14 do set(8,size-15+i,fmt(i)) end
    set(8,size-8,true)
    local right, up, index = size-1,true,1
    while right >= 1 do
        if right == 6 then right = 5 end
        for pos=0,size-1 do
            local y = up and size-1-pos or pos
            for x=right,right-1,-1 do
                if matrix[y][x] == nil then
                    set(x,y,(bits[index]==1) ~= ((x+y)%2==0))
                    index=index+1
                end
            end
        end
        right,up=right-2,not up
    end
    return matrix, size
end
