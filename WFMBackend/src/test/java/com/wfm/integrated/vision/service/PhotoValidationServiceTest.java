package com.wfm.integrated.vision.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import com.wfm.integrated.vision.web.dto.PhotoValidationResponse;
import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PhotoValidationServiceTest {

    @Mock
    private TaskEvaluationService taskEvaluationService;

    @InjectMocks
    private PhotoValidationService photoValidationService;

    @Test
    void validatePhoto_delegatesToTaskEvaluationService() throws IOException {
        PhotoValidationResponse expected = new PhotoValidationResponse(
                "photo-1", "task-1", 1, "ONT_SERIAL_LABEL", true, true, "ok", "41444", "41444", "demo-stub", null,
                null, null, false, null);
        when(taskEvaluationService.validatePhoto("photo-1", "default")).thenReturn(expected);

        PhotoValidationResponse result = photoValidationService.validatePhoto("photo-1", "default");

        assertThat(result).isEqualTo(expected);
    }
}
