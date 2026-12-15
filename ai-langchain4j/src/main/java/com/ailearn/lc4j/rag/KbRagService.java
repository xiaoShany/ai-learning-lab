package com.ailearn.lc4j.rag;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import com.ailearn.lc4j.assistant.KbAssistant;
import dev.langchain4j.data.document.Document;
import dev.langchain4j.data.document.Metadata;
import dev.langchain4j.data.document.splitter.DocumentSplitters;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.EmbeddingStore;
import dev.langchain4j.store.embedding.EmbeddingStoreIngestor;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;
import org.springframework.util.StreamUtils;

/**
 * RAG 一条链：加载文档 → 切分 → 向量化 → 入库 → 检索增强生成。
 * LangChain4j 的 EmbeddingStoreIngestor 把前三步封成了流水线。
 */
@Service
public class KbRagService {

    private static final Logger log = LoggerFactory.getLogger(KbRagService.class);

    private final EmbeddingStoreIngestor ingestor;
    private final KbAssistant kbAssistant;

    public KbRagService(EmbeddingStore<TextSegment> embeddingStore,
                        EmbeddingModel embeddingModel,
                        KbAssistant kbAssistant) {
        this.ingestor = EmbeddingStoreIngestor.builder()
                .documentSplitter(DocumentSplitters.recursive(500, 50))
                .embeddingModel(embeddingModel)
                .embeddingStore(embeddingStore)
                .build();
        this.kbAssistant = kbAssistant;
    }

    @PostConstruct
    public void ingestDefaultKb() {
        Resource[] resources;
        try {
            resources = new PathMatchingResourcePatternResolver().getResources("classpath*:kb/*.md");
        } catch (IOException e) {
            log.warn("读取知识库目录失败：{}", e.getMessage());
            return;
        }
        for (Resource resource : resources) {
            try {
                String text = StreamUtils.copyToString(resource.getInputStream(), StandardCharsets.UTF_8);
                Document document = Document.from(text, Metadata.from("title", String.valueOf(resource.getFilename())));
                ingestor.ingest(document);
                log.info("已入库知识文档: {}", resource.getFilename());
            } catch (Exception e) {
                // 模型不可用（如 Key 未配置）时不阻断应用启动，便于先跑通其它接口
                log.warn("知识入库失败：{}，原因：{}", resource.getFilename(), e.getMessage());
            }
        }
    }

    public String ask(String question) {
        return kbAssistant.answer(question);
    }
}
