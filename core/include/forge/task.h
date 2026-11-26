#pragma once

#include <chrono>
#include <cstdint>
#include <string>

namespace forge {

struct Task {
    std::string task_id;
    int priority{5};
    std::int64_t execution_time_ms{1};
    std::int64_t remaining_time_ms{0};
    std::string algorithm{"FCFS"};
    std::int64_t quantum_ms{500};
    int queue_level{0};
    int preemption_count{0};
    std::int64_t waiting_time_ms{0};
    std::int64_t response_time_ms{0};
    std::int64_t executed_time_ms{0};
    std::int64_t first_start_time_ms{0};
    bool started{false};
    std::chrono::steady_clock::time_point submitted_at{std::chrono::steady_clock::now()};
    std::chrono::steady_clock::time_point enqueued_at{std::chrono::steady_clock::now()};
};

struct CompletionMetrics {
    std::int64_t waiting_time_ms{0};
    std::int64_t turnaround_time_ms{0};
    std::int64_t duration_ms{0};
};

} // namespace forge
