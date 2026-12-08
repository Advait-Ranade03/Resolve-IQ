# Database Operations Runbook

Audience: support engineers and database administrators. All production changes need an approved change record.

## Connection pool exhausted

Symptoms: applications report "remaining connection slots are reserved" or "Connection is not available, request timed out".

1. Count sessions per application with `SELECT application_name, state, count(*) FROM pg_stat_activity GROUP BY 1, 2`.
2. Look for many sessions in the state "idle in transaction". They point to code that does not close its transactions.
3. Ask the application owner to restart the affected service in a rolling fashion.
4. Compare the sum of all pool sizes with max_connections, which is 300 on the production cluster.
5. Raise a problem record if the same application causes it twice in one month.

## Slow queries

1. Find the statement in pg_stat_statements, ordered by mean execution time.
2. Run EXPLAIN (ANALYZE, BUFFERS) on the reporting replica, not on the primary.
3. Check whether table statistics are old. Running ANALYZE on the table is safe at any time.
4. Propose a new index through a change record and build it with CREATE INDEX CONCURRENTLY.

## Replication lag

A lag above 60 seconds on the reporting replica triggers an alert.

1. Check for long-running queries on the replica.
2. Check network throughput between the two data centres.
3. Inform the finance team if the lag lasts longer than 30 minutes, because their month-end reports read from the replica.
