package com.hmdp.config;

import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.pinecone.PineconeEmbeddingStore;
import dev.langchain4j.store.embedding.pinecone.PineconeServerlessIndexConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * @Project hm-dianping
 * @Author 房毅鹏
 * @Create 2026-05-06 11:00:02
 * @Description
 */
@Configuration
public class PineconeEmbeddingStoreConf
{
	@Value("${pinecone.api-key}")
	private String apiKey;
	@Value("${pinecone.index}")
	private String index;
	@Value("${pinecone.nameSpace}")
	private String nameSpace;
	
	@Autowired
	private EmbeddingModel qwenEmbeddingModel;
	@Bean
	public EmbeddingStore<TextSegment> pineconeEmbeddingStore()
	{
		PineconeEmbeddingStore pineconeEmbeddingStore = PineconeEmbeddingStore.builder()
			.apiKey(apiKey)
			.index(index)//如果指定的索引不存在，将创建一个新的索引
			.nameSpace(nameSpace)//如果指定的名称空间不存在，将创建一个新的名称空间
			.createIndex(PineconeServerlessIndexConfig.builder().cloud("AWS")//指定索引的云提供商为 AWS
				.region("us-east-1")//指定索引所在的 AWS 区域为 us-east-1。
				.dimension(qwenEmbeddingModel.dimension())//指定索引的向量维度，该维度与 embeddedModel 生成的向量维度相同
				.build())
			.build();
		return pineconeEmbeddingStore;
	}
}
