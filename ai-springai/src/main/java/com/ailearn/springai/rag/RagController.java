package com.ailearn.springai.rag;

import java.util.List;
import java.util.Map;

import com.ailearn.springai.common.ApiResult;
import com.ailearn.springai.model.RagAnswer;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 知识库接口：入库 / 问答 / 只看召回。
 *
 * <pre>
 * curl "http://localhost:8080/api/rag/ask?q=退货要几天&tenantId=t1"
 * curl "http://localhost:8080/api/rag/search?q=运费怎么算&tenantId=t1"
 * curl -X POST http://localhost:8080/api/rag/ingest -H "Content-Type: application/json" ^
 *      -d "{\"title\":\"内部FAQ\",\"tenantId\":\"t1\",\"text\":\"...\"}"
 * </pre>
 */
@RestController
@RequestMapping("/api/rag")
public class RagController {

    private final IngestService ingestService;
    private final RagService ragService;

    public RagController(IngestService ingestService, RagService ragService) {
        this.ingestService = ingestService;
        this.ragService = ragService;
    }

    public record IngestRequest(String title, String tenantId, String text) {
    }

    @PostMapping("/ingest")
    public ApiResult<Map<String, Object>> ingest(@RequestBody IngestRequest request) {
        String tenantId = (request.tenantId() == null || request.tenantId().isBlank()) ? "t1" : request.tenantId();
        int chunks = ingestService.ingest(request.title(), request.text(), tenantId);
        return ApiResult.ok(Map.of("title", request.title(), "tenantId", tenantId, "chunks", chunks));
    }

    @GetMapping("/ask")
    public ApiResult<RagAnswer> ask(@RequestParam("q") String question,
                                    @RequestParam(defaultValue = "t1") String tenantId) {
        return ApiResult.ok(ragService.ask(question, tenantId));
    }

    @GetMapping("/search")
    public ApiResult<List<RagAnswer.Source>> search(@RequestParam("q") String question,
                                                    @RequestParam(defaultValue = "t1") String tenantId,
                                                    @RequestParam(required = false) Integer topK,
                                                    @RequestParam(required = false) Double threshold) {
        return ApiResult.ok(ragService.search(question, tenantId, topK, threshold));
    }
}
