package com.agent.video.signalling;

import com.agent.logging.AgentLog;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import java.net.URI;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;

/**
 * Connects each backend-approved viewer to GStreamer's loopback signalling endpoint.
 * The backend remains responsible for authorizing viewers and their lifetimes.
 */
public final class LocalWebRtcSignallingBridge {

    private static final long RETRY_DELAY_MS = 750;
    private final URI localSignallingUri;
    private final BiConsumer<String, String> outboundToBackend;
    private final Map<String, ViewerConnection> clients = new ConcurrentHashMap<>();
    private final ScheduledExecutorService retryExecutor;

    public LocalWebRtcSignallingBridge(int signallingPort,
                                       BiConsumer<String, String> outboundToBackend) {
        if (signallingPort < 1 || signallingPort > 65535) {
            throw new IllegalArgumentException("Invalid signalling port");
        }
        if (outboundToBackend == null) {
            throw new IllegalArgumentException("outboundToBackend must not be null");
        }
        this.localSignallingUri = URI.create("ws://127.0.0.1:" + signallingPort);
        this.outboundToBackend = outboundToBackend;
        ThreadFactory factory = runnable -> {
            Thread thread = new Thread(runnable, "local-webrtc-signalling-retry");
            thread.setDaemon(true);
            return thread;
        };
        this.retryExecutor = Executors.newSingleThreadScheduledExecutor(factory);
    }

    /** Opens or replaces the signalling connection for one backend-approved viewer. */
    public void open(String viewerId) {
        validateViewerId(viewerId);
        ViewerConnection connection = new ViewerConnection(viewerId);
        ViewerConnection previous = clients.put(viewerId, connection);
        if (previous != null) {
            previous.stop();
        }
        connection.connect();
    }

    /** Forwards raw GStreamer protocol JSON for a backend-approved viewer. */
    public boolean send(String viewerId, String payload) {
        validateViewerId(viewerId);
        if (payload == null || payload.isBlank()) {
            return false;
        }
        ViewerConnection connection = clients.get(viewerId);
        if (connection == null || connection.cancelled.get()) {
            return false;
        }
        LocalClient client = connection.client;
        if (client == null || !client.isOpen()) {
            return false;
        }
        try {
            client.send(payload);
            return true;
        } catch (RuntimeException e) {
            AgentLog.warn("Ошибка отправки WebRTC signalling для зрителя");
            return false;
        }
    }

    public void close(String viewerId) {
        validateViewerId(viewerId);
        ViewerConnection connection = clients.remove(viewerId);
        if (connection != null) {
            connection.stop();
        }
    }

    /** Called on backend disconnect, agent shutdown or video stop. */
    public void closeAll() {
        for (Map.Entry<String, ViewerConnection> entry : clients.entrySet()) {
            if (clients.remove(entry.getKey(), entry.getValue())) {
                entry.getValue().stop();
            }
        }
    }

    private void validateViewerId(String viewerId) {
        if (viewerId == null || viewerId.isBlank() || viewerId.length() > 128) {
            throw new IllegalArgumentException("Invalid viewerId");
        }
    }

    private final class ViewerConnection {
        private final String viewerId;
        private final AtomicBoolean cancelled = new AtomicBoolean(false);
        private volatile LocalClient client;

        private ViewerConnection(String viewerId) {
            this.viewerId = viewerId;
        }

        private synchronized void connect() {
            if (cancelled.get() || clients.get(viewerId) != this) {
                return;
            }
            LocalClient next = new LocalClient(this);
            client = next;
            try {
                next.connect();
            } catch (RuntimeException ex) {
                retry(next);
            }
        }

        private void retry(LocalClient failed) {
            if (cancelled.get() || clients.get(viewerId) != this || client != failed) {
                return;
            }
            try {
                retryExecutor.schedule(() -> {
                    synchronized (ViewerConnection.this) {
                        if (!cancelled.get() && clients.get(viewerId) == this && client == failed) {
                            connect();
                        }
                    }
                }, RETRY_DELAY_MS, TimeUnit.MILLISECONDS);
            } catch (RuntimeException ex) {
                AgentLog.warn("Не удалось запланировать повторное подключение WebRTC signalling");
            }
        }

        private synchronized void stop() {
            cancelled.set(true);
            LocalClient current = client;
            client = null;
            if (current != null) {
                current.close();
            }
        }
    }

    private final class LocalClient extends WebSocketClient {
        private final ViewerConnection owner;
        private final AtomicBoolean opened = new AtomicBoolean(false);

        private LocalClient(ViewerConnection owner) {
            super(localSignallingUri);
            this.owner = owner;
        }

        private boolean isCurrent() {
            return !owner.cancelled.get()
                    && clients.get(owner.viewerId) == owner
                    && owner.client == this;
        }

        @Override
        public void onOpen(ServerHandshake handshake) {
            if (!isCurrent()) {
                close();
                return;
            }
            opened.set(true);
            AgentLog.success("Локальный WebRTC signalling подключён");
        }

        @Override
        public void onMessage(String message) {
            if (!isCurrent()) {
                return;
            }
            try {
                outboundToBackend.accept(owner.viewerId, message);
            } catch (RuntimeException ex) {
                AgentLog.warn("Не удалось передать WebRTC signalling в backend");
                // Do not retry on a backend-forwarding failure: authorization may be gone.
                if (clients.remove(owner.viewerId, owner)) {
                    owner.stop();
                }
            }
        }

        @Override
        public void onClose(int code, String reason, boolean remote) {
            if (!isCurrent()) {
                return;
            }
            // Retry only connection failures (before WebSocket established).
            // An established channel closing must not silently create a new peer.
            if (!opened.get()) {
                owner.retry(this);
            } else {
                clients.remove(owner.viewerId, owner);
            }
        }

        @Override
        public void onError(Exception exception) {
            if (isCurrent()) {
                AgentLog.warn("Ошибка локального WebRTC signalling: "
                        + (exception == null ? "unknown" : exception.getClass().getSimpleName()));
            }
        }
    }
}
