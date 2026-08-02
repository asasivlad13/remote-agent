package com.agent.network.client;

import com.agent.app.AgentRuntimeContext;
import com.agent.app.AgentRuntimeFactory;
import com.agent.video.VideoStreamService;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;

public class AgentWebSocketClient extends WebSocketClient {

    private final AgentRuntimeFactory runtimeFactory;

    private AgentRuntimeContext runtimeContext;

    public AgentWebSocketClient(
            String serverUrl,
            String pcName,
            String macAddress,
            String token,
            String webrtcUrl,
            String streamName,
            VideoStreamService videoStreamService) {

        super(URI.create(serverUrl));

        this.runtimeFactory = new AgentRuntimeFactory(
                pcName,
                macAddress,
                token,
                webrtcUrl,
                streamName,
                videoStreamService
        );
    }

    @Override
    public void onOpen(ServerHandshake handshake) {
        System.out.println(
                "✓ Connected to WebSocket server"
        );

        try {
            runtimeContext = runtimeFactory.create(this);

            System.out.println(
                    "✓ Agent runtime initialized"
            );

        } catch (Exception e) {
            System.err.println(
                    "✗ Failed to initialize agent runtime: "
                            + e.getMessage()
            );
            e.printStackTrace();

            close();
        }
    }

    @Override
    public void onMessage(String message) {
        AgentRuntimeContext context = runtimeContext;

        if (context == null) {
            System.err.println(
                    "✗ Agent runtime is not initialized"
            );
            return;
        }

        context.handleMessage(message);
    }

    @Override
    public void onClose(
            int code,
            String reason,
            boolean remote) {

        System.out.println(
                "✗ WebSocket connection closed: "
                        + reason
        );

        shutdownRuntime();
    }

    @Override
    public void onError(Exception exception) {
        System.err.println(
                "✗ WebSocket error: "
                        + exception.getMessage()
        );

        exception.printStackTrace();
    }

    private void shutdownRuntime() {
        AgentRuntimeContext context = runtimeContext;

        runtimeContext = null;

        if (context != null) {
            context.shutdown();
        }
    }
}