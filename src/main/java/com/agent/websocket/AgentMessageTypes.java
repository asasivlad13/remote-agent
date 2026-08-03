package com.agent.websocket;

public final class AgentMessageTypes {

    public static final String REGISTER = "register";
    public static final String HEARTBEAT = "heartbeat";

    public static final String COMMAND = "command";
    public static final String SETTINGS = "settings";
    public static final String NOTIFICATION = "notification";

    public static final String REMOTE_FILE_LIST =
            "REMOTE_FILE_LIST";

    public static final String REMOTE_FILE_LIST_RESULT =
            "REMOTE_FILE_LIST_RESULT";

    public static final String REMOTE_FILE_DOWNLOAD =
            "REMOTE_FILE_DOWNLOAD";

    public static final String REMOTE_FILE_DOWNLOAD_START =
            "REMOTE_FILE_DOWNLOAD_START";

    public static final String REMOTE_FILE_DOWNLOAD_CHUNK =
            "REMOTE_FILE_DOWNLOAD_CHUNK";

    public static final String REMOTE_FILE_DOWNLOAD_COMPLETE =
            "REMOTE_FILE_DOWNLOAD_COMPLETE";

    public static final String REMOTE_FILE_ERROR =
            "REMOTE_FILE_ERROR";

    public static final String FILE_PROGRESS =
            "FILE_PROGRESS";

    public static final String FILE_DOWNLOAD_COMPLETE =
            "FILE_DOWNLOAD_COMPLETE";

    private AgentMessageTypes() {
    }
}