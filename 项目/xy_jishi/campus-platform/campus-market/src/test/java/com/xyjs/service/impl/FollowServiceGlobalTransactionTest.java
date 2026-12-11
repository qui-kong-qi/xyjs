package com.xyjs.service.impl;

import com.xyjs.dto.Result;
import com.xyjs.dto.UserDTO;
import com.xyjs.entity.Follow;
import com.xyjs.entity.UserInfo;
import com.xyjs.feign.UserFeignClient;
import com.xyjs.mapper.FollowMapper;
import com.xyjs.utils.UserHolder;
import org.apache.seata.spring.annotation.GlobalTransactional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FollowServiceGlobalTransactionTest {

    private FollowServiceImpl followService;
    private FollowMapper followMapper;
    private UserFeignClient userFeignClient;
    private StringRedisTemplate stringRedisTemplate;

    @BeforeEach
    void setUp() {
        followMapper = mock(FollowMapper.class);
        userFeignClient = mock(UserFeignClient.class);
        stringRedisTemplate = mock(StringRedisTemplate.class);

        UserDTO currentUser = new UserDTO();
        currentUser.setId(1001L);
        UserHolder.saveUser(currentUser);

        followService = new FollowServiceImpl();
        ReflectionTestUtils.setField(followService, "followMapper", followMapper);
        ReflectionTestUtils.setField(followService, "userFeignClient", userFeignClient);
        ReflectionTestUtils.setField(followService, "stringRedisTemplate", stringRedisTemplate);
    }

    @AfterEach
    void clearUser() {
        UserHolder.removeUser();
    }

    @Test
    void followShouldUseGlobalTransaction() throws NoSuchMethodException {
        GlobalTransactional annotation = FollowServiceImpl.class
                .getMethod("follow", Long.class, Boolean.class)
                .getAnnotation(GlobalTransactional.class);

        assertThat(annotation).isNotNull();
    }

    @Test
    void shouldFailWhenRemoteCountUpdateReturnsFallbackFailure() {
        UserDTO targetUser = new UserDTO();
        targetUser.setId(2002L);
        when(userFeignClient.getUser(2002L)).thenReturn(Result.ok(targetUser));
        when(followMapper.selectOne(any())).thenReturn(null);
        when(userFeignClient.getInfoById(1001L))
                .thenReturn(Result.ok(new UserInfo().setUserId(1001L).setFollowee(0).setFans(0)));
        when(userFeignClient.saveOrUpdate(any(UserInfo.class)))
                .thenReturn(Result.fail("用户服务暂不可用，请稍后重试"));

        assertThatThrownBy(() -> followService.follow(2002L, true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("用户服务暂不可用，请稍后重试");

        verify(followMapper).insert(any(Follow.class));
        verify(stringRedisTemplate, never()).opsForSet();
    }
}
