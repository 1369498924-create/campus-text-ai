package com.campus.textai.controller;

import com.campus.textai.common.ApiResponse;
import com.campus.textai.dto.TextRequest;
import com.campus.textai.service.KeywordService;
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
@RequestMapping("/api/keyword")
public class KeywordController {

    private final KeywordService keywordService;

    public KeywordController(KeywordService keywordService) {
        this.keywordService = keywordService;
    }

    /** 提取关键词 */
    @PostMapping("/extract")
    public ApiResponse<Map<String, Object>> extract(@RequestBody TextRequest req) {
        String text = req.getText();
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("文本不能为空");
        }
        int topN = req.getTopN() == null || req.getTopN() <= 0 ? 10 : Math.min(req.getTopN(), 50);
        return ApiResponse.ok(keywordService.extract(text, topN));
    }

    /** 算法缓存状态（全库 IDF 是否已构建） */
    @GetMapping("/stat")
    public ApiResponse<Map<String, Object>> stat() {
        Map<String, Object> data = new LinkedHashMap<>(keywordService.stat());
        return ApiResponse.ok(data);
    }
}
