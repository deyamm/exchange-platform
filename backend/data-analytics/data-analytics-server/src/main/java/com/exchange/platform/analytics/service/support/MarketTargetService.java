package com.exchange.platform.analytics.service.support;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.enums.IndexCategory;
import com.exchange.platform.analytics.api.enums.MasterDataType;
import com.exchange.platform.analytics.api.enums.PublisherCode;
import com.exchange.platform.analytics.api.request.PublishedMasterDataQueryRequest;
import com.exchange.platform.analytics.api.request.TargetScopeRequest;
import com.exchange.platform.analytics.api.response.TargetScopeOptionView;
import com.exchange.platform.analytics.api.response.TargetScopeOptionsView;
import com.exchange.platform.analytics.entity.TargetGroup;
import com.exchange.platform.analytics.entity.WatchTarget;
import com.exchange.platform.analytics.mapper.TargetGroupMapper;
import com.exchange.platform.analytics.mapper.WatchTargetMapper;
import com.exchange.platform.analytics.service.MasterDataService;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.data.client.DataServiceClient;

/** 市场业务的标的查询与范围解析；主数据统一经 queryPublished 读取。 */
@Service
@Transactional(readOnly = true)
public class MarketTargetService {
    private static final int PAGE_SIZE = 200;
    private final MasterDataService masterDataService;
    private final TargetGroupMapper targetGroupMapper;
    private final WatchTargetMapper watchTargetMapper;
    private final DataServiceClient dataServiceClient;

    public MarketTargetService(MasterDataService masterDataService, TargetGroupMapper targetGroupMapper,
            WatchTargetMapper watchTargetMapper, DataServiceClient dataServiceClient) {
        this.masterDataService = masterDataService;
        this.targetGroupMapper = targetGroupMapper;
        this.watchTargetMapper = watchTargetMapper;
        this.dataServiceClient = dataServiceClient;
    }

    /** 业务标的契约，不改变通用主数据的逻辑字段名。 */
    public record TargetRef(
        MarketAssetType targetType, 
        String targetCode, 
        String targetName
    ) {}

    public List<TargetRef> findByCodes(MarketAssetType type, Collection<String> codes) {
        MasterDataType masterType = masterType(type);
        List<String> normalized = normalizeCodes(codes);
        Map<String, TargetRef> result = new LinkedHashMap<>();
        for (int offset = 0; offset < normalized.size(); offset += PAGE_SIZE) {
            List<Object> chunk = new ArrayList<>(normalized.subList(offset, Math.min(offset + PAGE_SIZE, normalized.size())));
            queryAll(masterType, Map.of(), Map.of("assetCode", chunk)).stream()
                .map(row -> toTarget(type, row)).forEach(target -> result.putIfAbsent(target.targetCode(), target));
        }
        return List.copyOf(result.values());
    }

    /** 
     * 根据标的类型MarketAssetType和范围请求TargetScopeRequest解析出标的列表。
     */
    public List<TargetRef> resolveScope(MarketAssetType type, TargetScopeRequest scope) {
        validateScope(type, scope);
        List<String> values = normalizeCodes(scope.scopeValues());
        String kind = normalizedScope(scope.scopeType());
        if ("WATCH_GROUP".equals(kind)) {
            return watchTargetMapper.selectList(new LambdaQueryWrapper<WatchTarget>()
                .eq(WatchTarget::getTargetType, type.getValue())
                .in(WatchTarget::getGroupCode, values).orderByAsc(WatchTarget::getSortNo)).stream()
                .map(watch -> new TargetRef(type, watch.getTargetCode(), watch.getTargetName()))
                .filter(target -> StringUtils.hasText(target.targetCode())).distinct().toList();
        }
        if ("BOARD".equals(kind) || "INDEX".equals(kind)) {
            List<String> stockCodes = new ArrayList<>();
            for (String indexCode : values) {
                stockCodes.addAll(dataServiceClient.getIndexConstituentCodes(
                    indexCode, "BOARD".equals(kind) ? scope.industryPublisherCode() : null,
                    "BOARD".equals(kind) ? scope.industryLevel() : null));
            }
            return findByCodes(type, stockCodes);
        }
        Map<String, List<Object>> filters = switch (kind) {
            case "ALL" -> Map.of();
            case "INDEX_TYPE" -> Map.of("indexCategory", new ArrayList<>(values));
            case "PUBLISHER" -> Map.of("publisherCode", new ArrayList<>(values));
            default -> throw new BusinessException(40001, "不支持的范围类型：" + kind);
        };
        return queryAll(masterType(type), Map.of(), filters).stream().map(row -> toTarget(type, row)).toList();
    }

