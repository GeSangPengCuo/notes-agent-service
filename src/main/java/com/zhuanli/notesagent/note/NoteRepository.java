package com.zhuanli.notesagent.note;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface NoteRepository extends JpaRepository<Note, Long> {

    List<Note> findByUserIdOrderByIdDesc(Long userId);

    Optional<Note> findByIdAndUserId(Long id, Long userId);

    @Query("select n from Note n where n.userId = :userId and (n.title like %:kw% or n.content like %:kw%) order by n.id desc")
    List<Note> search(@Param("userId") Long userId, @Param("kw") String keyword);
}
