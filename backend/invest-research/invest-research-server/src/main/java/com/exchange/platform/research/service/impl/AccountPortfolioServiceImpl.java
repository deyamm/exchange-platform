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
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** H事实的只读适配，无同步/行情/Runner依赖；同事务继承原读和修订诊断。 */
@Service
@Transactional(readOnly = true)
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
