-- 只释放自己持有的点赞操作锁，锁过期后不会误删其他请求的锁。
if redis.call('GET', KEYS[1]) == ARGV[1] then
    return redis.call('DEL', KEYS[1])
end
return 0
