package com.agent.gamepad.service;

import java.io.File;

public class GamepadHelperLocator {

    private static final String HELPER_DIRECTORY =
            "gamepad-helper";

    private static final String HELPER_FILE_NAME =
            "GamepadHelper.exe";

    public File locate() {

        File helperFile = findInWorkingDirectory();

        if (helperFile != null) {
            return helperFile;
        }

        helperFile = findNearJar();

        if (helperFile != null) {
            return helperFile;
        }

        return new File(
                HELPER_DIRECTORY
                        + File.separator
                        + HELPER_FILE_NAME
        );
    }

    private File findInWorkingDirectory() {

        File file = new File(
                System.getProperty("user.dir"),
                HELPER_DIRECTORY
                        + File.separator
                        + HELPER_FILE_NAME
        );

        return file.isFile()
                ? file
                : null;
    }

    private File findNearJar() {

        try {
            File applicationDirectory =
                    new File(
                            GamepadHelperLocator.class
                                    .getProtectionDomain()
                                    .getCodeSource()
                                    .getLocation()
                                    .toURI()
                    ).getParentFile();

            File file = new File(
                    applicationDirectory,
                    HELPER_DIRECTORY
                            + File.separator
                            + HELPER_FILE_NAME
            );

            return file.isFile()
                    ? file
                    : null;

        } catch (Exception ignored) {
            return null;
        }
    }
}