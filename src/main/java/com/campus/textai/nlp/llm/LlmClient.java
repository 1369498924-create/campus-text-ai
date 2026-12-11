package com.campus.textai.nlp.llm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 本地大模型客户端：请求本机 llama.cpp server 的 OpenAI 兼容接口
 * <p>
 * 全程走 127.0.0.1 回环，不访问任何公网 API，断网可正常演示。
 */
@Component
public class LlmClient {

    private static final Logger log = LoggerFactory.getLogger(LlmClient.class);

    private final ObjectMapper mapper = new ObjectMapper();

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .build();

    @Value("${app.llm.base-url:http://127.0.0.1:11434}")
    private String baseUrl;

    @Value("${app.llm.model:qwen2.5-7b-instruct}")
    private String model;

    @Value("${app.llm.max-tokens:256}")
    private int defaultMaxTokens;

    @Value("${app.llm.temperature:0.3}")
    private double defaultTemperature;

    /** 服务是否可用（用于前端提示"本地模型未启动"） */
    public boolean available() {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/health"))
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            return resp.statusCode() == 200;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 调用前确认服务在线：不在线时抛出带明确指引的异常，
     * 避免前端只看到一句"服务异常: null"
     */
    public void ensureAvailable() {
        if (!available()) {
            throw new IllegalStateException(
                    "本地大模型服务未启动（" + baseUrl + "），请先双击「启动系统.bat」，"
                            + "或手动运行 D:\\本地大模型\\llama.cpp\\llama-server.exe 后重试");
        }
    }

    /** 流式生成时逐块回调，便于前端实时显示 */
    @FunctionalInterface
    public interface ChunkHandler {
        void onChunk(String text);
    }

    /**
     * 多轮流式对话：按收到一个 token 就回调一次
     */
    public String chatStream(List<Map<String, String>> messages, int maxTokens,
                             double temperature, ChunkHandler handler) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("messages", messages);
        body.put("max_tokens", maxTokens);
        body.put("temperature", temperature);
        body.put("stream", true);

        try {
            String json = mapper.writeValueAsString(body);
            HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/v1/chat/completions"))
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(300))
                    .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                    .build();

            HttpResponse<java.io.InputStream> resp = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
            if (resp.statusCode() != 200) {
                throw new IOException("本地大模型返回状态码 " + resp.statusCode());
            }

            StringBuilder full = new StringBuilder();
            try (java.io.BufferedReader reader = new java.io.BufferedReader(
                    new java.io.InputStreamReader(resp.body(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (!line.startsWith("data:")) {
                        continue;
                    }
                    String payload = line.substring(5).trim();
                    if ("[DONE]".equals(payload) || payload.isEmpty()) {
                        continue;
                    }
                    try {
                        JsonNode node = mapper.readTree(payload);
                        String delta = node.path("choices").path(0).path("delta").path("content").asText("");
                        if (!delta.isEmpty()) {
                            full.append(delta);
                            handler.onChunk(delta);
                        }
                    } catch (Exception ignore) {
                        // 单行解析失败不影响整体流
                    }
                }
            }
            return full.toString();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("生成被中断", e);
        }
    }

    /**
     * 单轮问答：system + user 两条消息，返回完整答案
     */
    public String chat(String system, String user, int maxTokens, double temperature)
            throws IOException, InterruptedException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        List<Map<String, String>> messages = new ArrayList<>();
        if (system != null && !system.isBlank()) {
            messages.add(Map.of("role", "system", "content", system));
        }
        messages.add(Map.of("role", "user", "content", user));
        body.put("messages", messages);
        body.put("max_tokens", maxTokens);
        body.put("temperature", temperature);
        body.put("stream", false);

        String json = mapper.writeValueAsString(body);
        HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/v1/chat/completions"))
                .header("Content-Type", "application/json")
                .timeout(Duration.ofSeconds(300))
                .POST(HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() != 200) {
            throw new IOException("本地大模型返回状态码 " + resp.statusCode());
        }
        JsonNode node = mapper.readTree(resp.body());
        String content = node.path("choices").path(0).path("message").path("content").asText("");
        log.debug("本地大模型生成 {} 字", content.length());
        return content;
    }

    public String chat(String system, String user) throws IOException, InterruptedException {
        return chat(system, user, defaultMaxTokens, defaultTemperature);
    }

    public Map<String, Object> info() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("baseUrl", baseUrl);
        m.put("model", model);
        m.put("available", available());
        m.put("maxTokens", defaultMaxTokens);
        return m;
    }
}
