package com.exchange.platform.research.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.research.api.response.AccountPortfolioView;
import com.exchange.platform.research.api.response.AccountReturnView;
import com.exchange.platform.research.api.response.AccountSnapshotView;
import com.exchange.platform.research.api.response.AccountView;
import com.exchange.platform.research.api.response.DailyAccountSummaryView;
import com.exchange.platform.research.entity.Account;
import com.exchange.platform.research.entity.AccountPosition;
import com.exchange.platform.research.entity.AccountReturn;
import com.exchange.platform.research.entity.DailyStrategyBinding;
import com.exchange.platform.research.mapper.AccountMapper;
import com.exchange.platform.research.mapper.AccountPositionMapper;
import com.exchange.platform.research.mapper.AccountReturnMapper;
import com.exchange.platform.research.mapper.DailyStrategyBindingMapper;
import com.exchange.platform.research.service.AccountPortfolioService;
import com.exchange.platform.research.service.AccountReturnService;
import com.exchange.platform.research.service.AccountService;
import com.exchange.platform.research.service.AccountSnapshotService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.ZoneOffset;
import java.util.List;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** H事实的只读适配，无同步/行情/Runner依赖；同事务继承原读和修订诊断。 */
@Service
@Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
public class AccountPortfolioServiceImpl implements AccountPortfolioService {
    private final AccountMapper accounts;
    private final AccountPositionMapper positions;
    private final DailyStrategyBindingMapper bindings;
    private final AccountReturnMapper returns;
    private final AccountService funds;
    private final AccountSnapshotService snapshots;
    private final AccountReturnService performance;
    private final ObjectMapper json;
    private final String owner;

    /** 只接H所属原读；owner不接受HTTP覆盖。 */
    public AccountPortfolioServiceImpl(AccountMapper accounts, AccountPositionMapper positions,
            DailyStrategyBindingMapper bindings, AccountReturnMapper returns, AccountService funds,
            AccountSnapshotService snapshots, AccountReturnService performance, ObjectMapper json,
            @Value("${account.owner-id:PERSONAL}") String owner) {
        this.accounts = accounts;
        this.positions = positions;
        this.bindings = bindings;
        this.returns = returns;
        this.funds = funds;
        this.snapshots = snapshots;
        this.performance = performance;
        this.json = json;
        this.owner = owner;
    }

    /** {@inheritDoc} */
    @Override
    public long count(String keyword, String type, MarketAssetType assetType, String status) {
        return accounts.selectCount(query(keyword, type, assetType, status));
    }

    /** {@inheritDoc} */
    @Override
    public List<AccountPortfolioView> slice(String keyword, String type, MarketAssetType assetType,
            String status, long offset, int limit) {
        if (offset < 0 || limit < 1 || limit > 100) {
            throw new BusinessException(40001, "账户投影分页超出范围");
        }
        return accounts.selectList(query(keyword, type, assetType, status)
            .orderByDesc("created_at", "id").last("LIMIT " + offset + "," + limit))
            .stream().map(this::view).toList();
    }

    /** {@inheritDoc} */
    @Override
    public AccountPortfolioView get(String accountId) {
        // 与统一分页共用服务器归属，不允许历史账户或其他个人身份进入派生视图。
        Account account = accounts.selectOne(query(null, null, null, null).eq("id", accountId));
        if (account == null) {
            throw new BusinessException(40401, "日常账户组合不存在");
        }
        return view(account);
    }

