package com.xyjs.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;


import com.xyjs.dto.Result;
import com.xyjs.dto.TaskCreateDTO;
import com.xyjs.dto.UserDTO;
import com.xyjs.entity.TaskItem;
import com.xyjs.entity.TaskOrder;
import com.xyjs.feign.FollowFeignClient;
import com.xyjs.mapper.TaskItemMapper;
import com.xyjs.mapper.TaskOrderMapper;

import com.xyjs.service.ITaskService;


import com.xyjs.utils.CacheClient;
import com.xyjs.utils.RedisIdWorker;
import com.xyjs.utils.UserHolder;
import lombok.extern.slf4j.Slf4j;
import org.apache.seata.spring.annotation.GlobalTransactional;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import jakarta.annotation.Resource;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static com.xyjs.utils.RedisConstants.*;

/**
 * 任务业务服务。
 * <p>
 * MySQL 保存任务的真实状态，Redis 只缓存查询结果。
 * 发布、完成、取消任务后直接删除相关缓存，下一次查询时重新建立。
 */
@Slf4j
@Service
public class TaskServiceImpl implements ITaskService {

    private static final TypeReference<List<TaskItem>> TASK_LIST_TYPE = new TypeReference<List<TaskItem>>() {
    };

    @Resource
    private TaskItemMapper taskItemMapper;

    @Resource
    private TaskOrderMapper taskOrderMapper;


    @Resource
    private FollowFeignClient followFeignClient;
    @Resource
    private RedisIdWorker redisIdWorker;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private ObjectMapper objectMapper;
    @Resource
    private TransactionTemplate transactionTemplate;

    /**
     * 查询任务大厅。
     * <p>
     * 先查 Redis 中的待领取任务列表，没有命中再查询 MySQL 并写回 Redis。
     */
    @Override
    public Result pageTasks(int page, int pageSize) {
        refreshTaskStates();
        List<TaskItem> waitingTasks = readTaskList(TASK_WAITING_LIST_KEY);
        if (waitingTasks == null) {
            waitingTasks = taskItemMapper.selectWaitingTasks(TaskItem.STATUS_WAITING);
            writeTaskList(TASK_WAITING_LIST_KEY, waitingTasks, TASK_WAITING_LIST_TTL);
        }

        List<TaskItem> pageTasks = pageList(waitingTasks, page, pageSize);
        return Result.okPage(pageTasks, (long) waitingTasks.size());
    }

    /**
     * 查询当前用户发布或领取的任务。
     * <p>
     * 我领取：先查任务订单，再查任务详情。
     * 我发布：直接按发布人查询任务。
     */
    @Override
    public Result mine(String role, int page, int pageSize) {
        refreshTaskStates();
        Long userId = currentUserId();
        String queryRole = normalizeRole(role);
        String cacheKey = TASK_USER_ORDER_KEY + userId + ":" + queryRole.toLowerCase();

        List<TaskItem> tasks = readTaskList(cacheKey);
        if (tasks == null) {
            if ("PUBLISHER".equals(queryRole)) {
                tasks = taskItemMapper.selectTasksByPublisher(userId);
            } else {
                tasks = queryMyClaimedTasks(userId);
            }
            writeTaskList(cacheKey, tasks, TASK_USER_ORDER_TTL);
        }

        List<TaskItem> pageTasks = pageList(tasks, page, pageSize);
        return Result.okPage(pageTasks, (long) tasks.size());
    }

    /**
     * 查询当前用户关注的人发布的待领取任务。
     */
    @Override
    public Result followedTasks(int page, int pageSize) {
        refreshTaskStates();
        Long userId = currentUserId();
        Result<List<Long>> followingResult = followFeignClient.getFollowingId(userId);
        // Sentinel 熔断或下游服务异常时会走 fallback，此时 data 为 null，需要返回明确错误。
        if (followingResult == null || !Boolean.TRUE.equals(followingResult.getSuccess())) {
            String message = followingResult == null
                    ? "关注服务暂不可用，请稍后重试"
                    : followingResult.getErrorMsg();
            return Result.fail(message);
        }
        List<Long> publisherIds = followingResult.getData();
        if (publisherIds == null || publisherIds.isEmpty()) {
            return Result.okPage(new ArrayList<>(), 0L);
        }

        String cacheKey = TASK_FOLLOW_KEY + userId;
        List<TaskItem> tasks = readTaskList(cacheKey);
        if (tasks == null) {
            tasks = taskItemMapper.selectWaitingTasksByPublishers(publisherIds);
            writeTaskList(cacheKey, tasks, TASK_USER_ORDER_TTL);
        }

        List<TaskItem> pageTasks = pageList(tasks, page, pageSize);
        return Result.okPage(pageTasks, (long) tasks.size());
    }

