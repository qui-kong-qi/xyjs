package com.xyjs.utils;


import org.springframework.util.AntPathMatcher;
import org.springframework.web.servlet.HandlerInterceptor;


import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;

/**
 * 登录拦截器：默认所有接口都需要登录。
 * <p>
 * 只有两类请求允许匿名访问：
 * 1. 登录注册入口、服务间内部调用等完全匿名接口；
 * 2. 精确指定的公开只读接口，且请求方法必须是 GET/HEAD。
 * 其余请求（包括上传和所有写操作）一律要求登录。
 */
public class LoginInterceptor implements HandlerInterceptor {

    /**
     * 完全匿名接口：不限请求方法
     */
    private static final List<String> ANONYMOUS_PATHS = List.of(
            "/user/code",
            "/user/login",
            "/user/register",
            "/user/internal/**",
            "/user/info/internal/**",
            "/follow/internal/**",
            "/favicon.ico",
            "/error"
    );

    /**
     * 公开只读接口：仅 GET/HEAD 免登录，POST/PUT/DELETE 仍要求登录
     */
    private static final List<String> PUBLIC_READ_PATHS = List.of(
            "/shop/*",
            "/shop/of/type",
            "/shop-type/list",
            "/voucher/list/*",
            "/blog/hot"
    );

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();

    // 拦截前检查 ThreadLocal 中是否存在登录用户
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        // CORS 预检请求不携带 token，直接放行
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        // 完全匿名接口
        if (matchAny(ANONYMOUS_PATHS, path)) {
            return true;
        }
        // 公开只读接口：只放行 GET/HEAD，避免 GET 形式的写接口被匿名调用
        if (isReadMethod(request.getMethod()) && matchAny(PUBLIC_READ_PATHS, path)) {
            return true;
        }
        // 其余请求一律要求登录
        if (UserHolder.getUser() == null) {
            //未登录
            response.setStatus(401);
            return false;
        }
        return true;
    }

    private boolean isReadMethod(String method) {
        return "GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method);
    }

    private boolean matchAny(List<String> patterns, String path) {
        for (String pattern : patterns) {
            if (PATH_MATCHER.match(pattern, path)) {
                return true;
            }
        }
        return false;
    }

}
