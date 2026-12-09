package com.xyjs.controller;

import com.xyjs.dto.Result;
import com.xyjs.dto.TaskCreateDTO;
import com.xyjs.service.ITaskService;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Resource;

/**
 * 校园任务接口。
 */
@RestController
@RequestMapping("/task")
public class TaskController {

    @Resource
    private ITaskService taskService;

    /** 分页查询待领取任务 */
    @GetMapping("/page")
    public Result page(@RequestParam(defaultValue = "1") int page,
                       @RequestParam(defaultValue = "12") int pageSize) {
        return taskService.pageTasks(page, pageSize);
    }

    /** 查询当前用户发布或领取的任务 */
    @GetMapping("/mine")
    public Result mine(@RequestParam(defaultValue = "PUBLISHER") String role,
                       @RequestParam(defaultValue = "1") int page,
                       @RequestParam(defaultValue = "12") int pageSize) {
        return taskService.mine(role, page, pageSize);
    }

    /** 查询关注用户发布的待领取任务 */
    @GetMapping("/of/follow")
    public Result followedTasks(@RequestParam(defaultValue = "1") int page,
                                @RequestParam(defaultValue = "12") int pageSize) {
        return taskService.followedTasks(page, pageSize);
    }

    /** 查询任务详情 */
    @GetMapping("/{id}")
    public Result detail(@PathVariable Long id) {
        return taskService.detail(id);
    }

    /** 发布任务 */
    @PostMapping
    public Result create(@RequestBody TaskCreateDTO request,
                         @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return taskService.createTask(request, idempotencyKey);
    }

    /** 领取任务 */
    @PostMapping("/{id}/claim")
    public Result claim(@PathVariable Long id,
                        @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return taskService.claim(id, idempotencyKey);
    }

    /** 当前领取人完成任务 */
    @PostMapping("/{id}/complete")
    public Result complete(@PathVariable Long id) {
        return taskService.complete(id);
    }

    /** 发布人核验通过 */
    @PostMapping("/{id}/verify")
    public Result verify(@PathVariable Long id) {
        return taskService.verify(id);
    }

    /** 当前领取人取消任务 */
    @PostMapping("/{id}/cancel")
    public Result cancel(@PathVariable Long id) {
        return taskService.cancel(id);
    }
}
