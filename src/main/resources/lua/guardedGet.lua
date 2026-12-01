-- guardedGet(KEYS[1]=value, KEYS[2]=floor)
local floor = tonumber(redis.call('GET', KEYS[2]))
if not floor then return {-1} end            -- floor неизвестен: MISS
local rev = tonumber(redis.call('HGET', KEYS[1], 'rev'))
if not rev or rev < floor then return {0} end -- MISS
-- Fourth item is diagnostic: the same atomic floor snapshot, for invariant metrics.
return {1, rev, redis.call('HGET', KEYS[1], 'payload'), floor}
