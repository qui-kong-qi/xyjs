package com.xyjs.feign;


import com.xyjs.dto.Result;
import com.xyjs.dto.UserDTO;
import com.xyjs.dto.UserProfileVO;
import com.xyjs.entity.UserInfo;
import com.xyjs.feign.fallback.UserFeignClientFallback;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.*;

@Component
// 使用 contextId 区分不同 Feign 客户端，Sentinel 会保护其中的每次远程调用
@FeignClient(
        name = "user-service",
        contextId = "userFeignClient",
        fallback = UserFeignClientFallback.class
)
public interface UserFeignClient {

    /**
     * 按 ID 查询用户昵称、头像。
     * 走 /user/internal/** 内部接口，该路径已在 Mvconfig 中排除登录拦截。
     */
    @GetMapping("/user/internal/{id}")
    Result<UserDTO> getUser(@PathVariable("id")Long id);
    @GetMapping("/user/internal/profile/{id}")
    Result<UserProfileVO> getProfile(@PathVariable("id") Long id);
    @GetMapping("/user/info/{id}")
    Result<UserInfo> getInfoById(@PathVariable("id")Long id);
    @PostMapping("/user/info/internal/saveOrUpdate")
    Result saveOrUpdate(@RequestBody UserInfo userInfo);
}
