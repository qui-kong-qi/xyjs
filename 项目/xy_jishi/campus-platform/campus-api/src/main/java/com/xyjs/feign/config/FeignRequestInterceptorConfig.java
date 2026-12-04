package com.xyjs.feign.config;

import feign.RequestInterceptor;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 将当前 HTTP 请求中的登录凭据透传给下游微服务。
 * <p>
 * Feign 默认不会自动携带原始请求头。如果业务服务通过网关收到用户的
 * authorization，再调用 market 或 user-service 时没有透传该请求头，
 * 下游登录拦截器会返回 401，Sentinel 也会把这次调用记录为失败。
 */
@Configuration(proxyBeanMethods = false)
public class FeignRequestInterceptorConfig {

    /**
     * 只透传 authorization，避免把客户端伪造的其他内部请求头传给下游。
     */
    @Bean
    public RequestInterceptor authorizationRequestInterceptor() {
        return template -> {
            RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
            if (!(attributes instanceof ServletRequestAttributes servletAttributes)) {
                return;
            }

            HttpServletRequest request = servletAttributes.getRequest();
            String authorization = request.getHeader("authorization");
            if (StringUtils.hasText(authorization)) {
                template.header("authorization", authorization);
            }
        };
    }
}
