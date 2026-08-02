package com.agent.logging;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public final class AgentLog {

    private static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("HH:mm:ss");

    private AgentLog() {
    }

    public static void info(String message) {
        print("INFO", message, false);
    }

    public static void success(String message) {
        print("SUCCESS", "✓ " + message, false);
    }

    public static void warn(String message) {
        print("WARN", "⚠ " + message, false);
    }

    public static void error(String message) {
        print("ERROR", "✗ " + message, true);
    }

    public static void error(String message, Throwable throwable) {
        error(message);

        if (throwable != null) {
            throwable.printStackTrace(System.err);
        }
    }

    public static void received(String message) {
        print("WS-IN", "← " + message, false);
    }

    public static void sent(String message) {
        print("WS-OUT", "→ " + message, false);
    }

    public static void raw(String message) {
        System.out.println(message);
    }

    public static void separator() {
        raw("=========================================");
    }

    private static synchronized void print(String level,
                                           String message,
                                           boolean errorStream) {
        String formattedMessage =
                "[" + LocalDateTime.now().format(TIME_FORMAT) + "]"
                        + " [" + level + "] "
                        + message;

        if (errorStream) {
            System.err.println(formattedMessage);
        } else {
            System.out.println(formattedMessage);
        }
    }
}