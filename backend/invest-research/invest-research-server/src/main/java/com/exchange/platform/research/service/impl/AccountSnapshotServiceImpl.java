package com.exchange.platform.research.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.data.client.dto.AccountMarketResult;
import com.exchange.platform.research.api.request.AccountSnapshotCorrectionRequest;
import com.exchange.platform.research.api.request.AccountSnapshotRequest;
import com.exchange.platform.research.api.response.AccountSnapshotView;
import com.exchange.platform.research.entity.*;
import com.exchange.platform.research.mapper.*;
import com.exchange.platform.research.service.AccountOrderService;
import com.exchange.platform.research.service.AccountService;
import com.exchange.platform.research.service.AccountSnapshotService;
import com.exchange.platform.research.service.support.AccountMarketData;
import com.exchange.platform.research.service.support.PublishedTradingCalendar;
import com.exchange.platform.research.service.support.TradingDayWindow;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 账户行锁串行化形成/修订及原账务；所有主从/指针/请求写入同一MySQL事务。 */
@Service
@Transactional(rollbackFor = Exception.class)
public class AccountSnapshotServiceImpl implements AccountSnapshotService {
    /** 原持仓输入包含零数量已实现事实，只有正持仓需要行情。 */
    public record Holding(String assetCode, String assetName, BigDecimal quantity, BigDecimal frozenQuantity,
            BigDecimal averageCost, BigDecimal realizedPnl, BigDecimal fees) {
    }

    /** 保存可复核的账户水位，修订不以当前账户重建过去数量和余额。 */
    public record Basis(long accountVersion, BigDecimal cash, BigDecimal frozen, BigDecimal shares,
            int segment, LocalDateTime businessTime, LocalDate securitiesDate,
            long ledgerCount, long orderCount, long actionCount, List<Holding> holdings) {
    }

    private final AccountMapper accounts;
    private final AccountPositionMapper positions;
    private final AccountOrderMapper orders;
    private final AccountEventMapper events;
    private final AccountActionMapper actions;
    private final AccountSnapshotMapper snapshots;
    private final AccountSnapshotPositionMapper details;
    private final AccountSnapshotHeadMapper heads;
    private final AccountSnapshotRequestRecordMapper requests;
    private final com.exchange.platform.research.service.support.HistoricalAccountState historicalState;
    private final AccountService funds;
    private final AccountOrderService securities;
    private final AccountMarketData market;
    private final PublishedTradingCalendar calendars;
    private final ObjectMapper json;
    private final Clock clock;
    private final String owner;

    /** 只接入H账务与现有市场读取，不依赖P/S/B或可选基准。 */
    public AccountSnapshotServiceImpl(AccountMapper accounts, AccountPositionMapper positions,
            AccountOrderMapper orders, AccountEventMapper events, AccountActionMapper actions,
            AccountSnapshotMapper snapshots, AccountSnapshotPositionMapper details,
            AccountSnapshotHeadMapper heads, AccountSnapshotRequestRecordMapper requests,
            AccountService funds, AccountOrderService securities, AccountMarketData market,
            com.exchange.platform.research.service.support.HistoricalAccountState historicalState,
            PublishedTradingCalendar calendars, ObjectMapper json, Clock clock,
            @Value("${account.owner-id:PERSONAL}") String owner) {
        this.historicalState = historicalState;
        this.accounts = accounts;
        this.positions = positions;
        this.orders = orders;
        this.events = events;
        this.actions = actions;
        this.snapshots = snapshots;
        this.details = details;
        this.heads = heads;
        this.requests = requests;
        this.funds = funds;
        this.securities = securities;
        this.market = market;
        this.calendars = calendars;
        this.json = json;
        this.clock = clock;
        this.owner = owner;
    }

    /** {@inheritDoc} */
    @Override
    public List<AccountSnapshotView> series(String accountId, LocalDate start, LocalDate end) {
        daily(accountId);
        if (start == null || end == null || start.isAfter(end) || ChronoUnit.DAYS.between(start, end) > 365) {
            throw invalid("收益原快照查询范围须在366自然日内");
        }
        return heads.selectList(new QueryWrapper<AccountSnapshotHead>().eq("account_id", accountId)
            .between("trade_date", start, end).orderByAsc("trade_date")).stream()
            .map(head -> view(requireSnapshot(accountId, head.getSnapshotId()), true)).toList();
    }

