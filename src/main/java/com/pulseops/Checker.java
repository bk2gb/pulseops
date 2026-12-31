package com.pulseops;

import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.concurrent.Executors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
class Checker {
    record Due(long id, String url, int timeoutMs, int expectedStatus) {}
    record State(int fails, int oks) {}

    private final JdbcClient db;
    private final TransactionTemplate tx;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(Checker.class);

    Checker(JdbcClient db, TransactionTemplate tx) { this.db = db; this.tx = tx; }

    @Scheduled(fixedDelay = 5000)
    void runDueChecks() {
        var due = db.sql("""
            SELECT id, url, timeout_ms, expected_status FROM monitor
            WHERE last_checked_at IS NULL
               OR last_checked_at <= NOW(3) - INTERVAL interval_seconds SECOND""")
            .query(Due.class).list();
        // close() waits for all checks, so runs never overlap
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            due.forEach(m -> pool.submit(() -> check(m)));
        }
    }

    private void check(Due m) {
        long start = System.nanoTime();
        Integer status = null;
        String error = null;
        try {
            var req = HttpRequest.newBuilder(URI.create(m.url()))
                .timeout(Duration.ofMillis(m.timeoutMs())).GET().build();
            status = http.send(req, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status != m.expectedStatus()) error = "HTTP " + status;
        } catch (HttpTimeoutException e) {
            error = "Timeout";
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        } catch (Exception e) {
            error = e.getClass().getSimpleName();
        }
        int latency = (int) ((System.nanoTime() - start) / 1_000_000);
        Integer code = status;
        String err = error;
        tx.executeWithoutResult(t -> record(m.id(), code, latency, err));
    }

    private void record(long id, Integer status, int latency, String error) {
        var state = db.sql("SELECT fails, oks FROM monitor WHERE id=? FOR UPDATE")
            .param(id).query(State.class).optional();
        if (state.isEmpty()) return; // deleted while being checked
        boolean open = db.sql("SELECT COUNT(*) FROM incident WHERE monitor_id=? AND closed_at IS NULL")
            .param(id).query(Integer.class).single() > 0;
        var r = IncidentRules.apply(state.get().fails(), state.get().oks(), open, error == null);

        db.sql("INSERT INTO check_result(monitor_id, ok, status_code, latency_ms, error) VALUES(?,?,?,?,?)")
            .params(id, error == null, status, latency, error).update();
        db.sql("UPDATE monitor SET fails=?, oks=?, last_checked_at=NOW(3) WHERE id=?")
            .params(r.fails(), r.oks(), id).update();
        log.info("Check monitor={} status={} latency={}ms result={}",
                id, status, latency, error == null ? "OK" : error);

        if (r.action() == IncidentRules.Action.OPEN) {
            var usual = db.sql("""
                SELECT COALESCE(ROUND(AVG(latency_ms)), -1) FROM check_result
                WHERE monitor_id=? AND ok AND checked_at > NOW(3) - INTERVAL 1 DAY""")
                .param(id).query(Integer.class).single();
            var cause = error + ", latency " + latency + " ms"
                + (usual < 0 ? " (no healthy baseline)" : " (healthy average " + usual + " ms)");
            db.sql("INSERT INTO incident(monitor_id, cause) VALUES(?,?)").params(id, cause).update();
            log.warn("Incident opened monitor={} cause={}", id, cause);
        } else if (r.action() == IncidentRules.Action.CLOSE) {
            db.sql("UPDATE incident SET closed_at=NOW(3) WHERE monitor_id=? AND closed_at IS NULL")
                .param(id).update();
            log.info("Incident closed monitor={}", id);
        }
    }
}
