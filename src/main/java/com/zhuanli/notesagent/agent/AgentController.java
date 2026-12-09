package com.zhuanli.notesagent.agent;

import com.zhuanli.notesagent.auth.AuthFilter;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/agent")
public class AgentController {

    private final AgentService agentService;

    public AgentController(AgentService agentService) {
        this.agentService = agentService;
    }

    public record ChatRequest(
            @NotBlank(message = "不能为空") @Size(max = 2000, message = "不能超过 2000 字") String message) {
    }

    @PostMapping(value = "/chat", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter chat(@RequestAttribute(AuthFilter.USER_ID_ATTR) Long userId,
                           @Valid @RequestBody ChatRequest req) {
        SseEmitter emitter = new SseEmitter(180_000L);
        emitter.onTimeout(emitter::complete);
        agentService.streamChat(userId, req.message(), emitter);
        return emitter;
    }
}