    /** 保存结果时也能复用协议校验，不触发主数据和成分查询。 */
    public void validateScope(MarketAssetType type, TargetScopeRequest scope) {
        masterType(type);
        if (scope == null || scope.targetType() != type || !StringUtils.hasText(scope.scopeType())) {
            throw new BusinessException(40001, "请求标的类型与范围标的类型不一致或范围不完整");
        }
        String kind = normalizedScope(scope.scopeType());
        Set<String> supported = type == MarketAssetType.STOCK
            ? Set.of("ALL", "BOARD", "INDEX", "WATCH_GROUP")
            : Set.of("ALL", "INDEX_TYPE", "PUBLISHER", "WATCH_GROUP");
        if (!supported.contains(kind)) {
            throw new BusinessException(40001, "标的类型不支持该范围类型：" + scope.scopeType());
        }
        List<String> values = normalizeCodes(scope.scopeValues());
        if ("ALL".equals(kind) && !values.isEmpty()) {
            throw new BusinessException(40001, "ALL 范围不允许传范围值");
        }
        if (!"ALL".equals(kind) && values.isEmpty()) {
            throw new BusinessException(40001, kind + " 至少需要一个范围值");
        }
        if ("BOARD".equals(kind) && (!"SW".equals(scope.industryPublisherCode())
                || !Integer.valueOf(1).equals(scope.industryLevel()))) {
            throw new BusinessException(40001, "当前板块范围仅支持申万一级行业");
        }
    }

    public TargetScopeOptionsView getScopeOptions(MarketAssetType type) {
        masterType(type);
        TargetScopeOptionsView view = new TargetScopeOptionsView();
        view.setWatchGroup(targetGroupMapper.selectList(new LambdaQueryWrapper<TargetGroup>()
            .eq(TargetGroup::getStatus, CommonStatus.ENABLED).orderByAsc(TargetGroup::getSortNo)).stream()
            .map(group -> new TargetScopeOptionView(group.getGroupCode(), group.getGroupName())).toList());
        view.setBoard(type == MarketAssetType.STOCK
            ? queryAll(MasterDataType.MARKET_ASSET_INDEX, Map.of("publisherCode", "SW"), Map.of()).stream()
                .map(row -> new TargetScopeOptionView(text(row, "assetCode"), text(row, "assetName"), "SW", 1)).toList()
            : List.of());
        view.setIndex(type == MarketAssetType.STOCK
            ? queryAll(MasterDataType.MARKET_ASSET_INDEX, Map.of(), Map.of()).stream()
                .filter(row -> !IndexCategory.INDUSTRY.getValue().equalsIgnoreCase(text(row, "indexCategory")))
                .map(row -> {
                    TargetScopeOptionView option = new TargetScopeOptionView(text(row, "assetCode"), text(row, "assetName"));
                    option.setIndexCategory(text(row, "indexCategory"));
                    return option;
                }).toList()
            : List.of());
        view.setIndexType(Arrays.stream(IndexCategory.values())
            .filter(item -> type == MarketAssetType.INDEX || item != IndexCategory.INDUSTRY)
            .map(item -> new TargetScopeOptionView(item.getValue(), item.getName())).toList());
        view.setPublisher(type == MarketAssetType.INDEX ? Arrays.stream(PublisherCode.values())
            .map(item -> new TargetScopeOptionView(item.getValue(), item.getName())).toList() : List.of());
        return view;
    }

    /** 全量遍历及批量大小属于市场计算需求，通用主数据保持分页契约。 */
    private List<Map<String, Object>> queryAll(MasterDataType type, Map<String, Object> equalsFilters,
            Map<String, List<Object>> inFilters) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (int pageNo = 1; ; pageNo++) {
            PageResult<Map<String, Object>> page = masterDataService.queryPublished(new PublishedMasterDataQueryRequest(type, null,
                equalsFilters, inFilters, List.of(), "assetCode", true, pageNo, PAGE_SIZE));
            result.addAll(page.records());
            if (result.size() >= page.total()) 
                return result;
            if (page.records().isEmpty()) {
                throw new BusinessException(40001, "主数据分页读取不完整：" + type);
            }
        }
    }

    private MasterDataType masterType(MarketAssetType type) {
        if (type == null) throw new BusinessException(40001, "标的类型不能为空");
        return switch (type) {
            case STOCK -> MasterDataType.MARKET_ASSET_STOCK;
            case INDEX -> MasterDataType.MARKET_ASSET_INDEX;
            default -> throw new BusinessException(40001, "当前仅支持股票和指数：" + type);
        };
    }

    private TargetRef toTarget(MarketAssetType type, Map<String, Object> row) {
        String code = text(row, "assetCode");
        if (!StringUtils.hasText(code)) throw new BusinessException(40001, "主数据缺少资产编码");
        String name = text(row, "assetName");
        return new TargetRef(type, code, StringUtils.hasText(name) ? name : code);
    }

    private String text(Map<String, Object> row, String field) {
        Object value = row.get(field);
        return value == null ? null : value.toString();
    }

    private List<String> normalizeCodes(Collection<String> codes) {
        return codes == null ? List.of() : codes.stream().filter(StringUtils::hasText)
            .map(String::trim).distinct().toList();
    }

    private String normalizedScope(String scopeType) {
        String kind = scopeType.trim().toUpperCase(Locale.ROOT);
        return "MARKET".equals(kind) ? "PUBLISHER" : kind;
    }
}
