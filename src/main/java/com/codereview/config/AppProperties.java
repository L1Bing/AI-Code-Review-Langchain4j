package com.codereview.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 应用配置属性类
 * 绑定 application.yml 中 app 前缀的所有配置
 */
@Data
@Component
@ConfigurationProperties(prefix = "app")
public class AppProperties {

    /** LLM 相关配置 */
    private LlmProperties llm = new LlmProperties();

    /** 代码审查配置 */
    private ReviewProperties review = new ReviewProperties();

    /** Push 审查配置 */
    private PushProperties push = new PushProperties();

    /** MR 审查配置 */
    private MergeProperties merge = new MergeProperties();

    /** GitLab 配置 */
    private GitLabProperties gitlab = new GitLabProperties();

    /** 飞书配置 */
    private FeishuProperties feishu = new FeishuProperties();

    /** 轮询配置 */
    private PollingProperties polling = new PollingProperties();

    /** LLM 配置 */
    @Data
    public static class LlmProperties {
        /** LLM 提供商: openai, deepseek, anthropic, qwen, ollama */
        private String provider = "deepseek";
    }

    /** 审查配置 */
    @Data
    public static class ReviewProperties {
        /** 支持审查的文件扩展名 */
        private String supportedExtensions = ".java,.py,.php,.go,.js,.ts,.jsx,.tsx,.vue,.css,.scss,.html,.xml,.yml,.yaml,.json,.sql,.sh,.bat,.c,.cc,.cpp,.h,.hpp,.cs,.rb,.rs,.swift,.kt,.scala,.m";
        /** 最大 Token 数 */
        private int maxTokens = 10000;
        /** 审查风格: professional, sarcastic, gentle, humorous */
        private String style = "professional";
    }

    /** Push 审查配置 */
    @Data
    public static class PushProperties {
        /** 是否启用 Push 审查 */
        private boolean reviewEnabled = true;
    }

    /** MR 审查配置 */
    @Data
    public static class MergeProperties {
        /** 是否只审查受保护分支 */
        private boolean reviewOnlyProtectedBranches = false;
    }

    /** GitLab 配置 */
    @Data
    public static class GitLabProperties {
        /** GitLab URL */
        private String url = "";
        /** GitLab Access Token */
        private String accessToken = "";
        /** 是否启用评论功能（回写到 GitLab） */
        private boolean commentEnabled = false;
    }

    /** 飞书配置 */
    @Data
    public static class FeishuProperties {
        /** 是否启用飞书通知 */
        private boolean enabled = false;
        /** 默认 Webhook URL */
        private String webhookUrl = "";
        /** 项目级 Webhook URLs: key=项目名称, value=webhook URL */
        private Map<String, String> webhookUrls = new HashMap<>();
    }

    /** 轮询配置 */
    @Data
    public static class PollingProperties {
        /** 是否启用轮询模式 */
        private boolean enabled = false;
        /** 轮询间隔（秒），默认300秒(5分钟) */
        private int intervalSeconds = 300;
        /** 需要轮询的 GitLab 项目ID列表 */
        private List<String> projectIds = new ArrayList<>();
        /** 需要轮询的分支列表，为空则轮询所有分支 */
        private List<String> branches = new ArrayList<>();
    }
}
