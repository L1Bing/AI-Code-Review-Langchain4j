package com.codereview.config;

import dev.langchain4j.model.chat.ChatLanguageModel;
import dev.langchain4j.model.anthropic.AnthropicChatModel;
import dev.langchain4j.model.openai.OpenAiChatModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
/**
 * LangChain4j 配置类
 * 根据 app.llm.provider 配置选择不同的 ChatLanguageModel
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class LangChainConfig {

    private final AppProperties appProperties;

    // OpenAI/DeepSeek/Qwen 配置 (都从 langchain4j.open-ai 配置读取，通过 provider 切换)
    @Value("${langchain4j.open-ai.chat-model.api-key:demo}")
    private String openaiApiKey;
    @Value("${langchain4j.open-ai.chat-model.base-url:https://api.openai.com/v1}")
    private String openaiBaseUrl;
    @Value("${langchain4j.open-ai.chat-model.model-name:gpt-4o-mini}")
    private String openaiModel;

    // Ollama 配置
    @Value("${OLLAMA_API_BASE_URL:http://localhost:11434}")
    private String ollamaBaseUrl;
    @Value("${OLLAMA_API_MODEL:deepseek-r1:latest}")
    private String ollamaModel;

    // Anthropic 配置
    @Value("${ANTHROPIC_API_KEY:demo}")
    private String anthropicApiKey;
    @Value("${ANTHROPIC_API_MODEL:claude-sonnet-4-5-20250929}")
    private String anthropicModel;
    @Value("${ANTHROPIC_MAX_TOKENS:4096}")
    private int anthropicMaxTokens;

    /**
     * 创建 ChatLanguageModel Bean
     * 根据配置的 provider 选择对应的模型实例
     */
    @Bean
    @Primary
    public ChatLanguageModel chatLanguageModel() {
        String provider = appProperties.getLlm().getProvider().toLowerCase();
        log.info("初始化 LLM 提供商: {}", provider);

        return switch (provider) {
            case "openai", "deepseek", "qwen" -> buildOpenAiModel(openaiApiKey, openaiBaseUrl, openaiModel);
            case "ollama" -> buildOpenAiModel("ollama", ollamaBaseUrl, ollamaModel);
            case "anthropic" -> buildAnthropicModel();
            default -> {
                log.warn("未知的 LLM 提供商: {}, 使用默认配置", provider);
                yield buildOpenAiModel(openaiApiKey, openaiBaseUrl, openaiModel);
            }
        };
    }

    /**
     * 构建 OpenAI 兼容的模型 (OpenAI/DeepSeek/Qwen/Ollama 都兼容 OpenAI API)
     */
    private ChatLanguageModel buildOpenAiModel(String apiKey, String baseUrl, String modelName) {
        log.info("构建 OpenAI 兼容模型 - baseUrl: {}, model: {}", baseUrl, modelName);
        return OpenAiChatModel.builder()
                .apiKey(apiKey)
                .baseUrl(baseUrl)
                .modelName(modelName)
                .logRequests(false)
                .logResponses(false)
                .build();
    }

    /**
     * 构建 Anthropic 模型
     */
    private ChatLanguageModel buildAnthropicModel() {
        log.info("构建 Anthropic 模型 - model: {}", anthropicModel);
        return AnthropicChatModel.builder()
                .apiKey(anthropicApiKey)
                .modelName(anthropicModel)
                .maxTokens(anthropicMaxTokens)
                .build();
    }
}
