# AI Code Review

基于 Spring Boot 3.x + LangChain4j 的智能代码审查工具，集成 GitLab Webhook，支持多种 AI 模型进行自动化代码审查。

## 功能特性

- **GitLab 集成**: 通过 Webhook 接收 Push 和 Merge Request 事件，自动触发代码审查
- **多 AI 模型支持**: 支持 OpenAI、DeepSeek、Anthropic、Qwen(通义千问)、Ollama 等多种 LLM
- **多种审查风格**: 支持专业、毒舌、温和、幽默四种审查风格
- **飞书通知**: 审查结果可推送到飞书群机器人
- **Dashboard 界面**: 提供 Web 界面查看审查历史和统计
- **轮询模式**: 支持定时轮询 GitLab 项目进行审查
- **智能 Token 管理**: 自动截断过长的代码变更，确保不超过模型限制

## 技术栈

- **框架**: Spring Boot 3.4.1
- **AI 框架**: LangChain4j 1.0.0-beta2
- **数据库**: H2 (默认) / SQL Server
- **ORM**: MyBatis-Plus 3.5.10
- **模板引擎**: Thymeleaf

## 快速开始

### 环境要求

- JDK 17+
- Maven 3.6+

### 配置

1. 修改 `src/main/resources/application.yml`:

```yaml
# LLM 配置
app:
  llm:
    provider: qwen  # 可选: openai, deepseek, anthropic, qwen, ollama

  # GitLab 配置
  gitlab:
    url: "https://your-gitlab.com"
    access-token: "your-gitlab-token"

  # 飞书通知 (可选)
  feishu:
    enabled: true
    webhook-url: "https://open.feishu.cn/open-apis/bot/v2/hook/xxx"

# LangChain4j 配置 (以千问为例)
langchain4j:
  open-ai:
    chat-model:
      api-key: "your-api-key"
      base-url: "https://dashscope.aliyuncs.com/compatible-mode/v1"
      model-name: "qwen-max"
```

### 运行

```bash
# 编译
mvn clean package -DskipTests

# 运行
java -jar target/ai-code-review-1.0.0.jar
```

服务默认启动在 `http://localhost:5001`

## GitLab Webhook 配置

1. 进入 GitLab 项目 -> Settings -> Webhooks
2. 填写 URL: `http://your-server:5001/review/webhook`
3. 选择触发事件: Push events, Merge request events
4. 可选: 设置 Secret Token 用于验证

## API 接口

| 接口 | 方法 | 说明 |
|------|------|------|
| `/review/webhook` | POST | GitLab Webhook 入口 |
| `/review/health` | GET | 健康检查 |

## 审查风格

| 风格 | 代码 | 说明 |
|------|------|------|
| 专业 | `professional` | 使用标准的工程术语，保持专业严谨 |
| 毒舌 | `sarcastic` | 大胆使用讽刺性语言，但确保技术指正准确 |
| 温和 | `gentle` | 多用建议、可以考虑等温和措辞 |
| 幽默 | `humorous` | 在技术点评中加入适当幽默元素 |

在 `application.yml` 中配置:

```yaml
app:
  review:
    style: professional  # 可选: professional, sarcastic, gentle, humorous
```

## 评分维度

代码审查从以下五个维度进行评分 (各 0-20 分):

1. **代码质量**: 检查代码是否符合最佳实践，是否有明显的逻辑错误或边界情况未处理
2. **安全性**: 检查是否存在 SQL 注入、XSS、CSRF 等安全漏洞，是否有敏感信息泄露
3. **性能优化**: 检查是否有明显的性能问题，如 N+1 查询、内存泄漏、不必要的循环等
4. **可维护性**: 检查代码是否清晰易读，是否有适当的注释，是否遵循单一职责原则
5. **提交信息**: 检查提交信息是否清晰描述了变更内容

## 支持的文件类型

默认支持以下扩展名的代码文件审查:

