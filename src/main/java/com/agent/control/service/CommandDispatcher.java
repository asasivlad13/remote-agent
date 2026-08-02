package com.agent.control.service;

import com.agent.command.CommandHandler;
import com.agent.command.handler.FileCancelHandler;
import com.agent.command.handler.FileChunkHandler;
import com.agent.command.handler.FileDownloadHandler;
import com.agent.command.handler.FileEndHandler;
import com.agent.command.handler.FilePauseHandler;
import com.agent.command.handler.FileResumeHandler;
import com.agent.command.handler.FileStartHandler;
import com.agent.command.handler.GamepadConnectHandler;
import com.agent.command.handler.GamepadDisconnectHandler;
import com.agent.command.handler.GamepadStateHandler;
import com.agent.command.handler.KeyComboHandler;
import com.agent.command.handler.KeyPressHandler;
import com.agent.command.handler.KeyReleaseHandler;
import com.agent.command.handler.MouseClickHandler;
import com.agent.command.handler.MouseMoveHandler;
import com.agent.command.handler.MouseWheelHandler;
import com.agent.command.handler.SoftSleepHandler;
import com.agent.command.handler.SoftWakeHandler;
import com.agent.gamepad.service.VirtualGamepadService;
import com.agent.logging.AgentLog;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CommandDispatcher {

    private final Map<String, CommandHandler> handlers =
            new HashMap<>();

    public CommandDispatcher(
            MouseControlService mouseControlService,
            KeyboardControlService keyboardControlService,
            PowerControlService powerControlService,
            FileCommandService fileCommandService,
            VirtualGamepadService virtualGamepadService) {

        registerHandlers(
                List.of(
                        new MouseMoveHandler(mouseControlService),
                        new MouseClickHandler(mouseControlService),
                        new MouseWheelHandler(mouseControlService),

                        new KeyPressHandler(keyboardControlService),
                        new KeyReleaseHandler(keyboardControlService),
                        new KeyComboHandler(keyboardControlService),

                        new GamepadConnectHandler(virtualGamepadService),
                        new GamepadStateHandler(virtualGamepadService),
                        new GamepadDisconnectHandler(virtualGamepadService),

                        new SoftSleepHandler(powerControlService),
                        new SoftWakeHandler(powerControlService),

                        new FileStartHandler(fileCommandService),
                        new FileChunkHandler(fileCommandService),
                        new FileEndHandler(fileCommandService),
                        new FileDownloadHandler(fileCommandService),
                        new FilePauseHandler(fileCommandService),
                        new FileResumeHandler(fileCommandService),
                        new FileCancelHandler(fileCommandService)
                )
        );

        AgentLog.info(
                "Зарегистрировано обработчиков команд: "
                        + handlers.size()
        );
    }

    public void dispatch(
            String action,
            JsonNode json) throws Exception {

        if (action == null || action.isBlank()) {
            AgentLog.warn(
                    "Получена команда без названия действия"
            );
            return;
        }

        CommandHandler handler =
                handlers.get(action);

        if (handler == null) {
            AgentLog.warn(
                    "Неизвестная команда агента: "
                            + action
            );
            return;
        }

        handler.handle(json);
    }

    private void registerHandlers(
            List<CommandHandler> commandHandlers) {

        for (CommandHandler handler : commandHandlers) {
            String action = handler.getAction();

            if (action == null || action.isBlank()) {
                throw new IllegalArgumentException(
                        "Обработчик команды содержит пустое действие"
                );
            }

            CommandHandler previousHandler =
                    handlers.put(action, handler);

            if (previousHandler != null) {
                throw new IllegalStateException(
                        "Для команды уже зарегистрирован обработчик: "
                                + action
                );
            }
        }
    }
}