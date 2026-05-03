package com.hmdp;

import com.hmdp.entity.Shop;
import com.hmdp.service.IShopService;
import com.hmdp.service.impl.ShopServiceImpl;
import com.hmdp.utils.CacheClient;
import com.hmdp.utils.RedisConstants;
import com.hmdp.utils.RedisIDWorker;
import lombok.extern.java.Log;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@SpringBootTest
class HmDianPingApplicationTests {
	@Autowired
	private ShopServiceImpl shopService;
	
	@Autowired
	private CacheClient cacheClient;

	@Autowired
	private RedisIDWorker redisIDWorker;
	
	@Autowired
	private StringRedisTemplate stringRedisTemplate;
	
	private ExecutorService ex = Executors.newFixedThreadPool(500);
	@Test
	void testSave() throws InterruptedException
	{
		Shop shop = shopService.getById(1L);
		cacheClient.setWithLogicExpire(RedisConstants.CACHE_SHOP_KEY +1L,shop,10L,TimeUnit.SECONDS);
	}
	
	
	@Test
	void testId() throws InterruptedException
	{
		CountDownLatch countDownLatch = new CountDownLatch(300);
		Runnable task = () -> {
			for(int i = 0; i < 100; i++)
			{
				Long Id = redisIDWorker.nextId("order");
				System.out.println("Id = " + Id);
			}
			countDownLatch.countDown();
		};
		long begin = System.currentTimeMillis();

		for(int i = 0; i < 300; i++)
		{
			ex.submit(task);
		}
		countDownLatch.await();
		long end = System.currentTimeMillis();
		System.out.println("time = " + (end - begin));
	}
	@Test
	void loadShopDataToRedis()
	{
		//1.查询店铺信息
		List<Shop> lists = shopService.list();
		//2.将店铺按照typeId进行分组
		Map<Long,List<Shop>> map = lists.stream().collect(Collectors.groupingBy(Shop :: getTypeId));
		//3.写入redis，将typeId作为key，存入位置坐标和店铺id
		for(Map.Entry<Long,List<Shop>> entry : map.entrySet())
		{
			//3.1获取typeId
			Long typeId = entry.getKey();
			String key = RedisConstants.SHOP_GEO_KEY + typeId;
			//3.2 获取相同类型的店铺的信息
			List<Shop> value = entry.getValue();
			List<RedisGeoCommands.GeoLocation<String>> iterable = new ArrayList<>(value.size());
			for(Shop shop : value)
			{
				iterable.add(new RedisGeoCommands.GeoLocation<>(
					shop.getId().toString(),
					new Point(shop.getX(),shop.getY())
				));
				//stringRedisTemplate.opsForGeo().add(key,new Point(shop.getX(),shop.getY()),shop.getId().toString());
			}
			stringRedisTemplate.opsForGeo().add(key,iterable);
		}
	}
	
	@Test
	void testHyperLogLog()
	{
		String[] values = new String[1000];
		int j;
		for(int i = 0; i < 1000000; i++)
		{
			j = i % 1000;
			values[j] = "user_" + i;
			if(j == 999)
			{
				stringRedisTemplate.opsForHyperLogLog().add("hl1",values);
			}
		}
		long count = stringRedisTemplate.opsForHyperLogLog().size("hl1");
		
	}
}
