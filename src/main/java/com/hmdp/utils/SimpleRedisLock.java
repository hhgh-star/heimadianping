package com.hmdp.utils;

import cn.hutool.core.lang.UUID;
import cn.hutool.core.util.BooleanUtil;
import com.hmdp.service.impl.ILock;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import java.util.Collections;
import java.util.concurrent.TimeUnit;

/**
 * @Project hm-dianping
 * @Author 房毅鹏
 * @Create 2026-02-11 14:16:11
 * @Description
 */
public class SimpleRedisLock implements ILock
{
	private String name;
	private StringRedisTemplate stringRedisTemplate;
	
	private static final String KEY_PREFIX = "lock:";
	
	private static final String ID_PREFIX = UUID.randomUUID().toString(true)+"-";
	
	private static final DefaultRedisScript unlock_script;
	static
	{
		unlock_script = new DefaultRedisScript<>();
		unlock_script.setLocation(new ClassPathResource("unlock.lua"));
		unlock_script.setResultType(Long.class);
	}
	
	public SimpleRedisLock(String name,StringRedisTemplate stringRedisTemplate)
	{
		this.stringRedisTemplate = stringRedisTemplate;
		this.name = name;
	}
	@Override
	public boolean tryLock(long timeoutSec)
	{
		//获取当前线程id
		String ThreadId = ID_PREFIX + Thread.currentThread().getId();
		//获取锁
		Boolean success = stringRedisTemplate.opsForValue()
			.setIfAbsent(KEY_PREFIX + name,ThreadId,timeoutSec,TimeUnit.SECONDS);
		return Boolean.TRUE.equals(success);
	}
	
	@Override
	public void unLock()
	{
		//调用lua脚本
		stringRedisTemplate.execute(
			unlock_script,
			Collections.singletonList(KEY_PREFIX + name),
			ID_PREFIX + Thread.currentThread().getId()
		);
	}
	
	//@Override
	//public void unLock()
	//{
	//	//获取当前线程id
	//	String ThreadId = ID_PREFIX + Thread.currentThread().getId();
	//	String id = stringRedisTemplate.opsForValue().get(KEY_PREFIX + name);
	//	if(ThreadId.equals(id)){
	//		//释放锁
	//		stringRedisTemplate.delete(KEY_PREFIX + name);
	//	}
	//}

}
