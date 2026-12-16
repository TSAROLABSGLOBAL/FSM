package com.wfm.integrated.process.repository;

import com.wfm.integrated.process.domain.TaskDeviceDocument;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TaskDeviceRepository extends JpaRepository<TaskDeviceDocument, String> {

    List<TaskDeviceDocument> findByTaskInstanceId(String taskInstanceId);

    Optional<TaskDeviceDocument> findByTaskInstanceIdAndInventoryDeviceId(
            String taskInstanceId, String inventoryDeviceId);

    void deleteByTaskInstanceId(String taskInstanceId);

    void deleteByTaskInstanceIdAndInventoryDeviceId(String taskInstanceId, String inventoryDeviceId);
}
