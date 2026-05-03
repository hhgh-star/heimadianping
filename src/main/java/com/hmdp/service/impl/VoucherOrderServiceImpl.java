package com.hmdp.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.hmdp.dto.Result;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.mapper.VoucherOrderMapper;
import com.hmdp.service.ISeckillVoucherService;
import com.hmdp.service.IVoucherOrderService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.utils.RedisIDWorker;
import com.hmdp.utils.UserHolder;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.aop.framework.AopContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.connection.stream.StreamReadOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import javax.annotation.PostConstruct;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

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
	
	private static final ExecutorService SECKILL_ORDER_EXECUTOR = Executors.newSingleThreadExecutor();
	
	private static final DefaultRedisScript<Long> seckill_script;
	static
	{
		seckill_script = new DefaultRedisScript<>();
		seckill_script.setLocation(new ClassPathResource("seckill.lua"));
		seckill_script.setResultType(Long.class);
	}
	private IVoucherOrderService proxy;
	@PostConstruct
	private void init()
	{
		SECKILL_ORDER_EXECUTOR.submit(new VoucherOrderHandler());
	}
	
	private class VoucherOrderHandler implements Runnable
	{
		String queueName = "stream.orders";
		@Override
		public void run()
		{
			while(true)
			{
				try
				{
					//1.从消息队列中获取订单信息 xreadgroup group g1 c1 count 1 block 2000 streams stream.orders >
					List<MapRecord<String,Object,Object>> list = stringRedisTemplate.opsForStream().read(
						Consumer.from("g1","c1"),
						StreamReadOptions.empty().count(1).block(Duration.ofSeconds(2)),
						StreamOffset.create(queueName,ReadOffset.lastConsumed()));
					//2.判断消息是否获取成功
					if(list == null || list.isEmpty())
					{
						//2.1 没有成功，说明消息队列中没有消息，继续获取
						continue;
					}
					//2.2成功，创建订单
					MapRecord<String,Object,Object> orderMapRecord = list.get(0);
					Map<Object,Object> orderMap = orderMapRecord.getValue();
					VoucherOrder voucherOrder = BeanUtil.fillBeanWithMap(orderMap,new VoucherOrder(),true);
					handlerVoucherOrder(voucherOrder);
					//3.ack确认 sack stream.orders g1 id
					stringRedisTemplate.opsForStream().acknowledge(queueName,"g1",orderMapRecord.getId());
				}catch(Exception e)
				{
					log.error("订单处理异常",e);
					handlePendingList();
				}
			}
		}
		
		private void handlePendingList()
		{
			while(true)
			{
				try
				{
					//1.从pendinglist中获取未处理成功的订单信息 xreadgroup group g1 c1 count 1 block 2000 streams stream.orders 0
					List<MapRecord<String,Object,Object>> list = stringRedisTemplate.opsForStream().read(
						Consumer.from("g1","c1"),
						StreamReadOptions.empty().count(1),
						StreamOffset.create(queueName,ReadOffset.from("0"))
					);
					//2.判断消息是否获取成功
					if(list == null || list.isEmpty())
					{
						//2.1 没有成功，说明pendinglist没有异常消息，结束循环
						break;
					}
					//2.2成功，创建订单
					MapRecord<String,Object,Object> orderMapRecord = list.get(0);
					Map<Object,Object> orderMap = orderMapRecord.getValue();
					VoucherOrder voucherOrder = BeanUtil.fillBeanWithMap(orderMap,new VoucherOrder(),true);
					handlerVoucherOrder(voucherOrder);
					//3.ack确认 sack stream.orders g1 id
					stringRedisTemplate.opsForStream().acknowledge(queueName,"g1",orderMapRecord.getId());
				}catch(Exception e)
				{
					log.error("订单处理异常",e);
					try
					{
						Thread.sleep(20);
					}
					catch(InterruptedException ex)
					{
						ex.printStackTrace();
					}
				}
			}
		}
	}
	
	private void handlerVoucherOrder(VoucherOrder voucherOrder)
	{
		//创建锁对象
		RLock lock = redissonClient.getLock("lock:order:" + voucherOrder.getUserId());
		//获取锁
		boolean isLock = lock.tryLock();
		if(!isLock)
		{
			//获取锁失败，返回失败
			log.error("不允许重复购买");
		}
		//获取代理对象（事务）
		try
		{
			proxy.createVoucherOrder(voucherOrder);
		}finally
		{
			lock.unlock();
		}
	}
	
	@Override
	public Result seckillVoucher(Long voucherId)
	{
		//获取当前用户id
		Long userId = UserHolder.getUser().getId();
		//生成订单id
		Long orderId = redisIDWorker.nextId("order");
		//1.执行lua脚本
		Long result = stringRedisTemplate.execute(
			 seckill_script,
			 Collections.emptyList(),
			 voucherId.toString(),userId.toString(),String.valueOf(orderId)
		);
		//2.判断结果是否为0
		int r = result.intValue();
		if(r !=0)
		{
			//2.1 不为0，返回错误信息
			return Result.fail(r == 1 ? "库存不足" : "不能重复下单");
		}
		//3.获取代理对象
		proxy = (IVoucherOrderService)AopContext.currentProxy();
		//4.返回订单id
		return Result.ok(orderId);
	}
	
	@Override
	@Transactional
	public void createVoucherOrder(VoucherOrder voucherOrder)
	{
		//5.判斷用户是否已经购买过
		Long userId = voucherOrder.getUserId();
		Integer count = query().eq("user_id",userId).eq("voucher_id",voucherOrder.getVoucherId()).count();
		if(count > 0)
		{
			log.error("用户已经购买过");
			return;
		}
		//6.扣减库存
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
		//7.创建订单
		save(voucherOrder);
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
