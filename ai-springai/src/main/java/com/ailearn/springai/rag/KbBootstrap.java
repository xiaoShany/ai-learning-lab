package com.ailearn.springai.rag;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import java.nio.charset.StandardCharsets;

/**
 * 启动时把 classpath:kb/*.md 灌进向量库，方便开箱即用地体验 RAG。
 * 真实项目请改成：文档管理后台 + 增量同步 + 版本化（见 docs/05）。
 */
@Component
public class KbBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(KbBootstrap.class);

    private final IngestService ingestService;
    private final VectorStore vectorStore;
    private final boolean autoIngest;

    public KbBootstrap(IngestService ingestService,
                       VectorStore vectorStore,
                       @Value("${ai.rag.auto-ingest:true}") boolean autoIngest) {
        this.ingestService = ingestService;
        this.vectorStore = vectorStore;
        this.autoIngest = autoIngest;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (!autoIngest || vectorStore == null) {
            return;
        }
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        Resource[] resources = resolver.getResources("classpath*:kb/*.md");
        if (resources.length == 0) {
            log.warn("classpath:kb 下没有找到知识文档，跳过自动入库");
            return;
        }
        for (Resource resource : resources) {
            try {
                String text = StreamUtils.copyToString(resource.getInputStream(), StandardCharsets.UTF_8);
                String title = resource.getFilename();
                int chunks = ingestService.ingest(title, text, "t1");
                log.info("知识入库完成：{} -> {} 个片段", title, chunks);
            } catch (Exception e) {
                log.warn("知识入库失败：{}，原因：{}", resource.getFilename(), e.getMessage());
            }
        }
    }
}
