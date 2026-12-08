-- 仅当待确认标记仍属于本次失败操作时反向撤销集合变化，避免覆盖同一账号之后的后续操作。
-- KEYS[1] 点赞集合，KEYS[2] 待确认标记；ARGV[1] 账号，ARGV[2] 预期标记值，ARGV[3] 1点赞/0取消。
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
