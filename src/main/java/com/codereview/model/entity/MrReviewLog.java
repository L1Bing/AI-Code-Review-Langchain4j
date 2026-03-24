package com.codereview.model.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * MR 审查日志实体
 */
@Data
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "mr_review_log", indexes = {
    @Index(name = "idx_mr_updated_at", columnList = "updatedAt")
})
public class MrReviewLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 项目名称 */
    @Column(nullable = false)
    private String projectName;

    /** 提交作者 */
    @Column(nullable = false)
    private String author;

    /** 源分支 */
    @Column(nullable = false)
    private String sourceBranch;

    /** 目标分支 */
    @Column(nullable = false)
    private String targetBranch;

    /** 更新时间 (Unix timestamp) */
    @Column(nullable = false)
    private Long updatedAt;

    /** 提交信息 */
    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String commitMessages;

    /** 审查评分 */
    private Integer score;

    /** MR 链接 */
    private String url;

    /** 审查结果 */
    @Column(columnDefinition = "NVARCHAR(MAX)")
    private String reviewResult;

    /** 新增行数 */
    @Builder.Default
    private Integer additions = 0;

    /** 删除行数 */
    @Builder.Default
    private Integer deletions = 0;

    /** 最后一次提交的 commit ID */
    @Builder.Default
    private String lastCommitId = "";
}
