package com.hmdp.ai;

import dev.langchain4j.service.MemoryId;
import dev.langchain4j.service.SystemMessage;
import dev.langchain4j.service.UserMessage;
import reactor.core.publisher.Flux;

/**
 * @Project hm-dianping
 * @Author 房毅鹏
 * @Create 2026-05-05 21:13:58
 * @Description
 */

public interface Assisant
{
	@SystemMessage(fromResource = "hm-dianping-prompt.txt")
	Flux<String> chat(@MemoryId Long memoryId,@UserMessage String message);
	
	@SystemMessage("给我通过我给你的打分表（5分制）与返回的店铺信息，基于检索到的店铺数据，写评论,只输出评论，50字左右")
	Flux<String> aiHelp(@MemoryId Long memoryId ,@UserMessage String message);
}
