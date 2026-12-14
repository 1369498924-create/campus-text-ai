package com.campus.textai.接口层;

import com.campus.textai.公共.统一响应;
import com.campus.textai.数据传输.文本请求体;
import com.campus.textai.业务层.智能问答服务;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * RAG 智能智能问答接口
 */
@RestController
@RequestMapping("/api/问答")
public class 智能问答接口 {

    private final 智能问答服务 ragService;

    public 智能问答接口(智能问答服务 ragService) {
        this.ragService = ragService;
    }

    /** 基于校内语料的检索增强问答 */
    @PostMapping("/提问")
    public 统一响应<Map<String, Object>> 提问(@RequestBody 文本请求体 req) throws Exception {
        String question = req.getText();
        if (question == null || question.isBlank()) {
            throw new IllegalArgumentException("问题不能为空");
        }
        int topK = req.getTopN() == null || req.getTopN() <= 0 ? 5 : Math.min(req.getTopN(), 20);
        return 统一响应.ok(ragService.ask(question, topK));
    }

    /** 大模型服务状态 */
    @GetMapping("/状态")
    public 统一响应<Map<String, Object>> 状态() {
        return 统一响应.ok(ragService.status());
    }
}
