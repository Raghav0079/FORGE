package com.forge.backend.storage;

import io.micrometer.core.instrument.Timer;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class DatabaseTransactionAspect {

    private final DatabaseTransactionTelemetry telemetry;

    public DatabaseTransactionAspect(DatabaseTransactionTelemetry telemetry) {
        this.telemetry = telemetry;
    }

    @Around("@annotation(org.springframework.transaction.annotation.Transactional)")
    public Object recordTransaction(ProceedingJoinPoint joinPoint) throws Throwable {
        Timer.Sample sample = telemetry.start();
        try {
            Object result = joinPoint.proceed();
            telemetry.complete(sample);
            return result;
        } catch (Throwable failure) {
            telemetry.fail(sample);
            throw failure;
        }
    }
}
