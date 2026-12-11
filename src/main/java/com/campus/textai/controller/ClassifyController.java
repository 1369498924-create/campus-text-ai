package com.campus.textai.controller;

import com.campus.textai.common.ApiResponse;
import com.campus.textai.dto.TextRequest;
import com.campus.textai.service.ClassifyService;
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
@RequestMapping("/api/classify")
public class ClassifyController {

    private final ClassifyService classifyService;

    public ClassifyController(ClassifyService classifyService) {
        this.classifyService = classifyService;
    }

    /** 预测文本所属类别 */
    @PostMapping("/predict")
    public ApiResponse<Map<String, Object>> predict(@RequestBody TextRequest req) {
        String text = req.getText();
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("文本不能为空");
        }
        int topN = req.getTopN() == null || req.getTopN() <= 0 ? 3 : Math.min(req.getTopN(), 10);
        return ApiResponse.ok(classifyService.predict(text, topN));
    }

    /** 重新训练模型（语料更新后调用） */
    @PostMapping("/train")
    public ApiResponse<Map<String, Object>> train() {
        return ApiResponse.ok(classifyService.train());
    }

    /** 查看当前模型概况 */
    @GetMapping("/model")
    public ApiResponse<Map<String, Object>> model() {
        return ApiResponse.ok(classifyService.modelInfo());
    }

    /** 留出法评估：准确率、精确率、召回率、F1 与混淆矩阵 */
    @PostMapping("/evaluate")
    public ApiResponse<Map<String, Object>> evaluate(
            @RequestBody(required = false) Map<String, Object> body) {
        double ratio = 0.2;
        if (body != null && body.get("testRatio") != null) {
            try {
                ratio = Double.parseDouble(String.valueOf(body.get("testRatio")).trim());
            } catch (NumberFormatException ignore) {
                ratio = 0.2;
            }
        }
        return ApiResponse.ok(classifyService.evaluate(ratio));
    }
}
