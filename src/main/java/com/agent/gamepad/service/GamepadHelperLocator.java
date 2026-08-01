package com.agent.gamepad.service;

import java.io.File;

public class GamepadHelperLocator {

    private static final String HELPER_DIRECTORY = "gamepad-helper";
    private static final String HELPER_FILE_NAME = "GamepadHelper.exe";

    public File locate() {
        File workingDirectoryFile = new File(
                System.getProperty("user.dir"),
                HELPER_DIRECTORY + File.separator + HELPER_FILE_NAME
        );

        if (workingDirectoryFile.exists()) {
            return workingDirectoryFile;
        }

        return new File(
                "C:" + File.separator +
                        "Users" + File.separator +
                        "асаси" + File.separator +
                        "Desktop" + File.separator +
                        "remote-agentV" + File.separator +
                        HELPER_DIRECTORY + File.separator +
                        HELPER_FILE_NAME
        );
    }
}