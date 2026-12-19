package com.exchange.platform.analytics.service.impl;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.enums.MasterDataType;
import com.exchange.platform.analytics.api.request.InvestmentScopeRequest;
import com.exchange.platform.analytics.api.request.InvestmentScopeSource;
import com.exchange.platform.analytics.api.request.PublishedMasterDataQueryRequest;
import com.exchange.platform.analytics.api.response.InvestmentScopeView;
import com.exchange.platform.analytics.api.response.InvestmentScopeView.Member;
import com.exchange.platform.analytics.entity.TargetGroup;
import com.exchange.platform.analytics.entity.WatchTarget;
import com.exchange.platform.analytics.mapper.TargetGroupMapper;
import com.exchange.platform.analytics.mapper.WatchTargetMapper;
import com.exchange.platform.analytics.service.InvestmentScopeService;
import com.exchange.platform.analytics.service.MasterDataService;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.data.client.DataServiceClient;

/** 投资保存专用严格适配：发布门禁、完整遍历、逐引用验证；不修改旧A域语义。 */
@Service
@Transactional(readOnly = true)
public class InvestmentScopeServiceImpl implements InvestmentScopeService {
    private final MasterDataService master;
    private final TargetGroupMapper groups;
    private final WatchTargetMapper watches;
    private final DataServiceClient data;

    /** 注入所属域的公开读取能力及当前成分HTTP客户端。 */
    public InvestmentScopeServiceImpl(MasterDataService master, TargetGroupMapper groups,
            WatchTargetMapper watches, DataServiceClient data) {
        this.master = master;
        this.groups = groups;
        this.watches = watches;
        this.data = data;
    }

    /** 同次发布读取中联合来源并保留全部来源索引，排除亦必须为有效发布股票。 */
    @Override
    public InvestmentScopeView resolve(InvestmentScopeRequest request) {
        List<InvestmentScopeSource> sources = request.sources().stream().map(this::normalize)
                .flatMap(source -> Set.of("INDEX", "BOARD", "WATCH_GROUP", "MARKET").contains(source.kind())
                        ? source.values().stream().map(value -> new InvestmentScopeSource(source.kind(), List.of(value),
                                source.publisherCode(), source.level()))
                        : java.util.stream.Stream.of(source))
                .distinct().toList();
        if (sources.size() > 1000) {
            throw invalid("候选来源过多，请缩小来源定义");
        }
        if (sources.isEmpty() && request.excludedCodes().isEmpty()) {
            return new InvestmentScopeView(LocalDateTime.now(), sources, List.of(), List.of());
        }
        Map<String, Map<String, Object>> stocks = published(MasterDataType.MARKET_ASSET_STOCK);
        Map<String, Map<String, Object>> indices = sources.stream()
                .anyMatch(s -> Set.of("INDEX", "BOARD").contains(s.kind()))
                ? published(MasterDataType.MARKET_ASSET_INDEX) : Map.of();
        Map<String, List<Integer>> origins = new TreeMap<>();
        for (int i = 0; i < sources.size(); i++) {
            InvestmentScopeSource source = sources.get(i);
            List<String> codes = sourceCodes(source, stocks, indices);
            if (codes.isEmpty()) {
                throw invalid("候选来源为空：" + source.kind() + source.values());
            }
            for (String code : codes) {
                requireStock(stocks, code);
                List<Integer> sourceIndexes = origins.computeIfAbsent(code, ignored -> new ArrayList<>());
                if (!sourceIndexes.contains(i)) {
                    sourceIndexes.add(i);
                }
            }
        }
        Set<String> excluded = new TreeSet<>(request.excludedCodes());
        for (String code : excluded) {
            requireStock(stocks, code);
        }
        List<Member> members = new ArrayList<>();
        List<Member> removed = new ArrayList<>();
        for (Map.Entry<String, List<Integer>> entry : origins.entrySet()) {
            Member member = member(stocks, entry.getKey(), entry.getValue());
            (excluded.contains(entry.getKey()) ? removed : members).add(member);
        }
        // 允许预先排除范围外股票，同时保留其有效身份和空来源，不能伪造其在候选中。
        for (String code : excluded) {
            if (!origins.containsKey(code)) {
                removed.add(member(stocks, code, List.of()));
            }
        }
        return new InvestmentScopeView(LocalDateTime.now(), sources, List.copyOf(members), List.copyOf(removed));
    }

