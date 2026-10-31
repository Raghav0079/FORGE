#include "forge/task_queue.h"

#include <algorithm>

namespace forge {

void TaskQueue::push(Task task) {
    {
        std::lock_guard lock(mutex_);
        if (stopped_) {
            return;
        }
        task.enqueued_at = std::chrono::steady_clock::now();
        tasks_.push_back(std::move(task));
    }
    condition_.notify_one();
}

std::optional<Task> TaskQueue::wait_and_pop() {
    std::unique_lock lock(mutex_);
    condition_.wait(lock, [this] { return stopped_ || !tasks_.empty(); });
    if (tasks_.empty()) {
        return std::nullopt;
    }

    auto selected = tasks_.begin();
    const auto algorithm = selected->algorithm;
    if (algorithm == "SJF") {
        selected = std::min_element(tasks_.begin(), tasks_.end(),
            [](const Task& left, const Task& right) {
                return left.execution_time_ms < right.execution_time_ms;
            });
    } else if (algorithm == "PRIORITY") {
        selected = std::max_element(tasks_.begin(), tasks_.end(),
            [](const Task& left, const Task& right) {
                return left.priority < right.priority;
            });
    } else if (algorithm == "ROUND_ROBIN") {
        // FIFO selection plus quantum slicing in WorkerManager.
        selected = tasks_.begin();
    } else {
        selected = tasks_.begin(); // FCFS and unsupported future policies.
    }

    Task task = std::move(*selected);
    tasks_.erase(selected);
    return task;
}

void TaskQueue::stop() {
    {
        std::lock_guard lock(mutex_);
        stopped_ = true;
    }
    condition_.notify_all();
}

} // namespace forge
