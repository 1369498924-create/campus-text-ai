package com.campus.textai.controller;

import com.campus.textai.common.统一响应;
import com.campus.textai.dto.文本请求体;
import com.campus.textai.service.关键词服务;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 关键词提取接口：TF-IDF 与 TextRank 双算法
 */
@RestController
@RequestMapping("/api/关键词")
public class 关键词接口 {

    private final 关键词服务 keywordService;

    public 关键词接口(关键词服务 keywordService) {
        this.keywordService = keywordService;
    }

    /** 提取关键词 */
    @PostMapping("/提取")
    public 统一响应<Map<String, Object>> 提取关键词(@RequestBody 文本请求体 req) {
        String text = req.getText();
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("文本不能为空");
        }
        int topN = req.getTopN() == null || req.getTopN() <= 0 ? 10 : Math.min(req.getTopN(), 50);
        return 统一响应.ok(keywordService.extract(text, topN));
    }

    /** 算法缓存状态（全库 IDF 是否已构建） */
    @GetMapping("/统计")
    public 统一响应<Map<String, Object>> 关键词统计() {
        Map<String, Object> data = new LinkedHashMap<>(keywordService.stat());
        return 统一响应.ok(data);
    }
}
