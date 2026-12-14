package com.campus.textai.controller;

import com.campus.textai.common.统一响应;
import com.campus.textai.dto.文本请求体;
import com.campus.textai.service.分类服务;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 文本分类接口：朴素贝叶斯
 */
@RestController
@RequestMapping("/api/分类")
public class 分类接口 {

    private final 分类服务 classifyService;

    public 分类接口(分类服务 classifyService) {
        this.classifyService = classifyService;
    }

    /** 预测文本所属类别 */
    @PostMapping("/预测")
    public 统一响应<Map<String, Object>> 预测(@RequestBody 文本请求体 req) {
        String text = req.getText();
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("文本不能为空");
        }
        int topN = req.getTopN() == null || req.getTopN() <= 0 ? 3 : Math.min(req.getTopN(), 10);
        return 统一响应.ok(classifyService.predict(text, topN));
    }

    /** 重新训练模型（语料更新后调用） */
    @PostMapping("/训练")
    public 统一响应<Map<String, Object>> 训练() {
        return 统一响应.ok(classifyService.train());
    }

    /** 查看当前模型概况 */
    @GetMapping("/模型")
    public 统一响应<Map<String, Object>> 查看模型() {
        return 统一响应.ok(classifyService.modelInfo());
    }

    /** 留出法评估：准确率、精确率、召回率、F1 与混淆矩阵 */
    @PostMapping("/评估")
    public 统一响应<Map<String, Object>> 评估(
            @RequestBody(required = false) Map<String, Object> body) {
        double ratio = 0.2;
        if (body != null && body.get("testRatio") != null) {
            try {
                ratio = Double.parseDouble(String.valueOf(body.get("testRatio")).trim());
            } catch (NumberFormatException ignore) {
                ratio = 0.2;
            }
        }
        return 统一响应.ok(classifyService.evaluate(ratio));
    }
}
