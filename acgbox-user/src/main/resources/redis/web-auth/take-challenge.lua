-- 读取并删除单次挑战，失败或并发请求不能再次使用同一图像。
local challenge = redis.call('GET', KEYS[1])
if challenge then
    redis.call('DEL', KEYS[1])
end
return challenge
