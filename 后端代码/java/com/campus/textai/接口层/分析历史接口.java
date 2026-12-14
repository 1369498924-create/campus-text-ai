package com.campus.textai.接口层;

import com.campus.textai.公共.统一响应;
import com.campus.textai.业务层.分析历史服务;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 分析分析历史接口：查看各功能调用记录与落库统计
 */
@RestController
@RequestMapping("/api/历史")
public class 分析历史接口 {

    private final 分析历史服务 historyService;

    public 分析历史接口(分析历史服务 historyService) {
        this.historyService = historyService;
    }

    /** 聚合概览：各表条数 + 最近记录 */
    @GetMapping("/总览")
    public 统一响应<Map<String, Object>> 总览() {
        return 统一响应.ok(historyService.overview());
    }

    /** 各记录表条数 */
    @GetMapping("/统计")
    public 统一响应<Map<String, Object>> 统计() {
        return 统一响应.ok(historyService.stats());
    }

    /** 按类型查最近记录：type 取 keyword/ner/classify/sentiment/retrieval/summary/qa/report */
    @GetMapping("/最近")
    public 统一响应<List<Map<String, Object>>> 最近记录(
            @RequestParam String type,
            @RequestParam(defaultValue = "10") int limit) {
        return 统一响应.ok(historyService.recent(type, Math.min(Math.max(limit, 1), 50)));
    }
}
