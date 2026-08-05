package com.agent.file.service;

import com.agent.exception.FileOperationException;
import com.agent.file.model.RemoteFileListResult;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class RemoteDirectoryService {

    private static final int REMOTE_FILE_LIST_LIMIT =
            120;

    private static final int MAX_FILE_NAME_LENGTH =
            120;

    private static final int TRUNCATED_NAME_LENGTH =
            117;

    private static final String ROOTS_PATH =
            "ROOTS";

    public RemoteFileListResult list(
            String requestedPath) {

        String path =
                normalizePath(requestedPath);

        if (ROOTS_PATH.equalsIgnoreCase(path)) {
            return listRoots();
        }

        return listDirectory(path);
    }

    private RemoteFileListResult listRoots() {
        List<Map<String, Object>> items =
                new ArrayList<>();

        File[] roots =
                File.listRoots();

        if (roots == null) {
            throw new FileOperationException(
                    "Не удалось получить список корневых дисков"
            );
        }

        for (File root : roots) {
            Map<String, Object> item =
                    new HashMap<>();

            item.put(
                    "name",
                    root.getPath()
            );
            item.put(
                    "path",
                    root.getPath()
            );
            item.put(
                    "directory",
                    true
            );
            item.put(
                    "size",
                    0L
            );
            item.put(
                    "readable",
                    root.canRead()
            );

            items.add(item);
        }

        return new RemoteFileListResult(
                ROOTS_PATH,
                "",
                items,
                false,
                REMOTE_FILE_LIST_LIMIT
        );
    }

    private RemoteFileListResult listDirectory(
            String path) {

        File folder =
                new File(path);

        if (!folder.exists()) {
            throw new FileOperationException(
                    "Папка не найдена: "
                            + path
            );
        }

        if (!folder.isDirectory()) {
            throw new FileOperationException(
                    "Указанный путь не является папкой: "
                            + path
            );
        }

        if (!folder.canRead()) {
            throw new FileOperationException(
                    "Нет доступа к папке: "
                            + path
            );
        }

        File[] children =
                folder.listFiles();

        if (children == null) {
            throw new FileOperationException(
                    "Не удалось прочитать содержимое папки: "
                            + path
            );
        }

        List<File> sortedFiles =
                new ArrayList<>(
                        List.of(children)
                );

        sortedFiles.sort(
                Comparator
                        .comparing(File::isFile)
                        .thenComparing(
                                file -> file.getName()
                                        .toLowerCase(
                                                Locale.ROOT
                                        )
                        )
        );

        List<Map<String, Object>> items =
                new ArrayList<>();

        boolean truncated = false;

        for (File child : sortedFiles) {
            if (items.size()
                    >= REMOTE_FILE_LIST_LIMIT) {

                truncated = true;
                break;
            }

            items.add(
                    toItem(child)
            );
        }

        File parent =
                folder.getParentFile();

        return new RemoteFileListResult(
                folder.getAbsolutePath(),
                parent != null
                        ? parent.getAbsolutePath()
                        : ROOTS_PATH,
                items,
                truncated,
                REMOTE_FILE_LIST_LIMIT
        );
    }

    private Map<String, Object> toItem(
            File file) {

        Map<String, Object> item =
                new HashMap<>();

        item.put(
                "name",
                getSafeFileName(file)
        );
        item.put(
                "path",
                file.getAbsolutePath()
        );
        item.put(
                "directory",
                file.isDirectory()
        );
        item.put(
                "size",
                file.isFile()
                        ? file.length()
                        : 0L
        );
        item.put(
                "readable",
                file.canRead()
        );

        return item;
    }

    private String normalizePath(
            String path) {

        if (path == null
                || path.isBlank()) {

            return ROOTS_PATH;
        }

        return path.trim();
    }

    private String getSafeFileName(
            File file) {

        String name =
                file.getName();

        if (name == null
                || name.isBlank()) {

            name = file.getPath();
        }

        if (name.length()
                > MAX_FILE_NAME_LENGTH) {

            return name.substring(
                    0,
                    TRUNCATED_NAME_LENGTH
            ) + "...";
        }

        return name;
    }
}