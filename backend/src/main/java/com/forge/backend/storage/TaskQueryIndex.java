package com.forge.backend.storage;

import com.forge.backend.dto.TaskResponseDTO;
import com.forge.backend.model.TaskStatus;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.UUID;

@Component
public class TaskQueryIndex {

    private final Map<UUID, TaskResponseDTO> tasksById = new HashMap<>();
    private final Map<TaskStatus, Map<UUID, TaskResponseDTO>> tasksByStatus =
            new EnumMap<>(TaskStatus.class);
    private final NavigableMap<Integer, Map<UUID, TaskResponseDTO>> tasksByPriority =
            new TreeMap<>();

    public TaskQueryIndex() {
        for (TaskStatus status : TaskStatus.values()) {
            tasksByStatus.put(status, new LinkedHashMap<>());
        }
    }

    public synchronized void upsert(TaskResponseDTO task) {
        TaskResponseDTO previous = tasksById.put(task.id(), task);
        if (previous != null) {
            removeFromIndexes(previous);
        }
        tasksByStatus.get(task.status()).put(task.id(), task);
        tasksByPriority.computeIfAbsent(task.priority(), ignored -> new LinkedHashMap<>())
                .put(task.id(), task);
    }

    public synchronized void remove(UUID taskId) {
        TaskResponseDTO previous = tasksById.remove(taskId);
        if (previous != null) {
            removeFromIndexes(previous);
        }
    }

    public synchronized List<TaskResponseDTO> findByStatus(TaskStatus status) {
        return List.copyOf(tasksByStatus.get(status).values());
    }

    public synchronized List<TaskResponseDTO> findByPriorityRange(int minimum, int maximum) {
        List<TaskResponseDTO> result = new ArrayList<>();
        tasksByPriority.subMap(minimum, true, maximum, true)
                .values()
                .forEach(bucket -> result.addAll(bucket.values()));
        return List.copyOf(result);
    }

    public synchronized int size() {
        return tasksById.size();
    }

    public synchronized void clear() {
        tasksById.clear();
        tasksByStatus.values().forEach(Map::clear);
        tasksByPriority.clear();
    }

    private void removeFromIndexes(TaskResponseDTO task) {
        tasksByStatus.get(task.status()).remove(task.id());
        Map<UUID, TaskResponseDTO> priorityBucket = tasksByPriority.get(task.priority());
        priorityBucket.remove(task.id());
        if (priorityBucket.isEmpty()) {
            tasksByPriority.remove(task.priority());
        }
    }
}
