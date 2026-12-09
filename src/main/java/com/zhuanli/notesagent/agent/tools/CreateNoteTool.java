package com.zhuanli.notesagent.agent.tools;

import com.zhuanli.notesagent.agent.AgentTool;
import com.zhuanli.notesagent.note.Note;
import com.zhuanli.notesagent.note.NoteRepository;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Component
public class CreateNoteTool implements AgentTool {

    private final NoteRepository repo;

    public CreateNoteTool(NoteRepository repo) {
        this.repo = repo;
    }

    @Override
    public String name() {
        return "create_note";
    }

    @Override
    public String description() {
        return "把一段内容保存为当前用户的新笔记。用户明确说“帮我记一下/存成笔记”时才调用，不要自行推测内容。";
    }

    @Override
    public Map<String, Object> parameters() {
        Map<String, Object> title = new LinkedHashMap<>();
        title.put("type", "string");
        title.put("description", "笔记标题，不超过 120 字");
        Map<String, Object> content = new LinkedHashMap<>();
        content.put("type", "string");
        content.put("description", "笔记正文");
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("title", title);
        props.put("content", content);
        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", props);
        schema.put("required", List.of("title", "content"));
        return schema;
    }

    @Override
    public String execute(Long userId, Map<String, Object> args) {
        String title = String.valueOf(args.getOrDefault("title", "")).trim();
        String content = String.valueOf(args.getOrDefault("content", "")).trim();
        if (title.isEmpty() || content.isEmpty()) {
            return "标题或正文为空，未创建笔记";
        }
        Note note = repo.save(new Note(userId, title, content));
        return "已创建笔记，id=" + note.getId() + "，标题：" + note.getTitle();
    }
}
