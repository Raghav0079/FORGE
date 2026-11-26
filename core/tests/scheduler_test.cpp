#include "forge/task_queue.h"
#include "forge/worker_manager.h"

#include <chrono>
#include <condition_variable>
#include <iostream>
#include <mutex>
#include <stdexcept>
#include <string>
#include <thread>
#include <vector>

namespace {

using namespace std::chrono_literals;

void require(bool condition, const std::string& message) {
    if (!condition) {
        throw std::runtime_error(message);
    }
}

forge::Task task(
        std::string id,
        std::string algorithm,
        std::int64_t execution_time,
        int priority = 5,
        int queue_level = 0) {
    forge::Task result;
    result.task_id = std::move(id);
    result.algorithm = std::move(algorithm);
    result.execution_time_ms = execution_time;
    result.remaining_time_ms = execution_time;
    result.priority = priority;
    result.queue_level = queue_level;
    return result;
}

void testSrtfSelectsShortestRemainingTime() {
    forge::TaskQueue queue;
    queue.push(task("long", "SRTF", 80));
    queue.push(task("short", "SRTF", 10));

    require(queue.has_shorter_srtf_task(50), "SRTF should detect a shorter queued task");
    const auto selected = queue.wait_and_pop();
    require(selected && selected->task_id == "short",
            "SRTF should select the task with the least remaining time");
}

void testMultilevelQueuePrioritizesHigherLevel() {
    forge::TaskQueue queue;
    queue.push(task("low", "MULTILEVEL_QUEUE", 10, 2));
    queue.push(task("high", "MULTILEVEL_QUEUE", 10, 9));

    const auto selected = queue.wait_and_pop();
    require(selected && selected->task_id == "high",
            "Multilevel Queue should select the highest-priority queue");
}

void testMultilevelFeedbackAgesWaitingTasks() {
    forge::TaskQueue queue;
    queue.push(task("aged", "MULTILEVEL_FEEDBACK_QUEUE", 10, 1, 2));
    std::this_thread::sleep_for(1'050ms);
    queue.push(task("new", "MULTILEVEL_FEEDBACK_QUEUE", 10, 9, 2));

    const auto selected = queue.wait_and_pop();
    require(selected && selected->task_id == "aged",
            "MLFQ aging should promote tasks that have waited in a lower queue");
}

void testSrtfWorkerPreemptsRunningTask() {
    std::mutex mutex;
    std::condition_variable changed;
    std::vector<std::string> completed;
    forge::WorkerManager manager(1, [&](const std::string& event) {
        if (event.find("\"event\":\"TASK_COMPLETED\"") == std::string::npos) {
            return;
        }
        {
            std::lock_guard lock(mutex);
            completed.push_back(event);
        }
        changed.notify_one();
    });

    manager.submit(task("long-running", "SRTF", 100));
    std::this_thread::sleep_for(20ms);
    manager.submit(task("short-arrival", "SRTF", 5));

    {
        std::unique_lock lock(mutex);
        require(changed.wait_for(lock, 2s, [&] { return completed.size() == 2; }),
                "SRTF tasks did not complete before timeout");
    }
    manager.stop();

    require(completed[0].find("\"task_id\":\"short-arrival\"") != std::string::npos,
            "The newly arrived short task should complete before the preempted task");
    require(completed[1].find("\"preemption_count\":1") != std::string::npos,
            "The long task completion should report its SRTF preemption");
}

} // namespace

int main() {
    try {
        testSrtfSelectsShortestRemainingTime();
        testMultilevelQueuePrioritizesHigherLevel();
        testMultilevelFeedbackAgesWaitingTasks();
        testSrtfWorkerPreemptsRunningTask();
    } catch (const std::exception& exception) {
        std::cerr << exception.what() << "\n";
        return 1;
    }
    return 0;
}
