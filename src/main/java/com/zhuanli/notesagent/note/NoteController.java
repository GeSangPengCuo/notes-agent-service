package com.zhuanli.notesagent.note;

import com.zhuanli.notesagent.auth.AuthFilter;
import com.zhuanli.notesagent.common.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/notes")
public class NoteController {

    private final NoteRepository repo;

    public NoteController(NoteRepository repo) {
        this.repo = repo;
    }

    public record NoteRequest(
            @NotBlank(message = "不能为空") @Size(max = 120, message = "不能超过 120 字") String title,
            @NotBlank(message = "不能为空") @Size(max = 4000, message = "不能超过 4000 字") String content) {
    }

    @GetMapping
    public List<Note> list(@RequestAttribute(AuthFilter.USER_ID_ATTR) Long userId,
                           @RequestParam(required = false) String keyword) {
        return (keyword == null || keyword.isBlank())
                ? repo.findByUserIdOrderByIdDesc(userId)
                : repo.search(userId, keyword.trim());
    }

    @GetMapping("/{id}")
    public Note get(@RequestAttribute(AuthFilter.USER_ID_ATTR) Long userId, @PathVariable Long id) {
        // 别人的笔记一律 404，不暴露"记录存在但无权访问"
        return repo.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ApiException(404, "笔记不存在"));
    }

    @PostMapping
    public Note create(@RequestAttribute(AuthFilter.USER_ID_ATTR) Long userId,
                       @Valid @RequestBody NoteRequest req) {
        return repo.save(new Note(userId, req.title(), req.content()));
    }

    @PutMapping("/{id}")
    public Note update(@RequestAttribute(AuthFilter.USER_ID_ATTR) Long userId,
                       @PathVariable Long id,
                       @Valid @RequestBody NoteRequest req) {
        Note note = repo.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ApiException(404, "笔记不存在"));
        note.update(req.title(), req.content());
        return repo.save(note);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@RequestAttribute(AuthFilter.USER_ID_ATTR) Long userId,
                                      @PathVariable Long id) {
        Note note = repo.findByIdAndUserId(id, userId)
                .orElseThrow(() -> new ApiException(404, "笔记不存在"));
        repo.delete(note);
        return Map.of("code", 0, "deleted", id);
    }
}
