-- 仅当集合仍属于本次失败操作时反向撤销，避免覆盖同一用户之后的新点赞/取消操作。
if redis.call('GET', KEYS[2]) ~= ARGV[2] then
    return 0
end
if ARGV[3] == '1' then
    redis.call('SREM', KEYS[1], ARGV[1])
else
    redis.call('SADD', KEYS[1], ARGV[1])
end
redis.call('DEL', KEYS[2])
return 1
