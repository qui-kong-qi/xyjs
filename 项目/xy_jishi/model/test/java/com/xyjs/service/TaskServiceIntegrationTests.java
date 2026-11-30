package java.com.xyjs.service;

import com.xyjs.dto.Result;
import com.xyjs.dto.TaskCreateDTO;
import com.xyjs.dto.UserDTO;
import com.xyjs.entity.TaskItem;
import com.xyjs.entity.TaskOrder;
import com.xyjs.entity.User;
import com.xyjs.mapper.TaskItemMapper;
import com.xyjs.mapper.TaskOrderMapper;
import com.xyjs.mapper.UserMapper;
import com.xyjs.service.impl.TaskServiceImpl;
import com.xyjs.utils.UserHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.xyjs.utils.RedisConstants.TASK_CLAIM_LOCK_KEY;
import static com.xyjs.utils.RedisConstants.TASK_DETAIL_KEY;
import static com.xyjs.utils.RedisConstants.TASK_FOLLOW_KEY;
import static com.xyjs.utils.RedisConstants.TASK_USER_ORDER_KEY;
import static com.xyjs.utils.RedisConstants.TASK_WAITING_LIST_KEY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 任务模块集成测试。
 * <p>
 * 使用真实 MySQL、Redis 和 Spring 事务，测试结束后回滚数据库，
 * 同时清理测试产生的 Redis 缓存和领取锁。
 */
@SpringBootTest
@Transactional
class TaskServiceIntegrationTests {

    @Autowired
    private TaskServiceImpl taskService;

    @Autowired
    private TaskItemMapper taskItemMapper;

    @Autowired
    private TaskOrderMapper taskOrderMapper;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private User publisher;
    private User worker;
    private User outsider;
    private final List<Long> createdTaskIds = new ArrayList<>();

    /**
     * 每个测试创建独立的三个用户，避免依赖固定测试账号。
     */
    @BeforeEach
    void setUpUsers() {
        publisher = createUser("publisher");
        worker = createUser("worker");
        outsider = createUser("outsider");
        loginAs(publisher);
    }

    /**
     * 清理 ThreadLocal、数据库测试数据和 Redis 测试缓存。
     */
    @AfterEach
    void cleanTestData() {
        UserHolder.removeUser();
        List<String> keys = new ArrayList<>();
        keys.add(TASK_WAITING_LIST_KEY);
        for (Long taskId : createdTaskIds) {
            keys.add(TASK_DETAIL_KEY + taskId);
            keys.add(TASK_CLAIM_LOCK_KEY + taskId);
        }
        keys.add(TASK_USER_ORDER_KEY + publisher.getId() + ":publisher");
        keys.add(TASK_USER_ORDER_KEY + publisher.getId() + ":worker");
        keys.add(TASK_USER_ORDER_KEY + worker.getId() + ":publisher");
        keys.add(TASK_USER_ORDER_KEY + worker.getId() + ":worker");
        keys.add(TASK_FOLLOW_KEY + publisher.getId());
        keys.add(TASK_FOLLOW_KEY + worker.getId());
        stringRedisTemplate.delete(keys);
        createdTaskIds.clear();
    }

    /**
     * 发布合法任务后，任务应进入待领取状态，并保存进行时间。
     */
    @Test
    void publishTaskShouldCreateWaitingTask() {
        TaskCreateDTO request = validTaskRequest(30);
        Result result = taskService.createTask(request);

        assertTrue(Boolean.TRUE.equals(result.getSuccess()));
        TaskItem task = (TaskItem) result.getData();
        createdTaskIds.add(task.getId());

        assertEquals(TaskItem.STATUS_WAITING, task.getStatus());
        assertEquals(30, task.getDurationMinutes());
        assertNotNull(task.getDeadline());
        assertEquals(task.getId(), taskItemMapper.selectTaskById(task.getId()).getId());
    }

