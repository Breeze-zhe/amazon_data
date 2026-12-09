package com.amazondata.todo.service;

import com.amazondata.todo.dto.TodoPage;

import java.util.Map;

public interface TodoService {

    TodoPage list(String metric);

    Map<String, Object> create(Map<String, Object> payload);

    Map<String, Object> complete(long id);
}