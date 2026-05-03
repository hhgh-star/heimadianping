package com.hmdp.service.impl;

/**
 * @Project hm-dianping
 * @Author 房毅鹏
 * @Create 2026-02-11 14:12:55
 * @Description
 */
public interface ILock
{
	/**
	 * 尝试获取锁
	 * @param timeoutSec 锁持有的超时时间，过期后自动释放
	 * @return true:获取锁成功, false:获取锁失败
	 */
	
	boolean tryLock(long timeoutSec);
	
	/**
	 * 释放锁
	 */
	void unLock();
}
