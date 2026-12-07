-- 仅当版本仍等于查询前读到的版本时写入缓存，防止旧查询覆盖新评分。
local current = redis.call('GET', KEYS[1])
if not current or current ~= ARGV[1] then
    return 0
end
redis.call('SET', KEYS[2], ARGV[2], 'EX', ARGV[3])
return 1
