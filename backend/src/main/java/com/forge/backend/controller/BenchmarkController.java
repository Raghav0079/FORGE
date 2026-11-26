package com.forge.backend.controller;

import com.forge.backend.dto.BenchmarkRequest;
import com.forge.backend.dto.BenchmarkResponse;
import com.forge.backend.service.BenchmarkService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/benchmarks")
@RequiredArgsConstructor
public class BenchmarkController {

    private final BenchmarkService benchmarkService;

    @PostMapping("/run")
    public BenchmarkResponse run(@Valid @RequestBody BenchmarkRequest request) {
        return benchmarkService.run(request);
    }
}
