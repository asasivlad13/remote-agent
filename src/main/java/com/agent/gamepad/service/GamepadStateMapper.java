package com.agent.gamepad.service;

import com.agent.exception.AgentProtocolException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

public class GamepadStateMapper {

    private final ObjectMapper objectMapper;

    public GamepadStateMapper() {
        this(
                new ObjectMapper()
        );
    }

    public GamepadStateMapper(
            ObjectMapper objectMapper) {

        if (objectMapper == null) {
            throw new IllegalArgumentException(
                    "ObjectMapper не должен быть null"
            );
        }

        this.objectMapper =
                objectMapper;
    }

    public String toJson(
            JsonNode json) {

        validateState(json);

        try {
            Map<String, Object> state =
                    new LinkedHashMap<>();

            state.put("type", "state");

            state.put("lx", getDouble(json, "lx"));
            state.put("ly", getDouble(json, "ly"));
            state.put("rx", getDouble(json, "rx"));
            state.put("ry", getDouble(json, "ry"));

            state.put("lt", getDouble(json, "lt"));
            state.put("rt", getDouble(json, "rt"));

            state.put("a", getBoolean(json, "a"));
            state.put("b", getBoolean(json, "b"));
            state.put("x", getBoolean(json, "x"));
            state.put("y", getBoolean(json, "y"));

            state.put("lb", getBoolean(json, "lb"));
            state.put("rb", getBoolean(json, "rb"));

            state.put(
                    "back",
                    getBoolean(json, "back")
            );
            state.put(
                    "start",
                    getBoolean(json, "start")
            );
            state.put(
                    "guide",
                    getBoolean(json, "guide")
            );

            state.put("ls", getBoolean(json, "ls"));
            state.put("rs", getBoolean(json, "rs"));

            state.put(
                    "dpadUp",
                    getBoolean(json, "dpadUp")
            );
            state.put(
                    "dpadDown",
                    getBoolean(json, "dpadDown")
            );
            state.put(
                    "dpadLeft",
                    getBoolean(json, "dpadLeft")
            );
            state.put(
                    "dpadRight",
                    getBoolean(json, "dpadRight")
            );

            return objectMapper
                    .writeValueAsString(state);

        } catch (AgentProtocolException e) {
            throw e;

        } catch (Exception e) {
            throw new AgentProtocolException(
                    "Не удалось преобразовать состояние геймпада",
                    e
            );
        }
    }

    private void validateState(
            JsonNode json) {

        if (json == null
                || !json.isObject()) {

            throw new AgentProtocolException(
                    "Команда GAMEPAD_STATE должна содержать JSON-объект"
            );
        }
    }

    private double getDouble(
            JsonNode json,
            String field) {

        JsonNode node =
                json.get(field);

        if (node == null
                || node.isNull()) {

            return 0.0;
        }

        if (!node.isNumber()) {
            throw new AgentProtocolException(
                    "Поле состояния геймпада "
                            + field
                            + " должно содержать число"
            );
        }

        return node.asDouble();
    }

    private boolean getBoolean(
            JsonNode json,
            String field) {

        JsonNode node =
                json.get(field);

        if (node == null
                || node.isNull()) {

            return false;
        }

        if (!node.isBoolean()) {
            throw new AgentProtocolException(
                    "Поле состояния геймпада "
                            + field
                            + " должно содержать boolean"
            );
        }

        return node.asBoolean();
    }
}