package com.codereview.service;

import com.codereview.config.AppProperties;
import com.codereview.mapper.MrReviewLogMapper;
import com.codereview.mapper.PushReviewLogMapper;
import com.codereview.model.entity.MrReviewLog;
import com.codereview.model.entity.PushReviewLog;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 重新审查服务
 * 对已有的 MR 或 Push 记录重新执行代码审查，覆盖写回数据库
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReReviewService {

    private final MrReviewLogMapper mrReviewLogMapper;
    private final PushReviewLogMapper pushReviewLogMapper;
    private final GitLabService gitLabService;
    private final CodeReviewService codeReviewService;
    private final AppProperties appProperties;

    /** 从 GitLab MR URL 中提取 projectPath 和 mrIid */
    private static final Pattern MR_URL_PATTERN = Pattern.compile("/(.+)/-/merge_requests/(\\d+)");

    /**
     * 对已有 MR 记录重新执行审查
     * 从 url 字段解析 projectPath + mrIid，重新拉 GitLab diff，重新调 LLM，覆盖更新数据库
     */
    public Map<String, Object> reReviewMr(Long id) {
        MrReviewLog reviewLog = mrReviewLogMapper.selectById(id);
        if (reviewLog == null) {
            return fail("记录不存在: id=" + id);
        }

        String url = reviewLog.getUrl();
        if (url == null || url.isBlank()) {
            return fail("该记录没有 MR URL，无法重新拉取 diff");
        }

        // 从 URL 解析 projectPath 和 mrIid
        Matcher matcher = MR_URL_PATTERN.matcher(url);
        if (!matcher.find()) {
            return fail("无法从 URL 解析项目路径和 MR IID: " + url);
        }
        String projectPath = matcher.group(1);
        int mrIid = Integer.parseInt(matcher.group(2));

        String gitlabUrl = appProperties.getGitlab().getUrl();
        String token = appProperties.getGitlab().getAccessToken();

        log.info("重新审查 MR: id={}, projectPath={}, mrIid={}", id, projectPath, mrIid);

        // 拉取 MR Changes
        List<Map<String, Object>> changes = gitLabService.getMergeRequestChanges(gitlabUrl, token, projectPath, mrIid);
        List<Map<String, Object>> filtered = gitLabService.filterChanges(changes);
        if (filtered.isEmpty()) {
            return fail("该 MR 过滤后没有可审查的文件（可能只修改了配置/图片等非代码文件）");
        }

        // 统计行数
        int additions = 0, deletions = 0;
        for (Map<String, Object> change : filtered) {
            Object a = change.get("additions");
            Object d = change.get("deletions");
            additions += a instanceof Number ? ((Number) a).intValue() : 0;
            deletions += d instanceof Number ? ((Number) d).intValue() : 0;
        }

        // 拉取 Commits
        List<Map<String, Object>> commits = gitLabService.getMergeRequestCommits(gitlabUrl, token, projectPath, mrIid);

        // 格式化
        String changesText = gitLabService.formatChangesText(filtered);
        String commitsText = gitLabService.formatCommitsText(commits);

        // 调用 LLM
        String reviewResult = codeReviewService.reviewCode(changesText, commitsText);
        int score = codeReviewService.parseReviewScore(reviewResult);

        // 覆盖更新数据库
        reviewLog.setReviewResult(reviewResult);
        reviewLog.setScore(score);
        reviewLog.setAdditions(additions);
        reviewLog.setDeletions(deletions);
        reviewLog.setUpdatedAt(System.currentTimeMillis() / 1000);
        mrReviewLogMapper.updateById(reviewLog);

        log.info("MR 重新审查完成: id={}, score={}", id, score);
        return success("重新审查完成", score);
    }

    /**
     * 对已有 Push 记录重新执行审查
     * Push 记录未存储 commitSha，无法重新拉 diff，
     * 降级为基于已有 commitMessages 重新调用 LLM
     */
    public Map<String, Object> reReviewPush(Long id) {
        PushReviewLog reviewLog = pushReviewLogMapper.selectById(id);
        if (reviewLog == null) {
            return fail("记录不存在: id=" + id);
        }

        String commitMessages = reviewLog.getCommitMessages();
        if (commitMessages == null || commitMessages.isBlank()) {
            return fail("该记录没有提交信息，无法重新审查");
        }

        log.info("重新审查 Push（基于提交信息）: id={}", id);

        // Push 无 commitSha，仅凭 commitMessages 重调 LLM
        String reviewResult = codeReviewService.reviewCode("", commitMessages);
        int score = codeReviewService.parseReviewScore(reviewResult);

        reviewLog.setReviewResult(reviewResult);
        reviewLog.setScore(score);
        reviewLog.setUpdatedAt(System.currentTimeMillis() / 1000);
        pushReviewLogMapper.updateById(reviewLog);

        log.info("Push 重新审查完成: id={}, score={}", id, score);
        return success("重新审查完成（基于提交信息，未重新拉取代码变更）", score);
    }

    private Map<String, Object> success(String message, int score) {
        Map<String, Object> result = new HashMap<>();
        result.put("success", true);
        result.put("message", message);
        result.put("score", score);
        return result;
    }

    private Map<String, Object> fail(String message) {
        Map<String, Object> result = new HashMap<>();
        result.put("success", false);
        result.put("message", message);
        return result;
    }
}
