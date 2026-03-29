package com.codereview.service;

import com.codereview.config.AppProperties;
import com.codereview.model.enums.ReviewStyle;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.yaml.snakeyaml.Yaml;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 代码审查服务
 * 使用 LangChain4j 进行 AI 代码审查
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CodeReviewService {

    private final ChatLanguageModel chatLanguageModel;
    private final AppProperties appProperties;

    /** 系统消息模板 */
    private String systemMessageTemplate;

    /** 用户消息模板 */
    private String userMessageTemplate;

    /** 评分提取正则 */
    private static final Pattern SCORE_PATTERN = Pattern.compile("总分[::：]\\s*(\\d+)分?");

    /**
     * 初始化时加载 prompt 模板
     */
    @PostConstruct
    public void init() {
        Map<String, String> prompts = loadPrompts();
        this.systemMessageTemplate = prompts.get("system_message");
        this.userMessageTemplate = prompts.get("user_message");
        log.info("成功加载 Prompt 模板");
    }

    /**
     * 审查代码变更（含 token 截断）
     * @param changesText 代码变更文本
     * @param commitsText 提交信息文本
     * @return 审查结果
     */
    public String reviewCode(String changesText, String commitsText) {
        log.info("开始代码审查...");

        int maxTokens = appProperties.getReview().getMaxTokens();

        // Token 截断处理
        int currentTokens = estimateTokens(changesText);
        if (currentTokens > maxTokens) {
            log.warn("changesText token 数 ({}) 超过限制 ({}), 进行截断", currentTokens, maxTokens);
            changesText = truncateByTokens(changesText, maxTokens);
        }

        // 获取审查风格
        String styleCode = appProperties.getReview().getStyle();
        ReviewStyle style = ReviewStyle.fromCode(styleCode);

        // 构建 prompt
        String systemPrompt = systemMessageTemplate.replace("{style}", style.getDisplayName() + " - " + style.getDescription());
        String userPrompt = userMessageTemplate
                .replace("{diffs_text}", changesText)
                .replace("{commits_text}", commitsText != null ? commitsText : "");

        try {
            // 构建消息
            SystemMessage systemMsg = SystemMessage.from(systemPrompt);
            UserMessage userMsg = UserMessage.from(userPrompt);

            // 打印发送给 LLM 的内容
            log.info("========== LLM 请求内容 ==========");
            log.info("System Prompt:\n{}", systemPrompt);
            log.info("User Prompt:\n{}", userPrompt);
            log.info("==================================");

            // 调用 LLM
            log.debug("调用 LLM 审查代码...");
            ChatResponse response = chatLanguageModel.chat(systemMsg, userMsg);
            String result = response.aiMessage().text();

            // 打印 LLM 返回的结果
            log.info("========== LLM 响应内容 ==========");
            log.info("Response:\n{}", result);
            log.info("==================================");

            // 清理结果
            result = cleanReviewResult(result);

            log.info("代码审查完成");
            return result;
        } catch (Exception e) {
            log.error("代码审查失败", e);
            return "代码审查失败: " + e.getMessage();
        }
    }

    /**
     * 从审查结果中提取评分
     * @param reviewText 审查结果文本
     * @return 评分 0-100，解析失败返回 0
     */
    public int parseReviewScore(String reviewText) {
        if (reviewText == null || reviewText.isBlank()) {
            return 0;
        }

        Matcher matcher = SCORE_PATTERN.matcher(reviewText);
        if (matcher.find()) {
            try {
                return Integer.parseInt(matcher.group(1));
            } catch (NumberFormatException e) {
                log.warn("解析评分失败: {}", matcher.group(1));
            }
        }
        return 0;
    }

    /**
     * 加载 Prompt 模板
     * 从 prompt-templates.yml 读取
     */
    private Map<String, String> loadPrompts() {
        Map<String, String> result = new HashMap<>();
        try {
            ClassPathResource resource = new ClassPathResource("prompt-templates.yml");
            Yaml yaml = new Yaml();
            try (InputStream inputStream = resource.getInputStream()) {
                Map<String, Object> data = yaml.load(inputStream);
                
                // 读取 review 节点
                Map<String, Object> review = (Map<String, Object>) data.get("review");
                if (review != null) {
                    // 读取 system_message
                    Map<String, Object> systemMessage = (Map<String, Object>) review.get("system_message");
                    if (systemMessage != null) {
                        result.put("system_message", (String) systemMessage.get("content"));
                    }
                    
                    // 读取 user_message
                    Map<String, Object> userMessage = (Map<String, Object>) review.get("user_message");
                    if (userMessage != null) {
                        result.put("user_message", (String) userMessage.get("content"));
                    }
                }
            }
        } catch (Exception e) {
            log.error("加载 Prompt 模板失败，使用默认模板", e);
            // 设置默认模板
            result.put("system_message", "你是一位资深的软件开发工程师，请审查以下代码变更。当前审查风格: {style}");
            result.put("user_message", "请审查以下代码变更:\n\n## 代码变更:\n{diffs_text}\n\n## 提交信息:\n{commits_text}");
        }
        return result;
    }

    /**
     * 简单的 token 估算
     * 粗略估算：使用 text.length() / 3
     */
    private int estimateTokens(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        return text.length() / 3;
    }

    /**
     * 截断文本到指定 token 数
     */
    private String truncateByTokens(String text, int maxTokens) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        // 粗略估算：每个 token 约 3 个字符
        int maxChars = maxTokens * 3;
        if (text.length() <= maxChars) {
            return text;
        }
        return text.substring(0, maxChars) + "\n... (内容已截断)";
    }

    /**
     * 清理 LLM 输出
     * 去除开头的 ```markdown 和结尾的 ```
     */
    private String cleanReviewResult(String result) {
        if (result == null || result.isEmpty()) {
            return result;
        }

        String cleaned = result.trim();

        // 移除开头的 ```markdown 或 ```
        if (cleaned.startsWith("```markdown")) {
            cleaned = cleaned.substring("```markdown".length());
        } else if (cleaned.startsWith("```")) {
            cleaned = cleaned.substring(3);
        }

        // 移除结尾的 ```
        if (cleaned.endsWith("```")) {
            cleaned = cleaned.substring(0, cleaned.length() - 3);
        }

        return cleaned.trim();
    }
}