    /** 规范化来源身份，拒绝无意义维度字段和重复来源中的值顺序差异。 */
    private InvestmentScopeSource normalize(InvestmentScopeSource source) {
        List<String> values = source.values().stream().map(String::trim).distinct().sorted().toList();
        if (values.stream().anyMatch(String::isBlank)
                || ("ALL".equals(source.kind()) != values.isEmpty())) {
            throw invalid("ALL不接受范围值，其他来源必须提供范围值");
        }
        if ("BOARD".equals(source.kind())) {
            if (!"SW".equals(source.publisherCode()) || !Integer.valueOf(1).equals(source.level())) {
                throw invalid("行业范围必须明确申万一级");
            }
        } else if (source.publisherCode() != null || source.level() != null) {
            throw invalid("非行业来源不接受行业维度");
        }
        return new InvestmentScopeSource(source.kind(), values, source.publisherCode(), source.level());
    }

    /** 仅通过逻辑API读取来源，任何成员缺失均使整个解析失败。 */
    private List<String> sourceCodes(InvestmentScopeSource source, Map<String, Map<String, Object>> stocks,
            Map<String, Map<String, Object>> indices) {
        return switch (source.kind()) {
            case "ALL" -> stocks.entrySet().stream().filter(e -> active(e.getValue())).map(Map.Entry::getKey).toList();
            case "MANUAL" -> source.values();
            case "MARKET" -> marketCodes(source.values(), stocks);
            case "WATCH_GROUP" -> watchCodes(source.values());
            case "INDEX", "BOARD" -> indexCodes(source, indices);
            default -> throw invalid("不支持的候选来源");
        };
    }

    /** 市场范围使用已发布股票的明确交易所字段，不通过代码后缀猜测市场。 */
    private List<String> marketCodes(List<String> exchanges, Map<String, Map<String, Object>> stocks) {
        for (String exchange : exchanges) {
            if (!Set.of("SSE", "SZSE", "BSE", "OTHER").contains(exchange)) {
                throw invalid("无效交易所：" + exchange);
            }
            if (stocks.values().stream().noneMatch(row -> active(row) && exchange.equals(row.get("exchangeCode")))) {
                throw invalid("交易所无已发布成员：" + exchange);
            }
        }
        return stocks.entrySet().stream().filter(e -> active(e.getValue()) && exchanges.contains(Objects.toString(e.getValue().get("exchangeCode"), "")))
                .map(Map.Entry::getKey).toList();
    }

    /** 关注分组必须逐个存在且启用；所有成员的发布身份在外层复核。 */
    private List<String> watchCodes(List<String> values) {
        List<String> result = new ArrayList<>();
        for (String code : values) {
            TargetGroup group = groups.selectOne(new LambdaQueryWrapper<TargetGroup>()
                    .eq(TargetGroup::getGroupCode, code));
            if (group == null || group.getStatus() != CommonStatus.ENABLED) {
                throw invalid("关注分组不存在或已停用：" + code);
            }
            List<WatchTarget> rows = watches.selectList(new LambdaQueryWrapper<WatchTarget>()
                    .eq(WatchTarget::getGroupCode, code));
            if (rows.isEmpty()) {
                throw invalid("关注分组为空：" + code);
            }
            for (WatchTarget row : rows) {
                if (!"STOCK".equals(row.getTargetType())) {
                    throw invalid("关注分组包含非股票成员：" + code);
                }
                result.add(row.getTargetCode());
            }
        }
        return result;
    }

