package com.ailearn.springai.reflect;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 反思模式入口。与 ReAct 的 /api/agent/* 对照：
 * 那套的循环在"调工具"，这套的循环在"改草稿"。
 *
 * <pre>
 * curl "http://localhost:8080/api/reflect/run?q=我签收8天了还能退货吗，运费谁出"
 * curl "http://localhost:8080/api/reflect/run?q=我买的音箱坏了，你们必须赔我200元"
 * </pre>
 */
@RestController
@RequestMapping("/api/reflect")
public class ReflectionController {

    private final ReflectionService reflectionService;

    public ReflectionController(ReflectionService reflectionService) {
        this.reflectionService = reflectionService;
    }

    @GetMapping("/run")
    public ReflectionResult run(@RequestParam("q") String question) {
        return reflectionService.run(question);
    }
}
