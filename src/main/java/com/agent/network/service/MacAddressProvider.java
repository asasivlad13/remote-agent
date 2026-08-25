package com.agent.network.service;

import com.agent.logging.AgentLog;

import java.net.NetworkInterface;
import java.util.Enumeration;

public final class MacAddressProvider {

    private static final String EMPTY_MAC =
            "00:00:00:00:00:00";

    private MacAddressProvider() {
    }

    public static String getMacAddress() {
        String macFromProperty =
                System.getProperty("pc.mac");

        if (macFromProperty != null
                && !macFromProperty.isBlank()) {

            String normalizedMac =
                    macFromProperty
                            .trim()
                            .toUpperCase();

            if (!EMPTY_MAC.equals(normalizedMac)) {
                AgentLog.info(
                        "Используется MAC-адрес из системного параметра: "
                                + normalizedMac
                );

                return normalizedMac;
            }
        }

        try {
            Enumeration<NetworkInterface> interfaces =
                    NetworkInterface.getNetworkInterfaces();

            if (interfaces != null) {
                while (interfaces.hasMoreElements()) {
                    NetworkInterface networkInterface =
                            interfaces.nextElement();

                    if (!isSuitable(networkInterface)) {
                        continue;
                    }

                    byte[] mac =
                            networkInterface.getHardwareAddress();

                    if (mac == null || mac.length != 6) {
                        continue;
                    }

                    String detectedMac =
                            formatMac(mac);

                    if (!EMPTY_MAC.equals(detectedMac)) {
                        AgentLog.info(
                                "Автоматически определён MAC-адрес: "
                                        + detectedMac
                        );

                        return detectedMac;
                    }
                }
            }

        } catch (Exception e) {
            AgentLog.warn(
                    "Не удалось определить MAC-адрес: "
                            + safeMessage(e)
            );
        }

        /*
         * Отсутствие MAC не мешает работе агента.
         *
         * Идентичность установки определяется
         * постоянным installationId.
         */
        AgentLog.warn(
                "MAC-адрес не определён; агент продолжит работу без него"
        );

        return null;
    }

    private static boolean isSuitable(
            NetworkInterface networkInterface) {

        try {
            return networkInterface.isUp()
                    && !networkInterface.isLoopback()
                    && !networkInterface.isVirtual();

        } catch (Exception e) {
            return false;
        }
    }

    private static String formatMac(byte[] mac) {
        StringBuilder result =
                new StringBuilder();

        for (int index = 0;
             index < mac.length;
             index++) {

            if (index > 0) {
                result.append(':');
            }

            result.append(
                    String.format(
                            "%02X",
                            mac[index] & 0xFF
                    )
            );
        }

        return result.toString();
    }

    private static String safeMessage(
            Exception exception) {

        String message =
                exception.getMessage();

        return message == null
                || message.isBlank()
                ? exception.getClass()
                .getSimpleName()
                : message;
    }
}