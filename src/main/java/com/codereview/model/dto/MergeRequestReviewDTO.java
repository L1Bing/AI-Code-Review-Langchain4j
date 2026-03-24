package com.codereview.model.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * MR 审查数据传输对象
 * 用于在审查流程中传递数据
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MergeRequestReviewDTO {

    /** 项目名称 */
    private String projectName;

    /** 提交作者 */
    private String author;

    /** 源分支 */
    private String sourceBranch;

    /** 目标分支 */
    private String targetBranch;

    /** 最后一次提交的 commit ID */
    private String lastCommitId;

    /** 审查结果 */
    private String reviewResult;

    /** 审查评分 */
    private int score;

    /** 新增行数 */
    private int additions;

    /** 删除行数 */
    private int deletions;

    /** MR 链接 */
    private String url;

    /** 更新时间 (Unix timestamp) */
    private long updatedAt;

    /** 提交信息列表 */
    private List<CommitInfo> commits;

    /** 原始 webhook 数据 */
    private Map<String, Object> webhookData;

    /** GitLab URL 变换 (如 www.gitlab.com -> www_gitlab_com) */
    private String urlSlug;

    /**
     * 获取合并的提交信息
     * @return 用分号分隔的所有 commit message
     */
    public String getCommitMessages() {
        if (commits == null || commits.isEmpty()) {
            return "";
        }
        return commits.stream()
                .map(CommitInfo::getMessage)
                .collect(Collectors.joining("; "));
    }

    /**
     * 提交信息内部类
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CommitInfo {
        /** 提交信息 */
        private String message;
        /** 提交作者 */
        private String author;
        /** 提交时间 */
        private String timestamp;
        /** 提交链接 */
        private String url;
    }
}
