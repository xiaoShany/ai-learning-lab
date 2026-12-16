# AI 学习实验室：Spring AI + LangChain4j + LangGraph4j

一个可直接跑起来的 Java Agent 练习项目，覆盖：**模型接入、记忆、工具调用、Agent 循环、工作流、多智能体、RAG 知识库、护栏与审计、与既有业务系统对接**。

三个模块解决三类问题：

| 模块 | 端口 | 定位 |
| --- | --- | --- |
| `ai-springai` | 8080 | 生产骨架：Spring AI 的完整用法 + 业务对接网关 |
| `ai-langchain4j` | 8081 | 对照实现：同样的能力用 LangChain4j 写一遍 |
| `ai-langgraph4j` | 8082 | 编排升级：状态图（ReAct / Supervisor / 业务分支） |

## 文档索引

| 文档 | 内容 |
| --- | --- |
| [01 学习路线](docs/01-学习路线.md) | 阶段目标、动手项、验收标准 |
| [02 架构与技术选型](docs/02-架构与技术选型.md) | 分层架构、框架对比、决策记录 |
| [03 框架对照与代码导览](docs/03-框架对照与代码导览.md) | 概念对照表、按目标找代码、调试技巧 |
| [04 Agent 与多智能体设计](docs/04-Agent与多智能体设计.md) | Agent 四要素、工具设计规范、三种拓扑、评测 |
| [05 知识库 RAG 工程化](docs/05-知识库RAG工程化.md) | 切块、metadata、混合检索、评测、常见坑 |
| [06 与既有业务系统对接联动](docs/06-与既有业务系统对接联动.md) | 四种对接模式、适配层、MCP、HITL、灰度上线 |
| [07 上线检查清单](docs/07-上线检查清单.md) | 发布前逐项自检 |
| [08 前端原型与需求说明](docs/08-前端原型与需求说明.md) | 对话 / 操作页面原型、字段与状态、验收标准、待补接口 |

## 目录结构

```
ai-learning-lab/
├─ pom.xml                    聚合 POM（版本集中管理）
├─ docker-compose.yml         可选：pgvector 向量库
├─ .env.example               环境变量模板
├─ scripts/
│  ├─ check-env.ps1           检查 JDK/Maven/环境变量
│  └─ start.ps1               一键设置环境变量并启动指定模块
├─ docs/                      方法论文档
├─ prototype/                 前端原型：对话 + 工单审核 + 护栏审计 + 知识库（纯静态，支持演示数据）
├─ ai-springai/               主工程 :8080
│  └─ src/main/java/com/ailearn/springai/
│     ├─ config/              ChatClient、ChatMemory、VectorStore（内存/pgvector）
│     ├─ chat/                基础对话、流式、结构化输出、提示词模板
│     ├─ rag/                 知识入库、检索问答、启动自动灌库
│     ├─ tools/               @Tool 业务工具
│     ├─ agent/               手写 ReAct + 工具注册表 + 原生 tool calling
│     ├─ workflow/            工单工作流 + 人工审核（HITL）
│     ├─ multiagent/          Supervisor 多智能体
│     ├─ guard/               输入/输出护栏
│     └─ integration/         老系统适配、AI 网关、审计
├─ ai-langchain4j/            对照工程 :8081（AiServices / Tools / RAG）
└─ ai-langgraph4j/            图编排工程 :8082（ReAct / Supervisor / 业务分支）
```

## 快速开始

### 1. 环境

需要 **JDK 21** 和 **Maven 3.6+**。本机已有环境（脚本已按此配置）：

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'   # 换成你自己的 JDK 21 路径
$env:Path = "$env:JAVA_HOME\bin;C:\Program Files\Apache\maven\bin;$env:Path"
```

检查：

```powershell
.\scripts\check-env.ps1
```

没装的话（Windows）：

```powershell
winget install EclipseAdoptium.Temurin.21.JDK
winget install Apache.Maven
```

> 已验证：`mvn -DskipTests install` 四个模块全部编译打包通过，三个应用都能启动。
> 若无本地 Maven 仓库配置，默认会下载到 `~/.m2/repository`；如需自定义可改 `settings.xml` 的 `localRepository`，改后会重新下载依赖。

### 2. 配置模型

复制 `.env.example` 为 `.env` 并填写（或直接设系统环境变量）：

| 变量 | 说明 | 示例 |
| --- | --- | --- |
| `AI_BASE_URL` | OpenAI 兼容地址，**不要带 `/v1`**（Spring AI 自动拼接，LangChain4j 模块里已自动补 `/v1`） | `https://your-gateway` |
| `AI_API_KEY` | 密钥 | `sk-xxx` |
| `AI_CHAT_MODEL` | 对话模型名 | `gpt-4o-mini` |
| `AI_EMBEDDING_MODEL` | 向量模型名 | `text-embedding-3-small` |

> 注意：部分模型（如 DeepSeek）**没有 embedding 接口**，向量化需另配供应商或本地 Ollama，否则知识库无法使用。
> 当前中转站的 41 个模型里没有 embedding 模型，推荐用本地 Ollama 补上（对话仍走中转站，零额外费用）：