    /** 发布指数身份及行业维度由Java与来源服务共同验证，拒绝部分有效的联合来源。 */
    private List<String> indexCodes(InvestmentScopeSource source, Map<String, Map<String, Object>> indices) {
        List<String> result = new ArrayList<>();
        for (String code : source.values()) {
            Map<String, Object> row = indices.get(code);
            boolean board = "BOARD".equals(source.kind());
            if (row == null || (board && (!"SW".equals(row.get("publisherCode"))
                    || !"INDUSTRY".equals(row.get("indexCategory"))))
                    || (!board && "INDUSTRY".equals(row.get("indexCategory")))) {
                throw invalid("指数引用无效或行业维度不符：" + code);
            }
            List<String> codes;
            try {
                codes = data.getInvestmentConstituentCodes(code,
                        board ? source.publisherCode() : null, board ? source.level() : null);
            } catch (RuntimeException failure) {
                throw invalid("当前成分来源不可用或维度无效：" + code);
            }
            if (codes == null || codes.isEmpty()) {
                throw invalid("指数当前成员为空：" + code);
            }
            result.addAll(codes);
        }
        return result;
    }

    /** 遍历发布协议全部页面；总数变化、重复身份和截断都不能当完整结果。 */
    private Map<String, Map<String, Object>> published(MasterDataType type) {
        Map<String, Map<String, Object>> result = new TreeMap<>();
        long expected = -1;
        for (int pageNo = 1; ; pageNo++) {
            PageResult<Map<String, Object>> page = master.queryPublished(new PublishedMasterDataQueryRequest(
                    type, null, Map.of(), Map.of(), List.of(), "assetCode", true, pageNo, 200));
            if (expected < 0) {
                expected = page.total();
            }
            if (expected != page.total() || page.records() == null) {
                throw invalid("发布数据在读取期间变化，请重试");
            }
            for (Map<String, Object> row : page.records()) {
                String code = Objects.toString(row.get("assetCode"), "");
                if (code.isBlank() || result.putIfAbsent(code, row) != null) {
                    throw invalid("发布数据存在空或重复身份");
                }
            }
            if (result.size() == expected) {
                return result;
            }
            if (result.size() > expected || page.records().isEmpty()) {
                throw invalid("发布数据读取不完整");
            }
        }
    }

    /** 股票必须是有效发布身份，不接受退市股票或客户端名称。 */
    private void requireStock(Map<String, Map<String, Object>> stocks, String code) {
        if (code == null || code.isBlank()) {
            throw invalid("来源成员缺少完整股票编码");
        }
        Map<String, Object> row = stocks.get(code);
        if (row == null || Objects.toString(row.get("assetName"), "").isBlank()) {
            throw invalid("股票不是有效发布身份：" + code);
        }
        if (!active(row)) {
            throw invalid("股票尚未上市或已经退市：" + code);
        }
    }

    /** 全市场和交易所范围排除未上市/已退市身份；显式引用则由requireStock拒绝。 */
    private boolean active(Map<String, Object> row) {
        Object listed = row.get("listDate");
        Object delisted = row.get("delistDate");
        LocalDate today = LocalDate.now();
        return (listed == null || !LocalDate.parse(listed.toString()).isAfter(today))
                && (delisted == null || LocalDate.parse(delisted.toString()).isAfter(today));
    }

    /** 转换可信名称快照，不让调用方覆盖发布身份。 */
    private Member member(Map<String, Map<String, Object>> stocks, String code, List<Integer> indexes) {
        return new Member("STOCK", code, stocks.get(code).get("assetName").toString(), List.copyOf(indexes));
    }

    /** 范围错误统一为可识别业务错误，不以空成功降级。 */
    private BusinessException invalid(String message) {
        return new BusinessException(44021, message);
    }
}
