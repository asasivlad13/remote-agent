package com.agent.gamepad.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

public class GamepadStateMapper {

    private final ObjectMapper objectMapper;

    public GamepadStateMapper() {
        this(new ObjectMapper());
    }

    public GamepadStateMapper(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String toJson(JsonNode json) throws Exception {
        Map<String, Object> state = new LinkedHashMap<>();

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

        state.put("back", getBoolean(json, "back"));
        state.put("start", getBoolean(json, "start"));
        state.put("guide", getBoolean(json, "guide"));

        state.put("ls", getBoolean(json, "ls"));
        state.put("rs", getBoolean(json, "rs"));

        state.put("dpadUp", getBoolean(json, "dpadUp"));
        state.put("dpadDown", getBoolean(json, "dpadDown"));
        state.put("dpadLeft", getBoolean(json, "dpadLeft"));
        state.put("dpadRight", getBoolean(json, "dpadRight"));

        return objectMapper.writeValueAsString(state);
    }

    private double getDouble(JsonNode json, String field) {
        return json.has(field) && json.get(field).isNumber()
                ? json.get(field).asDouble()
                : 0.0;
    }

    private boolean getBoolean(JsonNode json, String field) {
        return json.has(field) && json.get(field).asBoolean(false);
    }
}