package com.wfm.integrated.vision.web.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public record RequiredPhotoDto(
        int photoSlot,
        String photoType,
        String label,
        String sampleImage,
        String sampleNote,
        Integer minPhotos,
        Integer maxPhotos) {

    public int resolvedMinPhotos() {
        return minPhotos != null && minPhotos > 0 ? minPhotos : 1;
    }

    public int resolvedMaxPhotos() {
        return maxPhotos != null && maxPhotos > 0 ? maxPhotos : 5;
    }
}
