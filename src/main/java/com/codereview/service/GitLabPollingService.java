package com.codereview.service;

import com.codereview.config.AppProperties;
import com.codereview.model.entity.PollingState;
import com.codereview.repository.PollingStateRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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
    private final FeishuNotifyService feishuNotifyService;
    private final PollingStateRepository pollingStateRepository;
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
        Optional<PollingState> stateOpt = pollingStateRepository.findByProjectIdAndBranch(projectId, branch);
        String since = null;
        boolean isFirstPoll = stateOpt.isEmpty();

        if (stateOpt.isPresent()) {
            PollingState state = stateOpt.get();
            // 将 lastPolledAt (Unix timestamp) 转换为 ISO 8601 格式
            if (state.getLastPolledAt() != null) {
                since = Instant.ofEpochSecond(state.getLastPolledAt())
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
        if (isFirstPoll) {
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
                List<Map<String, Object>> diffs = gitLabService.getCommitDiff(gitlabUrl, token, Integer.parseInt(projectId), sha);

                // 过滤文件
                List<Map<String, Object>> filteredChanges = gitLabService.filterChanges(diffs);
                if (filteredChanges.isEmpty()) {
                    log.debug("提交 {} 没有需要审查的文件变更", sha);
                    continue;
                }

                // 格式化变更文本
                String changesText = gitLabService.formatChangesText(filteredChanges);
                String commitsText = gitLabService.formatCommitsText(List.of(commit));

                // 代码审查
                String reviewResult = codeReviewService.reviewCode(changesText, commitsText);

                // 回写 commit comment
                gitLabService.addCommitComment(gitlabUrl, token, Integer.parseInt(projectId), sha, reviewResult);

                // 发送飞书通知
                int score = codeReviewService.parseReviewScore(reviewResult);
                String title = String.format("代码审查 - %s (分数: %d)", sha.substring(0, 8), score);
                feishuNotifyService.sendMessage(reviewResult, "markdown", title, projectId, null);

                log.info("提交 {} 审查完成，评分: {}", sha, score);
            } catch (Exception e) {
                String sha = (String) commit.get("id");
                log.error("处理提交 {} 失败", sha, e);
                // 继续处理下一个提交
            }
        }
    }

    /**
     * 更新轮询状态
     */
    private void updatePollingState(String projectId, String branch, String lastCommitId) {
        Optional<PollingState> existing = pollingStateRepository.findByProjectIdAndBranch(projectId, branch);
        
        PollingState state;
        if (existing.isPresent()) {
            state = existing.get();
            state.setLastCommitId(lastCommitId);
            state.setLastPolledAt(Instant.now().getEpochSecond());
        } else {
            state = PollingState.builder()
                    .projectId(projectId)
                    .branch(branch)
                    .lastCommitId(lastCommitId)
                    .lastPolledAt(Instant.now().getEpochSecond())
                    .build();
        }

        pollingStateRepository.save(state);
        log.debug("更新轮询状态: projectId={}, branch={}, lastCommitId={}", 
                projectId, branch, lastCommitId);
    }
}
