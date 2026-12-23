package com.wfm.integrated.integration.testresult;

import java.util.List;

/** Request-level checks that bean validation cannot express; reported like field validation errors. */
public class TestResultValidationException extends RuntimeException {

    private final List<String> errors;

    public TestResultValidationException(List<String> errors) {
        super(String.join("; ", errors));
        this.errors = List.copyOf(errors);
    }

    public List<String> getErrors() {
        return errors;
    }
}
