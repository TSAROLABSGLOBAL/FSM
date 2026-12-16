package com.wfm.integrated.scheduling.service;

/**
 * Per-technician result from ConstraintBasedDispatcher.
 * Rejected candidates (constraintsPassed=false) are included so callers can inspect
 * rejection reasons without a separate list. Passing candidates are sorted first.
 */
public record DispatchCandidate(
        String technicianId,
        String technicianName,
        double score,
        double confidence,
        int travelEtaMinutes,
        int travelChainedMinutes,
        double skillMatchScore,
        double workloadScore,
        String rationale,
        boolean constraintsPassed,
        String rejectionReason) {}
