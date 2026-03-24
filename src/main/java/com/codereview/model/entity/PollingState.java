package com.codereview.model.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 轮询状态实体
 * 记录每个项目/分支的上次轮询位置
 */
@Data
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "polling_state", uniqueConstraints = {
    @UniqueConstraint(columnNames = {"projectId", "branch"})
})
public class PollingState {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** GitLab 项目ID */
    @Column(nullable = false)
    private String projectId;

    /** 分支 */
    @Column(nullable = false)
    private String branch;

    /** 上次处理的 commit SHA */
    private String lastCommitId;

    /** 上次轮询时间 (Unix timestamp) */
    private Long lastPolledAt;
}
