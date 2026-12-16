package com.wfm.integrated.inventory.repository;

import com.wfm.integrated.inventory.domain.AssetReservationDocument;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssetReservationRepository extends JpaRepository<AssetReservationDocument, String> {

    List<AssetReservationDocument> findByTaskIdOrderByCreatedAtDesc(String taskId);

    List<AssetReservationDocument> findByTaskIdAndStatus(String taskId, String status);

    List<AssetReservationDocument> findByWorkOrderIdOrderByCreatedAtDesc(String workOrderId);

    List<AssetReservationDocument> findBySyncStatusOrderByUpdatedAtAsc(String syncStatus);

    List<AssetReservationDocument> findAllByOrderByCreatedAtDesc(org.springframework.data.domain.Pageable pageable);
}
