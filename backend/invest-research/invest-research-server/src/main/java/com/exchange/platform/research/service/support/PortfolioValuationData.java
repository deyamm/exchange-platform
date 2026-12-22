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

/** P的最小绑定适配，直接复用M客户端，不依赖A-server或复制Dataset仓库。 */
@Component
public class PortfolioValuationData {
    private final DataCollectionClient metadata;

    /** M只读客户端由既有自动配置装配。 */
    public PortfolioValuationData(DataCollectionClient metadata) {
        this.metadata = metadata;
    }

    /** 单日单标的唯一键，读取两行检测重复；映射和全部字段都冻结到原计划。 */
    public PortfolioValuationPlan plan(PortfolioConfiguration configuration,
            List<PortfolioConfigurationMember> members, LocalDate date, LocalDate previousDate,
            PortfolioValuationResult previous) {
        String type = configuration.getAssetType();
        String dataset = "STOCK".equals(type) ? "DS_STOCK_DAILY_PRICE" : "DS_INDEX_DAILY_PRICE";
        List<PortfolioValuationPlan.Member> frozen = members.stream()
            .map(member -> new PortfolioValuationPlan.Member(member.getAssetCode(), member.getAssetName(),
                member.getWeightRatio().toPlainString())).toList();
        Set<String> all = new LinkedHashSet<>();
        if (previous != null) {
            previous.members().forEach(member -> all.add(member.assetCode()));
        }
        frozen.forEach(member -> all.add(member.assetCode()));
        List<DatasetRowsQuery> reads = new ArrayList<>();
        if (!all.isEmpty()) {
            MetricDatasetExecutionView binding = binding(dataset, type);
            List<String> fields = List.of("full_symbol", "trade_date", "close",
                "STOCK".equals(type) ? "pre_close" : "previousClose");
            Map<String, String> columns = new LinkedHashMap<>();
            for (String field : fields) {
                String physical = binding.getFields().get(field);
                if (physical == null || physical.isBlank()) {
                    throw new BusinessException(50302, "BD-08/09 " + dataset + " 缺少字段 " + field);
                }
                columns.put(field, physical);
            }
            for (String code : all) {
                reads.add(read(binding, fields, columns, code, previousDate));
            }
            for (PortfolioValuationPlan.Member member : frozen) {
                reads.add(read(binding, fields, columns, member.assetCode(), date));
            }
        }
        return new PortfolioValuationPlan(1, date, previousDate, configuration.getId(), type, frozen, previous, reads);
    }

    /** 只接受固定Dataset的启用、同类别、完整日线绑定。 */
    private MetricDatasetExecutionView binding(String dataset, String type) {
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
    private DatasetRowsQuery read(MetricDatasetExecutionView binding, List<String> fields,
            Map<String, String> columns, String code, LocalDate date) {
        return new DatasetRowsQuery(binding.getAssetType().name(), binding.getDatasetCode(),
            binding.getStorageType(), binding.getDataSourceCode(), binding.getSchemaName(), binding.getTableName(),
            binding.getTargetCodeColumn(), binding.getDataTimeColumn(), fields, columns,
            Map.of("trade_date", date.toString()), List.of(code), null, null, null, 1, 2);
    }
}
