package com.wfm.integrated.common.logging;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

class ProcessCorrelationMdcTest {

    @AfterEach
    void tearDown() {
        ProcessCorrelationMdc.clear();
        MDC.clear();
    }

    @Test
    void put_setsOrderProcessAndExecution() {
        ProcessCorrelationMdc.put("ord-1", "proc-1", "exec-1");
        assertThat(MDC.get(ProcessCorrelationMdc.ORDER_ID)).isEqualTo("ord-1");
        assertThat(MDC.get(ProcessCorrelationMdc.PROCESS_INSTANCE_ID)).isEqualTo("proc-1");
        assertThat(MDC.get(ProcessCorrelationMdc.EXECUTION_ID)).isEqualTo("exec-1");
    }

    @Test
    void clear_removesKeys() {
        ProcessCorrelationMdc.put("ord-1", "proc-1", "exec-1");
        ProcessCorrelationMdc.clear();
        assertThat(MDC.get(ProcessCorrelationMdc.ORDER_ID)).isNull();
        assertThat(MDC.get(ProcessCorrelationMdc.PROCESS_INSTANCE_ID)).isNull();
        assertThat(MDC.get(ProcessCorrelationMdc.EXECUTION_ID)).isNull();
    }
}
