package com.ailearn.springai.rag;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.ailearn.springai.config.AppProperties;
import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Service;

/**
 * 知识入库：原文 → 切块 → 向量化 → 落库。
 *
 * <p>三个关键决策，直接决定后面回答质量：
 * <ol>
 *   <li>切块大小：中文建议 300~450 字（这里用 400 token），整篇入库会让向量被"平均"掉，召回变差</li>
 *   <li>metadata：一定要带 title / tenantId / docId / chunkIndex，后面做权限过滤和引用定位</li>
 *   <li>更新策略：文档变更要能删除旧块（按 docId 删），否则知识库会越来越"串味"</li>
 * </ol>
 */
@Service
public class IngestService {

    private final VectorStore vectorStore;
    private final TokenTextSplitter splitter;

    public IngestService(VectorStore vectorStore, AppProperties props) {
        this.vectorStore = vectorStore;
        this.splitter = TokenTextSplitter.builder()
                .withChunkSize(props.chunkSize())
                .withMinChunkSizeChars(props.minChunkSizeChars())
                .withKeepSeparator(true)
                .build();
    }

    public int ingest(String title, String text, String tenantId) {
        String docId = title + ":" + tenantId;
        Document document = new Document(text, Map.of(
                "title", title,
                "tenantId", tenantId,
                "docId", docId));
        List<Document> chunks = splitter.apply(List.of(document));

        List<Document> enriched = new ArrayList<>(chunks.size());
        for (int i = 0; i < chunks.size(); i++) {
            Document chunk = chunks.get(i);
            Map<String, Object> metadata = new HashMap<>(chunk.getMetadata());
            metadata.put("docId", docId);
            metadata.put("title", title);
            metadata.put("tenantId", tenantId);
            metadata.put("chunkIndex", i);
            metadata.put("chunkCount", chunks.size());
            // 标题回填：块里常常没有文档主题词（如"退换货政策"），补上能明显提升召回
            enriched.add(new Document("《" + title + "》第" + (i + 1) + "段：\n" + chunk.getText(), metadata));
        }
        vectorStore.add(enriched);
        return enriched.size();
    }

    public void deleteByDocId(String docId) {
        vectorStore.delete("docId == '" + docId + "'");
    }
}
