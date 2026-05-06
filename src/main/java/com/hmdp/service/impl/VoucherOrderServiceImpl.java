package com.hmdp.service.impl;



import cn.hutool.json.JSONUtil;

import com.hmdp.dto.Result;

import com.hmdp.entity.VoucherOrder;

import com.hmdp.mapper.VoucherOrderMapper;

import com.hmdp.mq.VoucherOrderMqConstants;

import com.hmdp.service.ISeckillVoucherService;

import com.hmdp.service.IVoucherOrderService;

import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;

import com.hmdp.utils.RedisIDWorker;

import com.hmdp.utils.UserHolder;

import lombok.extern.slf4j.Slf4j;

import org.apache.rocketmq.client.producer.SendCallback;

import org.apache.rocketmq.client.producer.SendResult;

import org.apache.rocketmq.spring.core.RocketMQTemplate;

import org.redisson.api.RLock;

import org.redisson.api.RedissonClient;

import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.context.annotation.Lazy;

import org.springframework.core.io.ClassPathResource;

import org.springframework.data.redis.core.StringRedisTemplate;

import org.springframework.data.redis.core.script.DefaultRedisScript;

import org.springframework.stereotype.Service;

import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;



/**

 * <p>

 *  服务实现类

 * </p>

 *

 * @author 虎哥

 * @since 2021-12-22

 */

@Service

@Slf4j

public class VoucherOrderServiceImpl extends ServiceImpl<VoucherOrderMapper, VoucherOrder> implements IVoucherOrderService {

	
	@Autowired
	private ISeckillVoucherService seckillVoucherService;

	

	@Autowired
	private RedisIDWorker  redisIDWorker;

	

	@Autowired
	private StringRedisTemplate stringRedisTemplate;
	
	@Autowired
	private RedissonClient redissonClient;



	@Autowired
	private RocketMQTemplate rocketMQTemplate;
	
	@Lazy
	@Autowired
	private IVoucherOrderService selfProxy;
	private static final DefaultRedisScript<Long> seckill_script;
	static
	{
		seckill_script = new DefaultRedisScript<>();
		seckill_script.setLocation(new ClassPathResource("seckill.lua"));
		seckill_script.setResultType(Long.class);
	}
	
	private void handlerVoucherOrder(VoucherOrder voucherOrder)
	{

		RLock lock = redissonClient.getLock("lock:order:" + voucherOrder.getUserId());
		boolean isLock = lock.tryLock();
		if(!isLock)
		{
			log.error("不允许重复购买");
			return;
		}
		try
		{

			selfProxy.createVoucherOrder(voucherOrder);
		}finally
		{

			lock.unlock();
		}
	}

	

	@Override

	public Result seckillVoucher(Long voucherId)
	{

		Long userId = UserHolder.getUser().getId();
		Long orderId = redisIDWorker.nextId("order");

		Long result = stringRedisTemplate.execute(
			 seckill_script,
			 Collections.emptyList(),
			 voucherId.toString(),userId.toString(),String.valueOf(orderId)
		);
		int r = result.intValue();
		if(r !=0)
		{
			return Result.fail(r == 1 ? "库存不足" : "不能重复下单");
		}
		VoucherOrder msg = new VoucherOrder();
		msg.setId(orderId);
		msg.setUserId(userId);
		msg.setVoucherId(voucherId);
		String json = JSONUtil.toJsonStr(msg);
		// 顺序消息：hashKey 须为业务上需“排队”的维度；用 userId 保证同一用户消息进同一队列 FIFO（orderId 每笔不同，无法起到顺序分片作用）
		rocketMQTemplate.asyncSendOrderly(VoucherOrderMqConstants.TOPIC, json, String.valueOf(userId), new SendCallback() {

			@Override
			public void onSuccess(SendResult sendResult) {
				log.debug("秒杀订单 MQ 发送成功 orderId={}", orderId);
			}
			
			@Override
			public void onException(Throwable e) {
				log.error("秒杀订单 MQ 发送失败 orderId={}, body={}", orderId, json, e);
			}
		});
		return Result.ok(orderId);

	}

	

