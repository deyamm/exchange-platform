package com.exchange.platform.research.controller;

import com.exchange.platform.common.core.exception.BusinessException;
import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.api.request.*;
import com.exchange.platform.research.api.response.*;
import com.exchange.platform.research.service.AccountDailyValuationService;
import com.exchange.platform.research.service.AccountOrderService;
import com.exchange.platform.research.service.AccountReturnService;
import com.exchange.platform.research.service.AccountService;
import com.exchange.platform.research.service.AccountSnapshotService;
import java.time.LocalDate;
import java.util.List;
import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/** 唯一公开入口固定为日常个人自定义账户，历史上下文不做HTTP绑定。 */
@Validated
@RestController
@RequestMapping("/api/v1/research/accounts")
public class AccountController {
    private final AccountDailyValuationService dailyValuation;
    private final AccountService service;
    private final AccountOrderService orderService;
    private final AccountSnapshotService snapshots;
    private final AccountReturnService returns;

    /** Controller只绑定协议并委托本域Service事务。 */
    public AccountController(AccountDailyValuationService dailyValuation, AccountService service, AccountOrderService orderService,
            AccountSnapshotService snapshots, AccountReturnService returns) {
        this.dailyValuation = dailyValuation;
        this.service = service;
        this.orderService = orderService;
        this.snapshots = snapshots;
        this.returns = returns;
    }

    /** 显式保存日终区间收益和可信依据，不能提交客户端价格或份额。 */
    @PostMapping("/{id}/returns")
    public ApiResponse<AccountReturnView> calculateReturns(@PathVariable String id,
            @Valid @RequestBody AccountReturnRequest request, HttpServletRequest http) {
        return ApiResponse.success(returns.calculate(id, request), RequestIdHolder.getRequestId(http));
    }

    /** 日期筛选只查询，不生成报告。 */
    @GetMapping("/{id}/returns/series")
    public ApiResponse<AccountReturnView> returnSeries(@PathVariable String id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            HttpServletRequest http) {
        return ApiResponse.success(startDate == null && endDate == null ? returns.latest(id) : returns.query(id, startDate, endDate), RequestIdHolder.getRequestId(http));
    }

    /** 收益记录摘要分页，不重新请求行情或计算。 */
    @GetMapping("/{id}/returns")
    public ApiResponse<PageResult<AccountReturnView>> returnPage(@PathVariable String id,
            @RequestParam(defaultValue = "1") @Min(1) int pageNo,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize, HttpServletRequest http) {
        return ApiResponse.success(returns.page(id, pageNo, pageSize), RequestIdHolder.getRequestId(http));
    }

    /** 回看指定原分析；源变更仅提示失效，不覆盖已保存结果。 */
    @GetMapping("/{id}/returns/{returnId}")
    public ApiResponse<AccountReturnView> returnDetail(@PathVariable String id, @PathVariable String returnId,
            HttpServletRequest http) {
        return ApiResponse.success(returns.get(id, returnId), RequestIdHolder.getRequestId(http));
    }

    /** 分页列出当前部署个人的日常账户。 */
    @GetMapping
    public ApiResponse<PageResult<AccountView>> page(@RequestParam(defaultValue = "1") @Min(1) int pageNo,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize, HttpServletRequest http) {
        return ApiResponse.success(service.page(pageNo, pageSize), RequestIdHolder.getRequestId(http));
    }

    /** 读取当前日常账户。 */
    @GetMapping("/{id}")
    public ApiResponse<AccountView> get(@PathVariable String id, HttpServletRequest http) {
        return ApiResponse.success(service.get(id), RequestIdHolder.getRequestId(http));
    }

    /** 创建日常自定义账户并原子记初始资金。 */
    @PostMapping
    public ApiResponse<AccountView> create(@Valid @RequestBody AccountCreateRequest request, HttpServletRequest http) {
        return ApiResponse.success(service.create(request), RequestIdHolder.getRequestId(http));
    }

    /** 版本保护基础编辑及可选基准清除。 */
    @PutMapping("/{id}")
    public ApiResponse<AccountView> update(@PathVariable String id,
            @Valid @RequestBody AccountUpdateRequest request, HttpServletRequest http) {
        return ApiResponse.success(service.update(id, request), RequestIdHolder.getRequestId(http));
    }

    /** 启停账户；后端复核活动预留。 */
    @PostMapping("/{id}/status")
    public ApiResponse<AccountView> status(@PathVariable String id,
            @Valid @RequestBody AccountStatusRequest request, HttpServletRequest http) {
        return ApiResponse.success(service.status(id, request), RequestIdHolder.getRequestId(http));
    }

    /** 记录带业务事件身份的虚拟外部资金流。 */
    @PostMapping("/{id}/cash-flows")
    public ApiResponse<AccountView> cashFlow(@PathVariable String id,
            @Valid @RequestBody AccountCashFlowRequest request, HttpServletRequest http) {
        return ApiResponse.success(service.cashFlow(id, request), RequestIdHolder.getRequestId(http));
    }

    /** 返回原资金/冻结事实及保存的份额计算依据。 */
    @GetMapping("/{id}/ledger")
    public ApiResponse<PageResult<AccountLedgerView>> ledger(@PathVariable String id,
            @RequestParam(defaultValue = "1") @Min(1) int pageNo,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize, HttpServletRequest http) {
        return ApiResponse.success(service.ledger(id, pageNo, pageSize), RequestIdHolder.getRequestId(http));
    }

