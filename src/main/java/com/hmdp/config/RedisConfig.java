package com.hmdp.config;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/**
 * Redisson 与 {@code spring.redis.*} 使用同一套地址，避免与 Lettuce 不一致。
 */
@Configuration
public class RedisConfig {

	@Bean
	public RedissonClient redissonClient(
			@Value("${spring.data.redis.host:${spring.redis.host:localhost}}") String host,
			@Value("${spring.data.redis.port:${spring.redis.port:6379}}") int port,
			@Value("${spring.data.redis.password:${spring.redis.password:}}") String password) {
		Config config = new Config();
		var server = config.useSingleServer().setAddress("redis://" + host + ":" + port);
		if (StringUtils.hasText(password)) {
			server.setPassword(password);
		}
		return Redisson.create(config);
	}
}
