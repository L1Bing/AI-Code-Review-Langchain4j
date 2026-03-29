package com.codereview.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Push 审查日志实体
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("push_review_log")
public class PushReviewLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 项目名称 */
    private String projectName;

    /** 提交作者 */
    private String author;

    /** 分支 */
    private String branch;

    /** 更新时间 (Unix timestamp) */
    private Long updatedAt;

    /** 提交信息 */
    private String commitMessages;

    /** 审查评分 */
    private Integer score;

    /** 审查结果 */
    private String reviewResult;

    /** 新增行数 */
    @Builder.Default
    private Integer additions = 0;

    /** 删除行数 */
    @Builder.Default
    private Integer deletions = 0;
}