    /**
     * 查询任务详情。
     * <p>
     * 待领取任务所有人都能查看；进行中和已完成任务只有领取人能够查看。
     */
    @Override
    public Result detail(Long id) {
        refreshTaskStates();
        TaskItem task = getTask(id);
        if (task == null) {
            return Result.fail("任务不存在");
        }
        if (!canViewTask(task, currentUserId())) {
            return Result.fail("只能查看自己发布或领取的任务");
        }
        return Result.ok(task);
    }

    /**
     * 发布任务。
     * <p>
     * 先校参与幂等判重，再加互斥锁落库并回填幂等结果，最后更新缓存。
     */
    @Override
    public Result createTask(TaskCreateDTO request, String idempotencyKey) {
        Long userId = currentUserId();
        String key = normalizeIdempotencyKey(idempotencyKey);
        if (key == null) {
            return Result.fail("幂等键格式错误");
        }
        if (request == null || !StringUtils.hasText(request.getTitle())) {
            return Result.fail("任务标题不能为空");
        }
        if (request.getReward() == null || request.getReward().compareTo(BigDecimal.ZERO) < 0) {
            return Result.fail("任务报酬不能小于 0");
        }
        if (request.getDeadline() == null) {
            return Result.fail("请设置任务完成时间");
        }
        if (request.getDeadline().isBefore(LocalDateTime.now())) {
            return Result.fail("截止时间必须晚于当前时间");
        }
        if (request.getDurationMinutes() == null
                || request.getDurationMinutes() < 10
                || request.getDurationMinutes() > 60) {
            return Result.fail("任务进行时间必须在 10 到 60 分钟之间");
        }

        String cacheKey = POST_TASK_IDEMPOTENCY_KEY + userId + ":" + key;
        String cacheTaskId = stringRedisTemplate.opsForValue().get(cacheKey);
        if (cacheTaskId != null) {
            TaskItem existingTask = taskItemMapper.selectTaskById(Long.valueOf(cacheTaskId));
            if (existingTask != null) {
                return Result.ok(existingTask);
            }
            stringRedisTemplate.delete(cacheKey);
        }

        String lockKey = cacheKey + ":lock";
        String lockToken = UUID.randomUUID().toString();
        Boolean locked = stringRedisTemplate.opsForValue().setIfAbsent(lockKey, lockToken, 1L, TimeUnit.MINUTES);
        if (!Boolean.TRUE.equals(locked)) {
            return Result.fail("请求正在处理中，请勿重复提交");
        }
        try {
            String again = stringRedisTemplate.opsForValue().get(cacheKey);
            if (again != null) {
                TaskItem existingTask = taskItemMapper.selectTaskById(Long.valueOf(again));
                if (existingTask != null) {
                    return Result.ok(existingTask);
                }
                stringRedisTemplate.delete(cacheKey);
            }

            LocalDateTime now = LocalDateTime.now();
            Long taskId = redisIdWorker.nextId("task");
            TaskItem task = new TaskItem()
                    .setId(taskId)
                    .setPublisherId(userId)
                    .setTitle(request.getTitle().trim())
                    .setDescription(request.getDescription())
                    .setType(StringUtils.hasText(request.getType()) ? request.getType() : "OTHER")
                    .setReward(request.getReward())
                    .setLocation(request.getLocation())
                    .setStatus(TaskItem.STATUS_WAITING)
                    .setIdempotencyKey(key)
                    .setDeadline(request.getDeadline())
                    .setDurationMinutes(request.getDurationMinutes())
                    .setCreateTime(now)
                    .setUpdateTime(now);
            try {
                taskItemMapper.insertTask(task);
            } catch (DuplicateKeyException e) {
                TaskItem existing = taskItemMapper.selectTaskByPublisherAndIdempotencyKey(userId, key);
                if (existing != null) {
                    stringRedisTemplate.opsForValue().set(cacheKey, String.valueOf(existing.getId()), 15, TimeUnit.MINUTES);
                    return Result.ok(existing);
                }
                throw e;
            }
            stringRedisTemplate.opsForValue().set(cacheKey, String.valueOf(taskId), 15, TimeUnit.MINUTES);
            writeTaskDetail(task);
            deleteWaitingListCache();
            return Result.ok(task);
        } finally {
            String lockOwner = stringRedisTemplate.opsForValue().get(lockKey);
            if (lockToken.equals(lockOwner)) {
                stringRedisTemplate.delete(lockKey);
            }
        }
    }