    /** {@inheritDoc} */
    @Override
    public List<AccountSnapshotView> historicalSeries(AccountService.HistoricalContext context, String accountId,
            LocalDate start, LocalDate end) {
        funds.historical(context, accountId);
        if (start == null || end == null || start.isAfter(end)
                || ChronoUnit.DAYS.between(start, end) > 24900) {
            throw invalid("历史收益原快照查询范围不合法");
        }
        return heads.selectList(new QueryWrapper<AccountSnapshotHead>().eq("account_id", accountId)
                .between("trade_date", start, end).orderByAsc("trade_date")).stream()
                .map(head -> view(requireSnapshot(accountId, head.getSnapshotId()), true)).toList();
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountSnapshotView form(String accountId, AccountSnapshotRequest request) {
        Account account = daily(accountId);
        String event = event(request.eventId());
        if (request.tradeDate() == null) {
            throw invalid("请选择快照交易日");
        }
        String payload = encode(List.of("FORM", request.tradeDate()));
        AccountSnapshot replay = replay(accountId, event, payload);
        if (replay != null) {
            return view(replay, true);
        }
        AccountSnapshotHead head = head(accountId, request.tradeDate());
        // Existing facts remain queryable even when calendars or market services are down.
        if (head != null) {
            AccountSnapshot existing = snapshots.selectById(head.getSnapshotId());
            Basis original = decode(existing.getBasisJson(), Basis.class);
            if (head.getInvalidatedBy() != null || !capture(account).equals(original)) {
                throw conflict("该日已有快照，状态变化或失效请显式更正");
            }
            remember(accountId, event, payload, existing.getId());
            return view(existing, true);
        }
        closedDay(request.tradeDate());
        requirePredecessors(accountId, request.tradeDate());
        requireNoFutureState(account, request.tradeDate());
        securities.synchronize(accountId);
        account = daily(accountId);
        requireNoFutureState(account, request.tradeDate());
        if (orders.selectCount(new QueryWrapper<AccountOrder>().eq("account_id", accountId)
                .eq("status", "PENDING").le("effective_date", request.tradeDate())) != 0) {
            throw conflict("当日委托尚未处理，不能形成完整日终快照");
        }
        Basis basis = capture(account);
        return save(accountId, request.tradeDate(), basis, null, "首次日终形成", event, payload, clock.instant());
    }

    /** 受信B尝试沿H原账务形成历史日终；不触发日常同步，也不开放HTTP写入口。 */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountSnapshotView formHistorical(AccountService.HistoricalContext context, String accountId,
            String eventId, LocalDate tradeDate) {
        funds.historical(context, accountId);
        Account account = historicalState.account(context, accountId, true);
        HistoricalBinding binding = historicalState.binding(accountId, true);
        if (!Boolean.TRUE.equals(binding.getActive()) || !context.taskId().equals(binding.getTaskId())
                || !context.attemptId().equals(binding.getAttemptId())
                || !context.businessTime().toLocalDateTime().equals(binding.getLogicalTime())
                || !Objects.equals(account.getVersion(), binding.getAccountVersion())
                || !ZoneOffset.ofHours(8).equals(context.businessTime().getOffset())) {
            throw conflict("历史日终必须匹配有效绑定的原逻辑时钟及账务修订");
        }
        if (tradeDate == null || !tradeDate.equals(context.businessTime().toLocalDate())
                || context.businessTime().toLocalTime().isBefore(LocalTime.of(15, 0))) {
            throw conflict("历史日终必须在对应交易日逻辑收盘时点形成");
        }
        String event = event(eventId);
        String payload = encode(List.of("HISTORICAL_FORM", context.taskId(), context.attemptId(), tradeDate));
        AccountSnapshot replay = replay(accountId, event, payload);
        if (replay != null) {
            return view(replay, true);
        }
        AccountSnapshotHead head = head(accountId, tradeDate);
        if (head != null) {
            AccountSnapshot existing = requireSnapshot(accountId, head.getSnapshotId());
            if (head.getInvalidatedBy() != null
                    || !captureHistorical(account, context).equals(decode(existing.getBasisJson(), Basis.class))) {
                throw conflict("该账户交易日已有其他日终事实");
            }
            remember(accountId, event, payload, existing.getId());
            return view(existing, true);
        }
        closedDay(tradeDate, context.businessTime().toInstant());
        if (orders.selectCount(new QueryWrapper<AccountOrder>().eq("account_id", accountId)
                .eq("status", "PENDING").le("effective_date", tradeDate)) != 0) {
            throw conflict("历史日终存在未处理的到期委托");
        }
        requirePredecessors(accountId, tradeDate);
        if (!tradeDate.equals(account.getSecuritiesDate()) && positions.selectCount(new QueryWrapper<AccountPosition>()
                .eq("account_id", accountId).gt("quantity", BigDecimal.ZERO)) != 0) {
            throw conflict("历史日终须先完成当日权益与到期交易推进");
        }
        return save(accountId, tradeDate, captureHistorical(account, context), null,
                "B:" + context.taskId() + ":" + context.attemptId(), event, payload,
                context.businessTime().toInstant());
    }

    /** {@inheritDoc} */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public AccountSnapshotView correct(String accountId, String snapshotId, AccountSnapshotCorrectionRequest request) {
        Account account = daily(accountId);
        String event = event(request.eventId());
        String reason = request.reason() == null ? "" : request.reason().trim();
        if (reason.isEmpty() || reason.length() > 500) {
            throw invalid("更正原因须为1至500字");
        }
        String payload = encode(List.of("CORRECT", snapshotId, reason));
        AccountSnapshot replay = replay(accountId, event, payload);
        if (replay != null) {
            return view(replay, true);
        }
        AccountSnapshot previous = requireSnapshot(accountId, snapshotId);
        AccountSnapshotHead head = head(accountId, previous.getTradeDate());
        if (!snapshotId.equals(head.getSnapshotId())) {
            throw conflict("快照版本已变化，请从最新修订更正");
        }
        closedDay(previous.getTradeDate());
        requirePredecessors(accountId, previous.getTradeDate());
        Basis basis = decode(previous.getBasisJson(), Basis.class);
        if (head.getInvalidatedBy() != null && head.getInvalidatedBy().startsWith("STATE:")) {
            // Same-day late facts can be recaptured; once the account has advanced, refuse reconstruction.
            requireNoFutureState(account, previous.getTradeDate());
            securities.synchronize(accountId);
            account = daily(accountId);
            requireNoFutureState(account, previous.getTradeDate());
            basis = capture(account);
        }
        return save(accountId, previous.getTradeDate(), basis,
            previous, reason, event, payload, clock.instant());
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<AccountSnapshotView> page(String accountId, LocalDate tradeDate, int pageNo, int pageSize) {
        daily(accountId, false);
        if (pageNo < 1 || pageSize < 1 || pageSize > 100) {
            throw invalid("快照分页参数不合法");
        }
        Page<AccountSnapshot> page = snapshots.selectPage(new Page<>(pageNo, pageSize),
            new QueryWrapper<AccountSnapshot>().eq("account_id", accountId)
                .eq(tradeDate != null, "trade_date", tradeDate).orderByDesc("trade_date", "revision"));
        return new PageResult<>(pageNo, pageSize, page.getTotal(),
            page.getRecords().stream().map(row -> view(row, false)).toList());
    }

    /** {@inheritDoc} */
    @Override
    public AccountSnapshotView get(String accountId, String snapshotId) {
        daily(accountId, false);
        return view(requireSnapshot(accountId, snapshotId), true);
    }

    /** {@inheritDoc} */
    @Override
    public AccountSnapshotView historical(AccountService.HistoricalContext context, String accountId, String snapshotId) {
        funds.historical(context, accountId);
        accounts.lockById(accountId);
        return view(requireSnapshot(accountId, snapshotId), true);
    }

    /** 保留原事实，只有有效指针和后续依赖状态可改变；SQL失败整笔回滚。 */
    private AccountSnapshotView save(String accountId, LocalDate date, Basis basis, AccountSnapshot previous,
            String reason, String event, String payload, Instant valuationTime) {
        TradingDayWindow.Day day = closedDay(date, valuationTime);
        String id = IdGenerator.generate("HSNP");
        List<AccountSnapshotPosition> rows = new ArrayList<>();
        BigDecimal totalMarket = BigDecimal.ZERO;
        for (Holding holding : basis.holdings()) {
            if (holding.quantity().signum() == 0) {
                continue;
            }
            AccountMarketResult quote = market.evaluate(holding.assetCode(), date, day.previousTradingDate(),
                date.atTime(15, 0).atZone(TradingDayWindow.ZONE).toInstant(), true);
            if (quote.sourceDate().isBefore(date) && !quote.suspended()) {
                throw conflict("旧价格缺少目标交易日有效停牌证据");
            }
            // Changed corporate actions require a ledger correction, never price-only repricing.
            if (previous != null) {
                AccountSnapshotPosition old = details.selectOne(new QueryWrapper<AccountSnapshotPosition>()
                    .eq("snapshot_id", previous.getId()).eq("asset_code", holding.assetCode()));
                if (old != null) {
                    AccountMarketResult original = decode(old.getEvidenceJson(), AccountMarketResult.class);
                    if (!Objects.equals(original.events(), quote.events())) {
                        throw conflict("权益输入发生变化，不能仅通过快照估值更正账务");
                    }
                }
            }
            BigDecimal price = new BigDecimal(quote.sourceDate().equals(date) ? quote.close() : quote.referencePrice());
            BigDecimal value = holding.quantity().multiply(price).setScale(2, RoundingMode.HALF_EVEN);
            AccountSnapshotPosition row = new AccountSnapshotPosition();
            row.setId(IdGenerator.generate("HSPD"));
            row.setSnapshotId(id);
            row.setAssetCode(holding.assetCode());
            row.setAssetName(holding.assetName());
            row.setQuantity(holding.quantity());
            row.setFrozenQuantity(holding.frozenQuantity());
            row.setAverageCost(holding.averageCost());
            row.setPrice(price);
            row.setMarketValue(value);
            row.setSourceDate(quote.sourceDate());
            row.setValuationStatus(quote.sourceDate().isBefore(date) ? "SUSPENDED_USING_LAST_CLOSE" : "VALUED");
            row.setEvidenceJson(encode(quote));
            rows.add(row);
            totalMarket = totalMarket.add(value);
        }
        AccountSnapshot snapshot = new AccountSnapshot();
        snapshot.setId(id);
        snapshot.setAccountId(accountId);
        snapshot.setTradeDate(date);
        snapshot.setRevision(previous == null ? 1 : previous.getRevision() + 1);
        snapshot.setPreviousId(previous == null ? null : previous.getId());
        snapshot.setReason(reason);
        snapshot.setAccountVersion(basis.accountVersion());
        snapshot.setCash(basis.cash());
        snapshot.setFrozen(basis.frozen());
        snapshot.setMarketValue(totalMarket.setScale(2));
        snapshot.setTotalAssets(basis.cash().add(totalMarket));
        snapshot.setBasisJson(encode(basis));
        snapshot.setFormedAt(LocalDateTime.ofInstant(clock.instant().truncatedTo(ChronoUnit.MILLIS), ZoneOffset.UTC));
        snapshots.insert(snapshot);
        for (AccountSnapshotPosition row : rows) {
            details.insert(row);
        }
        AccountSnapshotHead head = head(accountId, date);
        if (head == null) {
            head = new AccountSnapshotHead();
            head.setId(IdGenerator.generate("HSHD"));
            head.setAccountId(accountId);
            head.setTradeDate(date);
            head.setSnapshotId(id);
            heads.insert(head);
        } else {
            heads.update(null, new UpdateWrapper<AccountSnapshotHead>().eq("id", head.getId())
                .set("snapshot_id", id).set("invalidated_by", null));
        }
        if (previous != null) {
            heads.update(null, new UpdateWrapper<AccountSnapshotHead>().eq("account_id", accountId)
                .gt("trade_date", date).and(condition -> condition.isNull("invalidated_by")
                    .or().notLike("invalidated_by", "STATE:")).set("invalidated_by", id));
        }
        remember(accountId, event, payload, id);
        return view(snapshot, true);
    }

    /** 只接收经过资金核对、同一锁内读取的有限完整持仓输入。 */
    private Basis capture(Account account) {
        if (!funds.reconcile(account.getId()).consistent()) {
            throw conflict("账户资金核对失败");
        }
        return captureBasis(account);
    }

    /** 历史核对沿H原账，不经过日常守卫或机器业务日期。 */
    private Basis captureHistorical(Account account, AccountService.HistoricalContext context) {
        if (!funds.reconcileHistorical(context, account.getId()).consistent()) {
            throw conflict("历史账户资金核对失败");
        }
        return captureBasis(account);
    }

    /** 汇总同锁内原持仓和份额，拒绝未完成证券同步的事实。 */
    private Basis captureBasis(Account account) {
        if (account.getSecuritiesDiagnostic() != null) {
            throw conflict("账户账务或证券同步尚未核对，不能形成完整快照");
        }
        List<AccountPosition> rows = positions.selectList(new QueryWrapper<AccountPosition>()
                .eq("account_id", account.getId()).orderByAsc("asset_code").last("LIMIT 2001"));
        if (rows.size() > 2000) {
            throw conflict("持仓超过本次已验证快照规模，未保存任何结果");
        }
        List<Holding> holdings = rows.stream().map(row -> new Holding(row.getAssetCode(), row.getAssetName(),
                row.getQuantity(), row.getFrozenQuantity(), row.getAverageCost(), row.getRealizedPnl(), row.getFees()))
                .toList();
        return new Basis(account.getVersion(), account.getCash(), account.getFrozen(), account.getShares(),
                account.getSegment(), account.getBusinessTime(), account.getSecuritiesDate(),
                events.selectCount(new QueryWrapper<AccountEvent>().eq("account_id", account.getId())),
                orders.selectCount(new QueryWrapper<AccountOrder>().eq("account_id", account.getId())),
                actions.selectCount(new QueryWrapper<AccountAction>().eq("account_id", account.getId())), holdings);
    }

    /** 不允许把未来当前态当作未保存的历史日终事实。 */
    private void requireNoFutureState(Account account, LocalDate date) {
        LocalDate businessDate = account.getBusinessTime().atOffset(ZoneOffset.UTC)
                .atZoneSameInstant(TradingDayWindow.ZONE).toLocalDate();
        LocalDate stateDate = account.getUpdatedAt().atOffset(ZoneOffset.UTC)
                .atZoneSameInstant(TradingDayWindow.ZONE).toLocalDate();
        if (businessDate.isAfter(date) || stateDate.isAfter(date)
                || account.getSecuritiesDate() != null && account.getSecuritiesDate().isAfter(date)) {
            throw conflict("账户已存在后续日期事实，无法使用当前账务补造历史快照");
        }
    }

    /** 先恢复更早日期，防止将依赖失效区间静默视为有效序列。 */
    private void requirePredecessors(String accountId, LocalDate date) {
        if (heads.selectCount(new QueryWrapper<AccountSnapshotHead>().eq("account_id", accountId)
                .lt("trade_date", date).isNotNull("invalidated_by")) != 0) {
            throw conflict("请先按交易日顺序复核更早的失效快照");
        }
    }

    /** 使用已发布交易日历及显式上海15:00收盘边界。 */
    private TradingDayWindow.Day closedDay(LocalDate date) {
        return closedDay(date, clock.instant());
    }

    /** 按显式日常或历史时点核验同一已发布闭市日历。 */
    private TradingDayWindow.Day closedDay(LocalDate date, Instant asOf) {
        if (asOf.isBefore(date.atTime(15, 0).atZone(TradingDayWindow.ZONE).toInstant())) {
            throw conflict("目标交易日尚未闭市");
        }
        Map<LocalDate, TradingDayWindow.Day> days = calendars.read(date, false);
        TradingDayWindow.Day day = days.get(date);
        if (day == null || !day.open() || day.previousTradingDate() == null) {
            throw invalid("目标日期不是已发布的有效交易日");
        }
        return day;
    }

    /** 日常写入口首先锁定并验证服务器个人归属及账户类型。 */
    private Account daily(String accountId) {
        return daily(accountId, true);
    }

    /** 原结果GET不获取账务写锁；写路径仍使用同一归属条件及锁。 */
    private Account daily(String accountId, boolean lock) {
        Account account = lock ? accounts.lockById(accountId) : accounts.selectById(accountId);
        if (account == null || !owner.equals(account.getOwnerId()) || !"DAILY".equals(account.getAccountType())
                || !Set.of("CUSTOM", "STRATEGY").contains(account.getManagementMode())) {
            throw new BusinessException(40401, "账户不存在或不属于当前日常范围");
        }
        return account;
    }

    /** 版本身份必须同时匹配账户，不能只凭快照ID跨户读取。 */
    private AccountSnapshot requireSnapshot(String accountId, String snapshotId) {
        AccountSnapshot row = snapshots.selectById(snapshotId);
        if (row == null || !accountId.equals(row.getAccountId())) {
            throw new BusinessException(40401, "账户快照不存在");
        }
        return row;
    }

    /** 每个账户/交易日只有一条最新修订指针。 */
    private AccountSnapshotHead head(String accountId, LocalDate date) {
        return heads.selectOne(new QueryWrapper<AccountSnapshotHead>().eq("account_id", accountId).eq("trade_date", date));
    }

    /** 请求重试早于远端依赖；异内容复用eventId拒绝。 */
    private AccountSnapshot replay(String accountId, String event, String payload) {
        AccountSnapshotRequestRecord row = requests.selectOne(new QueryWrapper<AccountSnapshotRequestRecord>()
            .eq("account_id", accountId).eq("event_id", event));
        if (row == null) {
            return null;
        }
        if (!payload.equals(row.getPayload())) {
            throw conflict("快照事件身份已用于不同请求");
        }
        return requireSnapshot(accountId, row.getSnapshotId());
    }

    /** 同状态不同请求也保存到原版本的幂等映射，后续修订不改变重试身份。 */
    private void remember(String accountId, String event, String payload, String snapshotId) {
        AccountSnapshotRequestRecord row = new AccountSnapshotRequestRecord();
        row.setId(IdGenerator.generate("HSRQ"));
        row.setAccountId(accountId);
        row.setEventId(event);
        row.setPayload(payload);
        row.setSnapshotId(snapshotId);
        requests.insert(row);
    }

    /** 摘要有界分页，详情才加载原输入和逐证券数据。 */
    private AccountSnapshotView view(AccountSnapshot row, boolean full) {
        AccountSnapshotHead head = head(row.getAccountId(), row.getTradeDate());
        String status = !row.getId().equals(head.getSnapshotId()) ? "SUPERSEDED"
            : head.getInvalidatedBy() == null ? "VALID" : "INVALIDATED";
        List<AccountSnapshotView.Position> holdings = full ? details.selectList(
            new QueryWrapper<AccountSnapshotPosition>().eq("snapshot_id", row.getId()).orderByAsc("asset_code"))
            .stream().map(detail -> new AccountSnapshotView.Position(detail.getAssetCode(), detail.getAssetName(),
                detail.getQuantity().toPlainString(), detail.getFrozenQuantity().toPlainString(),
                detail.getAverageCost().toPlainString(), detail.getPrice().toPlainString(),
                money(detail.getMarketValue()), detail.getSourceDate().toString(), detail.getValuationStatus(),
                detail.getEvidenceJson())).toList() : List.of();
        return new AccountSnapshotView(row.getId(), row.getTradeDate().toString(), row.getRevision(),
            row.getPreviousId(), row.getReason(), row.getAccountVersion(), money(row.getCash()), money(row.getFrozen()),
            money(row.getMarketValue()), money(row.getTotalAssets()), row.getFormedAt().atOffset(ZoneOffset.UTC)
                .withOffsetSameInstant(ZoneOffset.ofHours(8)).toString(), status, head.getInvalidatedBy(),
            full ? row.getBasisJson() : null, holdings);
    }

    /** 使用H既有业务身份格式。 */
    private String event(String value) {
        if (value == null || !value.matches("[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}")) {
            throw invalid("快照事件身份格式不合法");
        }
        return value;
    }

    /** 金额统一按H的HALF_EVEN到分。 */
    private String money(BigDecimal value) {
        return value.setScale(2, RoundingMode.HALF_EVEN).toPlainString();
    }

    /** 持久化原输入/来源，不存客户端计算结果。 */
    private String encode(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("无法保存H日终依据", failure);
        }
    }

    /** 只反序列化本服务保存的已知模型。 */
    private <T> T decode(String value, Class<T> type) {
        try {
            return json.readValue(value, type);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("无法读取H原日终依据", failure);
        }
    }

    /** 可恢复的状态冲突。 */
    private BusinessException conflict(String message) {
        return new BusinessException(40901, message);
    }

    /** 请求输入错误。 */
    private BusinessException invalid(String message) {
        return new BusinessException(40001, message);
    }
}
