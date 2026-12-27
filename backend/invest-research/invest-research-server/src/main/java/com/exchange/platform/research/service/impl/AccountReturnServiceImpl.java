package com.exchange.platform.research.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.util.IdGenerator;
import com.exchange.platform.data.client.DataServiceClient;
import com.exchange.platform.data.client.dto.AccountReturnPlan;
import com.exchange.platform.data.client.dto.AccountReturnResult;
import com.exchange.platform.research.api.request.AccountReturnRequest;
import com.exchange.platform.research.api.response.AccountReturnView;
import com.exchange.platform.research.entity.Account;
import com.exchange.platform.research.entity.AccountReturn;
import com.exchange.platform.research.entity.AccountSnapshotHead;
import com.exchange.platform.research.mapper.AccountMapper;
import com.exchange.platform.research.mapper.AccountReturnMapper;
import com.exchange.platform.research.mapper.AccountSnapshotHeadMapper;
import com.exchange.platform.research.service.AccountReturnService;
import com.exchange.platform.research.service.support.AccountReturnInputs;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** H原收益只追加；账户锁使源指针、输入核对与结果提交处于同一事务。 */
@Service
@Transactional(rollbackFor = Exception.class)
public class AccountReturnServiceImpl implements AccountReturnService {
    private final com.exchange.platform.research.service.AccountService funds;
    private final com.exchange.platform.research.service.support.HistoricalAccountState historicalState;
    private final AccountMapper accounts;
    private final AccountReturnMapper returns;
    private final AccountSnapshotHeadMapper heads;
    private final AccountReturnInputs inputs;
    private final DataServiceClient python;
    private final ObjectMapper json;
    private final Clock clock;
    private final String owner;

    /** 只消费H原事实与现有Python客户端，无P/S/B状态写入。 */
    public AccountReturnServiceImpl(AccountMapper accounts, AccountReturnMapper returns,
            com.exchange.platform.research.service.AccountService funds,
            com.exchange.platform.research.service.support.HistoricalAccountState historicalState,
            AccountSnapshotHeadMapper heads, AccountReturnInputs inputs, DataServiceClient python,
            ObjectMapper json, Clock clock, @Value("${account.owner-id:PERSONAL}") String owner) {
        this.funds = funds;
        this.historicalState = historicalState;
        this.accounts = accounts;
        this.returns = returns;
        this.heads = heads;
        this.inputs = inputs;
        this.python = python;
        this.json = json;
        this.clock = clock;
        this.owner = owner;
    }

    /** {@inheritDoc} */
    @Override
    public AccountReturnView calculate(String accountId, AccountReturnRequest request) {
        return calculate(daily(accountId), request, null);
    }

    /** {@inheritDoc} */
    @Override
    public AccountReturnView calculateHistorical(
            com.exchange.platform.research.service.AccountService.HistoricalContext context,
            String accountId, AccountReturnRequest request) {
        Account account = historicalState.account(context, accountId, true);
        com.exchange.platform.research.entity.HistoricalBinding binding = historicalState.binding(accountId, true);
        if (!Boolean.TRUE.equals(binding.getActive())
                || !context.businessTime().toLocalDateTime().equals(binding.getLogicalTime())
                || !java.time.ZoneOffset.ofHours(8).equals(context.businessTime().getOffset())) {
            throw new BusinessException(40901, "历史收益需匹配有效尝试的逻辑时钟");
        }
        return calculate(account, request, context);
    }

    /** {@inheritDoc} */
    @Override
    public AccountReturnView historical(com.exchange.platform.research.service.AccountService.HistoricalContext context,
            String accountId, String returnId) {
        funds.historical(context, accountId);
        Account account = accounts.selectById(accountId);
        AccountReturn row = returns.selectById(returnId);
        if (row == null || !accountId.equals(row.getAccountId())) {
            throw new BusinessException(40401, "账户收益原结果不存在");
        }
        return view(account, row, true);
    }

