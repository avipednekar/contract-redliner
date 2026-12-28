package com.redliner.comparison;

import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@Component
public class SseBroadcaster {

    private final Map<UUID, CopyOnWriteArrayList<SseEmitter>> emitters = new ConcurrentHashMap<>();

    public SseEmitter subscribe(UUID runId, ComparisonDtos.ProgressEvent initialSnapshot) {
        SseEmitter emitter = new SseEmitter(10 * 60 * 1000L);
        emitters.computeIfAbsent(runId, k -> new CopyOnWriteArrayList<>()).add(emitter);

        Runnable cleanup = () -> remove(runId, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(cleanup);
        emitter.onError(e -> cleanup.run());

        try {
            emitter.send(SseEmitter.event().name("progress").data(initialSnapshot));
            if (initialSnapshot.status() == ComparisonStatus.COMPLETED
                    || initialSnapshot.status() == ComparisonStatus.FAILED) {
                emitter.complete();
            }
        } catch (IOException e) {
            cleanup.run();
        }
        return emitter;
    }

    public void publish(UUID runId, ComparisonDtos.ProgressEvent event) {
        List<SseEmitter> list = emitters.get(runId);
        if (list == null || list.isEmpty()) return;

        boolean terminal = event.status() == ComparisonStatus.COMPLETED
                || event.status() == ComparisonStatus.FAILED;

        for (SseEmitter emitter : list) {
            try {
                emitter.send(SseEmitter.event().name("progress").data(event));
                if (terminal) {
                    emitter.complete();
                }
            } catch (Exception e) {
                remove(runId, emitter);
            }
        }
        if (terminal) {
            emitters.remove(runId);
        }
    }

    private void remove(UUID runId, SseEmitter emitter) {
        List<SseEmitter> list = emitters.get(runId);
        if (list != null) {
            list.remove(emitter);
            if (list.isEmpty()) {
                emitters.remove(runId);
            }
        }
    }
}
