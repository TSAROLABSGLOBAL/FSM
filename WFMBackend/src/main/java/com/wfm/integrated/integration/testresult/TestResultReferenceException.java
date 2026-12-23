package com.wfm.integrated.integration.testresult;

/** A submitted work order or task reference that does not resolve to WFM data. */
public class TestResultReferenceException extends RuntimeException {

    private final String reason;

    public TestResultReferenceException(String reason, String message) {
        super(message);
        this.reason = reason;
    }

    /** Short machine-readable reason, used as the Problem Details type fragment. */
    public String getReason() {
        return reason;
    }
}
