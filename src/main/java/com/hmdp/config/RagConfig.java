package com.hmdp.config;

import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.rag.content.retriever.ContentRetriever;
import dev.langchain4j.rag.content.retriever.EmbeddingStoreContentRetriever;
import dev.langchain4j.store.embedding.EmbeddingStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RAG 检索器。店铺向量写入见 {@link ShopRagIngestRunner}，避免在 Bean 工厂阶段重复 ingest。
 */
@Configuration
public class RagConfig {

	@Autowired
	private EmbeddingModel qwenEmbeddingModel;
	@Autowired
	private EmbeddingStore<TextSegment> embeddingStore;

	@Bean
	public ContentRetriever contentRetriever() {
		return EmbeddingStoreContentRetriever.builder()
				.embeddingStore(embeddingStore)
				.embeddingModel(qwenEmbeddingModel)
				.maxResults(5)
				.minScore(0.6)
				.build();
	}
}