`.java`, `.py`, `.php`, `.go`, `.js`, `.ts`, `.jsx`, `.tsx`, `.vue`, `.css`, `.scss`, `.html`, `.xml`, `.yml`, `.yaml`, `.json`, `.sql`, `.sh`, `.bat`, `.c`, `.cc`, `.cpp`, `.h`, `.hpp`, `.cs`, `.rb`, `.rs`, `.swift`, `.kt`, `.scala`, `.m`

## 项目结构

```
src/main/java/com/codereview/
├── Application.java              # 应用启动器
├── config/
│   ├── AppProperties.java        # 应用配置属性
│   ├── AsyncConfig.java          # 异步配置
│   ├── HttpClientConfig.java     # HTTP 客户端配置
│   └── LangChainConfig.java      # LangChain 配置
├── controller/
│   ├── DashboardController.java  # Dashboard 控制器
│   └── WebhookController.java    # Webhook 控制器
├── event/
│   ├── MergeRequestReviewedEvent.java
│   ├── PushReviewedEvent.java
│   └── ReviewEventListener.java
├── mapper/
│   ├── MrReviewLogMapper.java
│   ├── PushReviewLogMapper.java
│   └── PollingStateMapper.java
├── model/
│   ├── dto/
│   ├── entity/
│   └── enums/
└── service/
    ├── CodeReviewService.java    # 代码审查服务
    ├── FeishuNotifyService.java  # 飞书通知服务
    ├── GitLabService.java        # GitLab API 服务
    ├── GitLabPollingService.java # GitLab 轮询服务
    └── WebhookProcessor.java     # Webhook 处理器
```

## 数据库

默认使用 H2 嵌入式数据库，数据存储在 `./data/code_review.mv.db`。

访问 H2 控制台: `http://localhost:5001/h2-console`

- JDBC URL: `jdbc:h2:file:./data/code_review`
- 用户名: `sa`
- 密码: (空)

### 表关系概览

数据库包含 3 张表，相互独立无外键关联：

```
┌─────────────────────────────────────────────────────────────────────────┐
│                              数据库: code_review                         │
├─────────────────────────────────────────────────────────────────────────┤
│                                                                          │
│   ┌──────────────────┐      ┌──────────────────┐      ┌────────────────┐ │
│   │  mr_review_log   │      │ push_review_log  │      │ polling_state  │ │
│   ├──────────────────┤      ├──────────────────┤      ├────────────────┤ │
│   │ MR 审查日志       │      │ Push 审查日志     │      │ 轮询状态       │ │
│   │                  │      │                  │      │                │ │
│   │ 记录 MR 事件      │      │ 记录 Push 事件    │      │ 记录轮询进度   │ │
│   │ 的审查结果        │      │ 的审查结果        │      │                │ │
│   └──────────────────┘      └──────────────────┘      └────────────────┘ │
│                                                                          │
│   ┌──────────────────────────────────────────────────────────────────┐   │
│   │                        表之间无外键关联                           │   │
│   │            (独立存储，通过项目名称逻辑关联)                        │   │
│   └──────────────────────────────────────────────────────────────────┘   │
│                                                                          │
└─────────────────────────────────────────────────────────────────────────┘
```

### 表结构详解

#### 1. mr_review_log (MR 审查日志)

存储 Merge Request 事件的代码审查记录。

| 字段 | 类型 | 必填 | 说明 |
|------|------|:----:|------|
| `id` | BIGINT | ✓ | 主键，自增 |
| `project_name` | VARCHAR(255) | ✓ | 项目名称 |
| `author` | VARCHAR(255) | ✓ | 提交作者 |
| `source_branch` | VARCHAR(255) | ✓ | 源分支 |
| `target_branch` | VARCHAR(255) | ✓ | 目标分支 |
| `updated_at` | BIGINT | ✓ | 更新时间 (Unix timestamp) |
| `commit_messages` | CLOB | | 提交信息 |
| `score` | INT | | 审查评分 (0-100) |
| `url` | VARCHAR(1000) | | MR 链接 |
| `review_result` | CLOB | | 审查结果详情 |
| `additions` | INT | | 新增行数 (默认 0) |
| `deletions` | INT | | 删除行数 (默认 0) |
| `last_commit_id` | VARCHAR(255) | | 最后提交 SHA (去重用) |

