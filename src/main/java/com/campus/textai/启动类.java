package com.campus.textai;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * 知析 CampusText AI 启动类
 * 校园多源文本智能分析与问答平台
 */
@SpringBootApplication
@EnableAsync
public class 启动类 {

    public static void main(String[] args) {
        SpringApplication.run(启动类.class, args);
    }
}
