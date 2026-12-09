package com.xyjs.mapper;

import com.xyjs.entity.TaskItem;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 任务 Mapper。
 * <p>
 * 查询和状态更新都写在 XML 中，不使用 MyBatis-Plus 查询。
 */
@Mapper
public interface TaskItemMapper {

    /**
     * 新增任务
     */
    int insertTask(TaskItem task);

    /**
     * 根据任务 ID 查询任务
     */
    TaskItem selectTaskById(Long id);

    /**
     * 根据发布人和幂等键查询任务（唯一键冲突兜底）
     */
    TaskItem selectTaskByPublisherAndIdempotencyKey(@Param("publisherId") Long publisherId,
                                                    @Param("idempotencyKey") String idempotencyKey);

    /**
     * 查询全部待领取任务
     */
    List<TaskItem> selectWaitingTasks(@Param("status") Integer status);

    /**
     * 根据任务 ID 集合批量查询任务
     */
    List<TaskItem> selectTasksByIds(@Param("ids") List<Long> ids);

    /**
     * 查询某个用户发布的全部任务
     */
    List<TaskItem> selectTasksByPublisher(@Param("publisherId") Long publisherId);

    /**
     * 查询一组发布人当前可领取的任务
     */
    List<TaskItem> selectWaitingTasksByPublishers(@Param("publisherIds") List<Long> publisherIds);

    /**
     * 删除已经超过完成时间且仍无人领取的任务
     */
    int deleteExpiredWaitingTasks();

    /**
     * 只有当前状态符合要求时才更新，防止两个用户同时领取成功
     */
    int updateTaskStatus(@Param("taskId") Long taskId,
                         @Param("fromStatus") Integer fromStatus,
                         @Param("toStatus") Integer toStatus);
}
