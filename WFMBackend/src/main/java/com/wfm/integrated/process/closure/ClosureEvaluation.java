package com.wfm.integrated.process.closure;

import java.util.List;

/** Result of evaluating closure gates for a task or process/order. */
public record ClosureEvaluation(boolean allowed, List<ClosureReasonCode> reasonCodes, String message) {

    public static ClosureEvaluation ok() {
        return new ClosureEvaluation(true, List.of(), null);
    }

    public static ClosureEvaluation blocked(List<ClosureReasonCode> codes, String message) {
        return new ClosureEvaluation(false, List.copyOf(codes), message);
    }

    public boolean blocked() {
        return !allowed;
    }
}
