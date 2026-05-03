package com.hmdp.utils;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * @Project hm-dianping
 * @Author 房毅鹏
 * @Create 2026-02-10 10:14:02
 * @Description
 */
@Component
public class RedisIDWorker
{
	private static final long BEGIN_TIMESTAMP = 1770681600L;
	
	private static final long COUNT_BITS = 32;
	
	private StringRedisTemplate stringRedisTemplate;
	
	public RedisIDWorker(StringRedisTemplate stringRedisTemplate)
	{
		this.stringRedisTemplate = stringRedisTemplate;
	}
	public Long nextId(String keyPrefix)
	{
		//1.生成时间戳
		LocalDateTime now = LocalDateTime.now();
		long nowSecond = now.toEpochSecond(ZoneOffset.UTC);
		long timestamp = nowSecond - BEGIN_TIMESTAMP;
		
		//2.生成序列号
		//2.1 获取当前日期,精确到天
		String format = now.format(DateTimeFormatter.ofPattern("yyyy:MM:dd"));
		//2.2 自增
		Long count = stringRedisTemplate.opsForValue().increment("icr:" + keyPrefix + ":" + format);
		//3.拼接
		return timestamp << COUNT_BITS | count;
	}
	
}
