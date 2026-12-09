package com.zhuanli.notesagent.agent.tools;

import com.zhuanli.notesagent.agent.AgentTool;
import com.zhuanli.notesagent.note.Note;
import com.zhuanli.notesagent.note.NoteRepository;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class SearchNotesTool implements AgentTool {

    private final NoteRepository repo;

    public SearchNotesTool(NoteRepository repo) {
        this.repo = repo;
    }

    @Override
    public String name() {
        return "search_notes";
    }

    @Override
    public String description() {
        return "在当前用户的笔记里按关键词搜索标题或正文，返回最多 5 条匹配笔记。用户问“我以前记过什么/找一下关于 X 的笔记”时使用。";
    }

    @Override
    public Map<String, Object> parameters() {
        Map<String, Object> keyword = new LinkedHashMap<>();
        keyword.put("type", "string");
        keyword.put("description", "搜索关键词，例如“读书”“会议”");
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("keyword", keyword);
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", props);
        schema.put("required", List.of("keyword"));
        return schema;
    }

    @Override
    public String execute(Long userId, Map<String, Object> args) {
        String keyword = String.valueOf(args.getOrDefault("keyword", "")).trim();
        if (keyword.isEmpty()) {
            return "关键词为空，未执行搜索";
        }
        List<Note> notes = repo.search(userId, keyword);
        if (notes.isEmpty()) {
            return "没有找到包含“" + keyword + "”的笔记";
        }
        StringBuilder sb = new StringBuilder("找到 ").append(notes.size()).append(" 条：");
        notes.stream().limit(5).forEach(n -> sb.append("\n- [").append(n.getId()).append("] ")
                .append(n.getTitle()).append("：")
                .append(n.getContent().length() > 80 ? n.getContent().substring(0, 80) + "…" : n.getContent()));
        return sb.toString();
    }
}
