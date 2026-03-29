package com.codereview.service;

import com.codereview.config.AppProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import okhttp3.*;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * GitLab API 交互服务
 * 封装所有与 GitLab API 的交互逻辑
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GitLabService {

    private final AppProperties appProperties;
    private final OkHttpClient okHttpClient;
    private final ObjectMapper objectMapper;

    private static final String PRIVATE_TOKEN_HEADER = "PRIVATE-TOKEN";
    private static final MediaType JSON_MEDIA_TYPE = MediaType.parse("application/json; charset=utf-8");

    // ================= MR 相关 =================

    /**
     * 获取 MR 变更列表（含 diff）
     * GET /api/v4/projects/{projectId}/merge_requests/{mrIid}/changes?access_raw_diffs=true
     * 带重试机制：3次重试，每次间隔10秒
     * @param projectId 项目ID或URL编码的项目路径
     */
    public List<Map<String, Object>> getMergeRequestChanges(String gitlabUrl, String token, String projectId, int mrIid) {
        String encodedProjectId = encodeProjectId(projectId);
        String url = resolveGitlabUrl(gitlabUrl) + "/api/v4/projects/" + encodedProjectId
                + "/merge_requests/" + mrIid + "/changes?access_raw_diffs=true";
        String resolvedToken = resolveToken(token);

        int maxRetries = 3;
        int retryIntervalSeconds = 10;

        for (int attempt = 1; attempt <= maxRetries; attempt++) {
            try {
                Map<String, Object> response = executeGetRequest(url, resolvedToken);
                if (response != null && response.containsKey("changes")) {
                    Object changesObj = response.get("changes");
                    if (changesObj instanceof List) {
                        return (List<Map<String, Object>>) changesObj;
                    }
                }
                return Collections.emptyList();
            } catch (Exception e) {
                log.warn("获取 MR 变更失败，第 {}/{} 次尝试: {}", attempt, maxRetries, e.getMessage());
                if (attempt < maxRetries) {
                    try {
                        Thread.sleep(retryIntervalSeconds * 1000L);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                } else {
                    log.error("获取 MR 变更最终失败，projectId={}, mrIid={}", projectId, mrIid, e);
                }
            }
        }
        return Collections.emptyList();
    }

    /**
     * 获取 MR 提交列表
     * GET /api/v4/projects/{projectId}/merge_requests/{mrIid}/commits
     * @param projectId 项目ID或URL编码的项目路径
     */
    public List<Map<String, Object>> getMergeRequestCommits(String gitlabUrl, String token, String projectId, int mrIid) {
        String encodedProjectId = encodeProjectId(projectId);
        String url = resolveGitlabUrl(gitlabUrl) + "/api/v4/projects/" + encodedProjectId
                + "/merge_requests/" + mrIid + "/commits";
        String resolvedToken = resolveToken(token);

        try {
            return executeGetListRequest(url, resolvedToken);
        } catch (Exception e) {
            log.error("获取 MR commits 失败，projectId={}, mrIid={}", projectId, mrIid, e);
            return Collections.emptyList();
        }
    }

    /**
     * 回写审查结果到 MR Notes
     * POST /api/v4/projects/{projectId}/merge_requests/{mrIid}/notes
     * @param projectId 项目ID或URL编码的项目路径
     */
    public void addMergeRequestNote(String gitlabUrl, String token, String projectId, int mrIid, String reviewResult) {
        String encodedProjectId = encodeProjectId(projectId);
        String url = resolveGitlabUrl(gitlabUrl) + "/api/v4/projects/" + encodedProjectId
                + "/merge_requests/" + mrIid + "/notes";
        String resolvedToken = resolveToken(token);

        Map<String, String> body = Map.of("body", "Auto Review Result:\n" + reviewResult);
        try {
            executePostRequest(url, resolvedToken, body);
            log.info("成功添加 MR Note，projectId={}, mrIid={}", projectId, mrIid);
        } catch (Exception e) {
            log.error("添加 MR Note 失败，projectId={}, mrIid={}", projectId, mrIid, e);
        }
    }

    /**
     * 获取受保护分支列表
     * GET /api/v4/projects/{projectId}/protected_branches
     * @param projectId 项目ID或URL编码的项目路径
     */
    public List<String> getProtectedBranches(String gitlabUrl, String token, String projectId) {
        String encodedProjectId = encodeProjectId(projectId);
        String url = resolveGitlabUrl(gitlabUrl) + "/api/v4/projects/" + encodedProjectId + "/protected_branches";
        String resolvedToken = resolveToken(token);

        try {
            List<Map<String, Object>> branches = executeGetListRequest(url, resolvedToken);
            return branches.stream()
                    .map(b -> (String) b.get("name"))
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.error("获取受保护分支失败，projectId={}", projectId, e);
            return Collections.emptyList();
        }
    }

    // ================= Push 相关 =================

    /**
     * 获取单个 commit 的 diff
     * GET /api/v4/projects/{projectId}/repository/commits/{sha}/diff
     * @param projectId 项目ID或URL编码的项目路径
     */
    public List<Map<String, Object>> getCommitDiff(String gitlabUrl, String token, String projectId, String sha) {
        // URL 编码项目ID（支持路径格式如 group/project）
        String encodedProjectId = encodeProjectId(projectId);
        String url = resolveGitlabUrl(gitlabUrl) + "/api/v4/projects/" + encodedProjectId
                + "/repository/commits/" + sha + "/diff";
        String resolvedToken = resolveToken(token);

        try {
            return executeGetListRequest(url, resolvedToken);
        } catch (Exception e) {
            log.error("获取 commit diff 失败，projectId={}, sha={}", projectId, sha, e);
            return Collections.emptyList();
        }
    }

    /**
     * 比较两个 commit 之间的差异
     * GET /api/v4/projects/{projectId}/repository/compare?from={from}&to={to}
     * @param projectId 项目ID或URL编码的项目路径
     */
    public Map<String, Object> repositoryCompare(String gitlabUrl, String token, String projectId, String from, String to) {
        String encodedProjectId = encodeProjectId(projectId);
        String url = resolveGitlabUrl(gitlabUrl) + "/api/v4/projects/" + encodedProjectId
                + "/repository/compare?from=" + from + "&to=" + to;
        String resolvedToken = resolveToken(token);

        try {
            Map<String, Object> response = executeGetRequest(url, resolvedToken);
            return response != null ? response : Collections.emptyMap();
        } catch (Exception e) {
            log.error("比较 commits 失败，projectId={}, from={}, to={}", projectId, from, to, e);
            return Collections.emptyMap();
        }
    }

    /**
     * 回写审查结果到 Commit Notes
     * POST /api/v4/projects/{projectId}/repository/commits/{sha}/comments
     * @param projectId 项目ID或URL编码的项目路径
     */
    public void addCommitComment(String gitlabUrl, String token, String projectId, String sha, String reviewResult) {
        String encodedProjectId = encodeProjectId(projectId);
        String url = resolveGitlabUrl(gitlabUrl) + "/api/v4/projects/" + encodedProjectId
                + "/repository/commits/" + sha + "/comments";
        String resolvedToken = resolveToken(token);

        Map<String, String> body = Map.of("note", "Auto Review Result:\n" + reviewResult);
        try {
            executePostRequest(url, resolvedToken, body);
            log.info("成功添加 Commit Comment，projectId={}, sha={}", projectId, sha);
        } catch (Exception e) {
            log.error("添加 Commit Comment 失败，projectId={}, sha={}", projectId, sha, e);
        }
    }

    // ================= 轮询相关 =================

    /**
     * 获取项目分支列表
     * GET /api/v4/projects/{projectId}/repository/branches
     * @param projectId 项目ID或URL编码的项目路径
     */
    public List<Map<String, Object>> getProjectBranches(String gitlabUrl, String token, String projectId) {
        String encodedProjectId = encodeProjectId(projectId);
        String url = resolveGitlabUrl(gitlabUrl) + "/api/v4/projects/" + encodedProjectId + "/repository/branches";
        String resolvedToken = resolveToken(token);

        try {
            return executeGetListRequest(url, resolvedToken);
        } catch (Exception e) {
            log.error("获取项目分支失败，projectId={}", projectId, e);
            return Collections.emptyList();
        }
    }

    /**
     * 获取分支的提交列表（按时间排序，用于增量获取）
     * GET /api/v4/projects/{projectId}/repository/commits?ref_name={branch}&since={since}
     * @param projectId 项目ID或URL编码的项目路径
     */
    public List<Map<String, Object>> getBranchCommits(String gitlabUrl, String token, String projectId,
                                                       String branch, String since) {
        String encodedProjectId = encodeProjectId(projectId);
        StringBuilder urlBuilder = new StringBuilder();
        urlBuilder.append(resolveGitlabUrl(gitlabUrl))
                .append("/api/v4/projects/").append(encodedProjectId)
                .append("/repository/commits?ref_name=").append(branch);

        if (StringUtils.hasText(since)) {
            urlBuilder.append("&since=").append(since);
        }

        String resolvedToken = resolveToken(token);

        try {
            return executeGetListRequest(urlBuilder.toString(), resolvedToken);
        } catch (Exception e) {
            log.error("获取分支 commits 失败，projectId={}, branch={}", projectId, branch, e);
            return Collections.emptyList();
        }
    }

    // ================= 工具方法 =================

    /**
     * URL 编码项目 ID
     * GitLab API 支持使用数字 ID 或 URL 编码的项目路径
     * 例如: "group/project" -> "group%2Fproject"
     */
    private String encodeProjectId(String projectId) {
        if (projectId == null || projectId.isBlank()) {
            return projectId;
        }
        // 如果已经是纯数字，直接返回
        if (projectId.matches("^\\d+$")) {
            return projectId;
        }
        // 否则进行 URL 编码（主要处理路径中的 "/"）
        return projectId.replace("/", "%2F");
    }

    /**
     * 过滤文件变更 - 按支持的扩展名过滤
     * - 排除已删除的文件 (deleted_file=true)
     * - 按 SUPPORTED_EXTENSIONS 配置过滤文件类型
     * - 统计每个文件?additions/deletions
     */
    public List<Map<String, Object>> filterChanges(List<Map<String, Object>> changes) {
        if (changes == null || changes.isEmpty()) {
            return Collections.emptyList();
        }

        String supportedExtensions = appProperties.getReview().getSupportedExtensions();
        Set<String> extensionSet = Arrays.stream(supportedExtensions.split(","))
                .map(String::trim)
                .map(String::toLowerCase)
                .collect(Collectors.toSet());

        // 用于统计新增行和删除行的正则
        Pattern addLinePattern = Pattern.compile("^\\+(?!\\+\\+)");
        Pattern deleteLinePattern = Pattern.compile("^-(?!--)");

        return changes.stream()
                .filter(change -> {
                    // 排除已删除的文件
                    Boolean deletedFile = (Boolean) change.get("deleted_file");
                    if (Boolean.TRUE.equals(deletedFile)) {
                        return false;
                    }
                    // 按扩展名过滤
                    String newPath = (String) change.get("new_path");
                    if (newPath == null) {
                        return false;
                    }
                    int lastDot = newPath.lastIndexOf('.');
                    if (lastDot < 0) {
                        return false;
                    }
                    String extension = newPath.substring(lastDot).toLowerCase();
                    return extensionSet.contains(extension);
                })
                .map(change -> {
                    // 统计 additions ?deletions
                    Map<String, Object> result = new HashMap<>(change);
                    String diff = (String) change.get("diff");
                    if (diff != null) {
                        String[] lines = diff.split("\n");
                        int additions = 0;
                        int deletions = 0;
                        for (String line : lines) {
                            if (addLinePattern.matcher(line).find()) {
                                additions++;
                            } else if (deleteLinePattern.matcher(line).find()) {
                                deletions++;
                            }
                        }
                        result.put("additions", additions);
                        result.put("deletions", deletions);
                    }
                    return result;
                })
                .collect(Collectors.toList());
    }

    /**
     * ?changes 列表格式化为 diff 文本
     * 格式: "文件: {new_path}\n{diff}\n---\n"
     */
    public String formatChangesText(List<Map<String, Object>> changes) {
        if (changes == null || changes.isEmpty()) {
            return "";
        }

        StringBuilder sb = new StringBuilder();
        for (Map<String, Object> change : changes) {
            String newPath = (String) change.get("new_path");
            String diff = (String) change.get("diff");
            if (newPath != null && diff != null) {
                sb.append("\u6587\u4ef6: ").append(newPath).append("\n");
                sb.append(diff).append("\n");
                sb.append("---\n");
            }
        }
        return sb.toString();
    }

    /**
     * ?commits 格式化为文本
     * 格式: "提交: {message} (作? {author})\n"
     */
    public String formatCommitsText(List<Map<String, Object>> commits) {
        if (commits == null || commits.isEmpty()) {
            return "";
        }

        StringBuilder sb = new StringBuilder();
        for (Map<String, Object> commit : commits) {
            String message = (String) commit.get("message");
            String authorName = "";
            Object authorObj = commit.get("author_name");
            if (authorObj != null) {
                authorName = authorObj.toString();
            } else {
                // 尝试从嵌套的 author 对象获取
                Object author = commit.get("author");
                if (author instanceof Map) {
                    Object name = ((Map<?, ?>) author).get("name");
                    if (name != null) {
                        authorName = name.toString();
                    }
                }
            }
            if (message != null) {
                sb.append("\u63d0\u4ea4: ").append(message.trim())
                  .append(" (\u4f5c\u8005: ").append(authorName).append(")\n");
            }
        }
        return sb.toString();
    }

    // ================= 私有辅助方法 =================

    /**
     * 解析 GitLab URL，参数优先，否则使用配置
     */
    private String resolveGitlabUrl(String gitlabUrl) {
        if (StringUtils.hasText(gitlabUrl)) {
            return gitlabUrl.endsWith("/") ? gitlabUrl.substring(0, gitlabUrl.length() - 1) : gitlabUrl;
        }
        String configUrl = appProperties.getGitlab().getUrl();
        if (StringUtils.hasText(configUrl)) {
            return configUrl.endsWith("/") ? configUrl.substring(0, configUrl.length() - 1) : configUrl;
        }
        throw new IllegalArgumentException("GitLab URL \u672a\u914d\u7f6e");
    }

    /**
     * 解析 Token，参数优先，否则使用配置
     */
    private String resolveToken(String token) {
        if (StringUtils.hasText(token)) {
            return token;
        }
        String configToken = appProperties.getGitlab().getAccessToken();
        if (StringUtils.hasText(configToken)) {
            return configToken;
        }
        throw new IllegalArgumentException("GitLab Access Token \u672a\u914d\u7f6e");
    }

    /**
     * 执行 GET 请求，返?Map
     */
    private Map<String, Object> executeGetRequest(String url, String token) throws IOException {
        Request request = new Request.Builder()
                .url(url)
                .header(PRIVATE_TOKEN_HEADER, token)
                .get()
                .build();

        try (Response response = okHttpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("HTTP \u8bf7\u6c42\u5931\u8d25: " + response.code() + " - " + response.message());
            }
            ResponseBody body = response.body();
            if (body != null) {
                String jsonStr = body.string();
                return objectMapper.readValue(jsonStr, new TypeReference<Map<String, Object>>() {});
            }
            return null;
        }
    }

    /**
     * 执行 GET 请求，返?List
     */
    private List<Map<String, Object>> executeGetListRequest(String url, String token) throws IOException {
        Request request = new Request.Builder()
                .url(url)
                .header(PRIVATE_TOKEN_HEADER, token)
                .get()
                .build();

        try (Response response = okHttpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("HTTP \u8bf7\u6c42\u5931\u8d25: " + response.code() + " - " + response.message());
            }
            ResponseBody body = response.body();
            if (body != null) {
                String jsonStr = body.string();
                return objectMapper.readValue(jsonStr, new TypeReference<List<Map<String, Object>>>() {});
            }
            return Collections.emptyList();
        }
    }

    /**
     * 执行 POST 请求
     */
    private void executePostRequest(String url, String token, Map<String, String> bodyMap) throws IOException {
        String jsonBody = objectMapper.writeValueAsString(bodyMap);
        RequestBody requestBody = RequestBody.create(jsonBody, JSON_MEDIA_TYPE);

        Request request = new Request.Builder()
                .url(url)
                .header(PRIVATE_TOKEN_HEADER, token)
                .post(requestBody)
                .build();

        try (Response response = okHttpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                throw new IOException("HTTP POST \u8bf7\u6c42\u5931\u8d25: " + response.code() + " - " + response.message());
            }
        }
    }
}
