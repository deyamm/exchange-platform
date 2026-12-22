package com.exchange.platform.research.service.support;

import java.util.List;
import java.util.Map;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import org.springframework.stereotype.Component;
import com.exchange.platform.analytics.api.enums.MasterDataType;
import com.exchange.platform.analytics.api.request.PublishedMasterDataQueryRequest;
import com.exchange.platform.analytics.client.MasterDataClient;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.research.api.response.PortfolioTargetView;

/** 经现有A已发布主数据契约校验成员身份，不持有或写入A数据。 */
@Component
public class PortfolioMemberResolver {
    private final MasterDataClient client;

    public PortfolioMemberResolver(MasterDataClient client) {
        this.client = client;
    }

    /** 精确读取唯一完整身份，数据服务不可用时由调用方事务整体失败。 */
    public PortfolioTargetView resolve(MarketAssetType type, String code) {
        return resolveAt(type, code, LocalDate.now(ZoneId.of("Asia/Shanghai")));
    }

    /** 提交时按冻结生效日期复核存续，不用客户端日期或当前态代替生效日。 */
    public PortfolioTargetView resolveAt(MarketAssetType type, String code, LocalDate validOn) {
        if (code == null || code.isBlank() || code.length() > 64) {
            throw new BusinessException(40001, "标的编码不合法");
        }
        try {
            ApiResponse<com.exchange.platform.common.core.page.PageResult<Map<String, Object>>> response =
                client.publishedRows(new PublishedMasterDataQueryRequest(masterType(type), null,
                    Map.of("assetCode", code), Map.of(), List.of(), "assetCode", true, 1, 2));
            if (response == null || response.code() != 0 || response.data() == null
                    || response.data().records() == null) {
                throw unavailable();
            }
            if (response.data().total() != 1 || response.data().records().size() != 1) {
                throw new BusinessException(40001, "标的不存在或身份不唯一");
            }
            PortfolioTargetView target = target(type, response.data().records().get(0), validOn);
            if (!code.equals(target.assetCode())) {
                throw new BusinessException(40001, "标的编码未精确匹配");
            }
            return target;
        } catch (BusinessException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw unavailable();
        }
    }

    private PortfolioTargetView target(MarketAssetType type, Map<String, Object> row, LocalDate validOn) {
        if (row == null || !(row.get("assetCode") instanceof String code) || code.isBlank() || code.length() > 64
                || !(row.get("assetName") instanceof String name) || name.isBlank() || name.length() > 200) {
            throw unavailable();
        }
        try {
            LocalDate start = date(row.get(type == MarketAssetType.STOCK ? "listDate" : "launchDate"));
            LocalDate end = date(row.get(type == MarketAssetType.STOCK ? "delistDate" : "endDate"));
            LocalDate today = validOn;
            if (start != null && start.isAfter(today) || end != null && end.isBefore(today)) {
                throw new BusinessException(40001, "标的在所需日期不在有效存续期间");
            }
        } catch (DateTimeParseException malformed) {
            throw unavailable();
        }
        return new PortfolioTargetView(type, code, name);
    }

    /** A对外日期使用ISO格式，空日期代表未设置该期间限制。 */
    private LocalDate date(Object value) {
        return value == null || value.toString().isBlank() ? null : LocalDate.parse(value.toString());
    }

    private MasterDataType masterType(MarketAssetType type) {
        return switch (type) {
            case STOCK -> MasterDataType.MARKET_ASSET_STOCK;
            case INDEX -> MasterDataType.MARKET_ASSET_INDEX;
            default -> throw new BusinessException(40001, "组合成分仅支持股票或指数");
        };
    }

    private BusinessException unavailable() {
        return new BusinessException(50301, "已发布标的主数据暂不可用，请稍后重试");
    }
}
