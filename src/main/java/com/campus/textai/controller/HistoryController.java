package com.campus.textai.controller;

import com.campus.textai.common.ApiResponse;
import com.campus.textai.service.HistoryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 分析历史接口：查看各功能调用记录与落库统计
 */
@RestController
@RequestMapping("/api/history")
public class HistoryController {

    private final HistoryService historyService;

    public HistoryController(HistoryService historyService) {
        this.historyService = historyService;
    }

    /** 聚合概览：各表条数 + 最近记录 */
    @GetMapping("/overview")
    public ApiResponse<Map<String, Object>> overview() {
        return ApiResponse.ok(historyService.overview());
    }

    /** 各记录表条数 */
    @GetMapping("/stats")
    public ApiResponse<Map<String, Object>> stats() {
        return ApiResponse.ok(historyService.stats());
    }

    /** 按类型查最近记录：type 取 keyword/ner/classify/sentiment/retrieval/summary/qa/report */
    @GetMapping("/recent")
    public ApiResponse<List<Map<String, Object>>> recent(
            @RequestParam String type,
            @RequestParam(defaultValue = "10") int limit) {
        return ApiResponse.ok(historyService.recent(type, Math.min(Math.max(limit, 1), 50)));
    }
}
