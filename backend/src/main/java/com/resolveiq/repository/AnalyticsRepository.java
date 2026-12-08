package com.resolveiq.repository;

import com.resolveiq.dto.AnalyticsDtos.AiQuality;
import com.resolveiq.dto.AnalyticsDtos.Count;
import com.resolveiq.dto.AnalyticsDtos.DailyVolume;
import com.resolveiq.dto.AnalyticsDtos.DashboardResponse;
import com.resolveiq.dto.AnalyticsDtos.Totals;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Aggregation happens in PostgreSQL; only the finished numbers cross the network. Days are UTC days. */
@Repository
@RequiredArgsConstructor
public class AnalyticsRepository {

    private static final String OPEN = "status NOT IN ('RESOLVED', 'CLOSED')";
    private static final String OVERDUE = "(" + OPEN + " AND ((first_responded_at IS NULL AND response_due_at <= now())"
            + " OR (waiting_since IS NULL AND resolution_due_at <= now())))";
    private static final String IN_PERIOD = "created_at >= now() - make_interval(days => :days)";

    private final JdbcClient jdbc;

    public Totals totals(int days) {
        return jdbc.sql("""
                SELECT count(*) FILTER (WHERE %1$s) AS total,
                       count(*) FILTER (WHERE %1$s AND NOT %2$s) AS resolved,
                       count(*) FILTER (WHERE %2$s) AS open,
                       count(*) FILTER (WHERE %2$s AND priority = 'CRITICAL') AS critical_open,
                       count(*) FILTER (WHERE %3$s) AS overdue,
                       count(*) FILTER (WHERE %1$s AND (response_breached OR resolution_breached)) AS sla_breached,
                       avg(extract(epoch FROM resolved_at - created_at) / 60)
                           FILTER (WHERE %1$s AND resolved_at IS NOT NULL) AS avg_resolution,
                       avg(extract(epoch FROM first_responded_at - created_at) / 60)
                           FILTER (WHERE %1$s AND first_responded_at IS NOT NULL) AS avg_response
                FROM tickets
                """.formatted(IN_PERIOD, "(" + OPEN + ")", OVERDUE)).param("days", days)
                .query((rs, n) -> new Totals(rs.getLong("total"), rs.getLong("resolved"), rs.getLong("open"),
                        rs.getLong("critical_open"), rs.getLong("overdue"), rs.getLong("sla_breached"),
                        nullableDouble(rs, "avg_resolution"), nullableDouble(rs, "avg_response"))).single();
    }

    public List<Count> byDepartment(int days) {
        return jdbc.sql("""
                SELECT coalesce(d.name, 'No department') AS key, count(*) AS count
                FROM tickets t LEFT JOIN departments d ON d.id = t.department_id
                WHERE t.created_at >= now() - make_interval(days => :days)
                GROUP BY 1 ORDER BY 2 DESC, 1
                """).param("days", days).query(AnalyticsRepository::count).list();
    }

    public List<Count> byCategory(int days) {
        return groupBy("category", days);
    }

    public List<Count> byPriority(int days) {
        return groupBy("priority", days);
    }

    public List<Count> byStatus(int days) {
        return groupBy("status", days);
    }

    /** {@code column} only ever receives the literals above. */
    private List<Count> groupBy(String column, int days) {
        return jdbc.sql("SELECT %1$s AS key, count(*) AS count FROM tickets WHERE %2$s GROUP BY %1$s ORDER BY 2 DESC, 1"
                .formatted(column, IN_PERIOD)).param("days", days).query(AnalyticsRepository::count).list();
    }