**索引**: `idx_mr_updated_at`, `idx_mr_project_name`, `idx_mr_author`

#### 2. push_review_log (Push 审查日志)

存储直接 Push 到分支的代码审查记录。

| 字段 | 类型 | 必填 | 说明 |
|------|------|:----:|------|
| `id` | BIGINT | ✓ | 主键，自增 |
| `project_name` | VARCHAR(255) | ✓ | 项目名称 |
| `author` | VARCHAR(255) | ✓ | 提交作者 |
| `branch` | VARCHAR(255) | ✓ | 分支名称 |
| `updated_at` | BIGINT | ✓ | 更新时间 (Unix timestamp) |
| `commit_messages` | CLOB | | 提交信息 |
| `score` | INT | | 审查评分 (0-100) |
| `review_result` | CLOB | | 审查结果详情 |
| `additions` | INT | | 新增行数 (默认 0) |
| `deletions` | INT | | 删除行数 (默认 0) |

**索引**: `idx_push_updated_at`, `idx_push_project_name`, `idx_push_author`, `idx_push_branch`

#### 3. polling_state (轮询状态)

记录轮询服务的进度，用于增量获取新提交。

| 字段 | 类型 | 必填 | 说明 |
|------|------|:----:|------|
| `id` | BIGINT | ✓ | 主键，自增 |
| `project_id` | VARCHAR(255) | ✓ | GitLab 项目 ID/路径 |
| `branch` | VARCHAR(255) | ✓ | 分支名称 |
| `last_commit_id` | VARCHAR(255) | | 上次处理的 commit SHA |
| `last_polled_at` | BIGINT | | 上次轮询时间 (Unix timestamp) |

**唯一约束**: `(project_id, branch)`

### 表对比

| 特性 | mr_review_log | push_review_log | polling_state |
|------|:-------------:|:---------------:|:-------------:|
| 存储内容 | 审查结果 | 审查结果 | 轮询进度 |
| 触发方式 | MR Webhook | Push Webhook | 定时轮询 |
| 分支信息 | 源+目标分支 | 单分支 | 单分支 |
| 评分字段 | ✓ | ✓ | ✗ |
| 审查结果 | ✓ | ✓ | ✗ |
| 去重机制 | last_commit_id | ✗ | last_commit_id |

### 数据流程

```
                    ┌─────────────────┐
                    │    GitLab       │
                    └────────┬────────┘
                             │
          ┌──────────────────┼──────────────────┐
          │                  │                  │
          ▼                  ▼                  ▼
   ┌─────────────┐   ┌─────────────┐   ┌─────────────┐
   │ MR Webhook  │   │Push Webhook │   │   Polling   │
   └──────┬──────┘   └──────┬──────┘   └──────┬──────┘
          │                  │                  │
          ▼                  ▼                  ▼
   ┌─────────────┐   ┌─────────────┐   ┌─────────────┐
   │ AI 代码审查 │   │ AI 代码审查 │   │ AI 代码审查 │
   └──────┬──────┘   └──────┬──────┘   └──────┬──────┘
          │                  │                  │
          ▼                  ▼                  ▼
   ┌─────────────┐   ┌─────────────┐   ┌─────────────┐
   │mr_review_log│   │push_review  │   │push_review  │
   │             │   │    _log     │   │    _log     │
   └─────────────┘   └─────────────┘   └─────────────┘
                                            │
                                            │ 同时更新
                                            ▼
                                     ┌─────────────┐
                                     │polling_state│
                                     └─────────────┘
```

### 常用查询

```sql
-- 查询所有审查记录 (MR + Push)
SELECT 'MR' as type, project_name, author, score, updated_at FROM mr_review_log
UNION ALL
SELECT 'Push' as type, project_name, author, score, updated_at FROM push_review_log
ORDER BY updated_at DESC;

-- 查询某项目的审查统计
SELECT project_name, COUNT(*) as review_count, AVG(score) as avg_score
FROM mr_review_log 
WHERE project_name = 'your-project-name'
GROUP BY project_name;

-- 查询轮询状态
SELECT * FROM polling_state;
```

## License

MIT License
