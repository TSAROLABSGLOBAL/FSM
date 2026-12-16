package com.wfm.integrated.task.repository;

import com.wfm.integrated.task.domain.TaskDocumentDocument;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskDocumentRepository extends JpaRepository<TaskDocumentDocument, String> {
    List<TaskDocumentDocument> findByTaskIdOrderByCreatedAtAsc(String taskId);

    java.util.Optional<TaskDocumentDocument> findFirstByExternalRef(String externalRef);
}