    /**
     * 发布任务应拒绝小于 10 分钟、大于 60 分钟和缺少完成时间的请求。
     */
    @Test
    void publishTaskShouldRejectInvalidTimeRules() {
        TaskCreateDTO tooShort = validTaskRequest(9);
        TaskCreateDTO tooLong = validTaskRequest(61);
        TaskCreateDTO noDeadline = validTaskRequest(30);
        noDeadline.setDeadline(null);

        assertFalse(Boolean.TRUE.equals(taskService.createTask(tooShort).getSuccess()));
        assertFalse(Boolean.TRUE.equals(taskService.createTask(tooLong).getSuccess()));
        assertFalse(Boolean.TRUE.equals(taskService.createTask(noDeadline).getSuccess()));
    }

    /**
     * 同一任务第一次领取成功，后续用户再次领取必须失败。
     */
    @Test
    void claimTaskShouldOnlySucceedOnce() {
        TaskItem task = createTask(30);
        loginAs(worker);

        Result firstClaim = taskService.claim(task.getId());
        assertTrue(Boolean.TRUE.equals(firstClaim.getSuccess()));
        assertEquals(TaskItem.STATUS_IN_PROGRESS, ((TaskItem) firstClaim.getData()).getStatus());

        loginAs(outsider);
        Result secondClaim = taskService.claim(task.getId());
        assertFalse(Boolean.TRUE.equals(secondClaim.getSuccess()));

        TaskOrder order = taskOrderMapper.selectOrder(
                task.getId(),
                worker.getId(),
                TaskOrder.STATUS_IN_PROGRESS
        );
        assertNotNull(order);
        assertEquals(1, countTaskOrders(task.getId()));
    }

    /**
     * 领取人取消后，任务回到待领取，订单变成已取消。
     */
    @Test
    void cancelTaskShouldRestoreWaitingTask() {
        TaskItem task = createTask(30);
        loginAs(worker);
        taskService.claim(task.getId());

        Result cancelResult = taskService.cancel(task.getId());
        assertTrue(Boolean.TRUE.equals(cancelResult.getSuccess()));
        assertEquals(TaskItem.STATUS_WAITING, ((TaskItem) cancelResult.getData()).getStatus());

        TaskOrder cancelledOrder = taskOrderMapper.selectOrder(
                task.getId(),
                worker.getId(),
                TaskOrder.STATUS_CANCELLED
        );
        assertNotNull(cancelledOrder);
    }

    /**
     * 领取人提交后，任务和订单进入核验中，领取人不能自行核验。
     */
    @Test
    void completeTaskShouldEnterVerificationAndRejectWorkerVerification() {
        TaskItem task = createTask(30);
        loginAs(worker);
        taskService.claim(task.getId());

        Result completeResult = taskService.complete(task.getId());
        assertTrue(Boolean.TRUE.equals(completeResult.getSuccess()));
        assertEquals(TaskItem.STATUS_VERIFYING, ((TaskItem) completeResult.getData()).getStatus());

        Result workerVerify = taskService.verify(task.getId());
        assertFalse(Boolean.TRUE.equals(workerVerify.getSuccess()));
        assertEquals(TaskItem.STATUS_VERIFYING, taskItemMapper.selectTaskById(task.getId()).getStatus());
    }

    /**
     * 发布人核验后，任务和订单才真正完成。
     */
    @Test
    void publisherVerifyShouldCompleteTaskAndOrder() {
        TaskItem task = createTask(30);
        loginAs(worker);
        taskService.claim(task.getId());
        taskService.complete(task.getId());

        loginAs(publisher);
        Result verifyResult = taskService.verify(task.getId());
        assertTrue(Boolean.TRUE.equals(verifyResult.getSuccess()));
        assertEquals(TaskItem.STATUS_COMPLETED, ((TaskItem) verifyResult.getData()).getStatus());

        TaskOrder completedOrder = taskOrderMapper.selectOrder(
                task.getId(),
                worker.getId(),
                TaskOrder.STATUS_COMPLETED
        );
        assertNotNull(completedOrder);
    }

    /**
     * 进行中任务只允许发布人和领取人查看，其他用户不能查看。
     */
    @Test
    void taskDetailShouldOnlyBeVisibleToPublisherAndWorker() {
        TaskItem task = createTask(30);
        loginAs(worker);
        taskService.claim(task.getId());

        assertTrue(Boolean.TRUE.equals(taskService.detail(task.getId()).getSuccess()));

        loginAs(publisher);
        assertTrue(Boolean.TRUE.equals(taskService.detail(task.getId()).getSuccess()));

        loginAs(outsider);
        assertFalse(Boolean.TRUE.equals(taskService.detail(task.getId()).getSuccess()));
    }