    /**
     * 领取任务，思路参考秒杀：
     * 先做幂等判重，再用 Redis SETNX 快速互斥与 MySQL 条件更新兜底。
     */
    @Override
    public Result claim(Long id, String idempotencyKey) {
        refreshTaskStates();
        Long userId = currentUserId();
        String key = normalizeIdempotencyKey(idempotencyKey);
        if (key == null) {
            return Result.fail("幂等键格式错误");
        }
        // 先查幂等缓存，避免任务已被当前请求领取成功后，重试被 STATUS_WAITING 校验误拦
        String cacheKey = POST_TASKORDER_IDEMPOTENCY_KEY + id + ":" + userId + ":" + key;
        String cacheTaskOrderId = stringRedisTemplate.opsForValue().get(cacheKey);
        if (cacheTaskOrderId != null) {
            if (taskOrderMapper.selectOrderById(Long.valueOf(cacheTaskOrderId)) != null) {
                return Result.ok(taskItemMapper.selectTaskById(id));
            }
            stringRedisTemplate.delete(cacheKey);
        }

        TaskItem task = taskItemMapper.selectTaskById(id);
        if (task == null) {
            return Result.fail("任务不存在");
        }
        if (task.getDeadline() != null && task.getDeadline().isBefore(LocalDateTime.now())) {
            return Result.fail("任务已经过期");
        }
        if (userId.equals(task.getPublisherId())) {
            return Result.fail("不能领取自己发布的任务");
        }
        if (!TaskItem.STATUS_WAITING.equals(task.getStatus())) {
            return Result.fail("任务已经被领取");
        }

        String lockKey = TASK_CLAIM_LOCK_KEY + id;
        Boolean locked = stringRedisTemplate.opsForValue().setIfAbsent(
                lockKey,
                String.valueOf(userId),
                TASK_CLAIM_LOCK_TTL,
                TimeUnit.SECONDS
        );
        // 如果获取锁失败，说明有其他请求正在领取该任务，返回失败
        if (!Boolean.TRUE.equals(locked)) {
            return Result.fail("任务正在被领取，请稍后再试");
        }
        // 尝试领取任务，使用 MySQL 的条件更新来防止重复领取
        try {
            String again = stringRedisTemplate.opsForValue().get(cacheKey);
            if (again != null) {
                if (taskOrderMapper.selectOrderById(Long.valueOf(again)) != null) {
                    return Result.ok(taskItemMapper.selectTaskById(id));
                }
                stringRedisTemplate.delete(cacheKey);
            }
            TaskOrder savedOrder;
            try {
                savedOrder = transactionTemplate.execute(status -> {
                    int taskUpdated = taskItemMapper.updateTaskStatus(
                            id,
                            TaskItem.STATUS_WAITING,
                            TaskItem.STATUS_IN_PROGRESS
                    );
                    if (taskUpdated != 1) {
                        // 任务状态未更新，说明任务已经被其他用户领取
                        // 回滚事务
                        status.setRollbackOnly();
                        return null;
                    }
                    LocalDateTime now = LocalDateTime.now();
                    TaskOrder taskOrder = new TaskOrder()
                            .setId(redisIdWorker.nextId("task-order"))
                            .setTaskId(id)
                            .setUserId(userId)
                            .setStatus(TaskOrder.STATUS_IN_PROGRESS)
                            .setIdempotencyKey(key)
                            .setCreateTime(now)
                            .setUpdateTime(now);
                    taskOrderMapper.insertOrder(taskOrder);
                    return taskOrder;
                });
            } catch (DuplicateKeyException e) {
                TaskOrder existingOrder = taskOrderMapper.selectOrderByTaskUserAndIdempotencyKey(id, userId, key);
                if (existingOrder != null) {
                    stringRedisTemplate.opsForValue().set(cacheKey, String.valueOf(existingOrder.getId()), 15, TimeUnit.MINUTES);
                    return Result.ok(taskItemMapper.selectTaskById(id));
                }
                throw e;
            }
            if (savedOrder == null) {
                return Result.fail("任务已经被其他用户领取");
            }
            // 事务提交后再回填幂等键并清理任务缓存
            stringRedisTemplate.opsForValue().set(cacheKey, String.valueOf(savedOrder.getId()), 15, TimeUnit.MINUTES);
            clearAllTaskCaches();
            return Result.ok(taskItemMapper.selectTaskById(id));
        } finally {
            // 只释放自己创建的锁，避免误删已经超时后其他请求持有的锁。
            String lockOwner = stringRedisTemplate.opsForValue().get(lockKey);
            if (String.valueOf(userId).equals(lockOwner)) {
                stringRedisTemplate.delete(lockKey);
            }
        }
    }

