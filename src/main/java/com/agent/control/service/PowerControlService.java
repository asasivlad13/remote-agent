package com.agent.control.service;

import com.agent.exception.VideoStreamException;
import com.agent.logging.AgentLog;
import com.agent.system.PowerShellService;
import com.agent.system.ShellCommandService;
import com.agent.ui.service.BlackoutWindow;
import com.agent.video.VideoStreamService;

import java.io.IOException;

public class PowerControlService {

    private static final int SLEEP_BRIGHTNESS = 0;
    private static final int WAKE_BRIGHTNESS = 70;

    private static final int SLEEP_CPU_LIMIT = 30;
    private static final int NORMAL_CPU_LIMIT = 100;

    private final VideoStreamService videoStreamService;
    private final ShellCommandService shellCommandService;
    private final PowerShellService powerShellService;

    public PowerControlService(
            VideoStreamService videoStreamService) {

        this(
                videoStreamService,
                new ShellCommandService(),
                new PowerShellService()
        );
    }

    public PowerControlService(
            VideoStreamService videoStreamService,
            ShellCommandService shellCommandService,
            PowerShellService powerShellService) {

        this.videoStreamService = videoStreamService;
        this.shellCommandService = shellCommandService;
        this.powerShellService = powerShellService;
    }

    public void activateSoftSleep() {
        try {
            AgentLog.info(
                    "Получена команда умного сна"
            );

            stopVideoStream();

            Thread.sleep(1000);

            shellCommandService.run(
                    "powercfg /setactive SCHEME_MIN"
            );

            limitCpuForSleep();
            enableUsbSelectiveSuspend();
            setBrightness(SLEEP_BRIGHTNESS);

            Thread.sleep(500);

            BlackoutWindow.showBlackout();

            AgentLog.success(
                    "Умный сон активирован: экран затемнён, "
                            + "яркость снижена, видеопоток остановлен, "
                            + "процессор ограничен"
            );

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();

            AgentLog.warn(
                    "Активация умного сна была прервана"
            );

        } catch (IOException e) {
            AgentLog.error(
                    "Ошибка активации умного сна: "
                            + safeMessage(e),
                    e
            );
        }
    }

    public void deactivateSoftSleep() {
        try {
            AgentLog.info(
                    "Получена команда умного пробуждения"
            );

            BlackoutWindow.hideBlackout();

            Thread.sleep(500);

            setBrightness(WAKE_BRIGHTNESS);

            shellCommandService.run(
                    "powercfg /setactive SCHEME_BALANCED"
            );

            restoreCpuAfterWake();
            disableUsbSelectiveSuspend();

            Thread.sleep(500);

            startVideoStream();

            AgentLog.success(
                    "Умное пробуждение выполнено: затемнение отключено, "
                            + "яркость и производительность восстановлены, "
                            + "видеопоток включён"
            );

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();

            AgentLog.warn(
                    "Умное пробуждение было прервано"
            );

        } catch (IOException e) {
            AgentLog.error(
                    "Ошибка умного пробуждения: "
                            + safeMessage(e),
                    e
            );
        }
    }

    private void setBrightness(int value) {
        try {
            String script =
                    "$brightness = Get-WmiObject "
                            + "-Namespace root/WMI "
                            + "-Class WmiMonitorBrightnessMethods; "
                            + "if ($brightness -ne $null) { "
                            + "$brightness.WmiSetBrightness(1, "
                            + value
                            + "); }";

            powerShellService.run(script);

            AgentLog.info(
                    "Яркость экрана установлена на "
                            + value
                            + "%"
            );

        } catch (IOException e) {
            AgentLog.error(
                    "Ошибка изменения яркости экрана: "
                            + safeMessage(e)
            );
        }
    }

    private void enableUsbSelectiveSuspend() {
        try {
            configureUsbSelectiveSuspend(1);

            AgentLog.success(
                    "Выборочная приостановка USB включена"
            );

        } catch (IOException e) {
            AgentLog.error(
                    "Ошибка включения выборочной приостановки USB: "
                            + safeMessage(e)
            );
        }
    }

    private void disableUsbSelectiveSuspend() {
        try {
            configureUsbSelectiveSuspend(0);

            AgentLog.success(
                    "Выборочная приостановка USB отключена"
            );

        } catch (IOException e) {
            AgentLog.error(
                    "Ошибка отключения выборочной приостановки USB: "
                            + safeMessage(e)
            );
        }
    }

    private void configureUsbSelectiveSuspend(
            int enabledValue) throws IOException {

        shellCommandService.run(
                "powercfg /SETACVALUEINDEX "
                        + "SCHEME_CURRENT SUB_USB USBSELECTIVE SUSPEND "
                        + enabledValue
        );

        shellCommandService.run(
                "powercfg /SETDCVALUEINDEX "
                        + "SCHEME_CURRENT SUB_USB USBSELECTIVE SUSPEND "
                        + enabledValue
        );

        shellCommandService.run(
                "powercfg /SETACTIVE SCHEME_CURRENT"
        );
    }

    private void limitCpuForSleep() {
        try {
            setCpuLimit(SLEEP_CPU_LIMIT);

            AgentLog.success(
                    "Максимальная производительность процессора ограничена до "
                            + SLEEP_CPU_LIMIT
                            + "%"
            );

        } catch (IOException e) {
            AgentLog.error(
                    "Ошибка ограничения производительности процессора: "
                            + safeMessage(e)
            );
        }
    }

    private void restoreCpuAfterWake() {
        try {
            setCpuLimit(NORMAL_CPU_LIMIT);

            AgentLog.success(
                    "Максимальная производительность процессора восстановлена до "
                            + NORMAL_CPU_LIMIT
                            + "%"
            );

        } catch (IOException e) {
            AgentLog.error(
                    "Ошибка восстановления производительности процессора: "
                            + safeMessage(e)
            );
        }
    }

    private void setCpuLimit(
            int percent) throws IOException {

        shellCommandService.run(
                "powercfg /SETACVALUEINDEX "
                        + "SCHEME_CURRENT SUB_PROCESSOR PROCTHROTTLEMAX "
                        + percent
        );

        shellCommandService.run(
                "powercfg /SETDCVALUEINDEX "
                        + "SCHEME_CURRENT SUB_PROCESSOR PROCTHROTTLEMAX "
                        + percent
        );

        shellCommandService.run(
                "powercfg /SETACTIVE SCHEME_CURRENT"
        );
    }

    private void stopVideoStream() {
        try {
            if (videoStreamService == null) {
                AgentLog.info(
                        "Видеосервис отключён конфигурацией"
                );
                return;
            }

            if (videoStreamService.isRunning()) {
                videoStreamService.stop();
            }

        } catch (VideoStreamException e) {
            AgentLog.error(
                    "Ошибка остановки видеопотока: "
                            + safeMessage(e),
                    e
            );
        }
    }

    private void startVideoStream() {
        try {
            if (videoStreamService == null) {
                AgentLog.info(
                        "Видеосервис отключён конфигурацией"
                );
                return;
            }

            if (!videoStreamService.isRunning()) {
                videoStreamService.start();
            }

        } catch (VideoStreamException e) {
            AgentLog.error(
                    "Ошибка запуска видеопотока: "
                            + safeMessage(e),
                    e
            );
        }
    }

    private String safeMessage(Exception exception) {
        String message = exception.getMessage();

        return message == null || message.isBlank()
                ? exception.getClass().getSimpleName()
                : message;
    }
}