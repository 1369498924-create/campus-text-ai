package com.campus.textai.controller;

import com.campus.textai.common.统一响应;
import com.campus.textai.dto.文本请求体;
import com.campus.textai.service.聚类服务;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 文本聚类接口：KMeans
 */
@RestController
@RequestMapping("/api/聚类")
public class 聚类接口 {

    private final 聚类服务 clusterService;

    public 聚类接口(聚类服务 clusterService) {
        this.clusterService = clusterService;
    }

    /** 对全库语料做聚类，topN 表示每簇展示的关键词数量，簇数由参数 k 决定 */
    @PostMapping("/运行")
    public 统一响应<Map<String, Object>> 运行聚类(@RequestBody(required = false) Map<String, Object> body) {
        int k = 6;
        int topWords = 8;
        if (body != null) {
            k = parseInt(body.get("k"), 6);
            topWords = parseInt(body.get("topN"), 8);
        }
        // 约束在合理区间，避免 k 过大把每条文档单独成簇、或非法值导致异常
        k = Math.max(1, Math.min(k, 20));
        topWords = Math.max(3, Math.min(topWords, 15));
        return 统一响应.ok(clusterService.run(k, topWords));
    }

    private static int parseInt(Object v, int def) {
        if (v == null) {
            return def;
        }
        try {
            return Integer.parseInt(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
