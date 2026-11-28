package com.xyjs;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.web.servlet.ServletComponentScan;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 校园集市应用启动类。
 */
@EnableAspectJAutoProxy(exposeProxy = true)
@EnableScheduling
@MapperScan("com.xyjs.mapper")
@SpringBootApplication
public class XyjsApplication {

    public static void main(String[] args) {
        SpringApplication.run(XyjsApplication.class, args);
    }

}
