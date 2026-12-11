package com.campus.textai.controller;

import com.campus.textai.common.ApiResponse;
import com.campus.textai.dto.TextRequest;
import com.campus.textai.service.SummaryService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 文本摘要接口：抽取式（TextRank）与生成式（本地大模型）
 */
@RestController
@RequestMapping("/api/summary")
public class SummaryController {

    private final SummaryService summaryService;

    public SummaryController(SummaryService summaryService) {
        this.summaryService = summaryService;
    }

    /** TextRank 抽取式摘要，秒级返回 */
    @PostMapping("/extract")
    public ApiResponse<Map<String, Object>> extract(@RequestBody TextRequest req) {
        String text = req.getText();
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("文本不能为空");
        }
        int topN = req.getTopN() == null || req.getTopN() <= 0 ? 3 : Math.min(req.getTopN(), 10);
        return ApiResponse.ok(summaryService.extract(text, topN));
    }

    /** 生成式摘要，调用本地大模型，耗时较长（约 30-60 秒） */
    @PostMapping("/generate")
    public ApiResponse<Map<String, Object>> generate(@RequestBody TextRequest req) throws Exception {
        String text = req.getText();
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("文本不能为空");
        }
        int maxWords = req.getTopN() == null || req.getTopN() <= 0 ? 200 : Math.min(req.getTopN(), 500);
        return ApiResponse.ok(summaryService.generate(text, maxWords));
    }
}
