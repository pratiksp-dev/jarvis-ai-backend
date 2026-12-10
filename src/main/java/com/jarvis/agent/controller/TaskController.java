package com.jarvis.agent.controller;

import com.jarvis.agent.dto.TaskRunResponse;
import com.jarvis.agent.service.TaskQueryService;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoints exposing agent task run status and tool execution audit logs.
 */
@RestController
@RequestMapping("/api/v1/tasks")
public class TaskController {

    private final TaskQueryService taskQueryService;

    public TaskController(TaskQueryService taskQueryService) {
        this.taskQueryService = taskQueryService;
    }

    @GetMapping("/{id}")
    public ResponseEntity<TaskRunResponse> getTask(@PathVariable Long id) {
        return ResponseEntity.ok(taskQueryService.getTask(id));
    }

    @GetMapping
    public ResponseEntity<List<TaskRunResponse>> listByConversation(@RequestParam Long conversationId) {
        return ResponseEntity.ok(taskQueryService.listForConversation(conversationId));
    }
}
