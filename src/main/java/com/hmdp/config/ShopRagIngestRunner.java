package com.hmdp.config;

import com.hmdp.service.IShopService;
import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.splitter.DocumentByParagraphSplitter;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.embedding.onnx.HuggingFaceTokenCountEstimator;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.EmbeddingStoreIngestor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import java.util.List;

/**
 * 将店铺数据写入向量库；与 {@link RagConfig} 中的检索器解耦，避免每次创建 Bean 都全量 ingest。
 * 生产环境建议关闭频繁全量写入：{@code hmdp.rag.ingest-on-startup=false}，改用手动/定时增量同步。
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ShopRagIngestRunner implements ApplicationRunner {

	@Autowired
	private final IShopService shopService;
	@Autowired
	private final EmbeddingStore<TextSegment> embeddingStore;
	@Autowired
	private final EmbeddingModel qwenEmbeddingModel;

	@Value("${hmdp.rag.ingest-on-startup:true}")
	private boolean ingestOnStartup;

	@Override
	public void run(ApplicationArguments args) {
		if (!ingestOnStartup) {
			log.info("跳过店铺向量入库 (hmdp.rag.ingest-on-startup=false)");
			return;
		}
		List<Document> documents = shopService.list().stream()
				.map(shop -> Document.from(
						"店铺名称：" + shop.getName() + "\n"
								+ "地址：" + shop.getAddress() + "\n"
								+ "id：" + shop.getId() + "\n"
								+ "人均：" + shop.getAvgPrice() + "\n"
								+ "评分：" + (shop.getScore() != null ? shop.getScore() : "")))
				.filter(d -> !d.text().trim().isEmpty())
				.toList();
		if (documents.isEmpty()) {
			log.warn("店铺列表为空，跳过向量入库");
			return;
		}
		DocumentByParagraphSplitter splitter = new DocumentByParagraphSplitter(500, 100, new HuggingFaceTokenCountEstimator());
		EmbeddingStoreIngestor ingestor = EmbeddingStoreIngestor.builder()
				.embeddingStore(embeddingStore)
				.embeddingModel(qwenEmbeddingModel)
				.documentSplitter(splitter)
				.build();
		log.info("开始写入店铺向量, 文档数={}", documents.size());
		ingestor.ingest(documents);
		log.info("店铺向量入库完成");
	}
}
