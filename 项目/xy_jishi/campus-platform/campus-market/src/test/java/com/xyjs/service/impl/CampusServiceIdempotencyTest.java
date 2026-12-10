package com.xyjs.service.impl;

import com.xyjs.dto.CampusPostCreateDTO;
import com.xyjs.dto.Result;
import com.xyjs.dto.UserDTO;
import com.xyjs.entity.CampusPost;
import com.xyjs.feign.UserFeignClient;
import com.xyjs.mapper.CampusCommentMapper;
import com.xyjs.mapper.CampusPostMapper;
import com.xyjs.mapper.FollowMapper;
import com.xyjs.service.IFollowService;
import com.xyjs.utils.RedisIdWorker;
import com.xyjs.utils.UserHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CampusServiceIdempotencyTest {

    private CampusServiceImpl campusService;
    private CampusPostMapper postMapper;
    private FollowMapper followMapper;
    private UserFeignClient userFeignClient;
    private StringRedisTemplate stringRedisTemplate;
    private RedisIdWorker redisIdWorker;
    private ValueOperations<String, String> valueOperations;
    private ZSetOperations<String, String> zSetOperations;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        postMapper = mock(CampusPostMapper.class);
        followMapper = mock(FollowMapper.class);
        userFeignClient = mock(UserFeignClient.class);
        stringRedisTemplate = mock(StringRedisTemplate.class);
        redisIdWorker = mock(RedisIdWorker.class);
        valueOperations = mock(ValueOperations.class);
        zSetOperations = mock(ZSetOperations.class);

        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        when(stringRedisTemplate.opsForZSet()).thenReturn(zSetOperations);
        when(followMapper.selectList(any())).thenReturn(List.of());

        UserDTO user = new UserDTO();
        user.setId(1001L);
        UserHolder.saveUser(user);

        campusService = new CampusServiceImpl();
        ReflectionTestUtils.setField(campusService, "postMapper", postMapper);
        ReflectionTestUtils.setField(campusService, "commentMapper", mock(CampusCommentMapper.class));
        ReflectionTestUtils.setField(campusService, "followMapper", followMapper);
        ReflectionTestUtils.setField(campusService, "userFeignClient", userFeignClient);
        ReflectionTestUtils.setField(campusService, "followService", mock(IFollowService.class));
        ReflectionTestUtils.setField(campusService, "stringRedisTemplate", stringRedisTemplate);
        ReflectionTestUtils.setField(campusService, "redisIdWorker", redisIdWorker);
    }

    @AfterEach
    void clearUser() {
        UserHolder.removeUser();
    }

    @Test
    void sameIdempotencyKeyShouldCreateOnlyOnePost() {
        String cacheKey = "idempotency:forum:post:1001:request-1";
        when(valueOperations.get(cacheKey)).thenReturn(null);
        when(valueOperations.setIfAbsent(cacheKey + ":lock", "1001", 1L, TimeUnit.MINUTES))
                .thenReturn(true);
        when(redisIdWorker.nextId("forum:post")).thenReturn(123L);
        when(postMapper.insert(any(CampusPost.class))).thenReturn(1);
        when(userFeignClient.getUser(1001L)).thenReturn(Result.ok(userSummary()));

        CampusPostCreateDTO request = new CampusPostCreateDTO();
        request.setTitle("失物招领");
        request.setContent("捡到一张校园卡");
        request.setCategory(5);

        Result first = campusService.createPost(request, "request-1");
        assertThat(first.getSuccess()).isTrue();

        CampusPost savedPost = (CampusPost) first.getData();
        when(valueOperations.get(cacheKey)).thenReturn("123");
        when(postMapper.selectById(123L)).thenReturn(savedPost);

        Result repeated = campusService.createPost(request, "request-1");

        assertThat(repeated.getSuccess()).isTrue();
        assertThat(((CampusPost) repeated.getData()).getId()).isEqualTo(123L);
        verify(postMapper).insert(any(CampusPost.class));
    }

    @Test
    void shouldRejectSameRequestWhileFirstRequestIsProcessing() {
        String cacheKey = "idempotency:forum:post:1001:request-2";
        when(valueOperations.get(cacheKey)).thenReturn(null);
        when(valueOperations.setIfAbsent(cacheKey + ":lock", "1001", 1L, TimeUnit.MINUTES))
                .thenReturn(false);

        CampusPostCreateDTO request = new CampusPostCreateDTO();
        request.setTitle("任务互助");
        request.setContent("有人能帮忙打印资料吗");
        request.setCategory(6);

        Result result = campusService.createPost(request, "request-2");

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).isEqualTo("请求正在处理中，请勿重复提交");
        verify(postMapper, never()).insert(any(CampusPost.class));
    }

    private UserDTO userSummary() {
        UserDTO user = new UserDTO();
        user.setId(1001L);
        user.setNickName("测试用户");
        return user;
    }
}
