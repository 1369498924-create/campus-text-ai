package com.campus.textai.controller;

import com.campus.textai.common.统一响应;
import com.campus.textai.dto.文本请求体;
import com.campus.textai.service.情感分析服务;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 情感分析接口
 */
@RestController
@RequestMapping("/api/情感")
public class 情感接口 {

    private final 情感分析服务 sentimentService;

    public 情感接口(情感分析服务 sentimentService) {
        this.sentimentService = sentimentService;
    }

    /** 分析文本情感倾向与逐句情绪 */
    @PostMapping("/分析")
    public 统一响应<Map<String, Object>> 分析情感(@RequestBody 文本请求体 req) {
        String text = req.getText();
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("文本不能为空");
        }
        return 统一响应.ok(sentimentService.analyze(text));
    }
}
