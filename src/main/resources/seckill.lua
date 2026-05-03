--1.参数列表
--1.1 秒杀卷的id
local voucherId = ARGV[1]
--1.2 用户的id
local userId = ARGV[2]
--1.3 订单id
local orderId = ARGV[3]

--2.参数key
--2.1 库存key
local stockkey = 'seckill:stock:'..voucherId
--2.2订单key
local orderkey = 'seckill:order:'..userId

--3.业务逻辑
--3.1 判断库存是否充足
if (tonumber(redis.call('get',stockkey)) <= 0) then
    --3.2 库存不足,返回1
    return 1
end
--3.3 判断用户是否下单
if redis.call('sismember',orderkey,userId) == 1 then
    --3.4 用户已经下单,返回2
    return 2
end
--3.5 扣减库存
redis.call('incrby',stockkey,-1)
--3.6 下单（保存用户）
redis.call('sadd',orderkey,userId)
--3.7 向redis的消息队列添加订单消息
redis.call('xadd','stream.orders','*','userId',userId,'voucherId',voucherId,'id',orderId)
return 0
