package com.wfm.integrated.vision.web.dto;

import java.util.List;

public record TaskPhotoListResponse(String taskInstanceId, List<TaskPhotoResponse> photos, int count) {}
