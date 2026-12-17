-- KEYS[1]: a single quota key; ARGV: requests, tokens, token cost, window ms.
-- 0 = accepted; positive = milliseconds until reset; -1 = request too large.
local requestLimit = tonumber(ARGV[1])
local tokenLimit = tonumber(ARGV[2])
local tokenCost = tonumber(ARGV[3])
local windowMs = tonumber(ARGV[4])
if tokenCost > tokenLimit then return -1 end
local value = redis.call('GET', KEYS[1])
local requests = 0
local tokens = 0
local ttl = windowMs
if value then
    local r, t = string.match(value, '^(%d+):(%d+)$')
    if not r or not t then return redis.error_reply('Invalid quota state') end
    requests = tonumber(r)
    tokens = tonumber(t)
    ttl = redis.call('PTTL', KEYS[1])
    if ttl < 0 then return redis.error_reply('Quota state without expiry') end
end
if requests + 1 > requestLimit or tokens + tokenCost > tokenLimit then
    return math.max(1, ttl)
end
local nextValue = tostring(requests + 1) .. ':' .. tostring(tokens + tokenCost)
if value then
    redis.call('SET', KEYS[1], nextValue, 'KEEPTTL')
else
    redis.call('SET', KEYS[1], nextValue, 'PX', windowMs)
end
return 0
