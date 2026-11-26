#include "forge/task_queue.h"

#include <algorithm>
#include <cstdint>

namespace forge {

namespace {

constexpr std::int64_t mlfq_aging_interval_ms = 1'000;

std::string choose_adaptive_algorithm(const std::deque<Task>& tasks) {
    if (tasks.size() >= 8) {
        return "ROUND_ROBIN";
    }
    if (tasks.empty()) {
        return "FCFS";
    }

    auto min_execution_time = std::max<std::int64_t>(1, tasks.front().execution_time_ms);
    auto max_execution_time = min_execution_time;
    auto min_priority = tasks.front().priority;
    auto max_priority = min_priority;
    for (const auto& task : tasks) {
        const auto execution_time = std::max<std::int64_t>(1, task.execution_time_ms);
        min_execution_time = std::min(min_execution_time, execution_time);
        max_execution_time = std::max(max_execution_time, execution_time);
        min_priority = std::min(min_priority, task.priority);
        max_priority = std::max(max_priority, task.priority);
    }

    const double burst_ratio = static_cast<double>(max_execution_time) / min_execution_time;
    const auto priority_spread = static_cast<std::int64_t>(max_priority) - min_priority;
    if (burst_ratio >= 8.0) {
        return "SRTF";
    }
    if (priority_spread >= 5 && tasks.size() >= 5) {
        return "MULTILEVEL_FEEDBACK_QUEUE";
    }
    if (priority_spread >= 5 && tasks.size() >= 3) {
        return "MULTILEVEL_QUEUE";
    }
    if (burst_ratio >= 4.0) {
        return "SJF";
    }
    if (priority_spread >= 5) {
        return "PRIORITY";
    }
    return "FCFS";
}

std::string effective_algorithm(const Task& task, const std::deque<Task>& tasks) {
    if (task.algorithm != "ADAPTIVE") {
        return task.algorithm;
    }
    std::deque<Task> adaptive_tasks;
    std::copy_if(tasks.begin(), tasks.end(), std::back_inserter(adaptive_tasks),
        [](const Task& queued) { return queued.algorithm == "ADAPTIVE"; });
    return choose_adaptive_algorithm(adaptive_tasks);
}

std::int64_t remaining_time(const Task& task) {
    return std::max<std::int64_t>(
        1, task.remaining_time_ms > 0 ? task.remaining_time_ms : task.execution_time_ms);
}

int multilevel_queue(const Task& task) {
    if (task.priority >= 7) {
        return 0;
    }
    return task.priority >= 4 ? 1 : 2;
}

int effective_mlfq_level(const Task& task) {
    const auto waited = std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now() - task.enqueued_at).count();
    const auto promotions = std::max<std::int64_t>(0, waited / mlfq_aging_interval_ms);
    return std::max(0, task.queue_level - static_cast<int>(promotions));
}

} // namespace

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
    const auto algorithm = effective_algorithm(*selected, tasks_);
    for (auto candidate = std::next(tasks_.begin()); candidate != tasks_.end(); ++candidate) {
        if (effective_algorithm(*candidate, tasks_) != algorithm) {
            continue;
        }
        bool better = false;
        if (algorithm == "SJF") {
            better = candidate->execution_time_ms < selected->execution_time_ms;
        } else if (algorithm == "SRTF") {
            better = remaining_time(*candidate) < remaining_time(*selected);
        } else if (algorithm == "PRIORITY") {
            better = candidate->priority > selected->priority;
        } else if (algorithm == "MULTILEVEL_QUEUE") {
            better = multilevel_queue(*candidate) < multilevel_queue(*selected);
        } else if (algorithm == "MULTILEVEL_FEEDBACK_QUEUE") {
            const int candidate_level = effective_mlfq_level(*candidate);
            const int selected_level = effective_mlfq_level(*selected);
            better = candidate_level < selected_level
                || (candidate_level == selected_level
                    && candidate->enqueued_at < selected->enqueued_at);
        }
        if (better) {
            selected = candidate;
        }
    }

    Task task = std::move(*selected);
    tasks_.erase(selected);
    task.algorithm = algorithm;
    return task;
}

bool TaskQueue::has_shorter_srtf_task(std::int64_t remaining_time_ms) const {
    std::lock_guard lock(mutex_);
    return std::any_of(tasks_.begin(), tasks_.end(), [remaining_time_ms](const Task& task) {
        return task.algorithm == "SRTF" && remaining_time(task) < remaining_time_ms;
    });
}

void TaskQueue::stop() {
    {
        std::lock_guard lock(mutex_);
        stopped_ = true;
    }
    condition_.notify_all();
}

} // namespace forge
