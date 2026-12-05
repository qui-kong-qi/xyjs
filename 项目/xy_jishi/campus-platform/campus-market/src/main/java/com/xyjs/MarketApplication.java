package com.xyjs;


import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.annotation.EnableTransactionManagement;

/**
 * 校园集市应用启动类。
 */
@EnableFeignClients(basePackages = "com.xyjs.feign")// 启用Feign客户端
@EnableAspectJAutoProxy(exposeProxy = true)// 启用AspectJ自动代理
@EnableScheduling// 启用定时任务
@MapperScan("com.xyjs.mapper")// MyBatis Mapper扫描
@EnableTransactionManagement// 事务管理
@SpringBootApplication
public class MarketApplication {

    public static void main(String[] args) {
        SpringApplication.run(MarketApplication.class, args);
    }

}
