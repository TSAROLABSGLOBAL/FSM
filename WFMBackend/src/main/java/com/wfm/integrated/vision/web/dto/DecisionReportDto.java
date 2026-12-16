package com.wfm.integrated.vision.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record DecisionReportDto(
        List<String> approvedReasons,
        List<String> rejectedReasons,
        List<String> warningReasons) {}
