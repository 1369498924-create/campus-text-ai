package com.campus.textai.controller;

import com.campus.textai.common.ApiResponse;
import com.campus.textai.dto.TextRequest;
import com.campus.textai.service.NerService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 命名实体识别接口
 */
@RestController
@RequestMapping("/api/ner")
public class NerController {

    private final NerService nerService;

    public NerController(NerService nerService) {
        this.nerService = nerService;
    }

    /** 识别文本中的人名、地名、机构名、日期、金额等实体 */
    @PostMapping("/recognize")
    public ApiResponse<Map<String, Object>> recognize(@RequestBody TextRequest req) {
        String text = req.getText();
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("文本不能为空");
        }
        return ApiResponse.ok(nerService.recognize(text));
    }
}
