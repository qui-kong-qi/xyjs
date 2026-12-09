package com.xyjs.service;

import com.xyjs.dto.Result;
import com.xyjs.dto.TaskCreateDTO;

/**
 * 任务服务接口。
 */
public interface ITaskService {

    /**
     * 分页查询所有待领取任务
     */
    Result pageTasks(int page, int pageSize);

    /**
     * 查询当前用户发布或领取的任务
     */
    Result mine(String role, int page, int pageSize);

    /**
     * 查询关注用户发布的待领取任务
     */
    Result followedTasks(int page, int pageSize);

    /**
     * 查询任务详情
     */
    Result detail(Long id);

    /**
     * 发布任务
     */
    Result createTask(TaskCreateDTO request,String idempotencyKey);

    /**
     * 领取任务
     */
    Result claim(Long id, String idempotencyKey);

    /**
     * 当前领取人完成任务
     */
    Result complete(Long id);

    /**
     * 发布人核验通过
     */
    Result verify(Long id);

    /**
     * 当前领取人取消任务，任务重新回到待领取状态
     */
    Result cancel(Long id);
}
