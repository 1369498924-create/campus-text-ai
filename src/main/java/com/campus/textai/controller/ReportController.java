package com.campus.textai.controller;

import com.campus.textai.common.ApiResponse;
import com.campus.textai.dto.TextRequest;
import com.campus.textai.service.ReportService;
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
@RequestMapping("/api/report")
public class ReportController {

    private final ReportService reportService;

    public ReportController(ReportService reportService) {
        this.reportService = reportService;
    }

    /** 生成分析报告：先统计再交模型撰写，耗时约 40-90 秒 */
    @PostMapping("/generate")
    public ApiResponse<Map<String, Object>> generate(@RequestBody(required = false) TextRequest req) throws Exception {
        String topic = req == null ? null : req.getText();
        return ApiResponse.ok(reportService.generate(topic));
    }

    /** 统计预览，不调用模型 */
    @GetMapping("/preview")
    public ApiResponse<Map<String, Object>> preview() {
        return ApiResponse.ok(reportService.preview());
    }
}
