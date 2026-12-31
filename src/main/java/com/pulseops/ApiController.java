package com.pulseops;

import java.net.URI;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
class ApiController {
    record NewMonitor(String name, String url, int intervalSeconds, int timeoutMs, int expectedStatus) {}

    private final JdbcClient db;
    ApiController(JdbcClient db) { this.db = db; }

    @PostMapping("/monitors")
    @ResponseStatus(HttpStatus.CREATED)
    void create(@RequestBody NewMonitor m) {
        if (m.name() == null || m.name().isBlank() || m.name().length() > 100 || !validUrl(m.url())
                || m.intervalSeconds() < 10 || m.timeoutMs() < 100 || m.timeoutMs() > 30000
                || m.expectedStatus() < 100 || m.expectedStatus() > 599)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid monitor");
        db.sql("INSERT INTO monitor(name,url,interval_seconds,timeout_ms,expected_status) VALUES(?,?,?,?,?)")
            .params(m.name(), m.url(), m.intervalSeconds(), m.timeoutMs(), m.expectedStatus()).update();
    }

    private boolean validUrl(String url) {
        try {
            var u = URI.create(url);
            return url.length() <= 500 && u.getHost() != null && u.getScheme().matches("https?");
        } catch (Exception e) { return false; }
    }

    @GetMapping("/monitors")
    List<Map<String, Object>> list() {
        var monitors = db.sql("SELECT id, name, url FROM monitor ORDER BY name").query().listOfRows();
        return monitors.stream().map(row -> {
            var out = new HashMap<>(row);
            var id = row.get("id");
            var latencies = db.sql("""
                SELECT latency_ms FROM check_result WHERE monitor_id=?
                AND checked_at > NOW(3) - INTERVAL 1 DAY ORDER BY latency_ms""")
                .param(id).query(Integer.class).list();
            out.put("p95", latencies.isEmpty() ? null
                : latencies.get((int) Math.ceil(latencies.size() * 0.95) - 1));
            out.put("uptime", db.sql("""
                SELECT AVG(ok)*100 AS u FROM check_result
                WHERE monitor_id=? AND checked_at > NOW(3) - INTERVAL 1 DAY""")
                .param(id).query().singleRow().get("u"));
            out.put("recent", db.sql("""
                SELECT ok, latency_ms, error FROM check_result
                WHERE monitor_id=? ORDER BY id DESC LIMIT 40""").param(id).query().listOfRows());
            return (Map<String, Object>) out;
        }).toList();
    }

    @GetMapping("/incidents")
    List<Map<String, Object>> incidents() {
        return db.sql("""
            SELECT m.name, i.cause, CAST(i.opened_at AS CHAR) AS opened, CAST(i.closed_at AS CHAR) AS closed
            FROM incident i JOIN monitor m ON m.id=i.monitor_id ORDER BY i.id DESC LIMIT 50""")
            .query().listOfRows();
    }

    @DeleteMapping("/monitors/{id}")
    void delete(@PathVariable long id) { db.sql("DELETE FROM monitor WHERE id=?").param(id).update(); }
}
