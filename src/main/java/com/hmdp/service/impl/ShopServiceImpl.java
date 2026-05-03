package com.hmdp.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hmdp.dto.Result;
import com.hmdp.entity.Shop;
import com.hmdp.mapper.ShopMapper;
import com.hmdp.service.IShopService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.utils.CacheClient;
import com.hmdp.utils.RedisConstants;
import com.hmdp.utils.RedisData;
import com.hmdp.utils.SystemConstants;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.geo.Distance;
import org.springframework.data.geo.GeoResult;
import org.springframework.data.geo.GeoResults;
import org.springframework.data.redis.connection.RedisGeoCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.domain.geo.GeoReference;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import static com.hmdp.utils.RedisConstants.CACHE_SHOP_KEY;
import static com.hmdp.utils.RedisConstants.CACHE_SHOP_TTL;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Slf4j
@Service
public class ShopServiceImpl extends ServiceImpl<ShopMapper, Shop> implements IShopService {
	@Autowired
	private StringRedisTemplate stringRedisTemplate;
	@Autowired
	private CacheClient cacheClient;
	@Override
	public Result selectById(Long id)
	{
		//解决缓存穿透
		//Shop shop = cacheClient.queryWithPassThrough(CACHE_SHOP_KEY,id,Shop.class,this :: getById,CACHE_SHOP_TTL,TimeUnit.MINUTES);
		//互斥锁解决缓存击穿
		//Shop shop = selectWithMutex(id);
		//逻辑过期解决缓存击穿
		Shop shop = cacheClient.
			queryWithLogicExpire(CACHE_SHOP_KEY,id,Shop.class,this :: getById,20L,TimeUnit.SECONDS);
		if(shop == null)
		{
			return Result.fail("店铺不存在");
		}
		return Result.ok(shop);
	}
	
	private static final ExecutorService CACHE_REBUILD_EXECUTOR = Executors.newFixedThreadPool(10);
	
