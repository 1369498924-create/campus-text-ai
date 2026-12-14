package com.campus.textai.接口层;

import com.campus.textai.公共.统一响应;
import com.campus.textai.数据传输.文本请求体;
import com.campus.textai.业务层.实体识别服务;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 命名实体识别接口
 */
@RestController
@RequestMapping("/api/实体")
public class 实体识别接口 {

    private final 实体识别服务 nerService;

    public 实体识别接口(实体识别服务 nerService) {
        this.nerService = nerService;
    }

    /** 识别文本中的人名、地名、机构名、日期、金额等实体 */
    @PostMapping("/识别")
    public 统一响应<Map<String, Object>> 识别实体(@RequestBody 文本请求体 req) {
        String text = req.getText();
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("文本不能为空");
        }
        return 统一响应.ok(nerService.recognize(text));
    }
}
