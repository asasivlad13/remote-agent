package com.agent.control.service;

import com.agent.command.CommandHandler;
import com.agent.command.handler.KeyComboHandler;
import com.agent.command.handler.KeyPressHandler;
import com.agent.command.handler.KeyReleaseHandler;
import com.agent.command.handler.MouseClickHandler;
import com.agent.command.handler.MouseMoveHandler;
import com.agent.command.handler.MouseWheelHandler;
import com.agent.gamepad.service.VirtualGamepadService;
import com.agent.logging.AgentLog;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CommandDispatcher {

    private final Map<String, CommandHandler> handlers =
            new HashMap<>();

    private final PowerControlService powerControlService;
    private final FileCommandService fileCommandService;
    private final VirtualGamepadService virtualGamepadService;

    public CommandDispatcher(
            MouseControlService mouseControlService,
            KeyboardControlService keyboardControlService,
            PowerControlService powerControlService,
            FileCommandService fileCommandService,
            VirtualGamepadService virtualGamepadService) {

        this.powerControlService =
                powerControlService;
        this.fileCommandService =
                fileCommandService;
        this.virtualGamepadService =
                virtualGamepadService;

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

        CommandHandler handler =
                handlers.get(action);

        if (handler != null) {
            handler.handle(json);
            return;
        }

        dispatchLegacyCommand(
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

    private void dispatchLegacyCommand(
            String action,
            JsonNode json) throws Exception {

        switch (action) {
            case "GAMEPAD_CONNECT":
                virtualGamepadService.connect();
                break;

            case "GAMEPAD_STATE":
                virtualGamepadService.applyState(json);
                break;

            case "GAMEPAD_DISCONNECT":
                virtualGamepadService.disconnect();
                break;

            case "SOFT_SLEEP":
                powerControlService.activateSoftSleep();
                break;

            case "SOFT_WAKE":
                powerControlService.deactivateSoftSleep();
                break;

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