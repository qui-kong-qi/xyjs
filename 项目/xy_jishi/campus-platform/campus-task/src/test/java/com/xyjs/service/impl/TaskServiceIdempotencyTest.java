package com.xyjs.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.xyjs.dto.Result;
import com.xyjs.dto.TaskCreateDTO;
import com.xyjs.dto.UserDTO;
import com.xyjs.entity.TaskItem;
import com.xyjs.entity.TaskOrder;
import com.xyjs.feign.FollowFeignClient;
import com.xyjs.mapper.TaskItemMapper;
import com.xyjs.mapper.TaskOrderMapper;
import com.xyjs.utils.RedisIdWorker;
import com.xyjs.utils.UserHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
class TaskServiceIdempotencyTest {

    private TaskServiceImpl taskService;
    private TaskItemMapper taskItemMapper;
    private TaskOrderMapper taskOrderMapper;
    private StringRedisTemplate stringRedisTemplate;
    private ValueOperations<String, String> valueOperations;
    private RedisIdWorker redisIdWorker;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        taskItemMapper = mock(TaskItemMapper.class);
        taskOrderMapper = mock(TaskOrderMapper.class);
        stringRedisTemplate = mock(StringRedisTemplate.class);
        valueOperations = mock(ValueOperations.class);
        redisIdWorker = mock(RedisIdWorker.class);

        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);

        UserDTO user = new UserDTO();
        user.setId(1001L);
        UserHolder.saveUser(user);

        taskService = new TaskServiceImpl();
        ReflectionTestUtils.setField(taskService, "taskItemMapper", taskItemMapper);
        ReflectionTestUtils.setField(taskService, "taskOrderMapper", taskOrderMapper);
        ReflectionTestUtils.setField(taskService, "followFeignClient", mock(FollowFeignClient.class));
        ReflectionTestUtils.setField(taskService, "redisIdWorker", redisIdWorker);
        ReflectionTestUtils.setField(taskService, "stringRedisTemplate", stringRedisTemplate);
        ReflectionTestUtils.setField(taskService, "objectMapper", new ObjectMapper().findAndRegisterModules());
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        ReflectionTestUtils.setField(taskService, "transactionTemplate", new TransactionTemplate(txManager));
    }

    @AfterEach
    void clearUser() {
        UserHolder.removeUser();
    }

    @Test
    void createTaskSameIdempotencyKeyShouldCreateOnlyOnce() {
        String cacheKey = "idempotency:task:post:1001:task-req-1";
        when(valueOperations.get(cacheKey)).thenReturn(null);
        when(valueOperations.setIfAbsent(eq(cacheKey + ":lock"), anyString(), eq(1L), eq(TimeUnit.MINUTES)))
                .thenReturn(true);
        when(redisIdWorker.nextId("task")).thenReturn(501L);
        when(taskItemMapper.insertTask(any(TaskItem.class))).thenReturn(1);

        TaskCreateDTO dto = validTaskRequest();
        Result first = taskService.createTask(dto, "task-req-1");

        assertThat(first.getSuccess()).isTrue();
        TaskItem created = (TaskItem) first.getData();
        assertThat(created.getId()).isEqualTo(501L);
        verify(valueOperations).set(cacheKey, "501", 15, TimeUnit.MINUTES);

        when(valueOperations.get(cacheKey)).thenReturn("501");
        when(taskItemMapper.selectTaskById(501L)).thenReturn(created);

        Result repeated = taskService.createTask(dto, "task-req-1");
        assertThat(repeated.getSuccess()).isTrue();
        assertThat(((TaskItem) repeated.getData()).getId()).isEqualTo(501L);
        verify(taskItemMapper).insertTask(any(TaskItem.class));
        verify(taskOrderMapper, never()).selectOrderById(anyLong());
    }

    @Test
    void createTaskShouldRejectConcurrentRequestWhileProcessing() {
        String cacheKey = "idempotency:task:post:1001:task-req-2";
        when(valueOperations.get(cacheKey)).thenReturn(null);
        when(valueOperations.setIfAbsent(eq(cacheKey + ":lock"), anyString(), eq(1L), eq(TimeUnit.MINUTES)))
                .thenReturn(false);

        Result result = taskService.createTask(validTaskRequest(), "task-req-2");

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).isEqualTo("请求正在处理中，请勿重复提交");
        verify(taskItemMapper, never()).insertTask(any(TaskItem.class));
    }

    @Test
    void createTaskShouldNotCacheWhenInsertThrows() {
        String cacheKey = "idempotency:task:post:1001:task-req-3";
        when(valueOperations.get(cacheKey)).thenReturn(null);
        when(valueOperations.setIfAbsent(eq(cacheKey + ":lock"), anyString(), eq(1L), eq(TimeUnit.MINUTES)))
                .thenReturn(true);
        when(redisIdWorker.nextId("task")).thenReturn(503L);
        when(taskItemMapper.insertTask(any(TaskItem.class))).thenThrow(new RuntimeException("db error"));

        assertThatThrownBy(() -> taskService.createTask(validTaskRequest(), "task-req-3"))
                .isInstanceOf(RuntimeException.class);
        verify(valueOperations, never()).set(eq(cacheKey), anyString(), eq(15L), eq(TimeUnit.MINUTES));
    }

    @Test
    void claimRetryWithSameKeyShouldReturnTaskEvenAfterTaskBecomesInProgress() {
        String cacheKey = "idempotency:taskorder:post:301:1001:claim-req-1";
        TaskItem claimedTask = new TaskItem()
                .setId(301L)
                .setPublisherId(2002L)
                .setStatus(TaskItem.STATUS_IN_PROGRESS)
                .setDeadline(LocalDateTime.now().plusHours(2));
        TaskOrder existingOrder = new TaskOrder().setId(7001L).setTaskId(301L).setUserId(1001L);

        when(valueOperations.get(cacheKey)).thenReturn("7001");
        when(taskOrderMapper.selectOrderById(7001L)).thenReturn(existingOrder);
        when(taskItemMapper.selectTaskById(301L)).thenReturn(claimedTask);

        Result result = taskService.claim(301L, "claim-req-1");

        assertThat(result.getSuccess()).isTrue();
        assertThat(((TaskItem) result.getData()).getId()).isEqualTo(301L);
        verify(taskItemMapper, never()).updateTaskStatus(anyLong(), any(), any());
        verify(taskOrderMapper, never()).insertOrder(any(TaskOrder.class));
    }

    @Test
    void claimShouldNotCacheWhenConcurrentUpdateFails() {
        String cacheKey = "idempotency:taskorder:post:302:1001:claim-req-2";
        TaskItem waitingTask = new TaskItem()
                .setId(302L)
                .setPublisherId(2002L)
                .setStatus(TaskItem.STATUS_WAITING)
                .setDeadline(LocalDateTime.now().plusHours(2));

        when(valueOperations.get(cacheKey)).thenReturn(null);
        when(taskItemMapper.selectTaskById(302L)).thenReturn(waitingTask);
        when(valueOperations.setIfAbsent("lock:task:claim:302", "1001", 10L, TimeUnit.SECONDS))
                .thenReturn(true);
        when(taskItemMapper.updateTaskStatus(302L, TaskItem.STATUS_WAITING, TaskItem.STATUS_IN_PROGRESS))
                .thenReturn(0);

        Result result = taskService.claim(302L, "claim-req-2");

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).isEqualTo("任务已经被其他用户领取");
        verify(taskOrderMapper, never()).insertOrder(any(TaskOrder.class));
        verify(valueOperations, never()).set(eq(cacheKey), anyString(), eq(15L), eq(TimeUnit.MINUTES));
    }

    private TaskCreateDTO validTaskRequest() {
        TaskCreateDTO dto = new TaskCreateDTO();
        dto.setTitle("帮拿快递");
        dto.setReward(new BigDecimal("10.00"));
        dto.setDeadline(LocalDateTime.now().plusHours(3));
        dto.setDurationMinutes(30);
        return dto;
    }
}
