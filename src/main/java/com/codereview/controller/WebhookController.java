package com.codereview.controller;

import com.codereview.config.AppProperties;
import com.codereview.service.WebhookProcessor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.net.URL;
import java.util.HashMap;
import java.util.Map;

/**
 * Webhook 控制器
 * 接收 GitLab Webhook 请求并异步处理
 */
@Slf4j
@RestController
@RequestMapping("/review")
@RequiredArgsConstructor
public class WebhookController {

    private final WebhookProcessor webhookProcessor;
    private final AppProperties appProperties;

    /**
     * GitLab Webhook 入口
     * POST /review/webhook
     *
     * 处理流程:
     * 1. 解析请求体
     * 2. 确定 GitLab URL 和 Token
     * 3. 生成 urlSlug
     * 4. 异步调用处理器
     * 5. 立即返回 200 OK
     */
    @PostMapping("/webhook")
    public ResponseEntity<Map<String, String>> handleWebhook(
            @RequestBody Map<String, Object> webhookData,
            @RequestHeader(value = "X-Gitlab-Token", required = false) String headerToken,
            @RequestHeader(value = "X-Gitlab-Instance", required = false) String headerInstance) {

        try {
            // 获取事件类型
            String objectKind = (String) webhookData.get("object_kind");
            log.info("收到 Webhook 请求: object_kind={}", objectKind);

            // 确定 GitLab URL: 环境变量 > 请求头 > webhook数据
            String gitlabUrl = resolveGitlabUrl(headerInstance, webhookData);
            
            // 确定 GitLab Token: 环境变量 > 请求头
            String gitlabToken = resolveGitlabToken(headerToken);

            // 生成 URL slug
            String urlSlug = generateUrlSlug(gitlabUrl);
            log.debug("GitLab URL: {}, urlSlug: {}", gitlabUrl, urlSlug);

            // 根据事件类型异步处理
            if ("merge_request".equals(objectKind)) {
                webhookProcessor.processMergeRequestEvent(webhookData, gitlabUrl, gitlabToken, urlSlug);
            } else if ("push".equals(objectKind)) {
                webhookProcessor.processPushEvent(webhookData, gitlabUrl, gitlabToken, urlSlug);
            } else {
                log.warn("不支持的事件类型: {}", objectKind);
            }

            // 立即返回成功响应
            Map<String, String> response = new HashMap<>();
            response.put("status", "ok");
            response.put("message", "Processing");
            return ResponseEntity.ok(response);

        } catch (Exception e) {
            log.error("处理 Webhook 请求失败", e);
            Map<String, String> response = new HashMap<>();
            response.put("status", "error");
            response.put("message", e.getMessage());
            return ResponseEntity.ok(response);
        }
    }

    /**
     * 健康检查
     * GET /review/health
     */
    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        Map<String, String> response = new HashMap<>();
        response.put("status", "ok");
        response.put("message", "Service is running");
        return ResponseEntity.ok(response);
    }

    /**
     * 解析 GitLab URL
     * 优先级: 环境变量(app配置) > 请求头 > webhook数据
     */
    private String resolveGitlabUrl(String headerInstance, Map<String, Object> webhookData) {
        // 1. 优先使用配置?URL
        String configUrl = appProperties.getGitlab().getUrl();
        if (StringUtils.hasText(configUrl)) {
            return configUrl;
        }

        // 2. 使用请求头中的 URL
        if (StringUtils.hasText(headerInstance)) {
            return headerInstance;
        }

        // 3. 从 webhook 数据中解析
        Object repository = webhookData.get("repository");
        if (repository instanceof Map) {
            String homepage = (String) ((Map<?, ?>) repository).get("homepage");
            if (StringUtils.hasText(homepage)) {
                return extractBaseUrl(homepage);
            }
        }

        Object project = webhookData.get("project");
        if (project instanceof Map) {
            String webUrl = (String) ((Map<?, ?>) project).get("web_url");
            if (StringUtils.hasText(webUrl)) {
                return extractBaseUrl(webUrl);
            }
        }

        return "";
    }

    /**
     * 解析 GitLab Token
     * 优先级: 环境变量(app配置) > 请求头
     */
    private String resolveGitlabToken(String headerToken) {
        String configToken = appProperties.getGitlab().getAccessToken();
        if (StringUtils.hasText(configToken)) {
            return configToken;
        }
        return headerToken != null ? headerToken : "";
    }

    /**
     * 从完整 URL 提取 base URL
     * https://gitlab.example.com/group/project -> https://gitlab.example.com
     */
    private String extractBaseUrl(String fullUrl) {
        try {
            URL url = new URL(fullUrl);
            return url.getProtocol() + "://" + url.getHost() + (url.getPort() > 0 ? ":" + url.getPort() : "");
        } catch (Exception e) {
            log.warn("解析 URL 失败: {}", fullUrl);
            return "";
        }
    }

    /**
     * 生成 URL slug
     * 将 URL 的域名部分转换为下划线格式
     * https://gitlab.example.com -> gitlab_example_com
     */
    private String generateUrlSlug(String url) {
        if (!StringUtils.hasText(url)) {
            return "";
        }
        try {
            URL u = new URL(url);
            return u.getHost().replace(".", "_").replace("-", "_");
        } catch (Exception e) {
            log.warn("生成 URL slug 失败: {}", url);
            return "";
        }
    }
}
