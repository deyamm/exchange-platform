package com.exchange.platform.research.service.support;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import com.exchange.platform.collection.api.enums.DatasetStatus;
import com.exchange.platform.collection.api.request.execution.MetricDatasetQueryRequest;
import com.exchange.platform.collection.api.response.execution.MetricDatasetExecutionView;
import com.exchange.platform.collection.client.feign.DataCollectionClient;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.data.client.dto.DatasetRowsQuery;
import com.exchange.platform.data.client.dto.PortfolioValuationPlan;
import com.exchange.platform.data.client.dto.PortfolioValuationResult;
import com.exchange.platform.research.entity.PortfolioConfiguration;
import com.exchange.platform.research.entity.PortfolioConfigurationMember;

/** 已验证的日线M元数据与有界标准行计划，P/H共享且不持有业务状态。 */
@Component
public class DailyPriceData {
    private final DataCollectionClient metadata;

    public DailyPriceData(DataCollectionClient metadata) {
        this.metadata = metadata;
    }

    /** H只读取股票未复权日线，按交易日唯一键逐日检测重复。 */
    public List<DatasetRowsQuery> stockReads(String code, List<LocalDate> dates) {
        var source = binding("DS_STOCK_DAILY_PRICE", "STOCK");
        var fields = List.of("full_symbol", "trade_date", "close", "pre_close");
        Map<String, String> columns = new LinkedHashMap<>();
        for (String field : fields) {
            String physical = source.getFields().get(field);
            if (physical == null || physical.isBlank()) throw new BusinessException(50302, "股票日线字段绑定不完整");
            columns.put(field, physical);
        }
        return dates.stream().map(date -> read(source, fields, columns, code, date)).toList();
    }

    /** 只接受固定Dataset的启用、同类别、完整日线绑定。 */
    public MetricDatasetExecutionView binding(String dataset, String type) {
        try {
            ApiResponse<List<MetricDatasetExecutionView>> response = metadata.queryMetricDatasetExecutions(
                new MetricDatasetQueryRequest(List.of(dataset)));
            if (response == null || response.code() != 0 || response.data() == null || response.data().size() != 1) {
                throw new BusinessException(50302, "BD-08/09 " + dataset + " 元数据不可用");
            }
            MetricDatasetExecutionView binding = response.data().get(0);
            if (!dataset.equals(binding.getDatasetCode()) || binding.getAssetType() == null
                    || !type.equals(binding.getAssetType().name()) || binding.getDatasetStatus() != DatasetStatus.ENABLED
                    || binding.getFields() == null || binding.getTargetCodeColumn() == null
                    || binding.getDataTimeColumn() == null || binding.getTemporalMetadata() == null
                    || !"trade_date".equals(binding.getTemporalMetadata().getTimeField())
                    || !"DAY".equals(binding.getTemporalMetadata().getUnit())
                    || !Integer.valueOf(1).equals(binding.getTemporalMetadata().getInterval())) {
                throw new BusinessException(50302, "BD-08/09 " + dataset + " 日线绑定不完整或不可用");
            }
            return binding;
        } catch (BusinessException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw new BusinessException(50302, "BD-08/09 " + dataset + " 元数据读取失败");
        }
    }

    /** 等值日期过滤避免将时间列跨度或当前页当作完整日输入。 */
    public DatasetRowsQuery read(MetricDatasetExecutionView binding, List<String> fields,
            Map<String, String> columns, String code, LocalDate date) {
        return new DatasetRowsQuery(binding.getAssetType().name(), binding.getDatasetCode(),
            binding.getStorageType(), binding.getDataSourceCode(), binding.getSchemaName(), binding.getTableName(),
            binding.getTargetCodeColumn(), binding.getDataTimeColumn(), fields, columns,
            Map.of("trade_date", date.toString()), List.of(code), null, null, null, 1, 2);
    }
}
