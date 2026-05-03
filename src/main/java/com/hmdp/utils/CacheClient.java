package com.hmdp.utils;

import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.hmdp.dto.Result;
import com.hmdp.entity.Shop;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import static com.hmdp.utils.RedisConstants.CACHE_NULL_TTL;

/**
 * @Project hm-dianping
 * @Author 房毅鹏
 * @Create 2026-02-05 17:38:41
 * @Description
 */
@Component
public class CacheClient
{
	private final StringRedisTemplate stringRedisTemplate;
	
	public CacheClient(StringRedisTemplate stringRedisTemplate)
	{
		this.stringRedisTemplate = stringRedisTemplate;
	}
	
	/**
	 * @Description
	 * 将任意java对象序列化为json并存储在redis的String类型的key中，并可以设置过期时间
	 */
	public void set(String key,Object value,Long time,TimeUnit unit)
	{
		stringRedisTemplate.opsForValue().set(key,JSONUtil.toJsonStr(value),time, unit);
	}
	
	/**
	 * @Description
	 * 将任意java对象序列化为json并存储在redis的String类型的key中，并且设置逻辑过期时间，用来解决缓存击穿问题
	 */
	public void setWithLogicExpire(String key,Object value,Long time,TimeUnit unit)
	{
		RedisData redisData = new RedisData();
		redisData.setData(value);
		redisData.setExpireTime(LocalDateTime.now().plusSeconds(unit.toSeconds(time)));
		
		stringRedisTemplate.opsForValue().set(key,JSONUtil.toJsonStr(redisData));
	}
	
	/**
	 * @Description 根据指定的key查询缓存，并反序列化为指定类型，利用缓存空置的方法解决缓存穿透问题
	 */
	public <R,ID> R queryWithPassThrough(
		String keyPrefix,ID id,Class<R> type,Function<ID,R> dbFallback,Long time,TimeUnit unit)
	{
		//1.根据id从redis缓存查询
		String key = keyPrefix + id;
		String json = stringRedisTemplate.opsForValue().get(key);
		//2.判断是否存在
		if(StrUtil.isNotBlank(json))
		{
			//2.1 存在，直接返回
			return JSONUtil.toBean(json, type);
		}
		//2.2 判断命中的是否为空值
		if(json != null)
		{
			//2.3 为空值，返回错误
			return null;
		}
		//3.为空，从数据库查询
		R r = dbFallback.apply(id);
		//4.是否为空
		if(r == null)
		{
			//5.为空，将空值写入redis，防止缓存穿透，并返回错误
			stringRedisTemplate.opsForValue().set(key, "",CACHE_NULL_TTL, TimeUnit.MINUTES);
			return null;
		}
		//6.不为空，先写入redis，然后在返回
		this.set(key, r,time,unit);
		return r;
	}
	
	private static final ExecutorService CACHE_REBUILD_EXECUTOR = Executors.newFixedThreadPool(10);
	
	public <R,ID> R queryWithLogicExpire(
		String keyPrefix,ID id,Class<R> type,Function<ID,R> dbFallback,Long time,TimeUnit unit)
	{
		//1.根据id从redis缓存查询
		String key = keyPrefix + id;
		String json = stringRedisTemplate.opsForValue().get(key);
		//2.判断是否为空
		if(StrUtil.isBlank(json))
		{
			//3.为空，返回null
			return null;
		}
		//4.命中，将json反序列化为 shop
		RedisData redisData = JSONUtil.toBean(json,RedisData.class);
		 R r = JSONUtil.toBean((JSONObject)redisData.getData(),type);
		LocalDateTime expireTime = redisData.getExpireTime();
		//5.判断是否过期
		if(expireTime.isAfter(LocalDateTime.now()))
		{
			//5.1 未过期，直接返回
			return r;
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
			r = JSONUtil.toBean((JSONObject)redisData.getData(),type);
			expireTime = redisData.getExpireTime();
			if(expireTime.isAfter(LocalDateTime.now()))
			{
				//6.3.2 未过期，直接返回
				return r;
			}
			//6.4 获取锁成功并且缓存过期，开启新线程，进行缓存重建
			CACHE_REBUILD_EXECUTOR.submit(() ->{
				//重建缓存
				try
				{
					R result = dbFallback.apply(id);
					this.setWithLogicExpire(key,result,time,unit);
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
		return r;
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
}