```powershell
# 1) 安装 Ollama（https://ollama.com/download）后拉取向量模型
ollama pull nomic-embed-text

# 2) 用 ollama-embed profile 启动：chat 走中转站，embedding 走本地
java -jar ai-springai\target\ai-springai-1.0.0.jar --spring.profiles.active=ollama-embed
```

配好之后无需改任何代码，`/api/rag/*` 和知识库自动入库会立刻生效（见 [application-ollama-embed.yml](ai-springai/src/main/resources/application-ollama-embed.yml)）。
未配置时 RAG 会返回"知识库未启用"的友好提示，不会影响对话、工具、Agent、工作流等功能。

### 3. 启动

```powershell
# 先装依赖（首次会下载，比较慢）
mvn -q -DskipTests install

# 启动主工程
mvn -pl ai-springai spring-boot:run
```

或用脚本：

```powershell
.\scripts\start.ps1 springai     # 8080
.\scripts\start.ps1 lc4j         # 8081
.\scripts\start.ps1 graph        # 8082
```

### 4. 验证

```powershell
curl "http://localhost:8080/actuator/health"
curl "http://localhost:8080/api/chat/simple?message=你好"
curl "http://localhost:8080/api/rag/ask?q=退货的运费谁承担&tenantId=t1"
```

## 接口清单

### ai-springai（:8080）

| 接口 | 说明 |
| --- | --- |
| `GET /api/chat/simple?message=&conversationId=` | 基础对话（带记忆） |
| `GET /api/chat/stream?message=` | 流式输出（SSE） |
| `POST /api/chat/structured` | 结构化输出示例 |
| `GET /api/chat/template?productName=&tone=` | 提示词模板 |
| `POST /api/rag/ingest` | 文档入库 |
| `GET /api/rag/ask?q=&tenantId=` | RAG 问答（带引用） |
| `GET /api/rag/search?q=&tenantId=` | 只看召回（调试用） |
| `GET /api/agent/native?q=` | 框架原生 tool calling |
| `GET /api/agent/react?q=` | 手写 ReAct（返回完整轨迹） |
| `GET /api/reflect/run?q=` | 反思模式（起草→批评→修订→再批评） |
| `POST /api/workflow/ticket/start` | 工单工作流启动（止于人工审核） |
| `POST /api/workflow/ticket/{id}/review?approved=true` | 人工审核 |
| `GET /api/multiagent/handle?q=` | Supervisor 多智能体 |
| `POST /api/business/agent/ask` | 业务系统统一入口（含审计/护栏） |
| `GET /api/business/audit?limit=20` | 审计记录 |

### ai-langchain4j（:8081）

| 接口 | 说明 |
| --- | --- |
| `GET /lc4j/chat?msg=&userId=` | AiServices + 工具 + 记忆 |
| `GET /lc4j/copy?product=&tone=` | 模板化调用 |
| `GET /lc4j/rag?q=` | ContentRetriever 检索增强 |
| `GET /lc4j/reflect?q=` | 反思模式（AiServices 接口返回 POJO） |

### ai-langgraph4j（:8082）

| 接口 | 说明 |
| --- | --- |
| `GET /graph/react?q=` | ReAct 状态图（agent ↔ tools 循环） |
| `GET /graph/supervisor?q=` | 多智能体路由图 |
| `GET /graph/review?q=` | 业务分支图（投诉升级 / 起草待审） |
| `GET /graph/reflect?q=` | 反思回环图（draft → critique → revise，最多 2 轮） |

## 切换到 pgvector（可选）

```powershell
docker compose up -d pgvector
mvn -pl ai-springai spring-boot:run -Dspring-boot.run.profiles=pgvector
```

业务代码不变，只换 `VectorStore` 实现（见 `PgVectorStoreConfig`）。

## 常见问题

| 现象 | 原因 | 处理 |
| --- | --- | --- |
| 401 / 404 | base-url 少了 `/v1`，或模型名不在供应商列表 | 用 `curl` 直接验证一次 |
| 模型"直接编答案"、不调工具 | 该模型不支持 function calling | 改用 `/api/agent/react`（JSON 协议） |
| 知识库问答报维度不匹配 | 换了 embedding 模型但库里有旧向量 | 清库重建 |
| 检索不到内容 | 没入库 / tenantId 不匹配 | 看启动日志的入库条数，调 `/api/rag/search` |
| `ai-langgraph4j` 编译报错 | LangGraph4j 仍是 beta，API 偶有调整 | 按官方 README 调整 `StateGraph` 相关签名；其余两个模块不受影响 |
| 端口占用 | 三个工程端口 8080/8081/8082 | 改 `application.yml` 的 `server.port` |

## 版本

Spring Boot `3.4.5` · Spring AI `1.0.0` · LangChain4j `1.0.0` · LangGraph4j `1.6.0-beta5`

升级只改根 `pom.xml` 的 `<properties>`，并跑一遍回归。

## 许可证

[MIT](LICENSE) © 2026 xiaoShany
