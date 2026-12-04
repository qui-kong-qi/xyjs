package com.xyjs.config;

import com.xyjs.utils.LoginInterceptor;
import com.xyjs.utils.RefreshTokenInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import jakarta.annotation.Resource;

@Configuration
public class Mvconfig implements WebMvcConfigurer {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 先根据 token 恢复登录用户，再交给登录拦截器判断
        registry.addInterceptor(new RefreshTokenInterceptor(stringRedisTemplate))
                .addPathPatterns("/**")
                .order(0);
        // 默认全部要求登录，白名单（匿名入口 + 公开 GET）在 LoginInterceptor 内维护
        registry.addInterceptor(new LoginInterceptor())
                .addPathPatterns("/**")
                .order(1);
    }
}
