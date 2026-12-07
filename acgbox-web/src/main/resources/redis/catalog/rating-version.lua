-- 读取缓存版本；版本键丢失时初始化为 0 并设置比缓存更长的 TTL。
-- 版本键比缓存活得久，避免版本丢失后旧缓存仍被当作新值读取。
local current = redis.call('GET', KEYS[1])
if not current then
    redis.call('SET', KEYS[1], '0', 'EX', ARGV[1])
    current = '0'
end
return current
