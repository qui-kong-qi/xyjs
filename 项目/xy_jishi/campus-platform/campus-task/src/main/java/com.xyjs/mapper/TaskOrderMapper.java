package com.xyjs.mapper;

import com.xyjs.entity.TaskOrder;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 任务订单 Mapper。
 */
@Mapper
public interface TaskOrderMapper {

    /**
     * 新增任务订单
     */
    int insertOrder(TaskOrder order);

    /**
     * 根据订单 ID 查询任务订单
     */
    TaskOrder selectOrderById(@Param("orderId") Long orderId);

    /**
     * 根据任务、用户和幂等键查询任务订单（唯一键冲突兜底）
     */
    TaskOrder selectOrderByTaskUserAndIdempotencyKey(@Param("taskId") Long taskId,
                                                     @Param("userId") Long userId,
                                                     @Param("idempotencyKey") String idempotencyKey);

    /**
     * 根据任务、用户和状态查询订单
     */
    TaskOrder selectOrder(@Param("taskId") Long taskId,
                          @Param("userId") Long userId,
                          @Param("status") Integer status);

    /**
     * 根据任务和状态查询当前有效订单，用于判断详情查看权限
     */
    TaskOrder selectOrderByTaskAndStatus(@Param("taskId") Long taskId,
                                         @Param("status") Integer status);

    /**
     * 查询用户进行中、核验中和已完成的全部订单
     */
    List<TaskOrder> selectOrdersByUser(@Param("userId") Long userId);

    /**
     * 更新订单状态，旧状态不匹配时不会更新
     */
    int updateOrderStatus(@Param("orderId") Long orderId,
                          @Param("userId") Long userId,
                          @Param("fromStatus") Integer fromStatus,
                          @Param("toStatus") Integer toStatus);

    /**
     * 截止时间已到但仍在进行中的任务自动回待领取
     */
    int expireInProgressOrders();

    /**
     * 核验超过 24 小时的任务自动通过
     */
    int autoCompleteVerifyingOrders(@Param("verifyDeadline") LocalDateTime verifyDeadline);
}
