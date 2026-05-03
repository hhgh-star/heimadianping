package com.hmdp.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.RandomUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.dto.LoginFormDTO;
import com.hmdp.dto.Result;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.User;
import com.hmdp.mapper.UserMapper;
import com.hmdp.service.IUserService;
import com.hmdp.utils.RedisConstants;
import com.hmdp.utils.RegexUtils;
import com.hmdp.utils.UserHolder;
import lombok.extern.slf4j.Slf4j;
import net.sf.jsqlparser.expression.DateTimeLiteralExpression;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.connection.BitFieldSubCommands;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Service;
import javax.servlet.http.HttpSession;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import static com.hmdp.utils.SystemConstants.USER_NICK_NAME_PREFIX;

/**
 * <p>
 * 服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Slf4j
@Service
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements IUserService {
	
	@Autowired
	private  StringRedisTemplate stringRedisTemplate;
	
	
	@Override
	public Result sendCode(String phone,HttpSession session)
	{
		//1.检验手机号是否规范
		if(RegexUtils.isPhoneInvalid( phone))
		{
			//2.失败，返回错误信息
			return Result.fail("手机号格式错误");
		}
		//3.成功，生成验证码
		String code = RandomUtil.randomNumbers(6);
		//4.将验证码保存到redis中
		String key = RedisConstants.LOGIN_CODE_KEY+phone;
		stringRedisTemplate.opsForValue().set(key,code,RedisConstants.LOGIN_CODE_TTL,TimeUnit.MINUTES);
		//5.发送验证码
		log.info("发送验证码成功，验证码：{}",code);
		return Result.ok();
	}
	
	@Override
	public Result login(LoginFormDTO loginForm,HttpSession session)
	{
		//1.检验手机号是否规范
		String phone = loginForm.getPhone();
		if(RegexUtils.isPhoneInvalid(phone))
		{
			//2.失败，返回错误信息
			return Result.fail("手机号格式错误");
		}
		//3.检验验证码是否一致
		String cacheCode = stringRedisTemplate.opsForValue().get(RedisConstants.LOGIN_CODE_KEY + phone);
		String code = loginForm.getCode();
		if(cacheCode == null || !Objects.equals(code,cacheCode))
		{
			//4.不一致，返回错误信息
			return Result.fail("验证码错误");
		}
		
		//5.一致，检验用户是否存在
		User user = query().eq("phone",phone).one();
		if(user == null)
		{
			//6.不存在，创建用户，保存用户
			user = createUserWithPhone(phone);
		}
		
		//7.保存到redis
		//7.1通过uuid生成key
		String token = UUID.randomUUID().toString();
		//7.2 将user对象转换为Hashmap存储
		UserDTO UserDTO = BeanUtil.copyProperties(user, UserDTO.class);
		Map<String,String> userStringMap = new HashMap<String,String>();
		Map<String,Object> userMap = BeanUtil.beanToMap(UserDTO);
		for(Map.Entry<String,Object> entry:userMap.entrySet())
		{
			userStringMap.put(entry.getKey(), entry.getValue().toString());
		}
		//7.3存储
		String tokenKey = RedisConstants.LOGIN_USER_KEY+token;
		stringRedisTemplate.opsForHash().putAll(tokenKey,userStringMap);
		//7.4 设置token有效期
		stringRedisTemplate.expire(tokenKey,RedisConstants.LOGIN_USER_TTL,TimeUnit.MINUTES);
		//8.返回token
		return Result.ok(token);
	}
	
	
	private User createUserWithPhone(String phone)
	{
		User user = new User();
		user.setPhone(phone);
		user.setNickName(USER_NICK_NAME_PREFIX + RandomUtil.randomString(10));
		save(user);
		return user;
	}
	
	@Override
	public Result queryUserById(Long userId)
	{
		//1.根据id查询用户信息
		User user = getById(userId);
		//2.判断用户是否存在
		if(user == null)
		{
			//3.不存在，直接返回
			return Result.ok();
		}
		//4.存在,转为UserDto返回
		UserDTO userDTO = BeanUtil.copyProperties(user,UserDTO.class);
		return Result.ok(userDTO);
	}
	
	@Override
	public Result sign()
	{
		//1.获取当前用户id
		Long id = UserHolder.getUser().getId();
		//2.获取当前日期
		LocalDateTime dateTime = LocalDateTime.now();
		//3.拼接key
		String keySuffix = dateTime.format(DateTimeFormatter.ofPattern(":yyyyMM"));
		String key = RedisConstants.USER_SIGN_KEY + id + keySuffix;
		//4.获取当前是本月的哪一天
		int dayOfMonth = dateTime.getDayOfMonth();
		//5.签到，写入redis
		stringRedisTemplate.opsForValue().setBit(key,dayOfMonth-1,true);
		return Result.ok();
	}
	
	@Override
	public Result signCount()
	{
		//1.获取当前用户id
		Long id = UserHolder.getUser().getId();
		//2.获取当前日期
		LocalDateTime dateTime = LocalDateTime.now();
		//3.拼接key
		String keySuffix = dateTime.format(DateTimeFormatter.ofPattern(":yyyyMM"));
		String key = RedisConstants.USER_SIGN_KEY + id + keySuffix;
		//4.获取当前是本月的哪一天
		int dayOfMonth = dateTime.getDayOfMonth();
		//5.从redis中获取从本月开始到当期一天的所有签到记录 bitdield key GET U14 0
		List<Long> longs = stringRedisTemplate.opsForValue().bitField(
			key,
			BitFieldSubCommands.create()
				.get(BitFieldSubCommands.BitFieldType.unsigned(dayOfMonth)).valueAt(0));
		//5.1 判断数据是否为空
		if(longs == null || longs.isEmpty())
		{
			//5.2 没有任何签到结果
			return Result.ok(0);
		}
		//6.不为空，解析数据
		Long num = longs.get(0);
		if(num == null ||num == 0)
		{
			return Result.ok(0);
		}
		//6.1循环遍历
		int count = 0;
		while(true)
		{
			//6.2 将其与1做与运算，获取最后一位bit位,判断是否为1
			if((num & 1) == 0)
			{
				//6.3 不为1，说明今天未签到
				break;
			}else
			{
				//6.4 为1，说明今天已签到
				count++;
			}
			//6.5 将数字右移一位，抛弃最后一个bit位，继续下一个bit位
			num >>>= 1;
		}
		return Result.ok(count);
	}
}
