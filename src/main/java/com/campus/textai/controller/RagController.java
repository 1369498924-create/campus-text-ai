package com.campus.textai.controller;

import com.campus.textai.common.ApiResponse;
import com.campus.textai.dto.TextRequest;
import com.campus.textai.service.RagService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * RAG 智能问答接口
 */
@RestController
@RequestMapping("/api/rag")
public class RagController {

    private final RagService ragService;

    public RagController(RagService ragService) {
        this.ragService = ragService;
    }

    /** 基于校内语料的检索增强问答 */
    @PostMapping("/ask")
    public ApiResponse<Map<String, Object>> ask(@RequestBody TextRequest req) throws Exception {
        String question = req.getText();
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("问题不能为空");
        }
        int topK = req.getTopN() == null || req.getTopN() <= 0 ? 5 : Math.min(req.getTopN(), 20);
        return ApiResponse.ok(ragService.ask(question, topK));
    }

    /** 大模型服务状态 */
    @GetMapping("/status")
    public ApiResponse<Map<String, Object>> status() {
        return ApiResponse.ok(ragService.status());
    }
}
