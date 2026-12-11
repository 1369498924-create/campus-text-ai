package com.campus.textai.controller;

import com.campus.textai.common.ApiResponse;
import com.campus.textai.dto.TextRequest;
import com.campus.textai.service.SentimentService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 情感分析接口
 */
@RestController
@RequestMapping("/api/sentiment")
public class SentimentController {

    private final SentimentService sentimentService;

    public SentimentController(SentimentService sentimentService) {
        this.sentimentService = sentimentService;
    }

    /** 分析文本情感倾向与逐句情绪 */
    @PostMapping("/analyze")
    public ApiResponse<Map<String, Object>> analyze(@RequestBody TextRequest req) {
        String text = req.getText();
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("文本不能为空");
        }
        return ApiResponse.ok(sentimentService.analyze(text));
    }
}
