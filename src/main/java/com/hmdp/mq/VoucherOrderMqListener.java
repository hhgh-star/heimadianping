package com.hmdp.mq;

import cn.hutool.json.JSONUtil;
import com.hmdp.entity.VoucherOrder;
import com.hmdp.service.IVoucherOrderService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.rocketmq.spring.annotation.ConsumeMode;
import org.apache.rocketmq.spring.annotation.RocketMQMessageListener;
import org.apache.rocketmq.spring.core.RocketMQListener;
import org.springframework.stereotype.Component;

/**
 * 消费秒杀订单消息，异步落库（替代原 Redis Stream 消费者）
 */
@Component
@RequiredArgsConstructor
@Slf4j
@RocketMQMessageListener(
	topic = VoucherOrderMqConstants.TOPIC,
	consumerGroup = "hmdp-voucher-order-consumer",
	consumeMode = ConsumeMode.ORDERLY
)
public class VoucherOrderMqListener implements RocketMQListener<String> {

	private final IVoucherOrderService voucherOrderService;

	@Override
	public void onMessage(String message) {
		VoucherOrder order;
		try {
			order = JSONUtil.toBean(message, VoucherOrder.class);
		} catch (Exception e) {
			log.error("秒杀订单 MQ 反序列化失败, body={}", message, e);
			return;
		}
		voucherOrderService.handleAsyncSeckillOrder(order);
	}
}
