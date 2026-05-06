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
 * @Create 2026-05-06 11:24:02
 * @Description ai帮写点评
 */
@RestController
public class AiHelperController
{
	@Autowired
	private Assisant assisant;
	
	@PostMapping(value = "/helper", produces = "text/stream;charset=utf-8")
	public Flux<String> helper(@RequestParam("memoryId") Long memoryId, @RequestParam("message") String message) {
		return assisant.aiHelp(memoryId, message);
	}
}
