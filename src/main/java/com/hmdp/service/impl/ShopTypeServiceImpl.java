package com.hmdp.service.impl;

import cn.hutool.core.collection.CollectionUtil;
import cn.hutool.json.JSONUtil;
import com.hmdp.dto.Result;
import com.hmdp.entity.ShopType;
import com.hmdp.mapper.ShopTypeMapper;
import com.hmdp.service.IShopTypeService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.utils.RedisConstants;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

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
public class ShopTypeServiceImpl extends ServiceImpl<ShopTypeMapper, ShopType> implements IShopTypeService {
	
	@Autowired
	private StringRedisTemplate stringRedisTemplate;
	@Override
	public Result getTypeList()
	{
		//1.从redis缓存中查询
		String key = RedisConstants.CACHE_SHOP_TYPE_KEY;
		List<String> shopTypeString = stringRedisTemplate.opsForList().range(key,0,-1);
		//2.判断缓存中是否有数据
		if(CollectionUtil.isNotEmpty(shopTypeString))
		{
			//3.有数据，转为对象集合
			List<ShopType> shopTypeList = JSONUtil.toList(shopTypeString.toString(),ShopType.class);
			//进行排序
			Collections.sort(shopTypeList, (o1, o2) -> o1.getSort() - o2.getSort());
			return Result.ok(shopTypeList);
		}
		//3.没有，从数据库中查询
		List<ShopType> shopTypes = query().orderByAsc("sort").list();
		//4.是否为空
		if(CollectionUtil.isEmpty(shopTypes))
		{
			//5.没有，返回错误
			return Result.fail("店铺类型不存在");
		}
		//6.不为空，写入redis，在返回
		// 将 ShopType 列表转换为 JSON 字符串列表
		List<String> shopTypeJsonList = shopTypes.stream()
			.map(JSONUtil::toJsonStr)
			.collect(Collectors.toList());

		// 存入 Redis
		stringRedisTemplate.opsForList().rightPushAll(key, shopTypeJsonList);


		return Result.ok(shopTypes);
		

	}
}
