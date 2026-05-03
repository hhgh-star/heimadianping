package com.hmdp.service.impl;

import cn.hutool.core.bean.BeanUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.hmdp.dto.Result;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.Follow;
import com.hmdp.mapper.FollowMapper;
import com.hmdp.service.IFollowService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.service.IUserService;
import com.hmdp.utils.RedisConstants;
import com.hmdp.utils.UserHolder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class FollowServiceImpl extends ServiceImpl<FollowMapper, Follow> implements IFollowService {
	@Autowired
	private StringRedisTemplate stringRedisTemplate;
	
	@Autowired
	private IUserService userService;
	
	@Override
	@Transactional(rollbackFor = Exception.class)
	public Result follow(Long followUserId,Boolean isFollow)
	{
		//1.获取当前用户id
		Long userId = UserHolder.getUser().getId();
		String key = "follows:" + userId;
		//1.判断是关注还是取消关注
		if(isFollow)
		{
			// 2.关注，插入数据
			Follow follow = new Follow();
			follow.setFollowUserId(followUserId);
			follow.setUserId(userId);
			boolean isSuccess = save(follow);
			//3.判断是否成功
			if(isSuccess)
			{
				//4.成功，加入redis集合
				stringRedisTemplate.opsForSet().add(key,followUserId.toString());
			}
		}else {
			//3.取消关注，删除数据 delete from tb_follow where user_id = ? and follow_user_id = ?
			LambdaQueryWrapper<Follow> queryWrapper = new LambdaQueryWrapper<>();
			queryWrapper.eq(Follow::getUserId,userId).eq(Follow::getFollowUserId,followUserId);
			boolean isSuccess = remove(queryWrapper);
			if(isSuccess)
			{
				//把关注用户的id从redis缓存中移除
				stringRedisTemplate.opsForSet().remove(key,followUserId.toString());
			}
		}
		return Result.ok();
	}
	
	@Override
	public Result isFollow(Long followUserId)
	{
		//1.获取当前用户id
		Long userId = UserHolder.getUser().getId();
		//2.查询用户是否关注
		Integer count = query().eq("user_id",userId).eq("follow_user_id",followUserId).count();
		return Result.ok(count > 0);
	}
	
	@Override
	public Result followCommons(Long id)
	{
		//1.获取当前用户的id
		Long userId = UserHolder.getUser().getId();
		String key = "follows:" + userId;
		//2.求交集
		String key2 = "follows:" + id;
		Set<String> intersect = stringRedisTemplate.opsForSet().intersect(key,key2);
		if(intersect == null || intersect.isEmpty())
		{
			return Result.ok(Collections.emptyList());
		}
		List<Long> ids = intersect.stream().map(Long :: valueOf).collect(Collectors.toList());
		List<UserDTO> userDTOS = userService.listByIds(ids)
			.stream()
			.map(user -> BeanUtil.copyProperties(user,UserDTO.class))
			.collect(Collectors.toList());
		return Result.ok(userDTOS);
	}
}