	public Shop selectWithLogicExpire(Long id)
	{
		//1.根据id从redis缓存查询
		String key = RedisConstants.CACHE_SHOP_KEY + id;
		String json = stringRedisTemplate.opsForValue().get(key);
		//2.判断是否为空
		if(StrUtil.isBlank(json))
		{
			//3.为空，返回null
			return null;
		}
		//4.命中，将json反序列化为 shop
		RedisData redisData = JSONUtil.toBean(json,RedisData.class);
		Shop shop = JSONUtil.toBean((JSONObject)redisData.getData(),Shop.class);
		LocalDateTime expireTime = redisData.getExpireTime();
		//5.判断是否过期
		if(expireTime.isAfter(LocalDateTime.now()))
		{
			//5.1 未过期，直接返回
			return shop;
		}
		//6. 已经过期，需要缓存重建
		//6.1 获取互斥锁
		String LockKey = RedisConstants.LOCK_SHOP_KEY+id;
		boolean isLock = tryLock(LockKey);
		//6.2 判断是否获取锁成功
		if(isLock)
		{
			//6.3 成功，先判断缓存是否过期
			json = stringRedisTemplate.opsForValue().get(key);
			//6.3.1命中，将json反序列化为 shop
			redisData = JSONUtil.toBean(json,RedisData.class);
			shop = JSONUtil.toBean((JSONObject)redisData.getData(),Shop.class);
			expireTime = redisData.getExpireTime();
			if(expireTime.isAfter(LocalDateTime.now()))
			{
				//6.3.2 未过期，直接返回
				return shop;
			}
			//6.4 获取锁成功并且缓存过期，开启新线程，进行缓存重建
			CACHE_REBUILD_EXECUTOR.submit(() ->{
				//重建缓存
				try
				{
					saveShopToRedis(id,20L);
				}catch(Exception e)
				{
					throw new RuntimeException(e);
				}finally
				{
					//释放锁
					unLock(LockKey);
				}
			});
		}
		
		//6.5 返回过期数据
		return shop;
	}
	
	
	public Shop selectWithMutex(Long id)
	{
		//1.根据id从redis缓存查询
		String key = RedisConstants.CACHE_SHOP_KEY + id;
		Map<Object,Object> shopMap = stringRedisTemplate.opsForHash().entries(key);
		//2.判断是否为空
		if(!shopMap.isEmpty() )
		{
			//检查是否为空对象
			if(shopMap.containsKey("_null"))
			{
				return null;
			}
			//3.不为空，直接返回
			return BeanUtil.fillBeanWithMap(shopMap,new Shop(),false) ;
		}
		//4.获取锁
		String Lockkey = RedisConstants.LOCK_SHOP_KEY + id;
		boolean isLock = tryLock(Lockkey);
		Shop shop = null;
		//4.1 获取锁失败，休眠，并重试
		try
		{
			if(!isLock)
			{
				Thread.sleep(50);
				return selectWithMutex(id);
			}
			//4.2 获取锁成功，判断缓存有没有数据
			shopMap = stringRedisTemplate.opsForHash().entries(key);
			//4.3.判断是否为空
			if(!shopMap.isEmpty())
			{
				//检查是否为空对象
				if(shopMap.containsKey("_null"))
				{
					return null;
				}
				//4.4 不为空，直接返回
				return BeanUtil.fillBeanWithMap(shopMap,new Shop(),false);
			}
			//4.5 缓存重建
			shop = getById(id);
			//5.是否为空
			if(shop == null)
			{
				//6.为空，将空值写入redis，防止缓存穿透，并返回错误
				Map<String,String> nullMap = new HashMap<>();
				nullMap.put("_null","true");
				stringRedisTemplate.opsForHash().putAll(key,nullMap);
				stringRedisTemplate.expire(key,RedisConstants.CACHE_NULL_TTL,TimeUnit.MINUTES);
				return null;
			}
			//7.不为空，先写入redis，然后在返回
			Map<String,String> stringMap = null;
			stringMap = new HashMap<String,String>();
			Map<String,Object> map = BeanUtil.beanToMap(shop);
			for(Map.Entry<String,Object> entry : map.entrySet())
			{
				Object value = entry.getValue();
				stringMap.put(entry.getKey(),value == null ? "" : value.toString());
			}
			stringRedisTemplate.opsForHash().putAll(key,stringMap);
			stringRedisTemplate.expire(key,CACHE_SHOP_TTL,TimeUnit.MINUTES);
		}catch(Exception e)
		{
			throw new RuntimeException(e);
		}finally
		{
			//8.释放锁
			unLock(Lockkey);
		}
		
		return shop;
	}
	
	private boolean tryLock(String Lockkey)
	{
		Boolean aBoolean = stringRedisTemplate.opsForValue().setIfAbsent(Lockkey,"1",10,TimeUnit.SECONDS);
		boolean boolen = BooleanUtil.isTrue(aBoolean);
		return boolen;
	}
	
	private void unLock(String Lockkey)
	{
		stringRedisTemplate.delete(Lockkey);
	}
	
	public void saveShopToRedis(Long id,Long expireTime) throws InterruptedException
	{
		//1.从数据库查询
		String key = RedisConstants.CACHE_SHOP_KEY + id;
		Shop shop = getById(id);
		Thread.sleep(200);
		//2.封装逻辑过期时间
		RedisData redisData = new RedisData();
		redisData.setData(shop);
		redisData.setExpireTime(LocalDateTime.now().plusSeconds(expireTime));
		//3.保存到redis
		stringRedisTemplate.opsForValue().set(key,JSONUtil.toJsonStr(redisData));
		
	}
	
	
	
