package com.agent.file.model;

import java.util.List;
import java.util.Map;

public class RemoteFileListResult {

    private final String path;
    private final String parentPath;
    private final List<Map<String, Object>> items;
    private final boolean truncated;
    private final int limit;

    public RemoteFileListResult(String path,
                                String parentPath,
                                List<Map<String, Object>> items,
                                boolean truncated,
                                int limit) {
        this.path = path;
        this.parentPath = parentPath;
        this.items = items;
        this.truncated = truncated;
        this.limit = limit;
    }

    public String getPath() {
        return path;
    }

    public String getParentPath() {
        return parentPath;
    }

    public List<Map<String, Object>> getItems() {
        return items;
    }

    public boolean isTruncated() {
        return truncated;
    }

    public int getLimit() {
        return limit;
    }
}