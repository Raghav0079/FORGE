package com.forge.backend.controller;

import com.forge.backend.service.SchedulerMetricsService;
import com.forge.backend.service.SchedulerMetricsService.SchedulerMetricsSnapshot;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/metrics")
@RequiredArgsConstructor
public class SchedulerMetricsController {

    private final SchedulerMetricsService schedulerMetricsService;

    @GetMapping("/scheduler")
    public SchedulerMetricsSnapshot schedulerMetrics() {
        return schedulerMetricsService.getSchedulerMetrics();
    }
}