    /** 共用原结果幂等、持久化和跨语言校验，历史差异只在输入原点。 */
    private AccountReturnView calculate(Account account, AccountReturnRequest request,
            com.exchange.platform.research.service.AccountService.HistoricalContext context) {
        String accountId = account.getId();
        validate(request, context != null);
        AccountReturn replay = returns.selectOne(new QueryWrapper<AccountReturn>()
                .eq("account_id", accountId).eq("event_id", request.eventId()));
        if (replay != null) {
            if (!request.startDate().equals(replay.getStartDate()) || !request.endDate().equals(replay.getEndDate())) {
                throw new BusinessException(40901, "收益事件身份已用于其他区间");
            }
            return view(account, replay, true);
        }
        AccountReturnPlan plan = inputs.compile(account, request.startDate(), request.endDate(), context);
        String fixedInput = encode(plan);
        if (fixedInput.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 8 * 1024 * 1024) {
            throw new BusinessException(40901, "原收益输入超过8MiB资源边界，未裁剪任何事实");
        }
        AccountReturnResult result;
        try {
            result = python.evaluateAccountReturns(plan);
            verify(plan, result);
        } catch (RuntimeException failure) {
            BusinessException error = new BusinessException(50301, "收益计算服务暂不可用或返回契约不一致，未保存结果");
            error.initCause(failure);
            throw error;
        }
        AccountReturn row = new AccountReturn();
        row.setId(IdGenerator.generate("HRET"));
        row.setAccountId(accountId);
        row.setEventId(request.eventId());
        row.setStartDate(request.startDate());
        row.setEndDate(request.endDate());
        row.setBenchmarkCode(account.getBenchmarkCode());
        row.setInputJson(fixedInput);
        String fixedResult = encode(result);
        if (fixedResult.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 8 * 1024 * 1024) {
            throw new BusinessException(40901, "原收益结果超过8MiB资源边界，未保存部分结果");
        }
        row.setResultJson(fixedResult);
        row.setCreatedAt(LocalDateTime.ofInstant(clock.instant().truncatedTo(ChronoUnit.MILLIS), ZoneOffset.UTC));
        returns.insert(row);
        return view(account, row, true);
    }

    /** {@inheritDoc} */
    @Override
    public PageResult<AccountReturnView> page(String accountId, int pageNo, int pageSize) {
        Account account = daily(accountId, false);
        if (pageNo < 1 || pageSize < 1 || pageSize > 100) {
            throw new BusinessException(40001, "收益分页参数不合法");
        }
        Page<AccountReturn> page = returns.selectPage(new Page<>(pageNo, pageSize),
            new QueryWrapper<AccountReturn>().eq("account_id", accountId).orderByDesc("created_at", "id"));
        return new PageResult<>(pageNo, pageSize, page.getTotal(),
            page.getRecords().stream().map(row -> view(account, row, false)).toList());
    }

    /** {@inheritDoc} */
    @Override
    public AccountReturnView get(String accountId, String returnId) {
        Account account = daily(accountId, false);
        AccountReturn row = returns.selectById(returnId);
        if (row == null || !accountId.equals(row.getAccountId())) {
            throw new BusinessException(40401, "账户收益原结果不存在");
        }
        return view(account, row, true);
    }

    /** 源指针或失效状态变化时保留原值，只标明需要显式重算的原区间。 */
    private AccountReturnView view(Account account, AccountReturn row, boolean full) {
        AccountReturnPlan original = decode(row.getInputJson(), AccountReturnPlan.class);
        Map<String, String> expected = new HashMap<>();
        for (Map<String, Object> snapshot : original.snapshots()) {
            expected.put(snapshot.get("tradeDate").toString(), snapshot.get("snapshotId") + ":" + snapshot.get("status"));
        }
        Map<String, String> current = new HashMap<>();
        for (AccountSnapshotHead head : heads.selectList(new QueryWrapper<AccountSnapshotHead>()
                .eq("account_id", account.getId()).between("trade_date", row.getStartDate(), row.getEndDate()))) {
            current.put(head.getTradeDate().toString(), head.getSnapshotId()
                + (head.getInvalidatedBy() == null ? ":VALID" : ":INVALIDATED"));
        }
        boolean stale = !expected.equals(current) || !Objects.equals(row.getBenchmarkCode(), account.getBenchmarkCode());
        return new AccountReturnView(row.getId(), row.getStartDate().toString(), row.getEndDate().toString(),
            row.getCreatedAt().atOffset(ZoneOffset.UTC).withOffsetSameInstant(ZoneOffset.ofHours(8)).toString(),
            stale ? "STALE" : "CURRENT", stale ? "源快照或账户基准已变化；保留原结果，请按原区间显式重算" : null,
            row.getBenchmarkCode(), full ? row.getResultJson() : null, full ? row.getInputJson() : null);
    }

