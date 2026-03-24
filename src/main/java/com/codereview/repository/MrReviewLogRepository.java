package com.codereview.repository;

import com.codereview.model.entity.MrReviewLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * MR 审查日志 Repository
 */
@Repository
public interface MrReviewLogRepository extends JpaRepository<MrReviewLog, Long> {

    /**
     * 根据项目、源分支、目标分支和提交ID查询记录（用于去重检查）
     */
    Optional<MrReviewLog> findByProjectNameAndSourceBranchAndTargetBranchAndLastCommitId(
            String projectName, String sourceBranch, String targetBranch, String lastCommitId);

    /**
     * 按时间范围查询
     */
    List<MrReviewLog> findByUpdatedAtBetween(Long start, Long end);

    /**
     * 根据作者列表和项目列表查询
     */
    List<MrReviewLog> findByAuthorInAndProjectNameIn(List<String> authors, List<String> projects);

    /**
     * 根据项目名称查询
     */
    List<MrReviewLog> findByProjectName(String projectName);

    /**
     * 根据作者查询
     */
    List<MrReviewLog> findByAuthor(String author);

    /**
     * 分页查询并按更新时间倒序
     */
    Page<MrReviewLog> findAllByOrderByUpdatedAtDesc(Pageable pageable);

    /**
     * 根据项目和作者分页查询（支持模糊匹配）
     */
    @Query("SELECT m FROM MrReviewLog m WHERE " +
           "(:projectName IS NULL OR :projectName = '' OR m.projectName LIKE %:projectName%) AND " +
           "(:author IS NULL OR :author = '' OR m.author LIKE %:author%) " +
           "ORDER BY m.updatedAt DESC")
    Page<MrReviewLog> findByFilters(@Param("projectName") String projectName, 
                                     @Param("author") String author, 
                                     Pageable pageable);

    /**
     * 查询最近N条记录
     */
    List<MrReviewLog> findTop10ByOrderByUpdatedAtDesc();

    /**
     * 统计指定时间范围内的记录数
     */
    long countByUpdatedAtGreaterThanEqual(Long startOfDay);

    /**
     * 计算平均分
     */
    @Query("SELECT AVG(m.score) FROM MrReviewLog m WHERE m.score IS NOT NULL")
    Double calculateAverageScore();

    /**
     * 获取项目统计
     */
    @Query("SELECT m.projectName, COUNT(m), AVG(m.score), SUM(m.additions), SUM(m.deletions) " +
           "FROM MrReviewLog m GROUP BY m.projectName ORDER BY COUNT(m) DESC")
    List<Object[]> getProjectStatistics();

    /**
     * 获取不重复的项目列表
     */
    @Query("SELECT DISTINCT m.projectName FROM MrReviewLog m")
    List<String> findDistinctProjectNames();
}
