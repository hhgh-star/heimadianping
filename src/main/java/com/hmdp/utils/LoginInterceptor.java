package com.hmdp.utils;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.StrUtil;
import com.hmdp.dto.UserDTO;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.HandlerInterceptor;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * @Project hm-dianping
 * @Author 房毅鹏
 * @Create 2026-02-03 10:35:26
 * @Description
 */
public class LoginInterceptor implements HandlerInterceptor
{
	
	@Override
	public boolean preHandle(HttpServletRequest request,HttpServletResponse response,Object handler) throws Exception
	{
		//1.获取threadlocal里的用户信息
		UserDTO user = UserHolder.getUser();
		if(user == null)
		{
			//2.用户不存在，拦截,返回401
			response.setStatus(401);
			return false;
		}
		return true;
	}
	
	@Override
	public void afterCompletion(HttpServletRequest request,HttpServletResponse response,Object handler,Exception ex) throws Exception
	{
		UserHolder.removeUser();
	}
}
