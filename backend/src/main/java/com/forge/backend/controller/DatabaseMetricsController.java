package com.forge.backend.controller;

import com.forge.backend.storage.BufferPoolManager;
import com.forge.backend.storage.DatabaseTransactionTelemetry;
import com.forge.backend.storage.TaskStorageEngine;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/metrics/database")
@RequiredArgsConstructor
public class DatabaseMetricsController {

    private final TaskStorageEngine taskStorageEngine;
    private final DatabaseTransactionTelemetry transactionTelemetry;

    @GetMapping
    public DatabaseMetricsResponse getMetrics() {
        return new DatabaseMetricsResponse(
                taskStorageEngine.queryStats(),
                taskStorageEngine.bufferPoolStats(),
                taskStorageEngine.indexedTaskCount(),
                transactionTelemetry.stats());
    }

    public record DatabaseMetricsResponse(
            TaskStorageEngine.DatabaseQueryStats queries,
            BufferPoolManager.BufferPoolStats bufferPool,
            int indexedTaskCount,
            DatabaseTransactionTelemetry.TransactionStats transactions
    ) {}
}
