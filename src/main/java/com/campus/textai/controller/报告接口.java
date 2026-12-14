package com.campus.textai.controller;

import com.campus.textai.common.统一响应;
import com.campus.textai.dto.文本请求体;
import com.campus.textai.service.报告服务;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 智能体分析报告生成接口
 */
@RestController
@RequestMapping("/api/报告")
public class 报告接口 {

    private final 报告服务 reportService;

    public 报告接口(报告服务 reportService) {
        this.reportService = reportService;
    }

    /** 生成分析报告：先统计再交模型撰写，耗时约 40-90 秒 */
    @PostMapping("/生成")
    public 统一响应<Map<String, Object>> 生成报告(@RequestBody(required = false) 文本请求体 req) throws Exception {
        String topic = req == null ? null : req.getText();
        return 统一响应.ok(reportService.generate(topic));
    }

    /** 统计预览，不调用模型 */
    @GetMapping("/预览")
    public 统一响应<Map<String, Object>> 预览() {
        return 统一响应.ok(reportService.preview());
    }
}
