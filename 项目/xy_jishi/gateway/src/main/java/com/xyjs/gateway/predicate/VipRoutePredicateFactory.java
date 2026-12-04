package com.xyjs.gateway.predicate;

import jakarta.validation.constraints.NotEmpty;
import org.springframework.cloud.gateway.handler.predicate.AbstractRoutePredicateFactory;
import org.springframework.cloud.gateway.handler.predicate.GatewayPredicate;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.server.ServerWebExchange;

import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

/**
 * 按请求查询参数判断路由是否匹配的自定义断言工厂（Factory：工厂）。
 *
 * <p>Spring Cloud Gateway（Spring 云网关）会将以 {@code Factory}（工厂）结尾的类名转换为断言名
 * {@code Vip}（会员）。断言读取 {@link Config#getParam()} 指定的查询参数首个值，
 * 并与 {@link Config#getValue()} 做区分大小写的完全匹配。</p>
 *
 * <p>简写配置按 {@code param, value} 的顺序绑定，例如
 * {@code - Vip=user,zhangsan}；显式配置则使用 {@code param} 和 {@code value} 作为键。</p>
 */
@Component
public class VipRoutePredicateFactory extends AbstractRoutePredicateFactory<VipRoutePredicateFactory.Config> {

    public VipRoutePredicateFactory() {
        super(Config.class);
    }

    /**
     * 根据路由配置（Config）创建查询参数断言。apply（应用配置）会生成一个 Predicate（判断条件）；
     * GatewayPredicate（网关断言）会在请求到达时执行这个判断。从请求中读取 {@code config.param}
     * 对应的第一个查询参数值，并与 {@code config.value} 做区分大小写的完全比较。
     *
     * @param config（配置）当前路由的查询参数名和期望值，均不能为空
     * @return 查询参数存在且首个值与期望值相等时返回 {@code true}（是）的判断条件；
     *         参数不存在或值不相等时返回 {@code false}（否）
     */
    @Override
    public Predicate<ServerWebExchange> apply(Config config) {
        // ServerWebExchange（服务器 Web 请求交互信息）携带当前请求；这里将路由配置转换为网关判断条件。
        return new GatewayPredicate() {
            @Override
            public boolean test(ServerWebExchange serverWebExchange) {
                // test（测试/判断）：从交互信息中取得当前 HTTP（超文本传输协议）请求。
                ServerHttpRequest request = serverWebExchange.getRequest();
                // 按配置的参数名读取查询参数；同名参数有多个时只取第一个。
                String first = request.getQueryParams().getFirst(config.getParam());
                // 只有参数存在且其首个值与配置值完全相等时，路由断言才匹配。
                if (first != null && first.equals(config.getValue())) {
                    // 返回 true 表示当前请求满足 Vip 断言。
                    return true;
                }
                // 参数不存在或参数值不相等，当前请求不满足 Vip 断言。
                return false;
            }
        };
    }

    /**
     * 定义简写路由配置中各位置参数对应的配置字段。
     *
     * @return 依次为查询参数名和期望值
     */
    @Override
    public List<String> shortcutFieldOrder() {
        return Arrays.asList("param", "value");
    }

    /**
     * {@code Vip} 断言的配置项。
     *
     * <p>{@code param} 是要检查的查询参数名，{@code value} 是其首个值必须满足的
     * 内容；两项均不能为空。</p>
     */
    @Validated
    public static class Config {

        @NotEmpty
        private String param;

        @NotEmpty
        private String value;

        public @NotEmpty String getParam() {
            return param;
        }

        public void setParam(@NotEmpty String param) {
            this.param = param;
        }

        public @NotEmpty String getValue() {
            return value;
        }

        public void setValue(@NotEmpty String value) {
            this.value = value;
        }
    }
}
