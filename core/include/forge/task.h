#pragma once

#include <chrono>
#include <cstdint>
#include <string>

namespace forge {

struct Task {
    std::string task_id;
    int priority{5};
    std::int64_t execution_time_ms{1};
    std::string algorithm{"FCFS"};
    std::int64_t quantum_ms{500};
    std::chrono::steady_clock::time_point enqueued_at{std::chrono::steady_clock::now()};
};

struct CompletionMetrics {
    std::int64_t waiting_time_ms{0};
    std::int64_t turnaround_time_ms{0};
    std::int64_t duration_ms{0};
};

} // namespace forge
