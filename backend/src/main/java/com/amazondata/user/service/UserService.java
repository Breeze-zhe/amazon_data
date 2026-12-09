package com.amazondata.user.service;

import com.amazondata.user.dto.UserPage;

import java.util.List;
import java.util.Map;

public interface UserService {

    UserPage page(int page, int pageSize, String search);

    Map<String, Object> create(Map<String, Object> payload);

    void update(long id, Map<String, Object> payload, long operatorId);

    void deactivate(long id, long operatorId);

    List<Map<String, Object>> roles();
}