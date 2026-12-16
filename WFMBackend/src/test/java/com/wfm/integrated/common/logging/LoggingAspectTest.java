package com.wfm.integrated.common.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.Signature;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoggingAspectTest {

    private final LoggingAspect aspect = new LoggingAspect();

    @Mock
    private ProceedingJoinPoint joinPoint;

    @Mock
    private Signature signature;

    @BeforeEach
    void enableDebugForAspectTarget() {
        Logger logger = (Logger) LoggerFactory.getLogger(LoggingAspectTest.class);
        logger.setLevel(Level.DEBUG);
    }

    @Test
    void proceedsAndReturnsResult() throws Throwable {
        when(joinPoint.getSignature()).thenReturn(signature);
        when(signature.getDeclaringTypeName()).thenReturn(LoggingAspectTest.class.getName());
        when(signature.toShortString()).thenReturn("LoggingAspectTest.run(..)");
        when(joinPoint.proceed()).thenReturn("ok");

        Object result = aspect.logServiceCall(joinPoint);

        assertThat(result).isEqualTo("ok");
    }

    @Test
    void propagatesException() throws Throwable {
        when(joinPoint.getSignature()).thenReturn(signature);
        when(signature.getDeclaringTypeName()).thenReturn(LoggingAspectTest.class.getName());
        when(signature.toShortString()).thenReturn("LoggingAspectTest.run(..)");
        when(joinPoint.proceed()).thenThrow(new IllegalStateException("boom"));

        assertThatThrownBy(() -> aspect.logServiceCall(joinPoint))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("boom");
    }

    @Test
    void skipsDebugLoggingWhenLevelIsInfo() throws Throwable {
        Logger logger = (Logger) LoggerFactory.getLogger(LoggingAspectTest.class);
        logger.setLevel(Level.INFO);
        when(joinPoint.getSignature()).thenReturn(signature);
        when(signature.getDeclaringTypeName()).thenReturn(LoggingAspectTest.class.getName());
        when(joinPoint.proceed()).thenReturn("ok");

        Object result = aspect.logServiceCall(joinPoint);

        assertThat(result).isEqualTo("ok");
    }
}
