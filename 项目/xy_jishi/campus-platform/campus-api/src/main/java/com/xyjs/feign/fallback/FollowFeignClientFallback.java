package com.xyjs.feign.fallback;

import com.xyjs.dto.Result;
import com.xyjs.feign.FollowFeignClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@Slf4j
public class FollowFeignClientFallback implements FollowFeignClient {
    @Override
    public Result<List<Long>> getFollowingId(long userId) {
        log.error("调用关注服务失败：getFollowingId, userId={}", userId);
        return Result.fail("关注服务暂不可用，请稍后重试");
    }
}
