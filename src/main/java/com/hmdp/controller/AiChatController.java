package com.hmdp.controller;

import com.hmdp.ai.Assisant;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

/**
 * @Project hm-dianping
 * @Author 房毅鹏
 * @Create 2026-05-06 11:20:52
 * @Description 让ai进行推荐店铺
 */
@RestController
public class AiChatController
{
	@Autowired
	private Assisant assisant;
	@PostMapping(value = "/chat", produces = "text/stream;charset=utf-8")
	public Flux<String> chat(@RequestParam("memoryId") Long memoryId, @RequestParam("message") String message) {
		return assisant.chat(memoryId, message);
	}
}
