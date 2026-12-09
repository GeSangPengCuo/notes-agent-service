package com.zhuanli.notesagent.agent;

import java.util.Map;

/**
 * 一个可被模型调用的工具。新增工具只需实现本接口并注册为 Spring Bean。
 */
public interface AgentTool {

    String name();

    String description();

    /** JSON Schema 形式的参数定义，直接塞进 function.parameters */
    Map<String, Object> parameters();

    /** 执行工具，返回值会作为 role=tool 的消息回传给模型 */
    String execute(Long userId, Map<String, Object> args);
}