    /**
     * 校验并规范化幂等键，格式非法时返回 null。
     */
    private String normalizeIdempotencyKey(String idempotencyKey) {
        if (!StringUtils.hasText(idempotencyKey)) {
            return null;
        }
        String trimmed = idempotencyKey.trim();
        return trimmed.matches("[A-Za-z0-9_-]{1,128}") ? trimmed : null;
    }

    /**
     * 当前领取人提交任务，进入发布人核验阶段。
     * <p>
     * 订单和任务在同一个事务中修改，避免出现任务已完成但订单仍在进行中的情况。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result complete(Long id) {
        refreshTaskStates();
        Long userId = currentUserId();
        TaskOrder order = taskOrderMapper.selectOrder(
                id,
                userId,
                TaskOrder.STATUS_IN_PROGRESS
        );
        if (order == null) {
            return Result.fail("没有找到你的进行中订单");
        }
        int taskUpdated = taskItemMapper.updateTaskStatus(
                id,
                TaskItem.STATUS_IN_PROGRESS,
                TaskItem.STATUS_VERIFYING
        );
        if (taskUpdated != 1) {
            return Result.fail("任务状态已经变化，请刷新后重试");
        }

        int orderUpdated = taskOrderMapper.updateOrderStatus(
                order.getId(),
                userId,
                TaskOrder.STATUS_IN_PROGRESS,
                TaskOrder.STATUS_VERIFYING
        );
        if (orderUpdated != 1) {
            throw new IllegalStateException("任务订单状态更新失败");
        }

        clearAllTaskCaches();
        return Result.ok(taskItemMapper.selectTaskById(id));
    }

    /**
     * 发布人核验通过，任务和订单才真正完成。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result verify(Long id) {
        refreshTaskStates();
        Long publisherId = currentUserId();
        TaskItem task = taskItemMapper.selectTaskById(id);
        if (task == null) {
            return Result.fail("任务不存在");
        }
        if (!publisherId.equals(task.getPublisherId())) {
            return Result.fail("只有发布人可以核验任务");
        }
        if (!TaskItem.STATUS_VERIFYING.equals(task.getStatus())) {
            return Result.fail("任务当前不在核验中");
        }

        TaskOrder order = taskOrderMapper.selectOrderByTaskAndStatus(
                id,
                TaskOrder.STATUS_VERIFYING
        );
        if (order == null) {
            return Result.fail("没有找到核验中的任务订单");
        }

        int taskUpdated = taskItemMapper.updateTaskStatus(
                id,
                TaskItem.STATUS_VERIFYING,
                TaskItem.STATUS_COMPLETED
        );
        if (taskUpdated != 1) {
            return Result.fail("任务状态已经变化，请刷新后重试");
        }

        int orderUpdated = taskOrderMapper.updateOrderStatus(
                order.getId(),
                order.getUserId(),
                TaskOrder.STATUS_VERIFYING,
                TaskOrder.STATUS_COMPLETED
        );
        if (orderUpdated != 1) {
            throw new IllegalStateException("任务订单状态更新失败");
        }

        clearAllTaskCaches();
        return Result.ok(taskItemMapper.selectTaskById(id));
    }

    /**
     * 当前领取人取消任务。
     * <p>
     * 任务重新回到待领取状态，当前订单改为已取消；下一位用户领取时创建新订单。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Result cancel(Long id) {
        refreshTaskStates();
        Long userId = currentUserId();
        TaskOrder order = taskOrderMapper.selectOrder(
                id,
                userId,
                TaskOrder.STATUS_IN_PROGRESS
        );
        if (order == null) {
            return Result.fail("没有找到你的进行中订单");
        }

        int taskUpdated = taskItemMapper.updateTaskStatus(
                id,
                TaskItem.STATUS_IN_PROGRESS,
                TaskItem.STATUS_WAITING
        );
        if (taskUpdated != 1) {
            return Result.fail("任务状态已经变化，请刷新后重试");
        }

        int orderUpdated = taskOrderMapper.updateOrderStatus(
                order.getId(),
                userId,
                TaskOrder.STATUS_IN_PROGRESS,
                TaskOrder.STATUS_CANCELLED
        );
        if (orderUpdated != 1) {
            throw new IllegalStateException("任务订单状态更新失败");
        }

        clearAllTaskCaches();
        return Result.ok(taskItemMapper.selectTaskById(id));
    }

    /**
     * 根据用户任务订单查询任务详情。
     */
    private List<TaskItem> queryMyClaimedTasks(Long userId) {
        List<TaskOrder> orders = taskOrderMapper.selectOrdersByUser(userId);
        if (orders.isEmpty()) {
            return new ArrayList<>();
        }
        List<Long> taskIds = new ArrayList<>();
        for (TaskOrder order : orders) {
            taskIds.add(order.getTaskId());
        }
        List<TaskItem> tasks = taskItemMapper.selectTasksByIds(taskIds);
        Map<Long, TaskItem> taskMap = new HashMap<>();
        for (TaskItem task : tasks) {
            taskMap.put(task.getId(), task);
        }
        List<TaskItem> orderedTasks = new ArrayList<>();
        for (TaskOrder order : orders) {
            TaskItem task = taskMap.get(order.getTaskId());
            if (task != null) {
                orderedTasks.add(task);
            }
        }
        return orderedTasks;
    }