    /** 日常写入口锁定配置归属下的账户；普通接口不能伪造历史上下文。 */
    private Account daily(String id) {
        return daily(id, true);
    }

    /** 原结果GET不获取账务写锁；写路径仍使用同一归属条件及锁。 */
    private Account daily(String id, boolean lock) {
        Account account = lock ? accounts.lockById(id) : accounts.selectById(id);
        if (account == null || !owner.equals(account.getOwnerId()) || !"DAILY".equals(account.getAccountType())
                || !Set.of("CUSTOM", "STRATEGY").contains(account.getManagementMode())) {
            throw new BusinessException(40401, "账户不存在或不属于当前日常范围");
        }
        return account;
    }

    /** 起止端点为闭市日终，日期/身份校验覆盖进程内和HTTP入口。 */
    private void validate(AccountReturnRequest request, boolean historical) {
        if (request.eventId() == null || !request.eventId().matches("[A-Za-z0-9][A-Za-z0-9_.:-]{0,63}")
                || request.startDate() == null || request.endDate() == null
                || request.startDate().isAfter(request.endDate())
                || ChronoUnit.DAYS.between(request.startDate(), request.endDate()) > (historical ? 24900 : 365)) {
            throw new BusinessException(40001, historical ? "历史收益区间超过原计划范围或事件身份非法" : "收益区间须为366自然日内的有效起止日期，事件身份须合法");
        }
    }

    /** 不接受换日期、错来源、缺样本或浮点数值的远程结果，不在Java重建收益算法。 */
    private void verify(AccountReturnPlan plan, AccountReturnResult result) {
        if (result == null || result.schemaVersion() != 1 || !"h-returns-v1".equals(result.calculationVersion())
                || !plan.startDate().equals(result.startDate()) || !plan.endDate().equals(result.endDate())
                || result.points() == null || result.points().size() != plan.dates().size()
                || result.summary() == null || result.benchmark() == null
                || !Objects.equals(result.benchmark().get("code"), plan.benchmark().code())) {
            throw new IllegalArgumentException("H return contract mismatch");
        }
        Map<String, Map<String, Object>> sources = new HashMap<>();
        for (Map<String, Object> source : plan.snapshots()) {
            sources.put(source.get("tradeDate").toString(), source);
        }
        for (int index = 0; index < plan.dates().size(); index++) {
            String date = plan.dates().get(index).toString();
            Map<String, Object> point = result.points().get(index);
            Map<String, Object> source = sources.get(date);
            if (!date.equals(point.get("tradeDate"))
                    || !Objects.equals(point.get("snapshotId"), source == null ? null : source.get("snapshotId"))
                    || !List.of("VALID", "INVALIDATED", "MISSING", "INCONSISTENT", "SEGMENT_ENDED").contains(point.get("status"))) {
                throw new IllegalArgumentException("H return point mismatch");
            }
            if (point.get("nav") != null) {
                if (source == null || !"VALID".equals(source.get("status")) || !"VALID".equals(point.get("status"))
                        || !(point.get("nav") instanceof String nav) || !nav.matches("[0-9]+\\.[0-9]{18}")
                        || new BigDecimal(nav).signum() <= 0) {
                    throw new IllegalArgumentException("H return invalid NAV");
                }
                for (String field : List.of("cash", "frozen", "marketValue", "totalAssets", "shares")) {
                    if (!(point.get(field) instanceof String value)
                            || new BigDecimal(value).compareTo(new BigDecimal(source.get(field).toString())) != 0) {
                        throw new IllegalArgumentException("H return fact mismatch");
                    }
                }
            }
        }
    }

    /** 输入和结果在H同事务保存，原读不访问远端依赖。 */
    private String encode(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("H收益原结果无法保存", failure);
        }
    }

    /** 只读取本域已保存的确定模型。 */
    private <T> T decode(String value, Class<T> type) {
        try {
            return json.readValue(value, type);
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("H收益原依据无法读取", failure);
        }
    }
}
