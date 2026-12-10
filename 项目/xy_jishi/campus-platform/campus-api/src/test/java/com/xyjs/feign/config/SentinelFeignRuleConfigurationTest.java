package com.xyjs.feign.config;

import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRule;
import com.alibaba.csp.sentinel.slots.block.degrade.DegradeRuleManager;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class SentinelFeignRuleConfigurationTest {

    @Test
    void shouldLoadRulesForEveryFeignResource() {
        try {
            new SentinelFeignRuleConfiguration().loadDefaultRules();

            Set<String> resources = DegradeRuleManager.getRules().stream()
                    .map(DegradeRule::getResource)
                    .collect(Collectors.toSet());

            assertThat(resources).containsExactlyInAnyOrder(
                    "GET:http://user-service/user/internal/{id}",
                    "GET:http://user-service/user/internal/profile/{id}",
                    "GET:http://user-service/user/info/{id}",
                    "POST:http://user-service/user/info/internal/saveOrUpdate",
                    "GET:http://market/follow/internal/following/{id}"
            );
        } finally {
            // Sentinel 规则管理器是 JVM 级全局状态，测试结束后必须清理。
            DegradeRuleManager.loadRules(Collections.emptyList());
        }
    }
}
