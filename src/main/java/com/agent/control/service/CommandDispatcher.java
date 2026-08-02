package com.agent.control.service;

import com.agent.command.CommandHandler;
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

    private final FileCommandService fileCommandService;

    public CommandDispatcher(
            MouseControlService mouseControlService,
            KeyboardControlService keyboardControlService,
            PowerControlService powerControlService,
            FileCommandService fileCommandService,
            VirtualGamepadService virtualGamepadService) {

        this.fileCommandService = fileCommandService;

        registerHandlers(
                List.of(
                        new MouseMoveHandler(
                                mouseControlService
                        ),
                        new MouseClickHandler(
                                mouseControlService
                        ),
                        new MouseWheelHandler(
                                mouseControlService
                        ),
                        new KeyPressHandler(
                                keyboardControlService
                        ),
                        new KeyReleaseHandler(
                                keyboardControlService
                        ),
                        new KeyComboHandler(
                                keyboardControlService
                        ),
                        new GamepadConnectHandler(
                                virtualGamepadService
                        ),
                        new GamepadStateHandler(
                                virtualGamepadService
                        ),
                        new GamepadDisconnectHandler(
                                virtualGamepadService
                        ),
                        new SoftSleepHandler(
                                powerControlService
                        ),
                        new SoftWakeHandler(
                                powerControlService
                        )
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

        CommandHandler handler = handlers.get(action);

        if (handler != null) {
            handler.handle(json);
            return;
        }

        dispatchFileCommand(
                action,
                json
        );
    }

    private void registerHandlers(
            List<CommandHandler> commandHandlers) {

        for (CommandHandler handler : commandHandlers) {
            String action = handler.getAction();

            if (handlers.containsKey(action)) {
                AgentLog.warn(
                        "Обработчик команды уже зарегистрирован: "
                                + action
                );
            }

            handlers.put(
                    action,
                    handler
            );
        }
    }

    private void dispatchFileCommand(
            String action,
            JsonNode json) throws Exception {

        switch (action) {
            case "FILE_START":
                fileCommandService.handleFileStart(json);
                break;

            case "FILE_CHUNK":
                fileCommandService.handleFileChunk(json);
                break;

            case "FILE_END":
                fileCommandService.handleFileEnd(json);
                break;

            case "FILE_DOWNLOAD":
                fileCommandService.handleFileDownload(json);
                break;

            case "FILE_PAUSE":
                fileCommandService.handleFilePause(json);
                break;

            case "FILE_RESUME":
                fileCommandService.handleFileResume(json);
                break;

            case "FILE_CANCEL":
                fileCommandService.handleFileCancel(json);
                break;

            default:
                AgentLog.warn(
                        "Неизвестная команда агента: "
                                + action
                );
                break;
        }
    }
}