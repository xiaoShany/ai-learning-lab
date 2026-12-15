package com.ailearn.lc4j;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * LangChain4j 对照工程（端口 8081）。
 *
 * <p>两个框架解决的是同一类问题，取舍见 docs/02：
 * <ul>
 *   <li>Spring AI：与 Spring 生态一体，Advisor 机制清晰，适合做企业应用后端</li>
 *   <li>LangChain4j：API 更"直白"，AiServices 声明式接口写起来最短，适合快速验证</li>
 * </ul>
 */
@SpringBootApplication
public class LangChain4jApplication {

    public static void main(String[] args) {
        SpringApplication.run(LangChain4jApplication.class, args);
    }
}
