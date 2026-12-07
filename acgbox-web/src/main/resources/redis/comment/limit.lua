-- 账号跨作品发评限流：首次请求写入 10 秒窗口并返回 0；
-- 窗口已存在时返回剩余秒数（至少 1），由业务层转换为 429 和 retryAfterSeconds。
local created = redis.call('SET', KEYS[1], '1', 'NX', 'EX', ARGV[1])
if created then
    return 0
end
local ttl = redis.call('TTL', KEYS[1])
if ttl < 1 then
    return 1
end
return ttl
