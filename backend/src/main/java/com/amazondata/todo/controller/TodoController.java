package com.amazondata.todo.controller;

import com.amazondata.auth.Permissions;
import com.amazondata.auth.RequirePermission;
import com.amazondata.common.Result;
import com.amazondata.todo.dto.TodoPage;
import com.amazondata.todo.service.TodoService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Tag(name = "待办事项", description = "待办列表、新增与完成")
@RestController
@RequestMapping("/api/todo-list")
public class TodoController {

    private final TodoService service;

    public TodoController(TodoService service) {
        this.service = service;
    }

    @Operation(summary = "待办列表，metric=pending 只看未完成")
    @GetMapping
    public Result<TodoPage> list(@RequestParam(defaultValue = "") String metric) {
        return Result.ok(service.list(metric));
    }

    @Operation(summary = "新增待办")
    @RequirePermission(Permissions.BUSINESS_WRITE)
    @PostMapping
    public Result<Map<String, Object>> create(@RequestBody Map<String, Object> payload) {
        Map<String, Object> row = service.create(payload);
        return Result.ok(Map.of("row", row, "message", "待办事项新增成功"));
    }

    @Operation(summary = "完成待办")
    @RequirePermission(Permissions.BUSINESS_WRITE)
    @PatchMapping("/{id}/complete")
    public Result<Map<String, Object>> complete(@PathVariable long id) {
        return Result.ok(service.complete(id));
    }
}