package com.forge.backend.repository;

import com.forge.backend.model.TaskExecution;
import com.forge.backend.model.TaskStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * JPA repository for the TaskExecution entity.
 */
@Repository
public interface TaskExecutionRepository extends JpaRepository<TaskExecution, UUID> {

    List<TaskExecution> findByTaskId(UUID taskId);

    List<TaskExecution> findByTaskIdInAndStatus(Collection<UUID> taskIds, TaskStatus status);

    List<TaskExecution> findByWorkerIdAndStatus(UUID workerId, TaskStatus status);

    List<TaskExecution> findByStatus(TaskStatus status);

    @Query("""
            select count(e) as completedTasks,
                   avg(e.waitingTimeMs) as averageWaitingTimeMs,
                   avg(e.turnaroundTimeMs) as averageTurnaroundTimeMs,
                   min(e.finishedAt) as firstFinishedAt,
                   max(e.finishedAt) as lastFinishedAt
            from TaskExecution e
            where e.status = :status
            """)
    CompletedExecutionAggregate aggregateByStatus(@Param("status") TaskStatus status);

    interface CompletedExecutionAggregate {
        Long getCompletedTasks();

        Double getAverageWaitingTimeMs();

        Double getAverageTurnaroundTimeMs();

        LocalDateTime getFirstFinishedAt();

        LocalDateTime getLastFinishedAt();
    }
}
