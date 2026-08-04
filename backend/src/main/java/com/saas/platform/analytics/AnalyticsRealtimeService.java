package com.saas.platform.analytics;

import com.saas.platform.analytics.AnalyticsDtos.OverviewStats;
import com.saas.platform.analytics.AnalyticsDtos.RealtimeTick;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Backs the "Real-Time Dashboard" feature: each open SSE connection gets a
 * periodic push of a fresh {@link OverviewStats} snapshot for the tenant and
 * date range it subscribed with, computed the same way the REST /overview
 * endpoint computes it (no separate/duplicated data path).
 *
 * A small shared scheduler thread pool backs every open connection rather
 * than spinning up one thread per subscriber, since dashboards are typically
 * left open in a background tab for a long time.
 */
@Service
public class AnalyticsRealtimeService {

    /** How often a live snapshot is pushed down each open connection. */
    private static final long TICK_MS = 15_000;

    private final AnalyticsService analyticsService;

    private final ScheduledExecutorService scheduler = Executors.newScheduledThreadPool(4, runnable -> {
        Thread thread = new Thread(runnable, "analytics-sse");
        thread.setDaemon(true);
        return thread;
    });

    public AnalyticsRealtimeService(AnalyticsService analyticsService) {
        this.analyticsService = analyticsService;
    }

    public SseEmitter subscribe(String tenantId, AnalyticsDateRange range) {
        // No timeout: the client controls the connection lifetime (tab close / explicit disconnect).
        SseEmitter emitter = new SseEmitter(0L);
        AtomicBoolean active = new AtomicBoolean(true);

        ScheduledFuture<?> future = scheduler.scheduleAtFixedRate(() -> {
            if (!active.get()) return;
            try {
                OverviewStats snapshot = analyticsService.getOverview(tenantId, range);
                emitter.send(SseEmitter.event()
                    .name("update")
                    .data(new RealtimeTick(Instant.now(), snapshot)));
            } catch (Exception e) {
                active.set(false);
                emitter.completeWithError(e);
            }
        }, 0, TICK_MS, TimeUnit.MILLISECONDS);

        Runnable cleanup = () -> {
            active.set(false);
            future.cancel(true);
        };
        emitter.onCompletion(cleanup);
        emitter.onTimeout(() -> {
            cleanup.run();
            emitter.complete();
        });
        emitter.onError(ex -> cleanup.run());

        return emitter;
    }

    @PreDestroy
    public void shutdown() {
        scheduler.shutdownNow();
    }
}
