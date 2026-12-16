package com.wfm.integrated.process.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class TaskStatusTransitionsTest {

    @ParameterizedTest
    @CsvSource({
        "assigned,traveling",
        "assigned,arrived",
        "assigned,in_progress",
        "accepted,traveling",
        "traveling,arrived",
        "traveling,in_progress",
        "arrived,in_progress",
        "in_progress,on_hold",
        "on_hold,in_progress",
        "in_progress,completed",
        "on_hold,completed",
        "assigned,rejected",
        "assigned,unassigned",
        "rejected,unassigned",
        "unassigned,assigned",
        "pending,assigned",
        "ready,in_progress"
    })
    void allowsValidTransitions(String from, String to) {
        assertThatCode(() -> TaskStatusTransitions.validate(from, to)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource({
        "traveling,completed",
        "arrived,completed",
        "completed,traveling",
        "rejected,in_progress",
        "in_progress,traveling",
        "in_progress,assigned"
    })
    void rejectsInvalidTransitions(String from, String to) {
        assertThatThrownBy(() -> TaskStatusTransitions.validate(from, to))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("Invalid task status transition");
    }

    @Test
    void sameStatusIsNoOp() {
        assertThatCode(() -> TaskStatusTransitions.validate("traveling", "traveling"))
                .doesNotThrowAnyException();
    }
}