    /** 持锁对账余额、资金流水及活动预留。 */
    @GetMapping("/{id}/reconciliation")
    public ApiResponse<AccountReconciliationView> reconcile(@PathVariable String id, HttpServletRequest http) {
        return ApiResponse.success(service.reconcile(id), RequestIdHolder.getRequestId(http));
    }

    /** 按下一个09:15交易日窗口计算委托预览。 */
    @PostMapping("/{id}/orders/preview")
    public ApiResponse<AccountOrderPreviewView> previewOrder(@PathVariable String id,
            @Valid @RequestBody AccountOrderRequest request, HttpServletRequest http) {
        return ApiResponse.success(orderService.preview(id, request), RequestIdHolder.getRequestId(http));
    }

    /** 创建带真实现金/股份预留的日级待处理委托。 */
    @PostMapping("/{id}/orders")
    public ApiResponse<AccountOrderView> submitOrder(@PathVariable String id,
            @Valid @RequestBody AccountOrderRequest request, HttpServletRequest http) {
        if (request.previewFingerprint() == null || request.previewFingerprint().isBlank()) {
            throw new BusinessException(40001, "提交前请先完成预览");
        }
        return ApiResponse.success(orderService.submit(id, request), RequestIdHolder.getRequestId(http));
    }

    /** 仅取消待处理委托并释放原预留。 */
    @PostMapping("/{id}/orders/{eventId}/cancel")
    public ApiResponse<AccountOrderView> cancelOrder(@PathVariable String id, @PathVariable String eventId,
            HttpServletRequest http) {
        return ApiResponse.success(orderService.cancel(id, eventId), RequestIdHolder.getRequestId(http));
    }

    /** 查询原委托/成交记录。 */
    @GetMapping("/{id}/orders")
    public ApiResponse<PageResult<AccountOrderView>> orders(@PathVariable String id,
            @RequestParam(defaultValue = "1") @Min(1) int pageNo,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize, HttpServletRequest http) {
        return ApiResponse.success(orderService.orders(id, pageNo, pageSize), RequestIdHolder.getRequestId(http));
    }

    /** 查询当前实际持仓、成本、盈亏和价格日期。 */
    @GetMapping("/{id}/positions")
    public ApiResponse<PageResult<AccountPositionView>> positions(@PathVariable String id,
            @RequestParam(defaultValue = "1") @Min(1) int pageNo,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize, HttpServletRequest http) {
        return ApiResponse.success(orderService.positions(id, pageNo, pageSize), RequestIdHolder.getRequestId(http));
    }

    /** 查询已应用公司行为与持久计算依据。 */
    @GetMapping("/{id}/corporate-actions")
    public ApiResponse<PageResult<AccountCorporateActionView>> corporateActions(@PathVariable String id,
            @RequestParam(defaultValue = "1") @Min(1) int pageNo,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize, HttpServletRequest http) {
        return ApiResponse.success(orderService.corporateActions(id, pageNo, pageSize), RequestIdHolder.getRequestId(http));
    }

    /** 日终失败状态与完成时间可独立查看。 */
    @GetMapping("/{id}/daily-valuations")
    public ApiResponse<AccountDailyValuationView> dailyStatus(@PathVariable String id, HttpServletRequest http) {
        return ApiResponse.success(dailyValuation.status(id), RequestIdHolder.getRequestId(http));
    }

    /** 异常恢复入口，普通日期筛选不触发维护。 */
    @PostMapping("/{id}/daily-valuations/retry")
    public ApiResponse<Void> retryDaily(@PathVariable String id, HttpServletRequest http) {
        dailyValuation.retry(id);
        return ApiResponse.success(null, RequestIdHolder.getRequestId(http));
    }

    /** 按交易日过滤原修订版本，分页不重算。 */
    @GetMapping("/{id}/snapshots")
    public ApiResponse<PageResult<AccountSnapshotView>> snapshotPage(@PathVariable String id,
            @RequestParam(required = false) @DateTimeFormat(iso =
                DateTimeFormat.ISO.DATE) LocalDate tradeDate,
            @RequestParam(defaultValue = "1") @Min(1) int pageNo,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int pageSize, HttpServletRequest http) {
        return ApiResponse.success(snapshots.page(id, tradeDate, pageNo, pageSize), RequestIdHolder.getRequestId(http));
    }

    /** 查询指定账户快照及逐证券估值证据。 */
    @GetMapping("/{id}/snapshots/{snapshotId}")
    public ApiResponse<AccountSnapshotView> snapshot(@PathVariable String id, @PathVariable String snapshotId,
            HttpServletRequest http) {
        return ApiResponse.success(snapshots.get(id, snapshotId), RequestIdHolder.getRequestId(http));
    }

    /** 引用前版显式更正，保留原因及受影响后续日期。 */
    @PostMapping("/{id}/snapshots/{snapshotId}/corrections")
    public ApiResponse<AccountSnapshotView> correctSnapshot(@PathVariable String id, @PathVariable String snapshotId,
            @Valid @RequestBody AccountSnapshotCorrectionRequest request, HttpServletRequest http) {
        return ApiResponse.success(snapshots.correct(id, snapshotId, request), RequestIdHolder.getRequestId(http));
    }
}
