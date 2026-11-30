-- 匿名来源短期计数：首次写入时设置过期时间，返回当前窗口内的累计次数。
local count = redis.call('INCR', KEYS[1])
if count == 1 then
    redis.call('PEXPIRE', KEYS[1], ARGV[1])
end
return count
