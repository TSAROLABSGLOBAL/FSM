package com.wfm.integrated.vision.service;

import com.wfm.integrated.vision.web.dto.PhotoValidationResponse;
import java.io.IOException;
import org.springframework.stereotype.Service;

/** Delegates photo validation to the config-driven rules engine. */
@Service
public class PhotoValidationService {

    private final TaskEvaluationService taskEvaluationService;

    public PhotoValidationService(TaskEvaluationService taskEvaluationService) {
        this.taskEvaluationService = taskEvaluationService;
    }

    public PhotoValidationResponse validatePhoto(String photoId, String tenantId) throws IOException {
        return taskEvaluationService.validatePhoto(photoId, tenantId);
    }
}
