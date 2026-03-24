package com.codereview.event;

import com.codereview.model.dto.MergeRequestReviewDTO;
import org.springframework.context.ApplicationEvent;

/**
 * MR 审查完成事件
 * 继承 ApplicationEvent，携带 MergeRequestReviewDTO 数据
 */
public class MergeRequestReviewedEvent extends ApplicationEvent {

    private final MergeRequestReviewDTO reviewDTO;

    /**
     * 构造函数
     * @param source 事件源
     * @param reviewDTO MR 审查数据
     */
    public MergeRequestReviewedEvent(Object source, MergeRequestReviewDTO reviewDTO) {
        super(source);
        this.reviewDTO = reviewDTO;
    }

    /**
     * 获取 MR 审查数据
     * @return MergeRequestReviewDTO
     */
    public MergeRequestReviewDTO getReviewDTO() {
        return reviewDTO;
    }
}
