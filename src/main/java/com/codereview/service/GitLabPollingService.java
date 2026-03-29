package com.codereview.service;

import com.codereview.config.AppProperties;
import com.codereview.mapper.PollingStateMapper;
import com.codereview.model.entity.PollingState;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.codereview.event.PushReviewedEvent;
import com.codereview.model.dto.PushReviewDTO;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * GitLab 轮询服务
 * 定时轮询 GitLab API 增量获取提交记录并进行代码审查
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GitLabPollingService {

    private final AppProperties appProperties;
    private final GitLabService gitLabService;
    private final CodeReviewService codeReviewService;
    private final PollingStateMapper pollingStateMapper;
    private final ApplicationEventPublisher eventPublisher;

    private static final DateTimeFormatter ISO_FORMATTER = DateTimeFormatter.ISO_INSTANT;

    /**
     * 定时轮询任务
     * 使用 fixedDelay 确保上一次轮询完成后才开始下一次
     */
    @Scheduled(fixedDelayString = "#{${app.polling.interval-seconds:300} * 1000}")
    public void pollGitLabCommits() {
        // 前置检查：轮询功能是否启用
        if (!appProperties.getPolling().isEnabled()) {
            log.trace("轮询功能未启用，跳过执行");
            return;
        }

        List<String> projectIds = appProperties.getPolling().getProjectIds();
        if (projectIds == null || projectIds.isEmpty()) {
            log.warn("未配置轮询项目 ID，跳过轮询");
            return;
        }

        log.info("开始轮询 GitLab 提交，项目数: {}", projectIds.size());

        String gitlabUrl = appProperties.getGitlab().getUrl();
        String token = appProperties.getGitlab().getAccessToken();

        // 遍历每个项目
        for (String projectId : projectIds) {
            try {
                pollProjectCommits(gitlabUrl, token, projectId);
            } catch (Exception e) {
                log.error("轮询项目 {} 失败", projectId, e);
                // 继续处理下一个项目，不中断整个流程
            }
        }

        log.info("轮询任务完成");
    }

    /**
     * 轮询单个项目的提交
     */
    private void pollProjectCommits(String gitlabUrl, String token, String projectId) {
        log.debug("开始轮询项目: {}", projectId);

        // 获取需要轮询的分支列表
        List<String> branches = getBranchesToPoll(gitlabUrl, token, projectId);
        if (branches.isEmpty()) {
            log.warn("项目 {} 没有可轮询的分支", projectId);
            return;
        }

        // 遍历每个分支
        for (String branch : branches) {
            try {
                pollBranchCommits(gitlabUrl, token, projectId, branch);
            } catch (Exception e) {
                log.error("轮询项目 {} 分支 {} 失败", projectId, branch, e);
                // 继续处理下一个分支
            }
        }
    }

    /**
     * 获取需要轮询的分支列表
     */
    private List<String> getBranchesToPoll(String gitlabUrl, String token, String projectId) {
        // 优先使用配置的分支列表
        List<String> configuredBranches = appProperties.getPolling().getBranches();
        if (configuredBranches != null && !configuredBranches.isEmpty()) {
            return configuredBranches;
        }

        // 否则获取项目所有分支
        List<Map<String, Object>> allBranches = gitLabService.getProjectBranches(gitlabUrl, token, projectId);
        return allBranches.stream()
                .map(b -> (String) b.get("name"))
                .filter(name -> name != null && !name.isBlank())
                .toList();
    }

    /**
     * 轮询单个分支的提交
     */
    private void pollBranchCommits(String gitlabUrl, String token, String projectId, String branch) {
        log.debug("轮询项目 {} 分支 {}", projectId, branch);

        // 获取上次轮询状态
        PollingState stateOpt = pollingStateMapper.findByProjectIdAndBranch(projectId, branch);
        String since = null;


        if (stateOpt != null) {
            // 将 lastPolledAt (Unix timestamp) 转换为 ISO 8601 格式
            if (stateOpt.getLastPolledAt() != null) {
                since = Instant.ofEpochSecond(stateOpt.getLastPolledAt())
                        .atOffset(ZoneOffset.UTC)
                        .format(DateTimeFormatter.ISO_INSTANT);
            }
        }

        // 获取新的 commits
        List<Map<String, Object>> commits = gitLabService.getBranchCommits(gitlabUrl, token, projectId, branch, since);
        
        if (commits.isEmpty()) {
            log.debug("项目 {} 分支 {} 没有新提交", projectId, branch);
            return;
        }

        log.info("项目 {} 分支 {} 发现 {} 个新提交", projectId, branch, commits.size());

        // 首次轮询只记录状态，不审查（避免全量审查历史提交）
        if (stateOpt == null) {
            log.info("项目 {} 分支 {} 首次轮询，只记录状态，不进行审查", projectId, branch);
            if (!commits.isEmpty()) {
                String latestCommitId = (String) commits.get(0).get("id");
                updatePollingState(projectId, branch, latestCommitId);
            }
            return;
        }

        // 处理新提交并进行代码审查
        processNewCommits(gitlabUrl, token, projectId, branch, commits);

        // 更新轮询状态（使用最新的 commit ID）
        if (!commits.isEmpty()) {
            String latestCommitId = (String) commits.get(0).get("id");
            updatePollingState(projectId, branch, latestCommitId);
        }
    }

    /**
     * 处理新提交 - 进行代码审查
     */
    private void processNewCommits(String gitlabUrl, String token, String projectId, String branch,
                                   List<Map<String, Object>> commits) {
        for (Map<String, Object> commit : commits) {
            try {
                String sha = (String) commit.get("id");
                String message = (String) commit.get("message");
                log.info("审查提交: {} - {}", sha, message != null ? message.substring(0, Math.min(50, message.length())) : "");

                // 获取 commit diff
                List<Map<String, Object>> diffs = gitLabService.getCommitDiff(gitlabUrl, token, projectId, sha);

                // 过滤文件
                List<Map<String, Object>> filteredChanges = gitLabService.filterChanges(diffs);
                if (filteredChanges.isEmpty()) {
                    log.debug("提交 {} 没有需要审查的文件变更", sha);
                    continue;
                }

                // 统计行数
                int additions = 0, deletions = 0;
                for (Map<String, Object> change : filteredChanges) {
                    Object a = change.get("additions");
                    Object d = change.get("deletions");
                    additions += a instanceof Number ? ((Number) a).intValue() : 0;
                    deletions += d instanceof Number ? ((Number) d).intValue() : 0;
                }

                // 格式化变更文本
                String changesText = gitLabService.formatChangesText(filteredChanges);
                String commitsText = gitLabService.formatCommitsText(List.of(commit));

                // 代码审查
                String reviewResult = codeReviewService.reviewCode(changesText, commitsText);
                int score = codeReviewService.parseReviewScore(reviewResult);

                // 回写 commit comment
                if (appProperties.getGitlab().isCommentEnabled()) {
                    gitLabService.addCommitComment(gitlabUrl, token, projectId, sha, reviewResult);
                    log.debug("已将审查结果评论到 Commit: sha={}", sha);
                }

                // 获取作者信息
                Object authorName = commit.get("author_name");
                String author = authorName != null ? authorName.toString() : projectId;

                // 构建 DTO，发布事件（由 ReviewEventListener 统一处理写库和飞书通知）
                PushReviewDTO.CommitInfo commitInfo = PushReviewDTO.CommitInfo.builder()
                        .message(message)
                        .author(author)
                        .timestamp((String) commit.get("created_at"))
                        .url((String) commit.get("web_url"))
                        .build();

                PushReviewDTO dto = PushReviewDTO.builder()
                        .projectName(projectId)
                        .author(author)
                        .branch(branch)
                        .reviewResult(reviewResult)
                        .score(score)
                        .additions(additions)
                        .deletions(deletions)
                        .updatedAt(System.currentTimeMillis() / 1000)
                        .commits(List.of(commitInfo))
                        .urlSlug(null)
                        .build();

                eventPublisher.publishEvent(new PushReviewedEvent(this, dto));
                log.info("提交 {} 审查完成，评分: {}", sha, score);

            } catch (Exception e) {
                String sha = (String) commit.get("id");
                log.error("处理提交 {} 失败", sha, e);
            }
        }
    }

    /**
     * 更新轮询状态
     */
    private void updatePollingState(String projectId, String branch, String lastCommitId) {
        PollingState existing = pollingStateMapper.findByProjectIdAndBranch(projectId, branch);

        if (existing != null) {
            existing.setLastCommitId(lastCommitId);
            existing.setLastPolledAt(Instant.now().getEpochSecond());
            pollingStateMapper.updateById(existing);
        } else {
            PollingState state = PollingState.builder()
                    .projectId(projectId)
                    .branch(branch)
                    .lastCommitId(lastCommitId)
                    .lastPolledAt(Instant.now().getEpochSecond())
                    .build();
            pollingStateMapper.insert(state);
        }

        log.debug("更新轮询状态: projectId={}, branch={}, lastCommitId={}",
                projectId, branch, lastCommitId);
    }
}
