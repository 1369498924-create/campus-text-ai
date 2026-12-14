package com.campus.textai.controller;

import com.campus.textai.common.统一响应;
import com.campus.textai.dto.文本请求体;
import com.campus.textai.service.摘要服务;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 文本摘要接口：抽取式（TextRank）与生成式（本地大模型）
 */
@RestController
@RequestMapping("/api/摘要")
public class 摘要接口 {

    private final 摘要服务 summaryService;

    public 摘要接口(摘要服务 summaryService) {
        this.summaryService = summaryService;
    }

    /** TextRank 抽取式摘要，秒级返回 */
    @PostMapping("/提取")
    public 统一响应<Map<String, Object>> 提取摘要(@RequestBody 文本请求体 req) {
        String text = req.getText();
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("文本不能为空");
        }
        int topN = req.getTopN() == null || req.getTopN() <= 0 ? 3 : Math.min(req.getTopN(), 10);
        return 统一响应.ok(summaryService.extract(text, topN));
    }

    /** 生成式摘要，调用本地大模型，耗时较长（约 30-60 秒） */
    @PostMapping("/生成")
    public 统一响应<Map<String, Object>> 生成摘要(@RequestBody 文本请求体 req) throws Exception {
        String text = req.getText();
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("文本不能为空");
        }
        int maxWords = req.getTopN() == null || req.getTopN() <= 0 ? 200 : Math.min(req.getTopN(), 500);
        return 统一响应.ok(summaryService.generate(text, maxWords));
    }
}
