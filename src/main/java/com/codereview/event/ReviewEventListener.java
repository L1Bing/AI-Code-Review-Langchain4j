package com.codereview.event;

import com.codereview.model.dto.MergeRequestReviewDTO;
import com.codereview.model.dto.PushReviewDTO;
import com.codereview.model.entity.MrReviewLog;
import com.codereview.model.entity.PushReviewLog;
import com.codereview.repository.MrReviewLogRepository;
import com.codereview.repository.PushReviewLogRepository;
import com.codereview.service.FeishuNotifyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 审查事件监听器
 * 监听审查完成事件，执行通知和持久化
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReviewEventListener {

    private final FeishuNotifyService feishuNotifyService;
    private final MrReviewLogRepository mrReviewLogRepository;
    private final PushReviewLogRepository pushReviewLogRepository;

    /**
     * 处理 MR 审查完成事件
     * 1. 构建飞书 Markdown 消息
     * 2. 调用飞书通知服务发送消息
     * 3. 持久化到数据库
     */
    @EventListener
    public void onMergeRequestReviewed(MergeRequestReviewedEvent event) {
        MergeRequestReviewDTO dto = event.getReviewDTO();
        log.info("收到 MR 审查完成事件: project={}, author={}", dto.getProjectName(), dto.getAuthor());

        // 1. 发送飞书通知
        try {
            String content = buildMrNotifyContent(dto);
            String title = "AI代码审查 - " + dto.getProjectName();
            feishuNotifyService.sendMessage(content, "markdown", title, dto.getProjectName(), dto.getUrlSlug());
            log.info("MR 飞书通知发送成功: project={}", dto.getProjectName());
        } catch (Exception e) {
            log.error("MR 飞书通知发送失败: project={}", dto.getProjectName(), e);
        }

        // 2. 持久化到数据库
        try {
            MrReviewLog reviewLog = MrReviewLog.builder()
                    .projectName(dto.getProjectName())
                    .author(dto.getAuthor())
                    .sourceBranch(dto.getSourceBranch())
                    .targetBranch(dto.getTargetBranch())
                    .lastCommitId(dto.getLastCommitId())
                    .commitMessages(dto.getCommitMessages())
                    .reviewResult(dto.getReviewResult())
                    .score(dto.getScore())
                    .url(dto.getUrl())
                    .additions(dto.getAdditions())
                    .deletions(dto.getDeletions())
                    .updatedAt(dto.getUpdatedAt())
                    .build();
            mrReviewLogRepository.save(reviewLog);
            log.info("MR 审查记录保存成功: project={}, id={}", dto.getProjectName(), reviewLog.getId());
        } catch (Exception e) {
            log.error("MR 审查记录保存失败: project={}", dto.getProjectName(), e);
        }
    }

    /**
     * 处理 Push 审查完成事件
     * 1. 构建飞书 Markdown 消息
     * 2. 调用飞书通知服务发送消息
     * 3. 持久化到数据库
     */
    @EventListener
    public void onPushReviewed(PushReviewedEvent event) {
        PushReviewDTO dto = event.getReviewDTO();
        log.info("收到 Push 审查完成事件: project={}, author={}", dto.getProjectName(), dto.getAuthor());

        // 1. 发送飞书通知
        try {
            String content = buildPushNotifyContent(dto);
            String title = "AI代码审查 - " + dto.getProjectName();
            feishuNotifyService.sendMessage(content, "markdown", title, dto.getProjectName(), dto.getUrlSlug());
            log.info("Push 飞书通知发送成功: project={}", dto.getProjectName());
        } catch (Exception e) {
            log.error("Push 飞书通知发送失败: project={}", dto.getProjectName(), e);
        }

        // 2. 持久化到数据库
        try {
            PushReviewLog reviewLog = PushReviewLog.builder()
                    .projectName(dto.getProjectName())
                    .author(dto.getAuthor())
                    .branch(dto.getBranch())
                    .commitMessages(dto.getCommitMessages())
                    .reviewResult(dto.getReviewResult())
                    .score(dto.getScore())
                    .additions(dto.getAdditions())
                    .deletions(dto.getDeletions())
                    .updatedAt(dto.getUpdatedAt())
                    .build();
            pushReviewLogRepository.save(reviewLog);
            log.info("Push 审查记录保存成功: project={}, id={}", dto.getProjectName(), reviewLog.getId());
        } catch (Exception e) {
            log.error("Push 审查记录保存失败: project={}", dto.getProjectName(), e);
        }
    }

    /**
     * 构建 MR 飞书通知内容
     */
    private String buildMrNotifyContent(MergeRequestReviewDTO dto) {
        StringBuilder sb = new StringBuilder();
        sb.append("**项目**: ").append(dto.getProjectName()).append("\n");
        sb.append("**提交者**: ").append(dto.getAuthor()).append("\n");
        sb.append("**分支**: ").append(dto.getSourceBranch()).append(" -> ").append(dto.getTargetBranch()).append("\n");
        sb.append("**MR链接**: ").append(dto.getUrl()).append("\n");
        sb.append("**代码变更**: +").append(dto.getAdditions()).append(" -").append(dto.getDeletions()).append("\n");
        sb.append("**提交信息**: ").append(dto.getCommitMessages()).append("\n");
        sb.append("---\n");
        sb.append(dto.getReviewResult());
        return sb.toString();
    }

    /**
     * 构建 Push 飞书通知内容
     */
    private String buildPushNotifyContent(PushReviewDTO dto) {
        StringBuilder sb = new StringBuilder();
        sb.append("**项目**: ").append(dto.getProjectName()).append("\n");
        sb.append("**提交者**: ").append(dto.getAuthor()).append("\n");
        sb.append("**分支**: ").append(dto.getBranch()).append("\n");
        sb.append("**代码变更**: +").append(dto.getAdditions()).append(" -").append(dto.getDeletions()).append("\n");
        sb.append("**提交信息**:\n");

        List<PushReviewDTO.CommitInfo> commits = dto.getCommits();
        if (commits != null && !commits.isEmpty()) {
            for (PushReviewDTO.CommitInfo commit : commits) {
                sb.append("- ").append(commit.getMessage())
                  .append(" (").append(commit.getAuthor()).append(")\n");
            }
        }
        sb.append("---\n");
        sb.append(dto.getReviewResult());
        return sb.toString();
    }
}
