package com.zhuanli.notesagent.agent;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 工具注册表：启动时把所有 AgentTool Bean 收进来，运行时按名字分发。
 */
@Component
public class ToolRegistry {

    private final Map<String, AgentTool> tools;

    public ToolRegistry(List<AgentTool> beans) {
        this.tools = beans.stream().collect(Collectors.toMap(AgentTool::name, t -> t, (a, b) -> a, LinkedHashMap::new));
    }

    /** 组装成 OpenAI 兼容的 tools 数组 */
    public List<Map<String, Object>> toolDefinitions() {
        return tools.values().stream().map(t -> {
            Map<String, Object> fn = new LinkedHashMap<>();
            fn.put("name", t.name());
            fn.put("description", t.description());
            fn.put("parameters", t.parameters());
            Map<String, Object> wrapper = new LinkedHashMap<>();
            wrapper.put("type", "function");
            wrapper.put("function", fn);
            return wrapper;
        }).collect(Collectors.toList());
    }

    public String execute(Long userId, String name, Map<String, Object> args) {
        AgentTool tool = tools.get(name);
        if (tool == null) {
            return "工具不存在：" + name;
        }
        try {
            return tool.execute(userId, args);
        } catch (Exception e) {
            return "工具执行失败：" + e.getMessage();
        }
    }
}
