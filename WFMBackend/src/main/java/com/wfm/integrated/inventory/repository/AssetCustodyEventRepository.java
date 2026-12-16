package com.wfm.integrated.inventory.repository;

import com.wfm.integrated.inventory.domain.AssetCustodyEventDocument;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssetCustodyEventRepository extends JpaRepository<AssetCustodyEventDocument, String> {

    List<AssetCustodyEventDocument> findByReservationIdOrderByCreatedAtAsc(String reservationId);

    List<AssetCustodyEventDocument> findByTaskIdOrderByCreatedAtDesc(String taskId);
}