    /** {@inheritDoc} */
    @Override
    public AccountPortfolioView.Detail detail(String accountId, int pageNo, int pageSize) {
        if (pageNo < 1 || pageSize < 1 || pageSize > 100) {
            throw new BusinessException(40001, "持仓分页超出范围");
        }
        AccountPortfolioView source = get(accountId);
        AccountSnapshotView latest = source.latestSnapshot() == null ? null
            : snapshots.get(accountId, source.latestSnapshot().id());
        Page<AccountPosition> page = positions.selectPage(new Page<>(pageNo, pageSize),
            holdings(accountId).orderByAsc("asset_code"));
        boolean matched = latest != null && "VALID".equals(latest.status())
            && latest.accountVersion() == source.account().version();
        boolean cashOnly = source.memberCount() == 0;
        String total = cashOnly ? source.account().cash() : matched ? latest.totalAssets() : null;
        String diagnostic = cashOnly ? "当前纯现金账务；日终及净值另按原日期展示"
            : matched ? "当前账务修订与原日终一致；市值及权重沿该日终价格"
            : "当前数量/成本可读；缺少同修订有效日终，当前市值/权重未知，请到H显式处理";
        Map<String, AccountSnapshotView.Position> original = latest == null ? Map.of()
            : latest.positions().stream().collect(Collectors.toMap(AccountSnapshotView.Position::assetCode, Function.identity()));
        List<AccountPortfolioView.Position> rows = page.getRecords().stream().map(position -> {
            AccountSnapshotView.Position atClose = matched ? original.get(position.getAssetCode()) : null;
            String value = atClose == null ? null : atClose.marketValue();
            return new AccountPortfolioView.Position(position.getAssetCode(), position.getAssetName(),
                position.getQuantity().toPlainString(), position.getFrozenQuantity().toPlainString(),
                position.getAverageCost().toPlainString(), position.getQuantity().multiply(position.getAverageCost())
                    .setScale(2, RoundingMode.HALF_EVEN).toPlainString(),
                position.getRealizedPnl().toPlainString(), position.getFees().toPlainString(),
                value, ratio(value, total));
        }).toList();
        return new AccountPortfolioView.Detail(source, new PageResult<>(pageNo, pageSize, page.getTotal(), rows),
            total, ratio(source.account().cash(), total), matched ? latest.tradeDate() : null, diagnostic);
    }

