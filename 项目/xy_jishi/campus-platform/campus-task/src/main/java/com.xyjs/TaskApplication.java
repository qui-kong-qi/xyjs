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
@EnableFeignClients(basePackages = "com.xyjs.feign")
@EnableAspectJAutoProxy(exposeProxy = true)
@EnableScheduling
@MapperScan("com.xyjs.mapper")
@EnableTransactionManagement// 事务管理
@SpringBootApplication
public class TaskApplication {

    public static void main(String[] args) {
        SpringApplication.run(TaskApplication.class, args);
    }

}
