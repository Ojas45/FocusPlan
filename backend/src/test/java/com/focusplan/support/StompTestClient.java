package com.focusplan.support;

import java.lang.reflect.Type;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

/** A STOMP client for tests: collects every message received on its subscriptions, and any ERROR frame. */
public final class StompTestClient implements AutoCloseable {

    private final StompSession session;
    private final BlockingQueue<Map<String, Object>> messages = new LinkedBlockingQueue<>();
    private final BlockingQueue<String> errors = new LinkedBlockingQueue<>();

    private StompTestClient(StompSession session) {
        this.session = session;
    }

    /** Connects to {@code /ws}; {@code bearer} may be null to connect without a token. */
    public static StompTestClient connect(int port, String bearer, BlockingQueue<String> connectErrors) throws Exception {
        WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
        client.setMessageConverter(new JacksonJsonMessageConverter());
        StompHeaders headers = new StompHeaders();
        if (bearer != null) headers.add("Authorization", bearer);
        StompTestClient[] holder = new StompTestClient[1];
        StompSession session = client.connectAsync("ws://localhost:" + port + "/ws", new WebSocketHttpHeaders(), headers,
                new StompSessionHandlerAdapter() {
                    @Override
                    public void handleFrame(StompHeaders h, Object payload) {
                        String message = h.getFirst("message");
                        (holder[0] != null ? holder[0].errors : connectErrors).add(message == null ? "error" : message);
                    }

                    @Override
                    public void handleTransportError(StompSession s, Throwable e) {
                        (holder[0] != null ? holder[0].errors : connectErrors).add("transport: " + e.getMessage());
                    }

                    @Override
                    public void handleException(StompSession s, StompCommand c, StompHeaders h, byte[] p, Throwable e) {
                        (holder[0] != null ? holder[0].errors : connectErrors).add("exception: " + e.getMessage());
                    }
                }).get(5, TimeUnit.SECONDS);
        holder[0] = new StompTestClient(session);
        return holder[0];
    }

    public void subscribe(String destination) {
        session.subscribe(destination, new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return Map.class;
            }

            @Override
            @SuppressWarnings("unchecked")
            public void handleFrame(StompHeaders headers, Object payload) {
                messages.add((Map<String, Object>) payload);
            }
        });
    }

    public void send(String destination, Object payload) {
        session.send(destination, payload);
    }

    /** The next message matching {@code filter} within the timeout (others are dropped), or fails. */
    public Map<String, Object> await(Predicate<Map<String, Object>> filter, Duration timeout) throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (true) {
            long left = deadline - System.nanoTime();
            Map<String, Object> m = left <= 0 ? null : messages.poll(left, TimeUnit.NANOSECONDS);
            if (m == null) throw new AssertionError("No matching STOMP message within " + timeout);
            if (filter.test(m)) return m;
        }
    }

    public Map<String, Object> await(String type) throws InterruptedException {
        return await(m -> type.equals(m.get("type")), Duration.ofSeconds(5));
    }

    public String awaitError() throws InterruptedException {
        String e = errors.poll(5, TimeUnit.SECONDS);
        if (e == null) throw new AssertionError("No STOMP error within 5s");
        return e;
    }

    public boolean isConnected() {
        return session.isConnected();
    }

    @Override
    public void close() {
        try {
            if (session.isConnected()) session.disconnect();
        } catch (RuntimeException alreadyClosedByServer) {
            // e.g. after an ERROR frame
        }
    }
}
