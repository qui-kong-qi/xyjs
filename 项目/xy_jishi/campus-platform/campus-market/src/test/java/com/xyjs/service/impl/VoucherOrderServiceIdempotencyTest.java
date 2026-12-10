package com.xyjs.service.impl;

import com.xyjs.dto.Result;
import com.xyjs.dto.UserDTO;
import com.xyjs.entity.VoucherOrder;
import com.xyjs.mapper.VoucherOrderMapper;
import com.xyjs.service.ISeckillVoucherService;
import com.xyjs.utils.RedisIdWorker;
import com.xyjs.utils.UserHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class VoucherOrderServiceIdempotencyTest {

    private VoucherOrderServiceImpl voucherOrderService;
    private StringRedisTemplate stringRedisTemplate;
    private ValueOperations<String, String> valueOperations;
    private RedisIdWorker redisIdWorker;
    private VoucherOrderMapper voucherOrderMapper;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        stringRedisTemplate = mock(StringRedisTemplate.class);
        valueOperations = mock(ValueOperations.class);
        redisIdWorker = mock(RedisIdWorker.class);
        voucherOrderMapper = mock(VoucherOrderMapper.class);

        when(stringRedisTemplate.opsForValue()).thenReturn(valueOperations);

        UserDTO user = new UserDTO();
        user.setId(1001L);
        UserHolder.saveUser(user);

        voucherOrderService = new VoucherOrderServiceImpl();
        ReflectionTestUtils.setField(voucherOrderService, "stringRedisTemplate", stringRedisTemplate);
        ReflectionTestUtils.setField(voucherOrderService, "redisIdWorker", redisIdWorker);
        ReflectionTestUtils.setField(voucherOrderService, "voucherOrderMapper", voucherOrderMapper);
        ReflectionTestUtils.setField(voucherOrderService, "seckillVoucherService", mock(ISeckillVoucherService.class));
    }

    @AfterEach
    void clearUser() {
        UserHolder.removeUser();
    }

    @Test
    @SuppressWarnings("unchecked")
    void sameIdempotencyKeyInCacheShouldReturnOrderIdWithoutDeletingCache() {
        String cacheKey = "idempotency:voucher:post:1001:voucher-req-1";
        when(valueOperations.get(cacheKey)).thenReturn("9001");

        Result result = voucherOrderService.seckillVoucher(10L, "voucher-req-1");

        assertThat(result.getSuccess()).isTrue();
        assertThat(result.getData()).isEqualTo(9001L);
        verify(stringRedisTemplate, never()).delete(anyString());
        verify(stringRedisTemplate, never()).execute(any(RedisScript.class), anyList(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void luaIdempotentReplayDuringAsyncWindowShouldReturnOriginalOrderId() {
        String cacheKey = "idempotency:voucher:post:1001:voucher-req-2";
        when(valueOperations.get(cacheKey)).thenReturn(null);
        when(redisIdWorker.nextId("order")).thenReturn(9002L);
        when(stringRedisTemplate.execute(any(RedisScript.class), anyList(),
                anyString(), anyString(), anyString(), anyString()))
                .thenReturn("IDEMPOTENT:9001");

        Result result = voucherOrderService.seckillVoucher(10L, "voucher-req-2");

        assertThat(result.getSuccess()).isTrue();
        assertThat(result.getData()).isEqualTo(9001L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void firstSeckillShouldSucceedAndDifferentKeyDuplicateShouldFail() {
        when(valueOperations.get(anyString())).thenReturn(null);
        when(redisIdWorker.nextId("order")).thenReturn(9003L, 9004L);
        when(stringRedisTemplate.execute(any(RedisScript.class), anyList(),
                anyString(), anyString(), anyString(), anyString()))
                .thenReturn("0", "2");
        when(voucherOrderMapper.selectOne(any())).thenReturn(null);

        Result first = voucherOrderService.seckillVoucher(10L, "voucher-req-3");
        Result duplicate = voucherOrderService.seckillVoucher(10L, "voucher-req-4");

        assertThat(first.getSuccess()).isTrue();
        assertThat(first.getData()).isEqualTo(9003L);
        assertThat(duplicate.getSuccess()).isFalse();
        assertThat(duplicate.getErrorMsg()).isEqualTo("重复下单");
    }

    @Test
    @SuppressWarnings("unchecked")
    void invalidIdempotencyKeyShouldFailBeforeLuaExecution() {
        Result result = voucherOrderService.seckillVoucher(10L, "   ");

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getErrorMsg()).isEqualTo("幂等键格式错误");
        verify(stringRedisTemplate, never()).execute(any(RedisScript.class), anyList(), any());
    }
}