	@Override

	@Transactional

	public void createVoucherOrder(VoucherOrder voucherOrder)
	{

		Long userId = voucherOrder.getUserId();

		long count = query().eq("user_id",userId).eq("voucher_id",voucherOrder.getVoucherId()).count();

		if(count > 0)
		{
			log.error("用户已经购买过");
			return;
		}

		boolean success = seckillVoucherService.update()

			.setSql("stock = stock - 1")

			.eq("voucher_id", voucherOrder.getVoucherId())

			.gt("stock", 0)

			.update();

		if(!success)

		{

			log.error("库存不足");

			return;

		}

		save(voucherOrder);

	}



	@Override

	public void handleAsyncSeckillOrder(VoucherOrder voucherOrder) {

		handlerVoucherOrder(voucherOrder);

	}

	

	

	

	//@Override

	//public Result seckillVoucher(Long voucherId)

	//{

	//	//1.根据id查询秒杀优惠劵

	//	SeckillVoucher seckillVoucher = seckillVoucherService.getById(voucherId);

	//	//2.判断秒杀是否开始

	//

	//	if(seckillVoucher.getBeginTime().isAfter(LocalDateTime.now()))

	//	{

	//		return Result.fail("秒杀尚未开始");

	//	}

	//	//3.判断秒杀是否结束

	//

	//	if(seckillVoucher.getEndTime().isBefore(LocalDateTime.now()))

	//	{

	//		return Result.fail("秒杀已结束");

	//	}

	//	//4.判断库存是否充足

	//	if(seckillVoucher.getStock() < 1)

	//	{

	//		return Result.fail("库存不足");

	//	}

	//	Long userId = UserHolder.getUser().getId();

	//	//创建锁对象

	//	//SimpleRedisLock lock = new SimpleRedisLock("order:" + userId,stringRedisTemplate);

	//	RLock lock = redissonClient.getLock("lock:order:" + userId);

	//	//获取锁

	//	boolean isLock = lock.tryLock();

	//	if(!isLock)

	//	{

	//		//获取锁失败，返回失败

	//		return Result.fail("不允许重复下单");

	//	}

	//	//获取代理对象（事务）

	//	try

	//	{

	//		IVoucherOrderService proxy = (IVoucherOrderService)AopContext.currentProxy();

	//		return proxy.createVoucherOrder(voucherId);

	//	}finally

	//	{

	//		lock.unlock();

	//	}

	//

	//}

	//@Transactional(rollbackFor = Exception.class)

	//public  Result createVoucherOrder(Long voucherId)

	//{

	//	//5.判斷用户是否已经购买过

	//	Long userId = UserHolder.getUser().getId();

	//

	//	Integer count = query().eq("user_id",userId).eq("voucher_id",voucherId).count();

	//	if(count > 0)

	//	{

	//		return Result.fail("用户已经购买过");

	//	}

	//	//6.扣减库存

	//	boolean success = seckillVoucherService.update()

	//		.setSql("stock = stock - 1")

	//		.eq("voucher_id", voucherId)

	//		.gt("stock", 0)

	//		.update();

	//	if(!success)

	//	{

	//		return Result.fail("库存不足");

	//	}

	//	//7.创建订单

	//	VoucherOrder voucherOrder = new VoucherOrder();

	//	//7.1.生成订单id

	//	Long orderId = redisIDWorker.nextId("order");

	//	voucherOrder.setId(orderId);

	//	//7.2 设置用户id

	//	voucherOrder.setUserId(userId);

	//	//7.3 设置代金券id

	//	voucherOrder.setVoucherId(voucherId);

	//	save(voucherOrder);

	//	//8.返回订单id

	//	return Result.ok(orderId);

	//

	//}

}
