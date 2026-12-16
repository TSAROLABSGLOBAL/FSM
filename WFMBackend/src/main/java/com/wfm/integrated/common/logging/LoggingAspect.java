package com.wfm.integrated.common.logging;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Logs service-layer entry/exit at DEBUG. Controllers rely on {@link RequestCorrelationFilter} for
 * per-request INFO lines; avoid logging secrets or full document payloads here.
 */
@Aspect
@Component
public class LoggingAspect {

    @Around("execution(* com.wfm.integrated..service..*(..))")
    public Object logServiceCall(ProceedingJoinPoint joinPoint) throws Throwable {
        Logger log = LoggerFactory.getLogger(joinPoint.getSignature().getDeclaringTypeName());
        if (!log.isDebugEnabled()) {
            return joinPoint.proceed();
        }
        String method = joinPoint.getSignature().toShortString();
        log.debug("→ {}", method);
        long start = System.nanoTime();
        try {
            Object result = joinPoint.proceed();
            log.debug("← {} ({} ms)", method, elapsedMs(start));
            return result;
        } catch (Throwable ex) {
            log.debug("← {} failed after {} ms: {}", method, elapsedMs(start), ex.getMessage());
            throw ex;
        }
    }

    private static long elapsedMs(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000L;
    }
}
