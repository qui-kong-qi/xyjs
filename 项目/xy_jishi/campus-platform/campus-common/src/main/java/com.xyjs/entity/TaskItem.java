package com.xyjs.entity;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 可领取任务。
 *
 * 任务表只保存任务本身的信息，谁领取了任务由 tb_task_order 记录。
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
public class TaskItem implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 0待领取，所有用户都能在任务大厅看到 */
    public static final Integer STATUS_WAITING = 0;
    /** 1进行中，只有领取该任务的用户能看到 */
    public static final Integer STATUS_IN_PROGRESS = 1;
    /** 2已完成 */
    public static final Integer STATUS_COMPLETED = 2;
    /** 3已取消，保留给历史数据使用 */
    public static final Integer STATUS_CANCELLED = 3;
    /** 4核验中，领取人已完成任务，等待发布人核验 */
    public static final Integer STATUS_VERIFYING = 4;

    /** 任务 ID，返回前端时转成字符串，避免 JavaScript 丢失精度 */
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    /** 发布人用户 ID */
    private Long publisherId;

    /** 任务标题 */
    private String title;

    /** 任务描述 */
    private String description;

    /** 任务类型 */
    private String type;

    /** 任务报酬 */
    private BigDecimal reward;

    /** 任务地点 */
    private String location;

    /** 任务状态 */
    private Integer status;
//    幂等键
    private String idempotencyKey;

    /** 完成截止时间 */
    private LocalDateTime deadline;

    /** 领取后允许进行任务的分钟数，范围 10-60 */
    private Integer durationMinutes;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;
}
