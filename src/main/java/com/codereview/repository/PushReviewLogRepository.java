package com.codereview.repository;

import com.codereview.model.entity.PushReviewLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Push 审查日志 Repository
 */
@Repository
public interface PushReviewLogRepository extends JpaRepository<PushReviewLog, Long> {

    /**
     * 按时间范围查询
     */
    List<PushReviewLog> findByUpdatedAtBetween(Long start, Long end);

    /**
     * 根据项目名称查询
     */
    List<PushReviewLog> findByProjectName(String projectName);

    /**
     * 根据作者查询
     */
    List<PushReviewLog> findByAuthor(String author);

    /**
     * 根据分支查询
     */
    List<PushReviewLog> findByBranch(String branch);

    /**
     * 分页查询并按更新时间倒序
     */
    Page<PushReviewLog> findAllByOrderByUpdatedAtDesc(Pageable pageable);

    /**
     * 根据项目和作者分页查询（支持模糊匹配）
     */
    @Query("SELECT p FROM PushReviewLog p WHERE " +
           "(:projectName IS NULL OR :projectName = '' OR p.projectName LIKE %:projectName%) AND " +
           "(:author IS NULL OR :author = '' OR p.author LIKE %:author%) " +
           "ORDER BY p.updatedAt DESC")
    Page<PushReviewLog> findByFilters(@Param("projectName") String projectName,
                                       @Param("author") String author,
                                       Pageable pageable);

    /**
     * 查询最近N条记录
     */
    List<PushReviewLog> findTop10ByOrderByUpdatedAtDesc();

    /**
     * 统计指定时间范围内的记录数
     */
    long countByUpdatedAtGreaterThanEqual(Long startOfDay);

    /**
     * 计算平均分
     */
    @Query("SELECT AVG(p.score) FROM PushReviewLog p WHERE p.score IS NOT NULL")
    Double calculateAverageScore();

    /**
     * 获取项目统计
     */
    @Query("SELECT p.projectName, COUNT(p), AVG(p.score), SUM(p.additions), SUM(p.deletions) " +
           "FROM PushReviewLog p GROUP BY p.projectName ORDER BY COUNT(p) DESC")
    List<Object[]> getProjectStatistics();

    /**
     * 获取不重复的项目列表
     */
    @Query("SELECT DISTINCT p.projectName FROM PushReviewLog p")
    List<String> findDistinctProjectNames();
}
