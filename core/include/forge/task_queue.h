#pragma once

#include "forge/task.h"

#include <condition_variable>
#include <deque>
#include <mutex>
#include <optional>

namespace forge {

class TaskQueue {
public:
    void push(Task task);
    std::optional<Task> wait_and_pop();
    bool has_shorter_srtf_task(std::int64_t remaining_time_ms) const;
    void stop();

private:
    std::deque<Task> tasks_;
    mutable std::mutex mutex_;
    std::condition_variable condition_;
    bool stopped_{false};
};

} // namespace forge
