package com.xyjs.entity;

import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 任务订单。
 *
 * 用户领取一次任务就生成一条订单；取消后再次领取会生成新的订单。
 */
@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
public class TaskOrder implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 进行中 */
    public static final Integer STATUS_IN_PROGRESS = 1;
    /** 已完成 */
    public static final Integer STATUS_COMPLETED = 2;
    /** 已取消 */
    public static final Integer STATUS_CANCELLED = 3;
    /** 核验中 */
    public static final Integer STATUS_VERIFYING = 4;

    /** 订单 ID，由 RedisIdWorker 生成 */
    private Long id;

    /** 任务 ID */
    private Long taskId;

    /** 领取人用户 ID */
    private Long userId;

    /** 订单状态 */
    private Integer status;
    //    幂等键
    private String idempotencyKey;

    /** 领取时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;
}
