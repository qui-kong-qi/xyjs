package com.xyjs.utils;


import org.springframework.web.servlet.HandlerInterceptor;


import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 登录拦截器：未登录返回 401。
 */
public class LoginInterceptor implements HandlerInterceptor {
    // 拦截前检查 ThreadLocal 中是否存在登录用户
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        //判断用户是否登录
        if (UserHolder.getUser() == null) {
            //未登录
            response.setStatus(401);
            return false;
        }
        return true;
    }

}
