package com.wfm.integrated.task.repository;

import com.wfm.integrated.task.domain.TaskNoteDocument;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskNoteRepository extends JpaRepository<TaskNoteDocument, String> {
    List<TaskNoteDocument> findByTaskIdOrderByCreatedAtAsc(String taskId);

    Optional<TaskNoteDocument> findByTaskIdAndId(String taskId, String id);
}
