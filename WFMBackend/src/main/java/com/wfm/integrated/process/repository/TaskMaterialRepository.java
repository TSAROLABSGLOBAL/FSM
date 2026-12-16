package com.wfm.integrated.process.repository;

import com.wfm.integrated.process.domain.TaskMaterialDocument;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskMaterialRepository extends JpaRepository<TaskMaterialDocument, String> {

    List<TaskMaterialDocument> findByTaskInstanceIdOrderByMaterialIdAsc(String taskInstanceId);
}
