package com.ailearn.lc4j.api;

import com.ailearn.lc4j.assistant.CopyWriter;
import com.ailearn.lc4j.assistant.ShopAssistant;
import com.ailearn.lc4j.rag.KbRagService;
import com.ailearn.lc4j.reflect.ReflectionResult;
import com.ailearn.lc4j.reflect.ReflectionService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 对照体验接口（端口 8081）：
 * <pre>
 * curl "http://localhost:8081/lc4j/chat?msg=订单SO20240101001到哪了&userId=u1"
 * curl "http://localhost:8081/lc4j/copy?product=保温杯&tone=幽默"
 * curl "http://localhost:8081/lc4j/rag?q=退货的运费谁承担"
 * curl "http://localhost:8081/lc4j/reflect?q=我签收8天了还能退货吗，运费谁出"
 * </pre>
 */
@RestController
@RequestMapping("/lc4j")
public class DemoController {

    private final ShopAssistant shopAssistant;
    private final CopyWriter copyWriter;
    private final KbRagService kbRagService;
    private final ReflectionService reflectionService;

    public DemoController(ShopAssistant shopAssistant,
                          CopyWriter copyWriter,
                          KbRagService kbRagService,
                          ReflectionService reflectionService) {
        this.shopAssistant = shopAssistant;
        this.copyWriter = copyWriter;
        this.kbRagService = kbRagService;
        this.reflectionService = reflectionService;
    }

    @GetMapping("/chat")
    public String chat(@RequestParam("msg") String message,
                       @RequestParam(defaultValue = "u1") String userId) {
        return shopAssistant.chat(userId, message);
    }

    @GetMapping("/copy")
    public String copy(@RequestParam String product,
                       @RequestParam(defaultValue = "专业") String tone) {
        return copyWriter.write(tone, product);
    }

    @GetMapping("/rag")
    public String rag(@RequestParam("q") String question) {
        return kbRagService.ask(question);
    }

    /** 反思模式：起草 → 批评 → 修订 → 再批评，最多 2 轮 */
    @GetMapping("/reflect")
    public ReflectionResult reflect(@RequestParam("q") String question) {
        return reflectionService.run(question);
    }
}
