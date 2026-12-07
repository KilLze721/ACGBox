-- 删除旧缓存并递增版本；版本 TTL 长于缓存 TTL，作为失效失败时的兜底。
redis.call('DEL', KEYS[1])
local version = redis.call('INCR', KEYS[2])
redis.call('EXPIRE', KEYS[2], ARGV[1])
return version
