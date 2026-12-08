-- 原子切换点赞集合并写入待确认标记；标记存在时说明上一次数据库计数尚未确认。
-- KEYS[1] 点赞集合，KEYS[2] 待确认标记；ARGV[1] 账号，ARGV[2] 操作令牌，ARGV[3] 1点赞/0取消，ARGV[4] 标记 TTL。
if redis.call('EXISTS', KEYS[2]) == 1 then
    return -1
end
local changed
if ARGV[3] == '1' then
    changed = redis.call('SADD', KEYS[1], ARGV[1])
else
    changed = redis.call('SREM', KEYS[1], ARGV[1])
end
if changed == 1 then
    redis.call('SET', KEYS[2], ARGV[2] .. '|' .. ARGV[3], 'EX', ARGV[4])
end
return changed