    /**
     * 判断当前用户能否查看任务详情。
     */
    private boolean canViewTask(TaskItem task, Long userId) {
        if (userId.equals(task.getPublisherId())) {
            return true;
        }
        if (TaskItem.STATUS_WAITING.equals(task.getStatus())) {
            return true;
        }
        if (TaskItem.STATUS_CANCELLED.equals(task.getStatus())) {
            return false;
        }
        TaskOrder order = taskOrderMapper.selectOrderByTaskAndStatus(task.getId(), task.getStatus());
        return order != null && userId.equals(order.getUserId());
    }

    /**
     * 先查任务详情缓存，没有命中时再查询数据库。
     */
    private TaskItem getTask(Long taskId) {
        String cacheKey = TASK_DETAIL_KEY + taskId;
        try {
            String cachedTask = stringRedisTemplate.opsForValue().get(cacheKey);
            if (StringUtils.hasText(cachedTask)) {
                return objectMapper.readValue(cachedTask, TaskItem.class);
            }
        } catch (Exception e) {
            log.warn("读取任务详情缓存失败，改为查询数据库，taskId={}", taskId, e);
            try {
                stringRedisTemplate.delete(cacheKey);
            } catch (Exception ignore) {
                // Redis 不可用时只记录上面的日志，业务继续查询数据库。
            }
        }
        TaskItem task = taskItemMapper.selectTaskById(taskId);
        if (task != null) {
            writeTaskDetail(task);
        }
        return task;
    }

