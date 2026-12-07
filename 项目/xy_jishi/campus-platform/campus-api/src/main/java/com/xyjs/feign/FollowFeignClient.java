package com.xyjs.feign;

import com.xyjs.dto.Result;
import com.xyjs.feign.fallback.FollowFeignClientFallback;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

// 关注接口实际由 market 服务提供，Sentinel 会按服务名和接口路径生成调用资源
@FeignClient(
        value = "market",
        contextId = "followFeignClient",
        fallback = FollowFeignClientFallback.class
)
public interface FollowFeignClient {

    /** 内部接口，已在 LoginInterceptor 白名单中排除登录校验 */
    @GetMapping("/follow/internal/following/{id}")
    Result<List<Long>> getFollowingId(@PathVariable("id") long userId);


}
