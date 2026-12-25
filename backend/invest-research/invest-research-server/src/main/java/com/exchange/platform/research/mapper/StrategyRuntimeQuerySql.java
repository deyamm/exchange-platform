package com.exchange.platform.research.mapper;

import java.util.Map;

/** Fixed SQL shapes are the only interpolated SQL; caller values remain bound MyBatis parameters. */
public final class StrategyRuntimeQuerySql {
    private static final String COMMON = "i.id AS instance_id,i.strategy_id,i.version_id,i.version,"
        + "i.environment,i.execution_object_id,i.environment_attempt_id,";
    private static final String FILTER = "<where>"
        + "<if test='query.strategyId != null'> AND i.strategy_id=#{query.strategyId}</if>"
        + "<if test='query.version != null'> AND i.version=#{query.version}</if>"
        + "<if test='query.instanceId != null'> AND i.id=#{query.instanceId}</if>";

    /** Provider-only utility with no mutable state. */
    private StrategyRuntimeQuerySql() {
    }

    /** Small original projections, with deliberately nullable non-applicable fields. */
    private static Shape shape(Map<String, Object> parameters) {
        String kind = (String) parameters.get("kind");
        return switch (kind) {
            case "instances" -> new Shape("research_strategy_instance i", "i", "i.created_at",
                "NULL AS event_id,NULL AS event_type,NULL AS logical_time,NULL AS attempt_no,"
                + "NULL AS attempt_count,NULL AS run_id,NULL AS decision_id,NULL AS finished_at");
            case "events" -> new Shape("research_strategy_event t JOIN research_strategy_instance i ON i.id=t.instance_id", "t", "t.created_at",
                "t.id AS event_id,t.event_type,t.logical_time,NULL AS attempt_no,t.attempt_count,"
                + "t.current_attempt_id AS run_id,d.id AS decision_id,NULL AS finished_at");
            case "runs" -> new Shape("research_strategy_run t JOIN research_strategy_event e ON e.id=t.event_id "
                + "JOIN research_strategy_instance i ON i.id=e.instance_id", "t", "t.started_at",
                "e.id AS event_id,e.event_type,e.logical_time,t.attempt_no,NULL AS attempt_count,"
                + "t.id AS run_id,d.id AS decision_id,t.finished_at");
            case "decisions" -> new Shape("research_strategy_decision t JOIN research_strategy_event e ON e.id=t.event_id "
                + "JOIN research_strategy_instance i ON i.id=t.instance_id", "t", "t.committed_at",
                "e.id AS event_id,e.event_type,e.logical_time,NULL AS attempt_no,NULL AS attempt_count,"
                + "t.run_id,t.id AS decision_id,t.committed_at AS finished_at");
            default -> throw new IllegalArgumentException("Unsupported runtime record kind");
        };
    }

    /** Original timestamp is explicit per fact kind, with an id tiebreaker for equal timestamps. */
    public static String page(Map<String, Object> parameters) {
        Shape shape = shape(parameters);
        return "<script>SELECT " + projection(shape) + " FROM " + tables(parameters, shape) + filter(parameters, shape)
            + " ORDER BY " + shape.time() + " DESC," + shape.alias() + ".id DESC"
            + " LIMIT #{query.pageSize} OFFSET #{query.offset}</script>";
    }

    /** Identity lookup has the same projection semantics as its list row. */
    public static String one(Map<String, Object> parameters) {
        Shape shape = shape(parameters);
        return "SELECT " + projection(shape) + " FROM " + tables(parameters, shape)
            + " WHERE " + shape.alias() + ".id=#{id}";
    }

    /** Unique joins ensure count is one per original fact. */
    public static String count(Map<String, Object> parameters) {
        Shape shape = shape(parameters);
        return "<script>SELECT COUNT(*) FROM " + shape.tables() + filter(parameters, shape) + "</script>";
    }

    /** Overview status counts use the same scoped/time predicates as pagination. */
    public static String counts(Map<String, Object> parameters) {
        Shape shape = shape(parameters);
        return "<script>SELECT " + shape.alias() + ".status AS status,COUNT(*) AS total FROM "
            + shape.tables() + filter(parameters, shape) + " GROUP BY " + shape.alias() + ".status</script>";
    }

    /** The decision join is unique by event/run and never selects its large result. */
    private static String tables(Map<String, Object> parameters, Shape shape) {
        return switch ((String) parameters.get("kind")) {
            case "events" -> shape.tables() + " LEFT JOIN research_strategy_decision d ON d.event_id=t.id";
            case "runs" -> shape.tables() + " LEFT JOIN research_strategy_decision d ON d.run_id=t.id";
            default -> shape.tables();
        };
    }

    /** No arbitrary column/table/sort string can enter this projection. */
    private static String projection(Shape shape) {
        return shape.alias() + ".id," + COMMON + shape.alias() + ".status," + shape.time() + " AS recorded_at," + shape.fields();
    }

    /** Instances have no eventId; the service rejects that combination rather than silently ignoring it. */
    private static String filter(Map<String, Object> parameters, Shape shape) {
        String eventColumn = "events".equals(parameters.get("kind")) ? "t.id" : "e.id";
        return FILTER
            + ("instances".equals(parameters.get("kind")) ? "" : "<if test='query.eventId != null'> AND " + eventColumn + "=#{query.eventId}</if>")
            + "<if test='query.status != null'> AND " + shape.alias() + ".status=#{query.status}</if>"
            + "<if test='query.from != null'> AND " + shape.time() + " &gt;= #{query.from}</if>"
            + "<if test='query.until != null'> AND " + shape.time() + " &lt; #{query.until}</if></where>";
    }

    /** SQL syntax is entirely repository-owned. */
    private record Shape(String tables, String alias, String time, String fields) {
    }
}
