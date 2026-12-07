package com.xyjs.feign.config;

import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRule;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRuleManager;
import com.alibaba.csp.sentinel.slots.block.degrade.circuitbreaker.CircuitBreakerStrategy;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

/**
 * Sentinel Feign 默认熔断规则。
 * <p>
 * Spring Cloud Alibaba Sentinel 使用以下格式命名 Feign 资源：
 * HTTP方法:协议://服务名/接口模板。
 * <p>
 * 当统计窗口内请求数达到最小值，且异常比例超过 50% 时，熔断器会打开
 * 10 秒。熔断期间调用由 Feign 的 fallback 返回统一降级结果。
 */
@Slf4j
@Configuration(proxyBeanMethods = false)
public class SentinelFeignRuleConfiguration {

    private static final double ERROR_RATIO_THRESHOLD = 0.5D;
    private static final int MIN_REQUEST_AMOUNT = 5;
    private static final int STAT_INTERVAL_MS = 10_000;
    private static final int CIRCUIT_OPEN_SECONDS = 10;

    /**
     * 这些资源名与 Feign 接口声明保持一致，修改接口路径时需要同步修改。
     */
    private static final String[] FEIGN_RESOURCES = {
            "GET:http://user-service/user/internal/{id}",
            "GET:http://user-service/user/internal/profile/{id}",
            "GET:http://user-service/user/info/{id}",
            "POST:http://user-service/user/info/internal/saveOrUpdate",
            "GET:http://market/follow/internal/following/{id}"
    };

    @PostConstruct
    public void loadDefaultRules() {
        List<DegradeRule> rules = new ArrayList<>(FEIGN_RESOURCES.length);
        for (String resource : FEIGN_RESOURCES) {
            rules.add(new DegradeRule(resource)
                    .setGrade(CircuitBreakerStrategy.ERROR_RATIO.getType())
                    .setCount(ERROR_RATIO_THRESHOLD)
                    .setMinRequestAmount(MIN_REQUEST_AMOUNT)
                    .setStatIntervalMs(STAT_INTERVAL_MS)
                    .setTimeWindow(CIRCUIT_OPEN_SECONDS));
        }
        DegradeRuleManager.loadRules(rules);
        log.info("已加载 {} 条 Sentinel Feign 熔断规则", rules.size());
    }
}
