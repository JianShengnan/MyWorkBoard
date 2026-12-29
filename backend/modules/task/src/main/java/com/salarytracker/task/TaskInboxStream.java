package com.salarytracker.task;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Component
class TaskInboxStream {
    private static final long SSE_TIMEOUT_MS = 30L * 60L * 1000L;
    private static final int MAX_PER_USER = 8;

    private final Map<Long, CopyOnWriteArrayList<SseEmitter>> emitters = new ConcurrentHashMap<>();

    SseEmitter connect(long userId) {
        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        CopyOnWriteArrayList<SseEmitter> list = emitters.computeIfAbsent(userId, ignored -> new CopyOnWriteArrayList<>());
        while (list.size() >= MAX_PER_USER) {
            SseEmitter oldest = list.remove(0);
            try { oldest.complete(); } catch (Exception ignored) { }
        }
        list.add(emitter);
        Runnable cleanup = () -> remove(userId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(ignored -> cleanup.run());
        send(userId, emitter, "connected", Map.of("connected", true));
        return emitter;
    }

    void publish(long userId, TaskModels.InboxMessage message) {
        CopyOnWriteArrayList<SseEmitter> list = emitters.get(userId);
        if (list == null || list.isEmpty()) return;
        for (SseEmitter emitter : List.copyOf(list)) {
            send(userId, emitter, "message", message);
        }
    }

    @Scheduled(fixedDelay = 30000, initialDelay = 15000)
    void heartbeat() {
        for (Map.Entry<Long, CopyOnWriteArrayList<SseEmitter>> entry : emitters.entrySet()) {
            long userId = entry.getKey();
            for (SseEmitter emitter : List.copyOf(entry.getValue())) {
                send(userId, emitter, "heartbeat", Map.of("ok", true));
            }
        }
    }

    private void remove(long userId, SseEmitter emitter) {
        emitters.computeIfPresent(userId, (ignored, list) -> {
            list.remove(emitter);
            return list.isEmpty() ? null : list;
        });
    }

    private void send(long userId, SseEmitter emitter, String event, Object data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data));
        } catch (Exception exception) {
            remove(userId, emitter);
            try { emitter.complete(); } catch (Exception ignored) { }
        }
    }
}
