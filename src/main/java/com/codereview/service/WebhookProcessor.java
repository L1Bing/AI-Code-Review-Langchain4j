package com.codereview.service;

import com.codereview.config.AppProperties;
import com.codereview.event.MergeRequestReviewedEvent;
import com.codereview.event.PushReviewedEvent;
import com.codereview.mapper.MrReviewLogMapper;
import com.codereview.model.dto.MergeRequestReviewDTO;
import com.codereview.model.dto.PushReviewDTO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Webhook 处理器
 * 异步处理 GitLab Webhook 事件的完整流程
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WebhookProcessor {

    private final GitLabService gitLabService;
    private final CodeReviewService codeReviewService;
    private final MrReviewLogMapper mrReviewLogMapper;
    private final ApplicationEventPublisher eventPublisher;
    private final AppProperties appProperties;

    /**
     * 异步处理 MR 事件
     * 完整流程: 解析数据 -> 前置检查 -> 获取变更 -> 代码审查 -> 回写 -> 发布事件
     */
    @Async
    public void processMergeRequestEvent(Map<String, Object> webhookData, String gitlabUrl, String token, String urlSlug) {
        try {
            log.info("开始处理 MR 事件...");

            // 1. 解析 webhook 数据
            Map<String, Object> objectAttributes = getNestedValue(webhookData, "object_attributes");
            if (objectAttributes == null) {
                log.warn("MR webhook 数据缺少 object_attributes");
                return;
            }

            Integer mrIid = getInteger(objectAttributes, "iid");
            String targetProjectId = String.valueOf(getInteger(objectAttributes, "target_project_id"));
            String action = (String) objectAttributes.get("action");
            String sourceBranch = (String) objectAttributes.get("source_branch");
            String targetBranch = (String) objectAttributes.get("target_branch");
            String mrUrl = (String) objectAttributes.get("url");

            // 草稿检查
            Boolean workInProgress = (Boolean) objectAttributes.get("work_in_progress");
            Boolean draft = (Boolean) objectAttributes.get("draft");
            boolean isDraft = Boolean.TRUE.equals(workInProgress) || Boolean.TRUE.equals(draft);

            // 项目名称
            Map<String, Object> project = getNestedValue(webhookData, "project");
            String projectName = project != null ?
                    (String) project.getOrDefault("name", project.get("path_with_namespace")) : "unknown";

            // 最后提交ID
            Map<String, Object> lastCommit = getNestedValue(objectAttributes, "last_commit");
            String lastCommitId = lastCommit != null ? (String) lastCommit.get("id") : "";

            // 作者
            Map<String, Object> user = getNestedValue(webhookData, "user");
            String author = user != null ?
                    (String) user.getOrDefault("username", user.get("name")) : "unknown";

            log.info("MR 事件: project={}, mrIid={}, action={}, author={}", projectName, mrIid, action, author);

            // 2. 草稿 MR 检查
            if (isDraft) {
                log.info("跳过草稿 MR: project={}, mrIid={}", projectName, mrIid);
                return;
            }

            // 3. 受保护分支检
            if (appProperties.getMerge().isReviewOnlyProtectedBranches()) {
                List<String> protectedBranches = gitLabService.getProtectedBranches(gitlabUrl, token, targetProjectId);
                if (!protectedBranches.contains(targetBranch)) {
                    log.info("目标分支不是受保护分支，跳过审查: targetBranch={}", targetBranch);
                    return;
                }
            }

            // 4. 去重检查
            if (mrReviewLogMapper.findByProjectNameAndSourceBranchAndTargetBranchAndLastCommitId(
                    projectName, sourceBranch, targetBranch, lastCommitId) != null) {
                log.info("MR 已审查过，跳过: project={}, lastCommitId={}", projectName, lastCommitId);
                return;
            }

            // 5. 获取 MR Changes
            List<Map<String, Object>> changes = gitLabService.getMergeRequestChanges(gitlabUrl, token, targetProjectId, mrIid);
            if (changes.isEmpty()) {
                log.warn("MR 没有变更内容: project={}, mrIid={}", projectName, mrIid);
                return;
            }

            // 6. 过滤文件
            List<Map<String, Object>> filteredChanges = gitLabService.filterChanges(changes);
            if (filteredChanges.isEmpty()) {
                log.info("过滤后没有需要审查的文件: project={}, mrIid={}", projectName, mrIid);
                return;
            }

            // 7. 统计行数
            int totalAdditions = 0;
            int totalDeletions = 0;
            for (Map<String, Object> change : filteredChanges) {
                totalAdditions += getInteger(change, "additions");
                totalDeletions += getInteger(change, "deletions");
            }

            // 8. 获取提交列表
            List<Map<String, Object>> commits = gitLabService.getMergeRequestCommits(gitlabUrl, token, targetProjectId, mrIid);

            // 9. 格式化文件
            String changesText = gitLabService.formatChangesText(filteredChanges);
            String commitsText = gitLabService.formatCommitsText(commits);

            // 10. 代码审查
            String reviewResult = codeReviewService.reviewCode(changesText, commitsText);
            int score = codeReviewService.parseReviewScore(reviewResult);

            // 11. 回写 MR Notes
            if (appProperties.getGitlab().isCommentEnabled()) {
                gitLabService.addMergeRequestNote(gitlabUrl, token, targetProjectId, mrIid, reviewResult);
                log.debug("已将审查结果评论到 MR: project={}, mrIid={}", projectName, mrIid);
            } else {
                log.debug("GitLab 评论功能未启用，跳过 MR 评论");
            }

            // 12. 构建 DTO 并发布事件
            List<MergeRequestReviewDTO.CommitInfo> commitInfoList = commits.stream()
                    .map(c -> MergeRequestReviewDTO.CommitInfo.builder()
                            .message((String) c.get("message"))
                            .author(getCommitAuthor(c))
                            .timestamp((String) c.get("created_at"))
                            .url((String) c.get("web_url"))
                            .build())
                    .collect(Collectors.toList());

            MergeRequestReviewDTO dto = MergeRequestReviewDTO.builder()
                    .projectName(projectName)
                    .author(author)
                    .sourceBranch(sourceBranch)
                    .targetBranch(targetBranch)
                    .lastCommitId(lastCommitId)
                    .reviewResult(reviewResult)
                    .score(score)
                    .additions(totalAdditions)
                    .deletions(totalDeletions)
                    .url(mrUrl)
                    .updatedAt(System.currentTimeMillis() / 1000)
                    .commits(commitInfoList)
                    .webhookData(webhookData)
                    .urlSlug(urlSlug)
                    .build();

            eventPublisher.publishEvent(new MergeRequestReviewedEvent(this, dto));
            log.info("MR 审查完成: project={}, mrIid={}, score={}", projectName, mrIid, score);

        } catch (Exception e) {
            log.error("处理 MR 事件失败", e);
        }
    }

    /**
     * 异步处理 Push 事件
     * 完整流程: 检查配置 -> 解析数据 -> 判断场景 -> 获取变更 -> 代码审查 -> 回写 -> 发布事件
     */
    @Async
    public void processPushEvent(Map<String, Object> webhookData, String gitlabUrl, String token, String urlSlug) {
        try {
            // 前置检查: 是否启用 Push 审查
            if (!appProperties.getPush().isReviewEnabled()) {
                log.debug("Push 审查未启用，跳过处理");
                return;
            }

            log.info("开始处理 Push 事件...");

            // 1. 解析 webhook 数据
            String beforeSha = (String) webhookData.get("before");
            String afterSha = (String) webhookData.get("after");
            String ref = (String) webhookData.get("ref");
            String branch = extractBranchName(ref);

            Map<String, Object> project = getNestedValue(webhookData, "project");
            String projectId = project != null ? String.valueOf(getInteger(project, "id")) : null;
            String projectName = project != null ?
                    (String) project.getOrDefault("name", project.get("path_with_namespace")) : "unknown";

            String author = (String) webhookData.getOrDefault("user_username", 
                    webhookData.get("user_name"));
            if (author == null) {
                author = "unknown";
            }

            log.info("Push 事件: project={}, branch={}, author={}", projectName, branch, author);

            // 2. 判断 Push 场景
            List<Map<String, Object>> diffs;
            if (isZeroSha(beforeSha)) {
                // 分支创建: 获取最后一个 commit 的 diff
                log.info("检测到分支创建: branch={}", branch);
                diffs = gitLabService.getCommitDiff(gitlabUrl, token, projectId, afterSha);
            } else if (isZeroSha(afterSha)) {
                // 分支删除: 不处理
                log.info("检测到分支删除，跳过: branch={}", branch);
                return;
            } else {
                // 正常 Push: 比较两个 commit
                Map<String, Object> compareResult = gitLabService.repositoryCompare(
                        gitlabUrl, token, projectId, beforeSha, afterSha);
                Object diffsObj = compareResult.get("diffs");
                diffs = diffsObj instanceof List ? (List<Map<String, Object>>) diffsObj : Collections.emptyList();
            }

            if (diffs == null || diffs.isEmpty()) {
                log.info("Push 没有变更内容: project={}, branch={}", projectName, branch);
                return;
            }

            // 3. 转换 diffs 格式（确保有 new_path, diff 字段）
            List<Map<String, Object>> changes = diffs.stream()
                    .map(d -> {
                        Map<String, Object> change = new HashMap<>(d);
                        if (!change.containsKey("new_path") && change.containsKey("path")) {
                            change.put("new_path", change.get("path"));
                        }
                        return change;
                    })
                    .collect(Collectors.toList());

            // 4. 过滤文件
            List<Map<String, Object>> filteredChanges = gitLabService.filterChanges(changes);
            if (filteredChanges.isEmpty()) {
                log.info("过滤后没有需要审查的文件: project={}, branch={}", projectName, branch);
                return;
            }

            // 5. 统计行数
            int totalAdditions = 0;
            int totalDeletions = 0;
            for (Map<String, Object> change : filteredChanges) {
                totalAdditions += getInteger(change, "additions");
                totalDeletions += getInteger(change, "deletions");
            }

            // 6. 格式化文件
            String changesText = gitLabService.formatChangesText(filteredChanges);
            
            // 从 webhook 获取 commits 数组格式
            List<Map<String, Object>> webhookCommits = (List<Map<String, Object>>) webhookData.get("commits");
            String commitsText = formatWebhookCommits(webhookCommits);

            // 7. 代码审查
            String reviewResult = codeReviewService.reviewCode(changesText, commitsText);
            int score = codeReviewService.parseReviewScore(reviewResult);

            // 8. 回写 Commit Notes
            if (appProperties.getGitlab().isCommentEnabled()) {
                gitLabService.addCommitComment(gitlabUrl, token, projectId, afterSha, reviewResult);
                log.debug("已将审查结果评论到 Commit: project={}, sha={}", projectName, afterSha);
            } else {
                log.debug("GitLab 评论功能未启用，跳过 Commit 评论");
            }

            // 9. 构建 DTO 并发布事件
            List<PushReviewDTO.CommitInfo> commitInfoList = new ArrayList<>();
            if (webhookCommits != null) {
                for (Map<String, Object> c : webhookCommits) {
                    Map<String, Object> commitAuthor = getNestedValue(c, "author");
                    String commitAuthorName = commitAuthor != null ? (String) commitAuthor.get("name") : "";
                    
                    commitInfoList.add(PushReviewDTO.CommitInfo.builder()
                            .message((String) c.get("message"))
                            .author(commitAuthorName)
                            .timestamp((String) c.get("timestamp"))
                            .url((String) c.get("url"))
                            .build());
                }
            }

            PushReviewDTO dto = PushReviewDTO.builder()
                    .projectName(projectName)
                    .author(author)
                    .branch(branch)
                    .reviewResult(reviewResult)
                    .score(score)
                    .additions(totalAdditions)
                    .deletions(totalDeletions)
                    .updatedAt(System.currentTimeMillis() / 1000)
                    .commits(commitInfoList)
                    .webhookData(webhookData)
                    .urlSlug(urlSlug)
                    .build();

            eventPublisher.publishEvent(new PushReviewedEvent(this, dto));
            log.info("Push 审查完成: project={}, branch={}, score={}", projectName, branch, score);

        } catch (Exception e) {
            log.error("处理 Push 事件失败", e);
        }
    }

    // ================= 工具方法 =================

    /**
     * 安全获取嵌套 Map 值
     */
    @SuppressWarnings("unchecked")
    private <T> T getNestedValue(Map<String, Object> map, String... keys) {
        Object current = map;
        for (String key : keys) {
            if (current instanceof Map) {
                current = ((Map<String, Object>) current).get(key);
            } else {
                return null;
            }
        }
        return (T) current;
    }

    /**
     * 安全获取 Integer 值
     */
    private int getInteger(Map<String, Object> map, String key) {
        Object value = map.get(key);
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        return 0;
    }

    /**
     * 获取提交作者名
     */
    private String getCommitAuthor(Map<String, Object> commit) {
        Object authorName = commit.get("author_name");
        if (authorName != null) {
            return authorName.toString();
        }
        Object author = commit.get("author");
        if (author instanceof Map) {
            Object name = ((Map<?, ?>) author).get("name");
            if (name != null) {
                return name.toString();
            }
        }
        return "";
    }

    /**
     * 判断 SHA 是否全为零（分支创建/删除的标志）
     */
    private boolean isZeroSha(String sha) {
        return sha != null && sha.matches("^0+$");
    }

    /**
     * 从 ref 中提取分支名
     * refs/heads/main -> main
     */
    private String extractBranchName(String ref) {
        if (ref != null && ref.startsWith("refs/heads/")) {
            return ref.substring("refs/heads/".length());
        }
        return ref;
    }

    /**
     * 格式化 webhook commits 为文本
     */
    @SuppressWarnings("unchecked")
    private String formatWebhookCommits(List<Map<String, Object>> commits) {
        if (commits == null || commits.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Map<String, Object> commit : commits) {
            String message = (String) commit.get("message");
            Map<String, Object> author = (Map<String, Object>) commit.get("author");
            String authorName = author != null ? (String) author.get("name") : "";
            if (message != null) {
                sb.append("提交: ").append(message.trim())
                  .append(" (作者: ").append(authorName).append(")\n");
            }
        }
        return sb.toString();
    }
}
