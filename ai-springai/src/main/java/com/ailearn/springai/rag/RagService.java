package com.ailearn.springai.rag;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.ailearn.springai.config.AppProperties;
import com.ailearn.springai.model.RagAnswer;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

/**
 * RAG 问答：检索 → 拼上下文 → 约束生成 → 回带引用。
 *
 * <p>生产上这一步通常还要加：查询改写（多轮/口语化）、混合检索（向量+BM25）、
 * 重排（rerank）、相关性阈值过滤、无答案兜底。见 docs/05。
 */
@Service
public class RagService {

    private static final Logger log = LoggerFactory.getLogger(RagService.class);

    private final VectorStore vectorStore;
    private final ChatClient statelessChatClient;
    private final AppProperties props;

    public RagService(VectorStore vectorStore,
                      @Qualifier("statelessChatClient") ChatClient statelessChatClient,
                      AppProperties props) {
        this.vectorStore = vectorStore;
        this.statelessChatClient = statelessChatClient;
        this.props = props;
    }

    public RagAnswer ask(String question, String tenantId) {
        // 关键：向量检索必须带业务过滤条件，否则会跨租户/跨部门串数据
        SearchRequest request = SearchRequest.builder()
                .query(question)
                .topK(props.topK())
                .similarityThreshold(props.similarityThreshold())
                .filterExpression("tenantId == '" + tenantId + "'")
                .build();

        List<Document> documents = retrieve(request);
        if (documents == null) {
            return new RagAnswer("知识库未启用：当前没有可用的向量模型（embedding），RAG 能力暂不可用。"
                    + "补齐 embedding 配置后无需改代码即可恢复。", List.of());
        }
        if (documents.isEmpty()) {
            return new RagAnswer("知识库里没有检索到与问题相关的内容，建议转人工或补充资料。", List.of());
        }

        String context = documents.stream()
                .map(d -> "【" + d.getMetadata().getOrDefault("title", "资料") + "】\n" + d.getText())
                .collect(Collectors.joining("\n\n"));

        String answer = statelessChatClient.prompt()
                .system("""
                        你是企业知识库问答助手。规则：
                        1. 只能依据【资料】回答，资料里没有的就说"资料中没有相关说明"。
                        2. 不要编造政策、金额、时效。
                        3. 回答控制在 5 行以内，必要时分点。
                        """)
                .user("【资料】\n" + context + "\n\n【问题】" + question)
                .call()
                .content();

        List<RagAnswer.Source> sources = documents.stream()
                .map(d -> new RagAnswer.Source(
                        String.valueOf(d.getMetadata().getOrDefault("title", "")),
                        snippet(d.getText()),
                        d.getScore(),
                        String.valueOf(d.getMetadata().getOrDefault("tenantId", ""))))
                .toList();
        return new RagAnswer(answer, sources);
    }

    /** 只检索不生成：调试召回效果时用，比看最终答案更有用 */
    public List<RagAnswer.Source> search(String question, String tenantId) {
        return search(question, tenantId, null, null);
    }

    /** 允许临时覆盖 topK / 阈值，调参时不用改配置重启 */
    public List<RagAnswer.Source> search(String question, String tenantId, Integer topK, Double threshold) {
        int k = (topK == null || topK <= 0) ? props.topK() : topK;
        double th = (threshold == null) ? props.similarityThreshold() : threshold;
        List<Document> documents = retrieve(SearchRequest.builder()
                .query(question)
                .topK(k)
                .similarityThreshold(th)
                .filterExpression("tenantId == '" + tenantId + "'")
                .build());
        if (documents == null) {
            return List.of();
        }
        return documents.stream()
                .map(d -> new RagAnswer.Source(
                        String.valueOf(d.getMetadata().getOrDefault("title", "")),
                        snippet(d.getText()),
                        d.getScore(),
                        String.valueOf(d.getMetadata().getOrDefault("tenantId", ""))))
                .toList();
    }

    /** 供 Agent 以"工具"形式调用：返回纯文本，方便模型直接读 */
    public String searchAsText(String question, String tenantId) {
        // 给模型的上下文必须是完整片段：用 snippet 的 120 字摘要会让关键条款丢失，
        // 模型只能回答"资料不完整"，这是 RAG 里很隐蔽的一类错误
        List<Document> documents = retrieve(SearchRequest.builder()
                .query(question)
                .topK(props.topK())
                .similarityThreshold(props.similarityThreshold())
                .filterExpression("tenantId == '" + tenantId + "'")
                .build());
        if (documents == null || documents.isEmpty()) {
            return "知识库未检索到相关内容";
        }
        return documents.stream()
                .map(d -> "[" + d.getMetadata().getOrDefault("title", "资料") + "] "
                        + truncate(d.getText(), 600))
                .collect(Collectors.joining("\n"));
    }

    private String truncate(String text, int max) {
        if (text == null) {
            return "";
        }
        String flat = text.replaceAll("\\s+", " ").trim();
        return flat.length() <= max ? flat : flat.substring(0, max) + "...";
    }

    /** 直接把检索到的片段拼成上下文，供工作流复用 */
    public String retrieveContext(String question, String tenantId) {
        List<Document> documents = retrieve(SearchRequest.builder()
                .query(question)
                .topK(props.topK())
                .similarityThreshold(props.similarityThreshold())
                .filterExpression("tenantId == '" + tenantId + "'")
                .build());
        if (documents == null || documents.isEmpty()) {
            return "";
        }
        return documents.stream()
                .map(d -> "【" + d.getMetadata().getOrDefault("title", "资料") + "】" + d.getText())
                .collect(Collectors.joining("\n\n"));
    }

    /**
     * 统一的检索入口：向量模型不可用（例如还没配 embedding）时不让整个链路崩掉，
     * 返回 null 由调用方决定降级话术。
     */
    private List<Document> retrieve(SearchRequest request) {
        try {
            return vectorStore.similaritySearch(request);
        } catch (Exception e) {
            log.warn("向量检索失败（多为未配置 embedding 模型）: {}", e.getMessage());
            return null;
        }
    }

    private String snippet(String text) {
        if (text == null) {
            return "";
        }
        String flat = text.replaceAll("\\s+", " ").trim();
        return flat.length() <= 120 ? flat : flat.substring(0, 120) + "...";
    }

    public Map<String, Object> stats() {
        return Map.of("topK", props.topK(), "similarityThreshold", props.similarityThreshold());
    }
}
