package com.amazondata.settings.service;

import com.amazondata.settings.dto.SettingsPage;

import java.util.Map;

public interface TagSettingsService {

    SettingsPage groups(int page, int pageSize, String search);

    SettingsPage tags(int page, int pageSize, String search);

    long createGroup(Map<String, Object> payload);

    void updateGroup(long id, Map<String, Object> payload);

    void deactivateGroup(long id);

    long createTag(Map<String, Object> payload);

    void updateTag(long id, Map<String, Object> payload);

    void deactivateTag(long id);
}