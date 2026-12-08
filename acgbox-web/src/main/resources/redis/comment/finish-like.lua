-- 数据库计数已成功后删除本次待确认标记；令牌不匹配时保留其他请求的标记。
if redis.call('GET', KEYS[1]) ~= ARGV[1] then
    return 0
end
return redis.call('DEL', KEYS[1])
