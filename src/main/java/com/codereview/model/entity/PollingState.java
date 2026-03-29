package com.codereview.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 轮询状态实体
 * 记录每个项目/分支的上次轮询位置
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("polling_state")
public class PollingState {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** GitLab 项目ID */
    private String projectId;

    /** 分支 */
    private String branch;

    /** 上次处理的 commit SHA */
    private String lastCommitId;

    /** 上次轮询时间 (Unix timestamp) */
    private Long lastPolledAt;
}
