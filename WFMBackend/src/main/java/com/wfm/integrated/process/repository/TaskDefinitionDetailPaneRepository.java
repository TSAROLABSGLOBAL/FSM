package com.wfm.integrated.process.repository;

import com.wfm.integrated.process.domain.TaskDefinitionDetailPaneDocument;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskDefinitionDetailPaneRepository
        extends JpaRepository<TaskDefinitionDetailPaneDocument, String> {

    List<TaskDefinitionDetailPaneDocument> findByTaskDefinitionIdOrderByDisplayOrderAscPaneKeyAsc(
            String taskDefinitionId);
}
