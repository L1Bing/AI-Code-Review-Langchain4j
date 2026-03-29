package com.codereview.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.codereview.model.entity.MrReviewLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * MR 审查日志 Mapper
 */
@Mapper
public interface MrReviewLogMapper extends BaseMapper<MrReviewLog> {

    /**
     * 根据项目、源分支、目标分支和提交ID查询记录（用于去重检查）
     */
    @Select("SELECT * FROM mr_review_log WHERE project_name = #{projectName} " +
            "AND source_branch = #{sourceBranch} AND target_branch = #{targetBranch} " +
            "AND last_commit_id = #{lastCommitId}")
    MrReviewLog findByProjectNameAndSourceBranchAndTargetBranchAndLastCommitId(
            String projectName, String sourceBranch, String targetBranch, String lastCommitId);

    /**
     * 根据作者列表和项目列表查询
     */
    List<MrReviewLog> findByAuthorInAndProjectNameIn(@Param("authors") List<String> authors,
                                                      @Param("projects") List<String> projects);

    /**
     * 根据条件分页查询（支持模糊匹配）
     */
    @Select("<script>SELECT * FROM mr_review_log" +
            "<where>" +
            "  <if test='projectName != null and projectName != \"\"'>AND project_name LIKE CONCAT('%', #{projectName}, '%')</if>" +
            "  <if test='author != null and author != \"\"'>AND author LIKE CONCAT('%', #{author}, '%')</if>" +
            "</where>" +
            "ORDER BY updated_at DESC LIMIT #{limit} OFFSET #{offset}</script>")
    List<MrReviewLog> findByFilters(@Param("projectName") String projectName,
                                     @Param("author") String author,
                                     @Param("offset") int offset,
                                     @Param("limit") int limit);

    /**
     * 查询符合条件的记录数
     */
    @Select("<script>SELECT COUNT(*) FROM mr_review_log" +
            "<where>" +
            "  <if test='projectName != null and projectName != \"\"'>AND project_name LIKE CONCAT('%', #{projectName}, '%')</if>" +
            "  <if test='author != null and author != \"\"'>AND author LIKE CONCAT('%', #{author}, '%')</if>" +
            "</where></script>")
    long countByFilters(@Param("projectName") String projectName,
                        @Param("author") String author);

    /**
     * 计算平均分
     */
    @Select("SELECT AVG(score) FROM mr_review_log WHERE score IS NOT NULL")
    Double calculateAverageScore();

    /**
     * 获取项目统计
     */
    @Select("SELECT project_name as projectName, COUNT(*) as count, AVG(score) as avgScore, " +
            "SUM(additions) as totalAdditions, SUM(deletions) as totalDeletions " +
            "FROM mr_review_log GROUP BY project_name ORDER BY COUNT(*) DESC")
    List<MrReviewLogStatistics> getProjectStatistics();

    /**
     * 获取不重复的项目列表
     */
    @Select("SELECT DISTINCT project_name FROM mr_review_log")
    List<String> findDistinctProjectNames();

    /**
     * 项目统计结果对象
     */
    class MrReviewLogStatistics {
        private String projectName;
        private Long count;
        private Double avgScore;
        private Long totalAdditions;
        private Long totalDeletions;

        public String getProjectName() { return projectName; }
        public void setProjectName(String projectName) { this.projectName = projectName; }
        public Long getCount() { return count; }
        public void setCount(Long count) { this.count = count; }
        public Double getAvgScore() { return avgScore; }
        public void setAvgScore(Double avgScore) { this.avgScore = avgScore; }
        public Long getTotalAdditions() { return totalAdditions; }
        public void setTotalAdditions(Long totalAdditions) { this.totalAdditions = totalAdditions; }
        public Long getTotalDeletions() { return totalDeletions; }
        public void setTotalDeletions(Long totalDeletions) { this.totalDeletions = totalDeletions; }
    }
}
