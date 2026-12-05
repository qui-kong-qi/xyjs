package com.xyjs.feign.fallback;


import com.xyjs.dto.Result;
import com.xyjs.dto.UserDTO;
import com.xyjs.dto.UserProfileVO;
import com.xyjs.entity.UserInfo;
import com.xyjs.feign.UserFeignClient;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/*
* 兜底回调
* */
@Slf4j
@Component
public class UserFeignClientFallback implements UserFeignClient {
    private static final String USER_SERVICE_UNAVAILABLE = "用户服务暂不可用，请稍后重试";

    @Override
    public Result<UserDTO> getUser(Long id) {
        log.error("调用用户服务失败：getUser, id={}", id);
        return Result.fail(USER_SERVICE_UNAVAILABLE);
    }

    @Override
    public Result<UserProfileVO> getProfile(Long id) {
        log.error("调用用户服务失败：getProfile, id={}", id);
        return Result.fail(USER_SERVICE_UNAVAILABLE);
    }



    @Override
    public Result<UserInfo> getInfoById(Long id) {
        log.error("调用用户服务失败：getInfoById, id={}", id);
        return Result.fail(USER_SERVICE_UNAVAILABLE);
    }

    @Override
    public Result saveOrUpdate(UserInfo userInfo) {
        // 接口返回的是原始类型 Result，这里同样返回失败即可
        log.error("调用用户服务失败：saveOrUpdate, userInfo={}", userInfo);
        return Result.fail(USER_SERVICE_UNAVAILABLE);
    }

}
