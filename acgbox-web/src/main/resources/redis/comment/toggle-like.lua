-- 原子切换点赞集合并写入待确认标记；DONE 标记表示数据库计数已成功，可安全覆盖。
-- KEYS[1] 点赞集合，KEYS[2] 待确认标记；ARGV[1] 账号，ARGV[2] 操作令牌，ARGV[3] 1点赞/0取消，ARGV[4] 标记 TTL。
local current = redis.call('GET', KEYS[2])
if current then
    if string.sub(current, 1, 5) ~= 'DONE|' then
        return -1
    end
    redis.call('DEL', KEYS[2])
end
local changed
if ARGV[3] == '1' then
    changed = redis.call('SADD', KEYS[1], ARGV[1])
else
    changed = redis.call('SREM', KEYS[1], ARGV[1])
end
if changed == 1 then
    redis.call('SET', KEYS[2], 'PENDING|' .. ARGV[2] .. '|' .. ARGV[3], 'EX', ARGV[4])
end
return changed
