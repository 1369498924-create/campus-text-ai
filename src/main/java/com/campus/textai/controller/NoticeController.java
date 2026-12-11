package com.campus.textai.controller;

import com.campus.textai.common.ApiResponse;
import com.campus.textai.service.NoticeService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 公告生成：整篇生成 + 单段改写
 */
@RestController
@RequestMapping("/api/notice")
public class NoticeController {

    private final NoticeService noticeService;

    public NoticeController(NoticeService noticeService) {
        this.noticeService = noticeService;
    }

    /**
     * 按提示词生成整篇公告
     */
    @PostMapping("/generate")
    public ApiResponse<Map<String, Object>> generate(@RequestBody Map<String, Object> body) throws Exception {
        String prompt = str(body.get("prompt"));
        if (prompt == null || prompt.isBlank()) {
            return ApiResponse.fail(400, "请先写一句生成要求");
        }
        if (prompt.trim().length() < 4) {
            return ApiResponse.fail(400, "生成要求太短，请说明要写什么公告");
        }
        return ApiResponse.ok(noticeService.generate(
                prompt, str(body.get("type")), str(body.get("tone")), toInt(body.get("words"), 100)));
    }

    /**
     * 只改写公告中的某一段
     */
    @PostMapping("/rewrite")
    public ApiResponse<Map<String, Object>> rewrite(@RequestBody Map<String, Object> body) throws Exception {
        String text = str(body.get("text"));
        String instruction = str(body.get("instruction"));
        if (text == null || text.isBlank()) {
            return ApiResponse.fail(400, "没有可改写的内容");
        }
        if (instruction == null || instruction.isBlank()) {
            return ApiResponse.fail(400, "请写明这一段的修改要求");
        }
        return ApiResponse.ok(noticeService.rewrite(
                text, instruction, str(body.get("type")), str(body.get("title")), str(body.get("context"))));
    }

    /**
     * 把某一段扩写得更充实；原文为空时按用户要求新写一段
     */
    @PostMapping("/expand")
    public ApiResponse<Map<String, Object>> expand(@RequestBody Map<String, Object> body) throws Exception {
        String text = str(body.get("text"));
        String instruction = str(body.get("instruction"));
        boolean noText = text == null || text.isBlank();
        boolean noIns = instruction == null || instruction.isBlank();
        if (noText && noIns) {
            return ApiResponse.fail(400, "请提供要扩写的内容，或者写明这一段要写什么");
        }
        return ApiResponse.ok(noticeService.expand(
                text, instruction, str(body.get("type")), str(body.get("title")), str(body.get("context"))));
    }

    private String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }

    private int toInt(Object v, int def) {
        if (v == null) {
            return def;
        }
        try {
            if (v instanceof Number n) {
                return n.intValue();
            }
            return Integer.parseInt(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }
}