    /** 聚合同交易日VALID原日终；历史水位单独说明，不混入当前账务。 */
    @Override
    public DailyAccountSummaryView summarize(List<String> accountIds, LocalDate tradeDate) {
        if (tradeDate == null || accountIds == null || accountIds.isEmpty() || accountIds.size() > 100
                || accountIds.stream().anyMatch(id -> id == null || id.isBlank() || id.length() > 64)) {
            throw new BusinessException(40001, "请选择1～100个日常账户及有效交易日");
        }
        List<String> unique = accountIds.stream().distinct().toList();
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal cashTotal = BigDecimal.ZERO;
        BigDecimal securitiesTotal = BigDecimal.ZERO;
        boolean complete = true;
        List<DailyAccountSummaryView.Account> accountRows = new ArrayList<>();
        List<String> diagnostics = new ArrayList<>();
        Map<String, PositionAggregate> positionsByCode = new LinkedHashMap<>();
        for (String id : unique) {
            Account source = accounts.selectOne(query(null, null, null, null).eq("id", id));
            if (source == null) {
                throw new BusinessException(40401, "所选账户不存在或不属于当前日常账户范围");
            }
            AccountView current = funds.get(id);
            AccountSnapshotView summary = snapshots.page(id, tradeDate, 1, 1).records().stream()
                .filter(row -> tradeDate.toString().equals(row.tradeDate())).findFirst().orElse(null);
            AccountSnapshotView snapshot = summary == null ? null : snapshots.get(id, summary.id());
            String reason = null;
            if (!"CNY".equals(current.currency())) {
                reason = "币种不一致，仅支持人民币原值汇总，不自动换汇";
            } else if (snapshot == null) {
                reason = "所选日期没有H原日终；不会回退其他日期";
            } else if (!"VALID".equals(snapshot.status())) {
                reason = "H原日终已失效";
            } else if (snapshot.accountVersion() > current.version()) {
                reason = "H原日终账务水位超出当前账务";
            } else if (snapshot.totalAssets() == null || snapshot.cash() == null || snapshot.marketValue() == null) {
                reason = "H原日终缺少完整资产金额";
            }
            if (reason != null) {
                complete = false;
                diagnostics.add(source.getCode() + "：" + reason);
                accountRows.add(new DailyAccountSummaryView.Account(id, source.getCode(), source.getName(),
                    snapshot == null ? "MISSING" : snapshot.status(), snapshot == null ? null : snapshot.id(),
                    snapshot == null ? null : snapshot.revision(), snapshot == null ? null : Long.toString(snapshot.accountVersion()),
                    snapshot == null ? null : snapshot.totalAssets(), snapshot == null ? null : snapshot.cash(),
                    snapshot == null ? null : snapshot.marketValue(), reason, current.currency(),
                    snapshot == null ? null : snapshot.tradeDate(), Long.toString(current.version()), null,
                    null, null, null, null, null, "缺少有效估值，收益不并入汇总"));
                continue;
            }
            BigDecimal accountTotal = new BigDecimal(snapshot.totalAssets());
            BigDecimal accountCash = new BigDecimal(snapshot.cash());
            BigDecimal accountSecurities = new BigDecimal(snapshot.marketValue());
            BigDecimal detailMarket = snapshot.positions().stream().map(p -> new BigDecimal(p.marketValue()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (accountTotal.signum() < 0 || accountCash.signum() < 0 || accountSecurities.signum() < 0
                    || accountCash.add(accountSecurities).compareTo(accountTotal) != 0
                    || detailMarket.compareTo(accountSecurities) != 0) {
                throw new BusinessException(50301, "H原快照主明细金额不一致");
            }
            total = total.add(accountTotal);
            cashTotal = cashTotal.add(accountCash);
            securitiesTotal = securitiesTotal.add(accountSecurities);
            AccountReturn saved = returns.selectOne(new QueryWrapper<AccountReturn>().eq("account_id", id)
                .eq("end_date", tradeDate).orderByDesc("created_at", "id").last("LIMIT 1"));
            AccountReturnView originalReturn = saved == null ? null : performance.get(id, saved.getId());
            JsonNode result = originalReturn == null ? json.nullNode() : parse(originalReturn.resultJson());
            String nav = null;
            if (originalReturn != null && "CURRENT".equals(originalReturn.status())) {
                for (JsonNode point : result.path("points")) {
                    if (snapshot.id().equals(point.path("snapshotId").asText()) && "VALID".equals(point.path("status").asText())) {
                        nav = point.path("nav").textValue();
                    }
                }
            }
            String returnDiagnostic = nav == null ? "无匹配日终的当前H原收益；不自动生成收益" :
                "收益起点与原基准各按原收益展示；不平均账户比率";
            String revisionDiagnostic = snapshot.accountVersion() != current.version()
                ? "按所选历史日终原水位展示；当前账务修订不同，不混入当前现金/持仓" : null;
            accountRows.add(new DailyAccountSummaryView.Account(id, source.getCode(), source.getName(),
                snapshot.status(), snapshot.id(), snapshot.revision(), Long.toString(snapshot.accountVersion()),
                snapshot.totalAssets(), snapshot.cash(), snapshot.marketValue(), revisionDiagnostic, current.currency(),
                snapshot.tradeDate(), Long.toString(current.version()), null,
                originalReturn == null ? null : originalReturn.id(), originalReturn == null ? null : originalReturn.startDate(),
                originalReturn == null ? null : originalReturn.endDate(), nav,
                nav == null || !"AVAILABLE".equals(result.at("/summary/status").asText()) ? null : result.at("/summary/intervalReturn").textValue(),
                returnDiagnostic));
            for (AccountSnapshotView.Position position : snapshot.positions()) {
                PositionAggregate aggregate = positionsByCode.computeIfAbsent(position.assetCode(),
                    ignored -> new PositionAggregate(position.assetName()));
                aggregate.accounts++;
                aggregate.value = aggregate.value.add(new BigDecimal(position.marketValue()));
            }
        }
        List<DailyAccountSummaryView.Position> positionRows = positionsByCode.entrySet().stream()
            .map(entry -> new DailyAccountSummaryView.Position(entry.getKey(), entry.getValue().name,
                entry.getValue().accounts, entry.getValue().value.toPlainString())).toList();
        final String denominator = complete ? total.toPlainString() : null;
        List<DailyAccountSummaryView.Account> weighted = accountRows.stream().map(row -> new DailyAccountSummaryView.Account(
            row.accountId(), row.accountCode(), row.accountName(), row.status(), row.snapshotId(), row.revision(), row.accountVersion(),
            row.totalAssets(), row.cash(), row.marketValue(), row.diagnostic(), row.currency(), row.valuationDate(), row.currentVersion(),
            ratio(row.totalAssets(), denominator), row.returnId(), row.returnStartDate(), row.returnEndDate(), row.netValue(), row.intervalReturn(), row.returnDiagnostic())).toList();
        diagnostics.add("仅合计同日人民币资产；收益按各自原区间/原份额展示，不计算汇总收益率或平均比率");
        return new DailyAccountSummaryView(tradeDate.toString(), "CNY", complete ? total.toPlainString() : null,
            complete ? cashTotal.toPlainString() : null, complete ? securitiesTotal.toPlainString() : null,
            complete, unique.size(), weighted, positionRows, diagnostics);
    }

    /** 单次只读聚合的证券桶，不形成账务状态。 */
    private static final class PositionAggregate {
        private final String name;
        private int accounts;
        private BigDecimal value = BigDecimal.ZERO;
        /** 同一原证券身份下只累计市值及覆盖户数。 */
        private PositionAggregate(String name) {
            this.name = name;
        }
    }

    /** 固定来源与归属；未知管理方式不会被静默作为空集合吞掉。 */
    private QueryWrapper<Account> query(String keyword, String type, MarketAssetType assetType, String status) {
        QueryWrapper<Account> query = new QueryWrapper<Account>().eq("owner_id", owner).eq("account_type", "DAILY");
        if (keyword != null && !keyword.isBlank()) {
            query.and(group -> group.like("name", keyword.trim()).or().like("code", keyword.trim()));
        }
        query.eq(type != null && !type.isBlank(), "management_mode", type)
            .eq(status != null && !status.isBlank(), "status", status);
        if (assetType != null && assetType != MarketAssetType.STOCK) {
            query.apply("1=0");
        }
        return query;
    }

    /** 逐账户读取原事实，任何持久化/依赖错误原样失败，不伪装无账户或零资产。 */
    private AccountPortfolioView view(Account account) {
        if (!List.of("CUSTOM", "STRATEGY").contains(account.getManagementMode())) {
            throw new BusinessException(50301, "日常账户管理方式无法投影");
        }
        AccountView current = funds.get(account.getId());
        DailyStrategyBinding binding = "STRATEGY".equals(current.managementMode()) ? bindings.active(account.getId()) : null;
        List<AccountSnapshotView> page = snapshots.page(account.getId(), null, 1, 1).records();
        AccountSnapshotView latest = page.isEmpty() ? null : page.get(0);
        AccountReturn saved = returns.selectOne(new QueryWrapper<AccountReturn>().eq("account_id", account.getId())
            .orderByDesc("end_date", "created_at", "id").last("LIMIT 1"));
        String nav = null;
        String rate = null;
        String returnId = null;
        String diagnostic = latest == null ? "尚无H原日终快照"
            : !"VALID".equals(latest.status()) ? "最新H原日终已失效，保留原ID/日期及金额" : "尚无匹配原快照的已保存H收益净值";
        if (saved != null && latest != null && "VALID".equals(latest.status())) {
            AccountReturnView result = performance.get(account.getId(), saved.getId());
            if ("CURRENT".equals(result.status())) {
                for (JsonNode point : parse(result.resultJson()).path("points")) {
                    if (latest.id().equals(point.path("snapshotId").asText())
                            && latest.tradeDate().equals(point.path("tradeDate").asText())
                            && "VALID".equals(point.path("status").asText()) && point.path("nav").isTextual()) {
                        nav = point.path("nav").asText();
                        rate = point.path("dailyReturn").isTextual() ? point.path("dailyReturn").asText() : null;
                        returnId = result.id();
                        diagnostic = null;
                    }
                }
            }
        }
        if ("STRATEGY".equals(current.managementMode()) && binding == null) {
            diagnostic = "日常账户缺少当前固定策略绑定；" + (diagnostic == null ? "原资产仍可读" : diagnostic);
        }
        return new AccountPortfolioView(current, binding == null ? null : binding.getStrategyId(),
            binding == null ? null : binding.getVersion(), binding == null ? null : binding.getVersionId(),
            Math.toIntExact(positions.selectCount(holdings(account.getId()))), latest, nav, rate, returnId, diagnostic,
            account.getCreatedAt().toInstant(ZoneOffset.UTC), account.getUpdatedAt().toInstant(ZoneOffset.UTC));
    }

    /** 与H原当前持仓一致，仅计实际非零数量，不把观察成员当作实际资产。 */
    private QueryWrapper<AccountPosition> holdings(String accountId) {
        return new QueryWrapper<AccountPosition>().eq("account_id", accountId).gt("quantity", BigDecimal.ZERO);
    }

    /** 资产金额比例仅作只读投影；空/零总资产没有可解释权重，不伪造0%。 */
    private String ratio(String value, String total) {
        if (value == null || total == null || new BigDecimal(total).signum() <= 0) {
            return null;
        }
        return new BigDecimal(value).divide(new BigDecimal(total), 18, RoundingMode.HALF_EVEN).toPlainString();
    }

    /** 原件损坏显式失败，不用空JSON掩盖数据错误。 */
    private JsonNode parse(String text) {
        try {
            return json.readTree(text);
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("H原收益结果无法读取", failure);
        }
    }
}
