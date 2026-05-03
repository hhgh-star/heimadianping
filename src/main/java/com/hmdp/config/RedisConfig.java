package com.hmdp.config;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * @Project hm-dianping
 * @Author 房毅鹏
 * @Create 2026-02-11 18:58:41
 * @Description
 */
@Configuration
public class RedisConfig
{
	@Bean
	public RedissonClient redissonClient()
	{
		//创建配置类
		Config config = new Config();
		//添加redis地址，这里添加了单点的地址，也可以使用config.useClusterServers()添加集群地址
		config.useSingleServer().setAddress("redis://192.168.149.3:6379").setPassword("fyp582743");
		//创建客户端
		return Redisson.create(config);
	}
	
}