    /**
     * 验证三类时间规则：
     * 1. 进行时间超时后回待领取；
     * 2. 待领取任务超过完成时间被删除；
     * 3. 核验超过 24 小时自动完成。
     */
    @Test
    void scheduledRulesShouldExpireAndAutoCompleteTasks() {
        TaskItem executionTask = createTask(10);
        loginAs(worker);
        taskService.claim(executionTask.getId());
        jdbcTemplate.update(
                "update tb_task_order set create_time = date_sub(now(), interval 11 minute) " +
                        "where task_id = ? and status = 1",
                executionTask.getId()
        );

        loginAs(publisher);
        TaskItem waitingTask = createTask(30);
        jdbcTemplate.update(
                "update tb_task set deadline = date_sub(now(), interval 1 minute) where id = ?",
                waitingTask.getId()
        );

        TaskItem verifyingTask = createTask(30);
        loginAs(worker);
        taskService.claim(verifyingTask.getId());
        taskService.complete(verifyingTask.getId());
        jdbcTemplate.update(
                "update tb_task_order set update_time = date_sub(now(), interval 25 hour) " +
                        "where task_id = ? and status = 4",
                verifyingTask.getId()
        );

        taskService.refreshTaskStates();

        TaskItem expiredExecutionTask = taskItemMapper.selectTaskById(executionTask.getId());
        assertEquals(TaskItem.STATUS_WAITING, expiredExecutionTask.getStatus());
        TaskOrder expiredOrder = taskOrderMapper.selectOrder(
                executionTask.getId(),
                worker.getId(),
                TaskOrder.STATUS_CANCELLED
        );
        assertNotNull(expiredOrder);

        assertNull(taskItemMapper.selectTaskById(waitingTask.getId()));

        TaskItem completedTask = taskItemMapper.selectTaskById(verifyingTask.getId());
        assertEquals(TaskItem.STATUS_COMPLETED, completedTask.getStatus());
        TaskOrder completedOrder = taskOrderMapper.selectOrder(
                verifyingTask.getId(),
                worker.getId(),
                TaskOrder.STATUS_COMPLETED
        );
        assertNotNull(completedOrder);
    }

    /**
     * 构造合法发布请求。
     */
    private TaskCreateDTO validTaskRequest(int durationMinutes) {
        TaskCreateDTO request = new TaskCreateDTO();
        request.setTitle("集成测试-" + UUID.randomUUID());
        request.setDescription("任务模块集成测试");
        request.setType("OTHER");
        request.setReward(new BigDecimal("1.00"));
        request.setLocation("测试地点");
        request.setDeadline(LocalDateTime.now().plusHours(2));
        request.setDurationMinutes(durationMinutes);
        return request;
    }

    /**
     * 发布并返回测试任务。
     */
    private TaskItem createTask(int durationMinutes) {
        Result result = taskService.createTask(validTaskRequest(durationMinutes));
        assertTrue(Boolean.TRUE.equals(result.getSuccess()));
        TaskItem task = (TaskItem) result.getData();
        createdTaskIds.add(task.getId());
        return task;
    }

    /**
     * 创建独立测试用户。
     */
    private User createUser(String prefix) {
        String phone = "19" + String.format(
                "%09d",
                Math.floorMod(System.nanoTime(), 1_000_000_000L)
        );
        User user = new User()
                .setPhone(phone)
                .setNickName("test-" + prefix)
                .setIcon("");
        userMapper.insert(user);
        return user;
    }

    /**
     * 把指定用户放入当前线程登录上下文。
     */
    private void loginAs(User user) {
        UserDTO userDTO = new UserDTO();
        userDTO.setId(user.getId());
        userDTO.setNickName(user.getNickName());
        userDTO.setIcon(user.getIcon());
        UserHolder.saveUser(userDTO);
    }

    /**
     * 统计某个任务的订单数量。
     */
    private int countTaskOrders(Long taskId) {
        Integer count = jdbcTemplate.queryForObject(
                "select count(*) from tb_task_order where task_id = ?",
                Integer.class,
                taskId
        );
        return count == null ? 0 : count;
    }
}
