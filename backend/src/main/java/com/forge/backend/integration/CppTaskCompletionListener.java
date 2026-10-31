package com.forge.backend.integration;

import com.forge.backend.service.TaskService;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CppTaskCompletionListener {

    private final TaskService taskService;

    @EventListener
    public void onTaskCompleted(CppTaskCompletedEvent event) {
        taskService.completeTaskFromCpp(event);
    }
}
