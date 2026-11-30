-- 只释放当前请求持有的短租约，避免误删已接管的新请求租约。
if redis.call('GET', KEYS[1]) == ARGV[1] then
    return redis.call('DEL', KEYS[1])
end
return 0
