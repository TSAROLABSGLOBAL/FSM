package com.wfm.integrated.vision.repository;

import com.wfm.integrated.vision.domain.TaskPhoto;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TaskPhotoRepository extends JpaRepository<TaskPhoto, String> {

    List<TaskPhoto> findByTaskInstanceIdOrderByCaptureStepAscUploadedAtAsc(String taskInstanceId);

    long countByTaskInstanceIdAndCaptureStep(String taskInstanceId, int captureStep);

    long countByTaskInstanceIdAndCaptureStepAndStatusNot(String taskInstanceId, int captureStep, String status);

    void deleteByTaskInstanceId(String taskInstanceId);

    List<TaskPhoto> findByCreatedAtBefore(Instant cutoff, Pageable pageable);

    @Modifying(clearAutomatically = true)
    @Query(
            value = "DELETE FROM photo_analyses WHERE task_photo_id IN (:photoIds)",
            nativeQuery = true)
    int deletePhotoAnalysesByPhotoIds(@Param("photoIds") Collection<String> photoIds);

    @Modifying(clearAutomatically = true)
    @Query(value = "DELETE FROM evidence WHERE task_photo_id IN (:photoIds)", nativeQuery = true)
    int deleteEvidenceByPhotoIds(@Param("photoIds") Collection<String> photoIds);
}
