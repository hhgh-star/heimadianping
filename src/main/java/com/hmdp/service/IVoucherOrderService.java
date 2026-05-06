package com.hmdp.service;

import com.hmdp.dto.Result;
import com.hmdp.entity.VoucherOrder;
import com.baomidou.mybatisplus.extension.service.IService;

/**
 * <p>
 *  服务类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
public interface IVoucherOrderService extends IService<VoucherOrder> {
	Result seckillVoucher(Long voucherId);
	
	void createVoucherOrder(VoucherOrder voucherOrder);

	/**
	 * 异步队列（RocketMQ）消费入口：加锁并创建订单
	 */
	void handleAsyncSeckillOrder(VoucherOrder voucherOrder);
}
