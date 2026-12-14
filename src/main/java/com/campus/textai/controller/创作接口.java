package com.campus.textai.controller;

import com.campus.textai.common.统一响应;
import com.campus.textai.service.内容创作服务;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 公告生成：整篇生成 + 单段改写
 */
@RestController
@RequestMapping("/api/创作")
public class 创作接口 {

    private final 内容创作服务 noticeService;

    public 创作接口(内容创作服务 noticeService) {
        this.noticeService = noticeService;
    }

    /**
     * 按提示词生成整篇公告
     */
    @PostMapping("/生成")
    public 统一响应<Map<String, Object>> 生成初稿(@RequestBody Map<String, Object> body) throws Exception {
        String prompt = str(body.get("prompt"));
        if (prompt == null || prompt.isBlank()) {
            return 统一响应.fail(400, "请先写一句生成要求");
        }
        if (prompt.trim().length() < 4) {
            return 统一响应.fail(400, "生成要求太短，请说明要写什么公告");
        }
        return 统一响应.ok(noticeService.generate(
                prompt, str(body.get("type")), str(body.get("tone")), toInt(body.get("words"), 100)));
    }

    /**
     * 只改写公告中的某一段
     */
    @PostMapping("/改写")
    public 统一响应<Map<String, Object>> 改写(@RequestBody Map<String, Object> body) throws Exception {
        String text = str(body.get("text"));
        String instruction = str(body.get("instruction"));
        if (text == null || text.isBlank()) {
            return 统一响应.fail(400, "没有可改写的内容");
        }
        if (instruction == null || instruction.isBlank()) {
            return 统一响应.fail(400, "请写明这一段的修改要求");
        }
        return 统一响应.ok(noticeService.rewrite(
                text, instruction, str(body.get("type")), str(body.get("title")), str(body.get("context"))));
    }

    /**
     * 把某一段扩写得更充实；原文为空时按用户要求新写一段
     */
    @PostMapping("/扩写")
    public 统一响应<Map<String, Object>> 扩写(@RequestBody Map<String, Object> body) throws Exception {
        String text = str(body.get("text"));
        String instruction = str(body.get("instruction"));
        boolean noText = text == null || text.isBlank();
        boolean noIns = instruction == null || instruction.isBlank();
        if (noText && noIns) {
            return 统一响应.fail(400, "请提供要扩写的内容，或者写明这一段要写什么");
        }
        return 统一响应.ok(noticeService.expand(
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