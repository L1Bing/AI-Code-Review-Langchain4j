package com.codereview.controller;

import com.codereview.model.entity.MrReviewLog;
import com.codereview.model.entity.PushReviewLog;
import com.codereview.repository.MrReviewLogRepository;
import com.codereview.repository.PushReviewLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Dashboard 控制器
 * 提供前端页面和数据接口
 */
@Slf4j
@Controller
@RequestMapping("/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final MrReviewLogRepository mrReviewLogRepository;
    private final PushReviewLogRepository pushReviewLogRepository;

    /**
     * 首页
     * 展示统计卡片和最近10条记录
     */
    @GetMapping({"", "/"})
    public String index(Model model) {
        log.debug("访问 Dashboard 首页");

        // 统计总数
        long totalMrCount = mrReviewLogRepository.count();
        long totalPushCount = pushReviewLogRepository.count();
        long totalCount = totalMrCount + totalPushCount;

        // 今日0点
        long startOfDay = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toEpochSecond();
        long todayMrCount = mrReviewLogRepository.countByUpdatedAtGreaterThanEqual(startOfDay);
        long todayPushCount = pushReviewLogRepository.countByUpdatedAtGreaterThanEqual(startOfDay);
        long todayCount = todayMrCount + todayPushCount;

        // 平均分
        Double mrAvgScore = mrReviewLogRepository.calculateAverageScore();
        Double pushAvgScore = pushReviewLogRepository.calculateAverageScore();
        double avgScore = calculateCombinedAverage(mrAvgScore, totalMrCount, pushAvgScore, totalPushCount);

        // 项目数
        Set<String> projectNames = new HashSet<>();
        projectNames.addAll(mrReviewLogRepository.findDistinctProjectNames());
        projectNames.addAll(pushReviewLogRepository.findDistinctProjectNames());
        int projectCount = projectNames.size();

        // 最近10条记录（合并MR和Push，按时间排序）
        List<MrReviewLog> recentMrReviews = mrReviewLogRepository.findTop10ByOrderByUpdatedAtDesc();
        List<PushReviewLog> recentPushReviews = pushReviewLogRepository.findTop10ByOrderByUpdatedAtDesc();
        List<Map<String, Object>> recentReviews = mergeAndSortReviews(recentMrReviews, recentPushReviews, 10);

        // 近7天趋势
        List<Map<String, Object>> trendData = getLast7DaysTrend();

        model.addAttribute("totalCount", totalCount);
        model.addAttribute("todayCount", todayCount);
        model.addAttribute("avgScore", String.format("%.1f", avgScore));
        model.addAttribute("projectCount", projectCount);
        model.addAttribute("recentReviews", recentReviews);
        model.addAttribute("trendData", trendData);
        model.addAttribute("activeMenu", "home");
        model.addAttribute("pageTitle", "首页 - AI Code Review");

        return "dashboard/index";
    }

    /**
     * MR 审查记录列表
     * 支持分页和筛选
     */
    @GetMapping("/mr-reviews")
    public String mrReviews(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String projectName,
            @RequestParam(required = false) String author,
            Model model) {

        log.debug("查询 MR 列表: page={}, size={}, projectName={}, author={}", page, size, projectName, author);

        Pageable pageable = PageRequest.of(page, size);
        Page<MrReviewLog> reviewPage = mrReviewLogRepository.findByFilters(projectName, author, pageable);

        model.addAttribute("reviews", reviewPage.getContent());
        model.addAttribute("currentPage", page);
        model.addAttribute("totalPages", reviewPage.getTotalPages());
        model.addAttribute("totalElements", reviewPage.getTotalElements());
        model.addAttribute("size", size);
        model.addAttribute("projectName", projectName);
        model.addAttribute("author", author);
        model.addAttribute("activeMenu", "mr");
        model.addAttribute("pageTitle", "MR 审查记录 - AI Code Review");

        return "dashboard/mr-reviews";
    }

    /**
     * Push 审查记录列表
     * 支持分页和筛选
     */
    @GetMapping("/push-reviews")
    public String pushReviews(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String projectName,
            @RequestParam(required = false) String author,
            Model model) {

        log.debug("查询 Push 列表: page={}, size={}, projectName={}, author={}", page, size, projectName, author);

        Pageable pageable = PageRequest.of(page, size);
        Page<PushReviewLog> reviewPage = pushReviewLogRepository.findByFilters(projectName, author, pageable);

        model.addAttribute("reviews", reviewPage.getContent());
        model.addAttribute("currentPage", page);
        model.addAttribute("totalPages", reviewPage.getTotalPages());
        model.addAttribute("totalElements", reviewPage.getTotalElements());
        model.addAttribute("size", size);
        model.addAttribute("projectName", projectName);
        model.addAttribute("author", author);
        model.addAttribute("activeMenu", "push");
        model.addAttribute("pageTitle", "Push 审查记录 - AI Code Review");

        return "dashboard/push-reviews";
    }

    /**
     * 审查详情页
     */
    @GetMapping("/review/{type}/{id}")
    public String reviewDetail(@PathVariable String type, @PathVariable Long id, Model model) {
        log.debug("查看详情: type={}, id={}", type, id);

        if ("mr".equalsIgnoreCase(type)) {
            Optional<MrReviewLog> reviewOpt = mrReviewLogRepository.findById(id);
            if (reviewOpt.isPresent()) {
                MrReviewLog review = reviewOpt.get();
                model.addAttribute("review", review);
                model.addAttribute("type", "mr");
                model.addAttribute("branch", review.getSourceBranch() + " → " + review.getTargetBranch());
            } else {
                return "redirect:/dashboard/mr-reviews";
            }
        } else if ("push".equalsIgnoreCase(type)) {
            Optional<PushReviewLog> reviewOpt = pushReviewLogRepository.findById(id);
            if (reviewOpt.isPresent()) {
                PushReviewLog review = reviewOpt.get();
                model.addAttribute("review", review);
                model.addAttribute("type", "push");
                model.addAttribute("branch", review.getBranch());
            } else {
                return "redirect:/dashboard/push-reviews";
            }
        } else {
            return "redirect:/dashboard";
        }

        model.addAttribute("activeMenu", type.equalsIgnoreCase("mr") ? "mr" : "push");
        model.addAttribute("pageTitle", "审查详情 - AI Code Review");

        return "dashboard/review-detail";
    }

    /**
     * 项目统计页面
     */
    @GetMapping("/statistics")
    public String statistics(Model model) {
        log.debug("访问统计页面");

        // 获取项目统计
        List<Object[]> mrStats = mrReviewLogRepository.getProjectStatistics();
        List<Object[]> pushStats = pushReviewLogRepository.getProjectStatistics();

        // 合并统计
        Map<String, Map<String, Object>> projectStatsMap = new LinkedHashMap<>();

        for (Object[] stat : mrStats) {
            String projectName = (String) stat[0];
            Map<String, Object> projectStat = projectStatsMap.computeIfAbsent(projectName, k -> new HashMap<>());
            projectStat.put("projectName", projectName);
            projectStat.put("mrCount", ((Number) stat[1]).longValue());
            projectStat.put("mrAvgScore", stat[2] != null ? ((Number) stat[2]).doubleValue() : 0.0);
            projectStat.put("mrAdditions", stat[3] != null ? ((Number) stat[3]).longValue() : 0L);
            projectStat.put("mrDeletions", stat[4] != null ? ((Number) stat[4]).longValue() : 0L);
        }

        for (Object[] stat : pushStats) {
            String projectName = (String) stat[0];
            Map<String, Object> projectStat = projectStatsMap.computeIfAbsent(projectName, k -> new HashMap<>());
            projectStat.put("projectName", projectName);
            projectStat.put("pushCount", ((Number) stat[1]).longValue());
            projectStat.put("pushAvgScore", stat[2] != null ? ((Number) stat[2]).doubleValue() : 0.0);
            projectStat.put("pushAdditions", stat[3] != null ? ((Number) stat[3]).longValue() : 0L);
            projectStat.put("pushDeletions", stat[4] != null ? ((Number) stat[4]).longValue() : 0L);
        }

        // 计算总计
        List<Map<String, Object>> projectStats = new ArrayList<>();
        for (Map<String, Object> stat : projectStatsMap.values()) {
            long mrCount = (long) stat.getOrDefault("mrCount", 0L);
            long pushCount = (long) stat.getOrDefault("pushCount", 0L);
            double mrAvg = (double) stat.getOrDefault("mrAvgScore", 0.0);
            double pushAvg = (double) stat.getOrDefault("pushAvgScore", 0.0);

            stat.put("totalCount", mrCount + pushCount);
            stat.put("avgScore", calculateCombinedAverage(mrAvg, mrCount, pushAvg, pushCount));

            long totalAdditions = (long) stat.getOrDefault("mrAdditions", 0L) + (long) stat.getOrDefault("pushAdditions", 0L);
            long totalDeletions = (long) stat.getOrDefault("mrDeletions", 0L) + (long) stat.getOrDefault("pushDeletions", 0L);
            stat.put("totalAdditions", totalAdditions);
            stat.put("totalDeletions", totalDeletions);

            projectStats.add(stat);
        }

        // 按总次数排序
        projectStats.sort((a, b) -> Long.compare((long) b.get("totalCount"), (long) a.get("totalCount")));

        // 近30天趋势
        List<Map<String, Object>> trendData = getLast30DaysTrend();

        model.addAttribute("projectStats", projectStats);
        model.addAttribute("trendData", trendData);
        model.addAttribute("activeMenu", "stats");
        model.addAttribute("pageTitle", "统计分析 - AI Code Review");

        return "dashboard/statistics";
    }

    /**
     * 计算合并平均分
     * 加权平均
     */
    private double calculateCombinedAverage(Double avg1, long count1, Double avg2, long count2) {
        double sum = 0;
        long totalCount = 0;
        if (avg1 != null && count1 > 0) {
            sum += avg1 * count1;
            totalCount += count1;
        }
        if (avg2 != null && count2 > 0) {
            sum += avg2 * count2;
            totalCount += count2;
        }
        return totalCount > 0 ? sum / totalCount : 0.0;
    }

    /**
     * 合并并排序记录
     */
    private List<Map<String, Object>> mergeAndSortReviews(List<MrReviewLog> mrReviews, List<PushReviewLog> pushReviews, int limit) {
        List<Map<String, Object>> merged = new ArrayList<>();

        for (MrReviewLog mr : mrReviews) {
            Map<String, Object> item = new HashMap<>();
            item.put("id", mr.getId());
            item.put("type", "mr");
            item.put("projectName", mr.getProjectName());
            item.put("author", mr.getAuthor());
            item.put("branch", mr.getSourceBranch() + " → " + mr.getTargetBranch());
            item.put("score", mr.getScore());
            item.put("additions", mr.getAdditions());
            item.put("deletions", mr.getDeletions());
            item.put("updatedAt", mr.getUpdatedAt());
            merged.add(item);
        }

        for (PushReviewLog push : pushReviews) {
            Map<String, Object> item = new HashMap<>();
            item.put("id", push.getId());
            item.put("type", "push");
            item.put("projectName", push.getProjectName());
            item.put("author", push.getAuthor());
            item.put("branch", push.getBranch());
            item.put("score", push.getScore());
            item.put("additions", push.getAdditions());
            item.put("deletions", push.getDeletions());
            item.put("updatedAt", push.getUpdatedAt());
            merged.add(item);
        }

        return merged.stream()
                .sorted((a, b) -> Long.compare((Long) b.get("updatedAt"), (Long) a.get("updatedAt")))
                .limit(limit)
                .collect(Collectors.toList());
    }

    /**
     * 获取近7天趋势
     */
    private List<Map<String, Object>> getLast7DaysTrend() {
        return getLastNDaysTrend(7);
    }

    /**
     * 获取近30天趋势
     */
    private List<Map<String, Object>> getLast30DaysTrend() {
        return getLastNDaysTrend(30);
    }

    /**
     * 获取近N天趋势
     */
    private List<Map<String, Object>> getLastNDaysTrend(int days) {
        List<Map<String, Object>> trend = new ArrayList<>();
        LocalDate today = LocalDate.now();
        ZoneId zoneId = ZoneId.systemDefault();

        for (int i = days - 1; i >= 0; i--) {
            LocalDate date = today.minusDays(i);
            long startOfDay = date.atStartOfDay(zoneId).toEpochSecond();
            long endOfDay = date.plusDays(1).atStartOfDay(zoneId).toEpochSecond();

            List<MrReviewLog> mrLogs = mrReviewLogRepository.findByUpdatedAtBetween(startOfDay, endOfDay);
            List<PushReviewLog> pushLogs = pushReviewLogRepository.findByUpdatedAtBetween(startOfDay, endOfDay);

            Map<String, Object> dayData = new HashMap<>();
            dayData.put("date", date.toString());
            dayData.put("mrCount", mrLogs.size());
            dayData.put("pushCount", pushLogs.size());
            dayData.put("totalCount", mrLogs.size() + pushLogs.size());
            trend.add(dayData);
        }

        return trend;
    }
}
