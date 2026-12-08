-- 原子切换评论点赞集合；只有成员真正变化时才记录本次操作令牌，供数据库失败补偿判断。
local changed
if ARGV[3] == '1' then
    changed = redis.call('SADD', KEYS[1], ARGV[1])
else
    changed = redis.call('SREM', KEYS[1], ARGV[1])
end
if changed == 1 then
    redis.call('SET', KEYS[2], ARGV[2], 'EX', 3600)
end
return changed
