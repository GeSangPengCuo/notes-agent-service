package com.zhuanli.notesagent.agent;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Agent 主流程：先把用户问题交给模型判断是否需要调工具，
 * 需要则执行工具并把结果回传，最后用 SSE 流式输出答复。
 */
@Service
public class AgentService {

    private static final String SYSTEM_PROMPT = """
            你是拾页笔记助手。你可以调用工具查询或创建当前用户的笔记。
            规则：
            1. 用户问“我之前记过什么/找一下关于 X 的内容”时，先调用 search_notes，再基于结果回答，不要凭空编造笔记内容。
            2. 用户明确要求记录时才调用 create_note，不要自行推测要记什么。
            3. 工具返回没有结果时，如实说明没有找到，不要补充虚构信息。
            4. 回答用中文，简洁。""";

    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final ExecutorService pool = Executors.newFixedThreadPool(4);
    private final ToolRegistry toolRegistry;

    private final String baseUrl;
    private final String apiKey;
    private final String model;

    public AgentService(ToolRegistry toolRegistry,
                        @Value("${app.deepseek.base-url}") String baseUrl,
                        @Value("${app.deepseek.api-key}") String apiKey,
                        @Value("${app.deepseek.model}") String model) {
        this.toolRegistry = toolRegistry;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.apiKey = apiKey;
        this.model = model;
    }

    public void streamChat(Long userId, String userMessage, SseEmitter emitter) {
        pool.submit(() -> {
            try {
                run(userId, userMessage, emitter);
                emitter.complete();
            } catch (Exception e) {
                try {
                    emitter.send(SseEmitter.event().name("error").data("调用失败：" + e.getMessage()));
                } catch (Exception ignored) {
                    // 客户端可能已断开
                }
                emitter.completeWithError(e);
            }
        });
    }

    private void run(Long userId, String userMessage, SseEmitter emitter) throws Exception {
        if (apiKey == null || apiKey.isBlank()) {
            emitter.send(SseEmitter.event().name("error").data("未配置 DEEPSEEK_API_KEY 环境变量"));
            return;
        }

        List<Map<String, Object>> messages = new ArrayList<>();
        messages.add(message("system", SYSTEM_PROMPT));
        messages.add(message("user", userMessage));

        // 第一轮：非流式，只为拿到 tool_calls
        JsonNode first = call(messages, toolRegistry.toolDefinitions(), false);
        JsonNode choice = first.path("choices").path(0).path("message");
        JsonNode toolCalls = choice.path("tool_calls");

        if (toolCalls.isArray() && !toolCalls.isEmpty()) {
            Map<String, Object> assistant = new LinkedHashMap<>();
            assistant.put("role", "assistant");
            assistant.put("content", choice.path("content").isNull() ? null : choice.path("content").asText());
            assistant.put("tool_calls", mapper.convertValue(toolCalls, new TypeReference<List<Map<String, Object>>>() {
            }));
            messages.add(assistant);

            for (JsonNode call : toolCalls) {
                String id = call.path("id").asText();
                String name = call.path("function").path("name").asText();
                String rawArgs = call.path("function").path("arguments").asText("{}");
                Map<String, Object> args = rawArgs.isBlank()
                        ? Map.of()
                        : mapper.readValue(rawArgs, new TypeReference<Map<String, Object>>() {
                });
                emitter.send(SseEmitter.event().name("tool").data(name));
                String result = toolRegistry.execute(userId, name, args);
                Map<String, Object> toolMessage = new LinkedHashMap<>();
                toolMessage.put("role", "tool");
                toolMessage.put("tool_call_id", id);
                toolMessage.put("content", result);
                messages.add(toolMessage);
            }
        }

        // 第二轮：流式输出最终答复，不再提供工具，避免模型反复调用
        stream(messages, emitter);
    }

    private JsonNode call(List<Map<String, Object>> messages, List<Map<String, Object>> tools, boolean stream)
            throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("messages", messages);
        body.put("stream", stream);
        if (tools != null && !tools.isEmpty()) {
            body.put("tools", tools);
            body.put("tool_choice", "auto");
        }
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/chat/completions"))
                .timeout(Duration.ofSeconds(60))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body), StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) {
            throw new IllegalStateException("模型接口返回 " + response.statusCode() + "：" + response.body());
        }
        return mapper.readTree(response.body());
    }

    private void stream(List<Map<String, Object>> messages, SseEmitter emitter) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("messages", messages);
        body.put("stream", true);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl + "/chat/completions"))
                .timeout(Duration.ofSeconds(120))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body), StandardCharsets.UTF_8))
                .build();

        HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
        if (response.statusCode() != 200) {
            throw new IllegalStateException("模型接口返回 " + response.statusCode());
        }

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (!line.startsWith("data:")) {
                    continue;
                }
                String payload = line.substring(5).trim();
                if (payload.isEmpty() || "[DONE]".equals(payload)) {
                    continue;
                }
                JsonNode node = mapper.readTree(payload);
                String delta = node.path("choices").path(0).path("delta").path("content").asText("");
                if (!delta.isEmpty()) {
                    emitter.send(SseEmitter.event().name("delta").data(delta));
                }
            }
        }
        emitter.send(SseEmitter.event().name("done").data("ok"));
    }

    private Map<String, Object> message(String role, String content) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("role", role);
        map.put("content", content);
        return map;
    }
}
