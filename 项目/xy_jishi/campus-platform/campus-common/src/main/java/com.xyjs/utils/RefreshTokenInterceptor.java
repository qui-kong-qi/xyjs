package com.xyjs.utils;

import cn.hutool.core.bean.BeanUtil;
import com.xyjs.dto.UserDTO;
import com.xyjs.entity.User;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.xyjs.utils.RedisConstants.LOGIN_USER_KEY;

/**
 * token 刷新拦截器：根据 token 恢复登录用户并刷新有效期。
 */
@Slf4j
public class RefreshTokenInterceptor implements HandlerInterceptor {
    private StringRedisTemplate stringRedisTemplate;

    public RefreshTokenInterceptor(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        //1.获取请求头中的token
        String token = request.getHeader("authorization");

        if (token == null) {
            return true;
        }
        Map<Object, Object> entries = stringRedisTemplate.opsForHash().entries(LOGIN_USER_KEY + token);
        //2.根据session判断用户是否登录
        if (entries.isEmpty()) {
            return true;
        }
        //4.如果用户已登录存入线程
        UserDTO userDTO = new UserDTO();
        //转化成User对象
        User user = BeanUtil.fillBeanWithMap(entries, new User(), false);
        BeanUtils.copyProperties(user, userDTO);
        UserHolder.saveUser(userDTO);
        //刷新有效期
        stringRedisTemplate.expire(LOGIN_USER_KEY + token, RedisConstants.LOGIN_USER_TTL, TimeUnit.MINUTES);
        return true;
    }

    // 请求完成后清除 ThreadLocal
    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) throws Exception {
        UserHolder.removeUser();
    }
}
