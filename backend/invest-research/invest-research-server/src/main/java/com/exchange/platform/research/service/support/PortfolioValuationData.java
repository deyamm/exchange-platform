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
    private final DailyPriceData daily;

    /** M只读客户端由既有自动配置装配。 */
    public PortfolioValuationData(DailyPriceData daily) {
        this.daily = daily;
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
            MetricDatasetExecutionView binding = daily.binding(dataset, type);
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
                reads.add(daily.read(binding, fields, columns, code, previousDate));
            }
            for (PortfolioValuationPlan.Member member : frozen) {
                reads.add(daily.read(binding, fields, columns, member.assetCode(), date));
            }
        }
        return new PortfolioValuationPlan(1, date, previousDate, configuration.getId(), type, frozen, previous, reads);
    }

}
