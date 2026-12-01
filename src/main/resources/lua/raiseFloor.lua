-- raiseFloor(KEYS[1]=floor, ARGV[1]=rev, ARGV[2]=ttl)
local cur = tonumber(redis.call('GET', KEYS[1]))
local rev = tonumber(ARGV[1])
if not cur or rev > cur then
  redis.call('SET', KEYS[1], rev, 'EX', ARGV[2])
  return 1
end
redis.call('EXPIRE', KEYS[1], ARGV[2])
return 0
