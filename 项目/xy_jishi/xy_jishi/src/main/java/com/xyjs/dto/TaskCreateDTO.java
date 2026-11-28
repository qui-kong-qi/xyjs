package com.xyjs.dto;

import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 发布任务请求：标题、描述、类型、赏金、地点、完成时间和进行时间。
 */
@Data
public class TaskCreateDTO implements Serializable {

    private static final long serialVersionUID = 1L;
    // 标题
    private String title;

    // 描述
    private String description;

    // 类型
    private String type;

    // 赏金
    private BigDecimal reward;

    // 地点
    private String location;


    // 截止时间
    private LocalDateTime deadline;

    // 领取后允许进行任务的分钟数
    private Integer durationMinutes;
}
