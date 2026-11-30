-- KEYS[1] 是邮箱用途失败窗口，KEYS[2]（可选）是当前可消费的验证码。
-- 比较、单码错误次数、邮箱累计失败和成功重置在同一原子操作中完成。
local failures = tonumber(redis.call('GET', KEYS[1]) or '0')
if failures >= tonumber(ARGV[2]) then
    local ttl = redis.call('PTTL', KEYS[1])
    if ttl < 0 then return -1 end
    return 1 + math.max(1, math.ceil(ttl / 1000))
end
if KEYS[2] then
    local digest = redis.call('HGET', KEYS[2], 'digest')
    if digest then
        if digest == ARGV[1] then
            redis.call('DEL', KEYS[2], KEYS[1])
            return 1
        end
        if redis.call('HINCRBY', KEYS[2], 'attempts', 1) >= 5 then
            redis.call('DEL', KEYS[2])
        end
    end
end
if redis.call('INCR', KEYS[1]) == 1 then
    redis.call('EXPIRE', KEYS[1], ARGV[3])
end
return 0
