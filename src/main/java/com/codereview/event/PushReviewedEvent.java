package com.codereview.event;

import com.codereview.model.dto.PushReviewDTO;
import org.springframework.context.ApplicationEvent;

/**
 * Push 审查完成事件
 * 继承 ApplicationEvent，携带 PushReviewDTO 数据
 */
public class PushReviewedEvent extends ApplicationEvent {

    private final PushReviewDTO reviewDTO;

    /**
     * 构造函数
     * @param source 事件源
     * @param reviewDTO Push 审查数据
     */
    public PushReviewedEvent(Object source, PushReviewDTO reviewDTO) {
        super(source);
        this.reviewDTO = reviewDTO;
    }

    /**
     * 获取 Push 审查数据
     * @return PushReviewDTO
     */
    public PushReviewDTO getReviewDTO() {
        return reviewDTO;
    }
}