	public Shop selectWitnPassThrough(Long id)
	{
		//1.根据id从redis缓存查询
		String key = RedisConstants.CACHE_SHOP_KEY + id;
		Map<Object,Object> shopMap = stringRedisTemplate.opsForHash().entries(key);
		//2.判断是否为空
		if(!shopMap.isEmpty() )
		{
			//检查是否为空对象
			String value = String.valueOf(shopMap.get("_null"));
			if("true".equals(value))
			{
				return null;
			}
			//3.不为空，直接返回
			Shop shopQuery = BeanUtil.fillBeanWithMap(shopMap,new Shop(),false);
			return shopQuery;
		}
		//4.为空，从数据库查询
		Shop shop = getById(id);
		//5.是否为空
		if(shop == null)
		{
			//6.为空，将空值写入redis，防止缓存穿透，并返回错误
			Map<String,String> nullMap = new HashMap<>();
			nullMap.put("_null","true");
			stringRedisTemplate.opsForHash().putAll(key,nullMap);
			stringRedisTemplate.expire(key,RedisConstants.CACHE_NULL_TTL,TimeUnit.MINUTES);
			return null;
		}
		//7.不为空，先写入redis，然后在返回
		Map<String,String> stringMap = null;
		try
		{
			stringMap = new HashMap<String,String>();
			Map<String,Object> map = BeanUtil.beanToMap(shop);
			for(Map.Entry<String,Object> entry : map.entrySet())
			{
				Object value = entry.getValue();
				stringMap.put(entry.getKey(),value == null ? "" : value.toString());
			}
		}
		catch(Exception e)
		{
			log.error("写入redis失败,key:{}",key,e);
		}
		stringRedisTemplate.opsForHash().putAll(key,stringMap);
		stringRedisTemplate.expire(key,CACHE_SHOP_TTL,TimeUnit.MINUTES);
		return shop;
	}
	
	
	
	@Override
	@Transactional(rollbackFor = Exception.class)
	public Result updateBy(Shop shop)
	{
		Long id = shop.getId();
		if(id == null)
		{
			return Result.fail("店铺id不能为空");
		}
		//1.修改数据库
		updateById(shop);
		//2.删除redis缓存
		stringRedisTemplate.delete(RedisConstants.CACHE_SHOP_KEY+id);
		return Result.ok();
	}
	
	@Override
	public Result queryShopByType(Integer typeId,Integer current,Double x,Double y)
	{
		//1.判断是否需要根据位置查询
		if(x == null || y == null)
		{
			//1.1 不需要，直接从数据库查
			Page<Shop> page = query()
				.eq("type_id",typeId)
				.page(new Page<>(current,SystemConstants.DEFAULT_PAGE_SIZE));
			return Result.ok(page.getRecords());
		}
		//2.计算分页参数
		int from = (current - 1) * SystemConstants.DEFAULT_PAGE_SIZE;
		int end = current * SystemConstants.DEFAULT_PAGE_SIZE;
		//3.需要，根据typeId从redis缓存中查
		String key = RedisConstants.SHOP_GEO_KEY + typeId;
		GeoResults<RedisGeoCommands.GeoLocation<String>> search = stringRedisTemplate.opsForGeo()
			.search(
				key,
				GeoReference.fromCoordinate(x,y),
				new Distance(5000),
				RedisGeoCommands.GeoSearchCommandArgs.newGeoSearchArgs().includeDistance().limit(end)
			);
		//4.解析数据
		if(search == null)
		{
			return Result.ok(Collections.emptyList());
		}
		List<GeoResult<RedisGeoCommands.GeoLocation<String>>> list = search.getContent();
		if(list.size() <= from)
		{
			return Result.ok(Collections.emptyList());
		}
		//4.1 截取from-end
		List<Long> ids = new ArrayList<>(list.size());
		Map<Long,Distance> map = new HashMap<>(list.size());
		list.stream().skip(from).forEach(result  -> {
			//4.2 获取店铺id
			String shopIdStr = result.getContent().getName();
			ids.add(Long.valueOf(shopIdStr));
			//4.3 获取距离
			Distance distance = result.getDistance();
			map.put(Long.valueOf(shopIdStr),distance);
		});
		//5.根据店铺id查询店铺信息
		String idStr = StrUtil.join(",",ids);
		List<Shop> shops = query().in("id",ids).last("ORDER BY FIELD(id," + idStr + ")").list();
		for(Shop shop : shops)
		{
			shop.setDistance(map.get(shop.getId()).getValue());
		}
		return Result.ok(shops);
	}
}
