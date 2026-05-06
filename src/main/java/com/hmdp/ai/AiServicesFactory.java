package com.hmdp.ai;

import com.hmdp.ai.store.MongoChatMemoryStore;
import dev.langchain4j.memory.chat.ChatMemoryProvider;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.StreamingChatModel;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.service.AiServices;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * @Project hm-dianping
 * @Author 房毅鹏
 * @Create 2026-05-05 21:20:47
 * @Description
 */
@Configuration
public class AiServicesFactory
{
	@Autowired
	private StreamingChatModel qwenStreamingChatModel;
	@Autowired
	private MongoChatMemoryStore mongoChatMemoryStore;
	@Autowired
	private ContentRetriever contentRetriever;
	@Bean
	public Assisant createAssisant()
	{
		ChatMemoryProvider memoryProvider = memoryId -> MessageWindowChatMemory.builder()
			.id(memoryId)
			.maxMessages(20)
			.chatMemoryStore(mongoChatMemoryStore)
			.build();
		Assisant assisant = AiServices.builder(Assisant.class)
			.streamingChatModel(qwenStreamingChatModel)
			.chatMemoryProvider(memoryProvider)
			.contentRetriever(contentRetriever)
			.build();
		return assisant;
	}
}
