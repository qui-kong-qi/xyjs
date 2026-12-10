package com.xyjs.service.impl;

import com.baomidou.mybatisplus.extension.conditions.query.QueryChainWrapper;
import com.xyjs.dto.Result;
import com.xyjs.dto.UserDTO;
import com.xyjs.entity.Blog;
import com.xyjs.entity.Follow;
import com.xyjs.feign.UserFeignClient;
import com.xyjs.mapper.BlogMapper;
import com.xyjs.service.IFollowService;
import com.xyjs.utils.UserHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.ZSetOperations;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BlogServiceIdempotencyTest {

    private BlogServiceImpl blogService;
    private BlogMapper blogMapper;
    private IFollowService followService;
    private StringRedisTemplate stringRedisTemplate;
    private ValueOperations<String, String> valueOperations;
    private RedissonClient redissonClient;
    private RLock rLock;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() throws InterruptedException {
        blogMapper = mock(BlogMapper.class);
        followService = mock(IFollowService.class);
        QueryChainWrapper<Follow> followQuery = mock(QueryChainWrapper.class);
        stringRedisTemplate = mock(StringRedisTemplate.class);
        valueOperations = mock(ValueOperations.class);
        redissonClient = mock(RedissonClient.class);
        rLock = mock(RLock.class);

        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);
        when(stringRedisTemplate.opsForZSet()).thenReturn(mock(ZSetOperations.class));
        when(redissonClient.getLock(anyString())).thenReturn(rLock);
        when(rLock.tryLock(3, TimeUnit.SECONDS)).thenReturn(true);
        when(rLock.isHeldByCurrentThread()).thenReturn(true);
        when(followService.query()).thenReturn(followQuery);
        when(followQuery.eq(anyString(), any())).thenReturn(followQuery);
        when(followQuery.list()).thenReturn(List.of());

        UserDTO user = new UserDTO();
        user.setId(1001L);
        UserHolder.saveUser(user);

        blogService = new BlogServiceImpl();
        ReflectionTestUtils.setField(blogService, "baseMapper", blogMapper);
        ReflectionTestUtils.setField(blogService, "blogMapper", blogMapper);
        ReflectionTestUtils.setField(blogService, "followService", followService);
        ReflectionTestUtils.setField(blogService, "userFeignClient", mock(UserFeignClient.class));
        ReflectionTestUtils.setField(blogService, "stringRedisTemplate", stringRedisTemplate);
        ReflectionTestUtils.setField(blogService, "redissonClient", redissonClient);
        PlatformTransactionManager txManager = mock(PlatformTransactionManager.class);
        when(txManager.getTransaction(any())).thenReturn(new SimpleTransactionStatus());
        ReflectionTestUtils.setField(blogService, "transactionTemplate", new TransactionTemplate(txManager));
    }

    @AfterEach
    void clearUser() {
        UserHolder.removeUser();
    }

    @Test
    void sameIdempotencyKeyShouldSaveOnlyOnceEvenWithoutFollowers() throws InterruptedException {
        String cacheKey = "idempotency:blog:post:1001:blog-req-1";
        when(valueOperations.get(cacheKey)).thenReturn(null);
        doAnswer(invocation -> {
            Blog arg = invocation.getArgument(0);
            arg.setId(888L);
            return 1;
        }).when(blogMapper).insert(any(Blog.class));

        Blog blog = new Blog().setShopId(1L).setTitle("探店标题").setContent("不错").setImages("/a.jpg");
        Result first = blogService.saveBlog(blog, "blog-req-1");

        assertThat(first.getSuccess()).isTrue();
        assertThat(first.getData()).isEqualTo(888L);
        verify(valueOperations).set(cacheKey, "888", 30, TimeUnit.SECONDS);

        when(valueOperations.get(cacheKey)).thenReturn("888");
        when(blogMapper.selectById(888L)).thenReturn(blog);

        Result repeated = blogService.saveBlog(new Blog().setShopId(1L).setTitle("探店标题").setContent("不错"), "blog-req-1");
        assertThat(repeated.getSuccess()).isTrue();
        assertThat(repeated.getData()).isEqualTo(888L);
        verify(blogMapper).insert(any(Blog.class));
    }

    @Test
    void shouldRejectConcurrentRequestWhileLockIsHeld() throws InterruptedException {
        String cacheKey = "idempotency:blog:post:1001:blog-req-2";
        when(valueOperations.get(cacheKey)).thenReturn(null);
        when(rLock.tryLock(3, TimeUnit.SECONDS)).thenReturn(false);

        Result result = blogService.saveBlog(new Blog().setTitle("并发测试"), "blog-req-2");

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).isEqualTo("请求处理中，请勿重复发布");
        verify(blogMapper, never()).insert(any(Blog.class));
    }

    @Test
    void shouldNotCacheIdempotencyKeyWhenInsertFails() {
        String cacheKey = "idempotency:blog:post:1001:blog-req-3";
        when(valueOperations.get(cacheKey)).thenReturn(null);
        when(blogMapper.insert(any(Blog.class))).thenThrow(new RuntimeException("db error"));

        assertThatThrownBy(() -> blogService.saveBlog(new Blog().setTitle("异常测试"), "blog-req-3"))
                .isInstanceOf(RuntimeException.class);
        verify(valueOperations, never()).set(eq(cacheKey), anyString(), eq(30L), eq(TimeUnit.SECONDS));
    }

    @Test
    void shouldFallbackToDatabaseWhenDuplicateKeyExceptionOccurs() throws InterruptedException {
        String cacheKey = "idempotency:blog:post:1001:blog-req-4";
        when(valueOperations.get(cacheKey)).thenReturn(null);
        when(blogMapper.insert(any(Blog.class))).thenThrow(new DuplicateKeyException("uk_blog_user_idempotency"));
        Blog existing = new Blog().setId(999L).setUserId(1001L).setIdempotentKey("blog-req-4");
        when(blogMapper.selectOne(any())).thenReturn(existing);

        Result result = blogService.saveBlog(new Blog().setTitle("兜底测试"), "blog-req-4");

        assertThat(result.getSuccess()).isTrue();
        assertThat(result.getData()).isEqualTo(999L);
        verify(valueOperations).set(cacheKey, "999", 30, TimeUnit.SECONDS);
    }
}
