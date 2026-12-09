package com.amazondata.oplog.service;

import com.amazondata.oplog.dto.OperationLogPage;
import com.amazondata.oplog.dto.OperationOptions;

import java.util.Map;

public interface ProductOperationLogService {

    OperationLogPage page(int page, int pageSize, String search, String tagId);

    OperationOptions options();

    Map<String, Object> create(Map<String, Object> payload);

    void update(long id, Map<String, Object> payload);
}