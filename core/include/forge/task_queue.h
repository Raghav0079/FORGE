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
    void stop();

private:
    std::deque<Task> tasks_;
    std::mutex mutex_;
    std::condition_variable condition_;
    bool stopped_{false};
};

} // namespace forge
