package com.exchange.platform.analytics.service.support;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.exchange.platform.analytics.api.support.MetricAggregationPolicy;
import com.exchange.platform.analytics.api.support.MetricUnitPolicy;
import com.exchange.platform.analytics.entity.AppMetric;
import com.exchange.platform.collection.api.response.execution.MetricDatasetExecutionView;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.collection.api.response.execution.DatasetTemporalMetadataView;

/** 将数据集时间事实和指标粗语义解析为只读能力与受控执行元数据。 */
public final class MetricCapabilityResolver {
    /** 纯解析工具不持有运行状态。 */
    private MetricCapabilityResolver() {
    }

    /** 聚合权限只有一个规则来源，周期按来源频率生成合法配对。 */
    public static Map<String, Object> resolve(AppMetric metric, MetricDatasetExecutionView source) {
        if (source.getFieldTypes() == null || !source.getFieldTypes().containsKey(metric.getFieldCode())) {
            throw new BusinessException(40001, "指标来源字段类型缺失：" + metric.getMetricCode());
        }
        String type = MetricAggregationPolicy.dataType(source.getFieldTypes().get(metric.getFieldCode()));
        Map<String, Object> result = new LinkedHashMap<>();
        try {
            result.put("dataType", type);
            result.put("metricName", metric.getMetricName());
            if (metric.getSemanticType() != null) {
                result.put("semanticType", metric.getSemanticType());
            }
            result.put("methods", MetricAggregationPolicy.methods(type, metric.getSemanticType()));
            result.put("geometricModes", MetricAggregationPolicy.geometricModes(type, metric.getSemanticType()));
        } catch (IllegalArgumentException ex) {
            throw new BusinessException(40001, ex.getMessage());
        }
        MetricUnitPolicy.Unit metricUnit;
        try {
            metricUnit = MetricUnitPolicy.resolve(metric.getSemanticType(), metric.getUnit());
        } catch (IllegalArgumentException exception) {
            throw new BusinessException(40001, exception.getMessage());
        }
        result.put("outputUnit", "NUMBER".equals(type) ? metricUnit.base() : type);
        result.put("inputScale", metricUnit.scale());
        result.put("displayUnit", "PERCENT".equals(metric.getSemanticType()) ? "%" : metricUnit.label());
        result.put("displayScale", "PERCENT".equals(metric.getSemanticType()) ? "0.01" : metricUnit.scale());
        boolean financial = source.getTemporalMetadata() != null
                && "FINANCIAL".equals(source.getTemporalMetadata().getCategory());
        result.put("financial", financial);
        if (financial)
            result.put("methods",
                    ((List<?>) result.get("methods")).stream().filter(m -> !"GEO_AVG".equals(m)).toList());
        ArrayList<Map<String, Object>> periods = new ArrayList<Map<String, Object>>();
        DatasetTemporalMetadataView temporal = source.getTemporalMetadata();
        if (temporal != null && temporal.getTimeField() != null && Integer.valueOf(1).equals(temporal.getInterval())) {
            String unit = temporal.getUnit();
            if ("FINANCIAL".equals(temporal.getCategory())) {
                List<String> reports = switch (unit) {
                case "QUARTER" -> List.of("Q1", "H1", "Q3", "ANNUAL");
                case "HALF_YEAR" -> List.of("H1", "ANNUAL");
                case "YEAR" -> List.of("ANNUAL");
                default -> List.of();
                };
                result.put("reportTypes", reports);
                if (!reports.isEmpty() && temporal.getAvailableTimeField() != null)
                    periods.add(Map.of("unit", "YEAR", "bases", List.of("REPORT_PERIOD")));
            } else if ("MARKET".equals(temporal.getCategory()) && "DAY".equals(unit)) {
                periods.add(Map.of("unit", "TRADE_DAY", "bases", List.of("CALENDAR", "TRADE_BAR")));
                for (String value : List.of("WEEK", "MONTH", "QUARTER", "HALF_YEAR", "YEAR")) {
                    periods.add(Map.of("unit", value, "bases", List.of("CALENDAR")));
                }
            } else {
                List<String> units = List.of("DAY", "MONTH", "QUARTER", "HALF_YEAR", "YEAR");
                // 仅提供同频期间，不隐式重采样稀疏的月度或年度来源。
                if (units.contains(unit)) {
                    periods.add(Map.of("unit", unit, "bases", List.of("CALENDAR")));
                }
            }
        }
        result.put("periods", periods);
        if (!periods.isEmpty()) {
            Map<String, Object> first = periods.get(0);
            result.put("defaultPeriod",
                    Map.of("unit", first.get("unit"), "basis", ((List<?>) first.get("bases")).get(0)));
        }
        return result;
    }

    /** 执行阶段才把逻辑字段解析为物理列，页面不能提交表列名。 */
    public static Map<String, Object> temporal(MetricDatasetExecutionView source) {
        DatasetTemporalMetadataView metadata = source.getTemporalMetadata();
        if (metadata == null || metadata.getTimeField() == null) {
            throw new BusinessException(40001, "数据集尚未配置可执行时间来源：" + source.getDatasetCode());
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("periodColumn", column(source, metadata.getTimeField()));
        result.put("sourceUnit", metadata.getUnit() == null ? "STATIC" : metadata.getUnit());
        result.put("sourceInterval", metadata.getInterval() == null ? 1 : metadata.getInterval());
        boolean financial = "FINANCIAL".equals(metadata.getCategory());
        String available = financial ? metadata.getAvailableTimeField() : metadata.getTimeField();
        result.put("availableTimeColumn", column(source, available));
        result.put("availableDateOnly",
                "DATE".equals(MetricAggregationPolicy.dataType(source.getFieldTypes().get(available))));
        result.put("financial", financial);
        result.put("dailyClose", "MARKET".equals(metadata.getCategory()) && "DAY".equals(metadata.getUnit()));
        if (metadata.getRevisionField() != null && !metadata.getRevisionField().isBlank()) {
            result.put("versionColumn", column(source, metadata.getRevisionField()));
        }
        return result;
    }

    /** 只接受当前版本中实际存在的存储映射。 */
    private static String column(MetricDatasetExecutionView source, String field) {
        String value = field == null || source.getFields() == null ? null : source.getFields().get(field);
        if (value == null) {
            throw new BusinessException(40001, "时间字段缺少当前版本存储映射：" + field);
        }
        return value;
    }
}
