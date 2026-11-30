-- 仅当前用途可消费票据；比较和删除在同一个 Redis 操作中完成。
if redis.call('GET', KEYS[1]) == ARGV[1] then
    redis.call('DEL', KEYS[1])
    return 1
end
return 0
