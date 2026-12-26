package com.exchange.platform.research.service.support;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import com.exchange.platform.analytics.api.enums.MasterDataType;
import com.exchange.platform.analytics.api.request.PublishedMasterDataQueryRequest;
import com.exchange.platform.analytics.client.MasterDataClient;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.research.api.response.AccountView;
import java.time.Clock;

/** H经A的已发布读取契约解析可选基准，不依赖A-server或行情。 */
@Component
public class AccountBenchmarkResolver {
    private final MasterDataClient client;
    private final Clock clock;

    /** 注入现有只读Feign客户端；不选基准不会发起远程调用。 */
    public AccountBenchmarkResolver(MasterDataClient client, Clock clock) {
        this.client = client;
        this.clock = clock;
    }

    /** 必须取得唯一有效的完整指数身份，依赖失败不伪造成功。 */
    public AccountView.Benchmark resolve(String code) {
        LocalDate today = LocalDate.now(clock.withZone(ZoneId.of("Asia/Shanghai")));
        return resolve(code, today, today);
    }

    /** Historical identity uses the requested interval; a delisted index can remain a valid old benchmark. */
    public AccountView.Benchmark resolve(String code, LocalDate start, LocalDate through) {
        if (code == null || code.isBlank()) {
            return null;
        }
        if (code.length() > 64) {
            throw new BusinessException(40001, "基准必须选择有效的完整指数身份");
        }
        ApiResponse<PageResult<Map<String, Object>>> response;
        try {
            response = client.publishedRows(new PublishedMasterDataQueryRequest(
                MasterDataType.MARKET_ASSET_INDEX, null, Map.of("assetCode", code),
                Map.of(), List.of(), "assetCode", true, 1, 2));
        } catch (RuntimeException failure) {
            throw unavailable();
        }
        if (response == null || response.code() != 0 || response.data() == null
                || response.data().records() == null) {
            throw unavailable();
        }
        PageResult<Map<String, Object>> page = response.data();
        if (page.total() != 1 || page.records().size() != 1) {
            throw new BusinessException(40001, "基准指数不存在或身份不唯一");
        }
        Map<String, Object> row = page.records().get(0);
        if (row == null || !code.equals(row.get("assetCode"))
                || !(row.get("assetName") instanceof String name) || name.isBlank() || name.length() > 200) {
            throw unavailable();
        }
        try {
            LocalDate launch = date(row.get("launchDate"));
            LocalDate end = date(row.get("endDate"));
            if (launch != null && launch.isAfter(start) || end != null && end.isBefore(through)) {
                throw new BusinessException(40001, "基准指数未覆盖所需有效期间");
            }
        } catch (DateTimeParseException failure) {
            throw unavailable();
        }
        return new AccountView.Benchmark("INDEX", code, name);
    }

    /** 已发布日期契约为ISO日期；缺省日期没有额外期间限制。 */
    private LocalDate date(Object value) {
        return value == null || value.toString().isBlank() ? null : LocalDate.parse(value.toString());
    }

    /** 对外不泄露远程响应或底层连接信息。 */
    private BusinessException unavailable() {
        return new BusinessException(50301, "已发布基准数据暂不可用，请稍后重试");
    }
}
