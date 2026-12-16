package com.wfm.integrated.process.repository;

import com.wfm.integrated.process.domain.TaskFaultyDeviceDocument;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskFaultyDeviceRepository extends JpaRepository<TaskFaultyDeviceDocument, String> {

    List<TaskFaultyDeviceDocument> findByTaskInstanceIdOrderByCreatedAtAsc(String taskInstanceId);

    Optional<TaskFaultyDeviceDocument> findByTaskInstanceIdAndInventoryDeviceId(
            String taskInstanceId, String inventoryDeviceId);

    void deleteByTaskInstanceIdAndInventoryDeviceId(String taskInstanceId, String inventoryDeviceId);
}
