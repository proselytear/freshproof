-- publishIfEligible(KEYS[1]=value, KEYS[2]=floor, ARGV[1]=rev, ARGV[2]=payload, ARGV[3]=ttl)
local floor = tonumber(redis.call('GET', KEYS[2]))
local rev = tonumber(ARGV[1])
if not floor then return -1 end              -- floor неизвестен: не публикуем
if rev < floor then return 0 end             -- ниже планки: отклонить
local curRev = tonumber(redis.call('HGET', KEYS[1], 'rev'))
if curRev and curRev > rev then return 0 end -- не затирать более новое
redis.call('HSET', KEYS[1], 'rev', rev, 'payload', ARGV[2])
redis.call('EXPIRE', KEYS[1], ARGV[3])
return 1
