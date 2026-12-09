package com.agent.video.signalling;

import org.java_websocket.WebSocket;
import org.java_websocket.handshake.ClientHandshake;
import org.java_websocket.server.WebSocketServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class LocalWebRtcSignallingBridgeTests {

    private static final String WELCOME = "{\"type\":\"welcome\"}";
    private static final String SIGNAL = "{\"type\":\"list\"}";

    private final BlockingQueue<Forwarded> forwarded =
            new LinkedBlockingQueue<>();

    private TestSignallingServer server;
    private LocalWebRtcSignallingBridge bridge;

    @AfterEach
    void tearDown() throws Exception {
        try {
            if (bridge != null) {
                bridge.closeAll();
            }
        } finally {
            if (server != null) {
                server.stop(2000);
            }
        }
    }

    @Test
    void closingViewerPreservesIndependentConnection()
            throws Exception {
        startServer(0);
        createBridge(server.getPort());

        WebSocket first = openViewer("first");
        WebSocket second = openViewer("second");

        assertTrue(bridge.send("first", SIGNAL));

        Received initial = await(server.received);

        assertSame(first, initial.peer());
        assertEquals(SIGNAL, initial.payload());

        bridge.close("first");

        assertSame(first, await(server.closed));
        assertFalse(bridge.send("first", SIGNAL));

        assertTrue(bridge.send("second", SIGNAL));

        Received remaining = await(server.received);

        assertSame(second, remaining.peer());
        assertEquals(SIGNAL, remaining.payload());

        second.send(SIGNAL);

        assertEquals(
                new Forwarded("second", SIGNAL),
                await(forwarded)
        );

        assertTrue(second.isOpen());
        assertNull(server.closed.poll(
                500, TimeUnit.MILLISECONDS
        ));
    }

    @Test
    void replacingViewerClosesPreviousConnection()
            throws Exception {
        startServer(0);
        createBridge(server.getPort());

        WebSocket previous = openViewer("viewer");
        WebSocket replacement = openViewer("viewer");

        assertNotSame(previous, replacement);
        assertSame(previous, await(server.closed));

        assertTrue(bridge.send("viewer", SIGNAL));

        Received message = await(server.received);

        assertSame(replacement, message.peer());
        assertEquals(SIGNAL, message.payload());

        assertTrue(replacement.isOpen());
    }

    @Test
    void closeAllRemovesConnectionsAndAllowsNewViewer()
            throws Exception {
        startServer(0);
        createBridge(server.getPort());

        WebSocket first = openViewer("first");
        WebSocket second = openViewer("second");

        bridge.closeAll();

        WebSocket closedFirst = await(server.closed);
        WebSocket closedSecond = await(server.closed);

        assertEquals(
                Set.of(first, second),
                Set.of(closedFirst, closedSecond)
        );

        assertFalse(bridge.send("first", SIGNAL));
        assertFalse(bridge.send("second", SIGNAL));

        WebSocket newViewer = openViewer("new-viewer");

        assertTrue(bridge.send("new-viewer", SIGNAL));

        Received message = await(server.received);

        assertSame(newViewer, message.peer());
        assertEquals(SIGNAL, message.payload());
    }

    @Test
    void cancelledViewerCannotReconnectWhenServerBecomesAvailable()
            throws Exception {
        int port = availablePort();

        createBridge(port);

        bridge.open("cancelled");
        bridge.open("active");

        Thread.sleep(1000);

        bridge.close("cancelled");

        assertFalse(bridge.send("cancelled", SIGNAL));

        startServer(port);

        WebSocket active = await(server.opened);

        assertEquals(
                new Forwarded("active", WELCOME),
                await(forwarded)
        );

        assertNull(server.opened.poll(
                2500, TimeUnit.MILLISECONDS
        ));

        assertFalse(bridge.send("cancelled", SIGNAL));
        assertTrue(bridge.send("active", SIGNAL));

        Received message = await(server.received);

        assertSame(active, message.peer());
        assertEquals(SIGNAL, message.payload());
    }

    private void startServer(int port) throws Exception {
        server = new TestSignallingServer(port);
        server.start();

        assertTrue(
                server.started.await(5, TimeUnit.SECONDS),
                "Local signalling server did not start"
        );

        assertNull(server.failure.get());
        assertTrue(server.getPort() > 0);
    }

    private void createBridge(int port) {
        bridge = new LocalWebRtcSignallingBridge(
                port,
                (viewerId, payload) -> forwarded.add(
                        new Forwarded(viewerId, payload)
                )
        );
    }

    private WebSocket openViewer(String viewerId)
            throws Exception {
        bridge.open(viewerId);

        WebSocket peer = await(server.opened);

        assertEquals(
                new Forwarded(viewerId, WELCOME),
                await(forwarded)
        );

        return peer;
    }

    private int availablePort() throws Exception {
        try (ServerSocket socket = new ServerSocket()) {
            socket.bind(
                    new InetSocketAddress("127.0.0.1", 0)
            );

            return socket.getLocalPort();
        }
    }

    private <T> T await(BlockingQueue<T> queue)
            throws InterruptedException {
        T value = queue.poll(8, TimeUnit.SECONDS);

        assertNotNull(value, "Expected event was not received");

        return value;
    }

    private record Forwarded(
            String viewerId,
            String payload
    ) {}

    private record Received(
            WebSocket peer,
            String payload
    ) {}

    private static final class TestSignallingServer
            extends WebSocketServer {

        private final CountDownLatch started =
                new CountDownLatch(1);

        private final AtomicReference<Exception> failure =
                new AtomicReference<>();

        private final BlockingQueue<WebSocket> opened =
                new LinkedBlockingQueue<>();

        private final BlockingQueue<WebSocket> closed =
                new LinkedBlockingQueue<>();

        private final BlockingQueue<Received> received =
                new LinkedBlockingQueue<>();

        private TestSignallingServer(int port) {
            super(new InetSocketAddress("127.0.0.1", port));
        }

        @Override
        public void onStart() {
            started.countDown();
        }

        @Override
        public void onOpen(
                WebSocket connection,
                ClientHandshake handshake
        ) {
            opened.add(connection);
            connection.send(WELCOME);
        }

        @Override
        public void onClose(
                WebSocket connection,
                int code,
                String reason,
                boolean remote
        ) {
            closed.add(connection);
        }

        @Override
        public void onMessage(
                WebSocket connection,
                String message
        ) {
            received.add(
                    new Received(connection, message)
            );
        }

        @Override
        public void onError(
                WebSocket connection,
                Exception exception
        ) {
            if (connection == null) {
                failure.compareAndSet(null, exception);
            }
        }
    }
}
