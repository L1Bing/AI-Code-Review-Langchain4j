package com.codereview.repository;

import com.codereview.model.entity.PollingState;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * 轮询状态 Repository
 */
@Repository
public interface PollingStateRepository extends JpaRepository<PollingState, Long> {

    /**
     * 根据项目ID和分支查找轮询状态
     */
    Optional<PollingState> findByProjectIdAndBranch(String projectId, String branch);
}
