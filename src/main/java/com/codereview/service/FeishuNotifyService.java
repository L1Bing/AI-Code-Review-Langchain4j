package com.codereview.service;

import com.codereview.config.AppProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.util.Map;

/**
 * 飞书通知服务
 * 负责向飞书机器人发送消息通知
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FeishuNotifyService {

    private final AppProperties appProperties;
    private final OkHttpClient okHttpClient;
    private final ObjectMapper objectMapper;

    private static final MediaType JSON_MEDIA_TYPE = MediaType.parse("application/json; charset=utf-8");

    /**
     * 发送消息到飞书
     * @param content 消息内容
     * @param msgType 消息类型: "text" 或 "markdown"
     * @param title 消息标题（markdown 类型时使用）
     * @param projectName 项目名（用于路由到项目级 webhook）
     * @param urlSlug GitLab URL slug（用于路由到 URL 级 webhook）
     */
    public void sendMessage(String content, String msgType, String title, String projectName, String urlSlug) {
        // 检查是否启用飞书通知
        if (!appProperties.getFeishu().isEnabled()) {
            log.debug("飞书通知未启用，跳过发送");
            return;
        }

        // 获取 webhook URL
        String webhookUrl = getWebhookUrl(projectName, urlSlug);
        if (!StringUtils.hasText(webhookUrl)) {
            log.warn("未配置飞书 webhook URL，无法发送消息");
            return;
        }

        try {
            // 构建消息
            String jsonBody = buildMessageBody(content, msgType, title);
            
            // 发送请求
            RequestBody requestBody = RequestBody.create(jsonBody, JSON_MEDIA_TYPE);
            Request request = new Request.Builder()
                    .url(webhookUrl)
                    .post(requestBody)
                    .build();

            try (Response response = okHttpClient.newCall(request).execute()) {
                if (response.isSuccessful()) {
                    ResponseBody body = response.body();
                    if (body != null) {
                        String responseStr = body.string();
                        // 检查响应是否成功
                        if (responseStr.contains("\"msg\":\"success\"") || responseStr.contains("\"StatusMessage\":\"success\"")) {
                            log.info("飞书消息发送成功，projectName={}", projectName);
                        } else {
                            log.warn("飞书消息发送可能失败，响应: {}", responseStr);
                        }
                    }
                } else {
                    log.error("飞书消息发送失败，HTTP {}: {}", response.code(), response.message());
                }
            }
        } catch (Exception e) {
            // 异常不应中断主流程，只记录日志
            log.error("发送飞书消息异常，projectName={}", projectName, e);
        }
    }

    /**
     * 获取 webhook URL（优先级路由）
     * 优先级:
     *   1. feishu.webhookUrls.{PROJECT_NAME} (项目级)
     *   2. feishu.webhookUrls.{URL_SLUG} (URL 级)
     *   3. feishu.webhookUrl (全局)
     */
    private String getWebhookUrl(String projectName, String urlSlug) {
        Map<String, String> webhookUrls = appProperties.getFeishu().getWebhookUrls();

        // 1. 尝试项目级 webhook
        if (StringUtils.hasText(projectName) && webhookUrls != null) {
            String projectWebhook = webhookUrls.get(projectName);
            if (StringUtils.hasText(projectWebhook)) {
                log.debug("使用项目级 webhook: {}", projectName);
                return projectWebhook;
            }
        }

        // 2. 尝试 URL slug 级 webhook
        if (StringUtils.hasText(urlSlug) && webhookUrls != null) {
            String urlWebhook = webhookUrls.get(urlSlug);
            if (StringUtils.hasText(urlWebhook)) {
                log.debug("使用 URL slug 级 webhook: {}", urlSlug);
                return urlWebhook;
            }
        }

        // 3. 使用全局 webhook
        String globalWebhook = appProperties.getFeishu().getWebhookUrl();
        if (StringUtils.hasText(globalWebhook)) {
            log.debug("使用全局 webhook");
            return globalWebhook;
        }

        return null;
    }

    /**
     * 构建消息体
     */
    private String buildMessageBody(String content, String msgType, String title) throws Exception {
        Map<String, Object> message = new HashMap<>();

        if ("markdown".equalsIgnoreCase(msgType)) {
            // Markdown 类型使用飞书卡片消息
            message.put("msg_type", "interactive");
            
            // 构建卡片结构
            Map<String, Object> card = new HashMap<>();
            card.put("schema", "2.0");
            
            // body
            Map<String, Object> body = new HashMap<>();
            Map<String, Object>[] elements = new Map[1];
            Map<String, Object> mdElement = new HashMap<>();
            mdElement.put("tag", "markdown");
            mdElement.put("content", content);
            elements[0] = mdElement;
            body.put("elements", elements);
            card.put("body", body);
            
            // header
            Map<String, Object> header = new HashMap<>();
            Map<String, Object> titleMap = new HashMap<>();
            titleMap.put("tag", "plain_text");
            titleMap.put("content", StringUtils.hasText(title) ? title : "代码审查结果");
            header.put("title", titleMap);
            header.put("template", "blue");
            card.put("header", header);
            
            message.put("card", card);
        } else {
            // Text 类型
            message.put("msg_type", "text");
            Map<String, String> contentMap = new HashMap<>();
            contentMap.put("text", content);
            message.put("content", contentMap);
        }

        return objectMapper.writeValueAsString(message);
    }
}