    /** generate_series supplies the days on which nothing happened. */
    public List<DailyVolume> volume(int days) {
        return jdbc.sql("""
                WITH days AS (
                    SELECT generate_series((now() AT TIME ZONE 'UTC')::date - (:days - 1),
                                           (now() AT TIME ZONE 'UTC')::date, interval '1 day')::date AS day),
                created AS (
                    SELECT (created_at AT TIME ZONE 'UTC')::date AS day, count(*) AS n FROM tickets
                    WHERE created_at >= now() - make_interval(days => :days + 1) GROUP BY 1),
                resolved AS (
                    SELECT (resolved_at AT TIME ZONE 'UTC')::date AS day, count(*) AS n FROM tickets
                    WHERE resolved_at >= now() - make_interval(days => :days + 1) GROUP BY 1)
                SELECT d.day, coalesce(c.n, 0) AS created, coalesce(r.n, 0) AS resolved
                FROM days d LEFT JOIN created c USING (day) LEFT JOIN resolved r USING (day) ORDER BY d.day
                """).param("days", days).query((rs, n) -> new DailyVolume(rs.getObject("day", LocalDate.class),
                rs.getLong("created"), rs.getLong("resolved"))).list();
    }

    public AiQuality aiQuality(int days) {
        return jdbc.sql("""
                SELECT count(*) FILTER (WHERE status IN ('COMPLETED', 'FALLBACK')) AS generated,
                       count(*) FILTER (WHERE status = 'FALLBACK') AS fallback,
                       count(*) FILTER (WHERE decision = 'ACCEPTED') AS accepted,
                       count(*) FILTER (WHERE decision = 'EDITED') AS edited,
                       count(*) FILTER (WHERE decision = 'REJECTED') AS rejected,
                       count(*) FILTER (WHERE decision = 'ACCEPTED')::float8
                           / nullif(count(*) FILTER (WHERE decision <> 'PENDING'), 0) AS acceptance_rate,
                       avg(latency_ms) FILTER (WHERE status = 'COMPLETED') AS avg_latency
                FROM ai_recommendations WHERE %s
                """.formatted(IN_PERIOD)).param("days", days)
                .query((rs, n) -> new AiQuality(rs.getLong("generated"), rs.getLong("fallback"), rs.getLong("accepted"),
                        rs.getLong("edited"), rs.getLong("rejected"), nullableDouble(rs, "acceptance_rate"),
                        nullableDouble(rs, "avg_latency"))).single();
    }

    /** Null means no restriction on that column. */
    public DashboardResponse dashboard(UUID requesterId, UUID assigneeId) {
        return jdbc.sql("""
                SELECT count(*) FILTER (WHERE mine AND %1$s) AS open,
                       count(*) FILTER (WHERE mine AND status = 'IN_PROGRESS') AS in_progress,
                       count(*) FILTER (WHERE mine AND status = 'WAITING_FOR_USER') AS waiting,
                       count(*) FILTER (WHERE mine AND resolved_at >= now() - interval '30 days') AS resolved,
                       count(*) FILTER (WHERE mine AND %1$s AND priority = 'CRITICAL') AS critical,
                       count(*) FILTER (WHERE mine AND %2$s) AS overdue,
                       count(*) FILTER (WHERE %1$s AND assignee_id IS NULL) AS unassigned
                FROM (SELECT t.*, (cast(:requester AS uuid) IS NULL OR requester_id = :requester)
                              AND (cast(:assignee AS uuid) IS NULL OR assignee_id = :assignee) AS mine
                      FROM tickets t) scoped
                """.formatted(OPEN, OVERDUE))
                .param("requester", requesterId, java.sql.Types.OTHER).param("assignee", assigneeId, java.sql.Types.OTHER)
                .query((rs, n) -> new DashboardResponse(rs.getLong("open"), rs.getLong("in_progress"),
                        rs.getLong("waiting"), rs.getLong("resolved"), rs.getLong("critical"), rs.getLong("overdue"),
                        rs.getLong("unassigned"))).single();
    }

    private static Count count(ResultSet rs, int row) throws SQLException {
        return new Count(rs.getString("key"), rs.getLong("count"));
    }

    private static Double nullableDouble(ResultSet rs, String column) throws SQLException {
        double value = rs.getDouble(column);
        return rs.wasNull() ? null : value;
    }
}
