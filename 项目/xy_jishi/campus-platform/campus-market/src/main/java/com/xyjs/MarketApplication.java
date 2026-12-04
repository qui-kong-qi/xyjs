package com.xyjs;


import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 校园集市应用启动类。
 */
@EnableFeignClients(basePackages = "com.xyjs.feign")
@EnableAspectJAutoProxy(exposeProxy = true)
@EnableScheduling
@MapperScan("com.xyjs.mapper")
@SpringBootApplication
public class MarketApplication {

    public static void main(String[] args) {
        SpringApplication.run(MarketApplication.class, args);
    }

}
