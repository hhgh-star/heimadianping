package com.hmdp.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.hmdp.dto.Result;
import com.hmdp.dto.ScrollResult;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.Blog;
import com.hmdp.entity.Follow;
import com.hmdp.entity.User;
import com.hmdp.mapper.BlogMapper;
import com.hmdp.service.IBlogService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.service.IFollowService;
import com.hmdp.service.IUserService;
import com.hmdp.utils.RedisConstants;
import com.hmdp.utils.SystemConstants;
import com.hmdp.utils.UserHolder;
import com.sun.xml.internal.ws.policy.privateutil.PolicyUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.stereotype.Service;
import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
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
public class BlogServiceImpl extends ServiceImpl<BlogMapper, Blog> implements IBlogService {
	
	@Resource
	private IUserService userService;
	
	@Autowired
	private IFollowService followService;
	
	@Autowired
	private StringRedisTemplate stringRedisTemplate;
	@Override
	public Result queryHotBlog(Integer current)
	{
		// 查询
		Page<Blog> page = query()
			.orderByDesc("liked")
			.page(new Page<>(current, SystemConstants.MAX_PAGE_SIZE));
		// 获取当前页数据
		List<Blog> records = page.getRecords();
		// 查询用户
		records.forEach(blog -> {
			this.queryBlogUser(blog);
			this.isBlogLiked(blog);
		});
		return Result.ok(records);
	}
	
	@Override
	public Result queryBlogById(Long id)
	{
		//1.根据id查询博客内容
		Blog blog = getById(id);
		if (blog == null)
		{
			return Result.fail("笔记不存在!");
		}
		//2.获取blog有关的用户
		queryBlogUser(blog);
		isBlogLiked(blog);
		return Result.ok(blog);
	}
	
	private void isBlogLiked(Blog blog)
	{
		//1.获取当前用户的id
		UserDTO userDTO = UserHolder.getUser();
		if (userDTO == null)
		{
			//3.如果未登录，无需查询是否点赞
			return;
		}
		Long userId = userDTO.getId();
		//2.判断当前用户是否点赞
		String key = "blog:liked:" + blog.getId();
		Double score = stringRedisTemplate.opsForZSet().score(key,userId.toString());
		blog.setIsLike(score != null);
	}
	
	@Override
	public Result likeBlog(Long id)
	{
		//1.获取当前用户的id
		Long userId = UserHolder.getUser().getId();
		//2.判断当前用户是否点赞
		String key = RedisConstants.BLOG_LIKED_KEY+id;
		Double score = stringRedisTemplate.opsForZSet().score(key,userId.toString());
		//3.如果未点赞，可以点赞
		if(score == null)
		{
			//3.1 数据库点赞数+1
			boolean updateIncr = update().setSql("liked = liked + 1").eq("id",id).update();
			if(updateIncr)
			{
				//3.2 保存用户到redis的set集合
				stringRedisTemplate.opsForZSet().add(key,userId.toString(),System.currentTimeMillis());
			}
		}else{
			//4 如果已经点赞，取消点赞
			//4.1 数据库点赞数-1
			boolean updateDecr = update().setSql("liked = liked - 1").eq("id",id).update();
			//4.2 从redis的set集合移除用户
			if(updateDecr)
			{
				stringRedisTemplate.opsForZSet().remove(key,userId.toString());
			}
		}
		return Result.ok();
	}
	
	@Override
	public Result queryBlogLikes(Long id)
	{
		//1.获取top5的点赞用户
		String key = RedisConstants.BLOG_LIKED_KEY+id;
		Set<String> range = stringRedisTemplate.opsForZSet().range(key,0,4);
		if(range == null || range.isEmpty())
		{
			return Result.ok(Collections.emptyList());
		}
		//2.获取出用户的id
		List<Long> ids = range.stream().map(Long :: valueOf).collect(Collectors.toList());
		//3.根据id查询用户的信息
		String idStr = StrUtil.join(",",ids);
		List<User> users = userService.query().in("id",ids).last("ORDER BY FIELD(id," + idStr+")").list();
		List<UserDTO> userDTOS = users.stream()
			.map(user -> BeanUtil.copyProperties(user,UserDTO.class))
			.collect(Collectors.toList());
		return Result.ok(userDTOS);
	}
	
	@Override
	public Result queryBlogByUserId(Integer current,Long userId)
	{
		//根据用户查询
		Page<Blog> page = query().eq("user_id",userId)
			.page(new Page<>(current,SystemConstants.MAX_PAGE_SIZE));
		//获取当前页的数据
		List<Blog> records = page.getRecords();
		return Result.ok(records);
	}
	
	@Override
	public Result saveBlog(Blog blog)
	{
		// 1.获取登录用户
		UserDTO user = UserHolder.getUser();
		blog.setUserId(user.getId());
		// 2.保存探店博文
		boolean isSuccess = save(blog);
		//3.判断保存是否成功
		if(!isSuccess)
		{
			//3.1 失败
			return Result.fail("发布笔记失败！");
		}
		//4.成功
		// 4.1查询笔记作者的粉丝
		List<Follow> follows = followService.query().eq("follow_user_id",user.getId()).list();
		//4.2遍历粉丝集合
		for(Follow follow : follows)
		{
			//4.3获取粉丝id
			Long userId = follow.getUserId();
			//4.4推送笔记
			String key = RedisConstants.FEED_KEY+userId;
			stringRedisTemplate.opsForZSet().add(key,blog.getId().toString(),System.currentTimeMillis());
		}
		// 返回id
		return Result.ok(blog.getId());
	}
	
	@Override
	public Result queryBlogOfFollow(Long max,Integer offset)
	{
		//1.获取当前用户的id
		Long userId = UserHolder.getUser().getId();
		//2.根据id查询收件箱
		String key = RedisConstants.FEED_KEY+userId;
		Set<ZSetOperations.TypedTuple<String>> typedTuples = stringRedisTemplate.opsForZSet()
			.reverseRangeByScoreWithScores(key,0,max,offset,2);
		//3.判断是否为空
		if(typedTuples == null || typedTuples.isEmpty())
		{
			return Result.ok();
		}
		//4.解析数据，blogId，mintime(时间戳),offset
		List<Long> ids = new ArrayList<>(typedTuples.size());
		long minTime =0;
		int os = 1;
		for(ZSetOperations.TypedTuple<String> type : typedTuples)//5 4 4 4    4 3 3 2 2
		{
			//4.1 获取id
			String idStr = type.getValue();
			ids.add(Long.valueOf(idStr));
			//4.2获取成绩(时间戳)
			long score = type.getScore().longValue();
			if(minTime == score)
			{
				os++;
			}else
			{
				minTime = score;
				os = 1;
			}
		}
		//4.根据blogId查询blog
		String idStr = StrUtil.join(",",ids);
		List<Blog> blogs = query().in("id",ids).last("ORDER BY FIELD(id," + idStr+")").list();
		
		for(Blog blog : blogs)
		{
			//获取blog有关的用户
			queryBlogUser(blog);
			//点赞
			isBlogLiked(blog);
		}
		//5.封装并返回
		ScrollResult r = new ScrollResult();
		r.setList( blogs);
		r.setMinTime(minTime);
		r.setOffset(os);
		return Result.ok(r);
	}
	
	private void queryBlogUser(Blog blog)
	{
		Long userId = blog.getUserId();
		User user = userService.getById(userId);
		blog.setName(user.getNickName());
		blog.setIcon(user.getIcon());
	}
}