    /**
     * 删除待领取任务列表缓存，Redis 出错时不影响已经发布的数据库任务。
     */
    private void deleteWaitingListCache() {
        try {
            stringRedisTemplate.delete(TASK_WAITING_LIST_KEY);
        } catch (Exception e) {
            log.warn("删除待领取任务列表缓存失败", e);
        }
    }

    /**
     * 将任务详情写入 Redis。
     */
    private void writeTaskDetail(TaskItem task) {
        if (task == null || task.getId() == null) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(task);
            stringRedisTemplate.opsForValue().set(
                    TASK_DETAIL_KEY + task.getId(),
                    json,
                    TASK_DETAIL_TTL,
                    TimeUnit.MINUTES
            );
        } catch (Exception e) {
            log.warn("写入任务详情缓存失败，taskId={}", task.getId(), e);
        }
    }

    /**
     * 从 Redis 读取任务列表，读取失败时返回 null，让业务继续查询数据库。
     */
    private List<TaskItem> readTaskList(String key) {
        try {
            String json = stringRedisTemplate.opsForValue().get(key);
            if (!StringUtils.hasText(json)) {
                return null;
            }
            return objectMapper.readValue(json, TASK_LIST_TYPE);
        } catch (Exception e) {
            log.warn("读取任务列表缓存失败，key={}", key, e);
            return null;
        }
    }

    /**
     * 将任务列表写入 Redis。
     */
    private void writeTaskList(String key, List<TaskItem> tasks, long ttlMinutes) {
        try {
            // 将任务列表转换为 JSON
            String json = objectMapper.writeValueAsString(tasks);
            stringRedisTemplate.opsForValue().set(key, json, ttlMinutes, TimeUnit.MINUTES);
        } catch (Exception e) {
            log.warn("写入任务列表缓存失败，key={}", key, e);
        }
    }

    /**
     * 定时处理三类时间任务：
     * 1. 删除超过完成时间仍无人领取的任务；
     * 2. 把超时未完成的进行中任务退回待领取；
     * 3. 把核验超过 24 小时的任务自动完成。
     */
    @Scheduled(fixedDelay = 300000)
    public void refreshTaskStates() {
        int waitingDeleted = taskItemMapper.deleteExpiredWaitingTasks();
        int expiredOrders = taskOrderMapper.expireInProgressOrders();
        int autoVerifiedOrders = taskOrderMapper.autoCompleteVerifyingOrders(
                LocalDateTime.now().minusHours(24)
        );

        if (waitingDeleted + expiredOrders + autoVerifiedOrders > 0) {
            clearAllTaskCaches();
        }
    }

    /**
     * 任务状态变化后删除全部任务缓存，避免发布人、领取人和任务大厅读到旧状态。
     */
    private void clearAllTaskCaches() {
        // 使用 scan 代替 keys，避免阻塞 Redis
        ScanOptions options = ScanOptions.scanOptions()
                // 匹配所有任务缓存键
                .match("task:v2:*")
                .count(100)
                .build();
        try (Cursor<String> cursor = stringRedisTemplate.scan(options)) {
            while (cursor.hasNext()) {
                stringRedisTemplate.delete(cursor.next());
            }
        }
    }

    /**
     * 对列表做简单分页，避免把分页框架引入到这里。
     */
    private List<TaskItem> pageList(List<TaskItem> tasks, int page, int pageSize) {
        int safePage = Math.max(page, 1);
        int safePageSize = Math.min(Math.max(pageSize, 1), 50);
        int fromIndex = Math.min((safePage - 1) * safePageSize, tasks.size());
        int toIndex = Math.min(fromIndex + safePageSize, tasks.size());
        return new ArrayList<>(tasks.subList(fromIndex, toIndex));
    }

    /**
     * “我的任务”只允许查询我发布的或我领取的两个视图。
     */
    private String normalizeRole(String role) {
        if ("PUBLISHER".equalsIgnoreCase(role)) {
            return "PUBLISHER";
        }
        return "WORKER";
    }

    /**
     * 获取当前登录用户 ID。
     */
    private Long currentUserId() {
        UserDTO user = UserHolder.getUser();
        if (user == null) {
            throw new IllegalStateException("请先登录");
        }
        return user.getId();
    }
}
