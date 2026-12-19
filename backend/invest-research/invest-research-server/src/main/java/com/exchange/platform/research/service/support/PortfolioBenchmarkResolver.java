package com.exchange.platform.research.service.support;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.exchange.platform.analytics.api.enums.MasterDataType;
import com.exchange.platform.analytics.api.request.PublishedMasterDataQueryRequest;
import com.exchange.platform.analytics.client.MasterDataClient;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.research.api.response.PortfolioView.BenchmarkView;

/**
 * 将比较基准解析为已发布指数的完整身份，名称仅采信服务端主数据。
 */
@Component
public class PortfolioBenchmarkResolver {

    private final MasterDataClient client;

    /**
     * 复用已发布主数据客户端，不直接访问 analytics 数据库。
     */
    public PortfolioBenchmarkResolver(MasterDataClient client) {
        this.client = client;
    }

    /**
     * 校验非空指数编码并返回名称快照；不设置基准时无需访问远程服务。
     */
    public BenchmarkView resolve(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }

        PublishedMasterDataQueryRequest request = new PublishedMasterDataQueryRequest(
                MasterDataType.MARKET_ASSET_INDEX,
                null,
                Map.of("assetCode", code),
                null,
                List.of("assetCode"),
                "assetCode",
                true,
                1,
                2);
        try {
            ApiResponse<PageResult<Map<String, Object>>> response = client.publishedRows(request);
            if (response == null || response.code() != 0 || response.data() == null
                    || response.data().records() == null) {
                throw new BusinessException(44503, "比较基准主数据暂不可用，请稍后重试");
            }

            // 必须唯一且精确匹配完整指数编码，不能把空结果或模糊匹配当成合法引用。
            PageResult<Map<String, Object>> page = response.data();
            if (page.total() != 1 || page.records().size() != 1
                    || !code.equals(page.records().get(0).get("assetCode"))) {
                throw new BusinessException(44001, "比较基准必须为已发布的完整指数编码");
            }

            Object name = page.records().get(0).get("assetName");
            if (!(name instanceof String text) || text.isBlank() || text.length() > 128) {
                throw new BusinessException(44503, "比较基准主数据名称无效");
            }
            return new BenchmarkView("INDEX", code, (String) name);
        } catch (BusinessException failure) {
            throw failure;
        } catch (RuntimeException failure) {
            // 来源调用失败不能降级为允许写入未经校验的引用。
            throw new BusinessException(44503, "比较基准主数据暂不可用，请稍后重试");
        }
    }
}
