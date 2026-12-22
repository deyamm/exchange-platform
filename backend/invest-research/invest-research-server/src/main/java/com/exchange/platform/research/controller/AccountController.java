package com.exchange.platform.research.controller;

import com.exchange.platform.common.core.page.PageResult;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.api.request.*;
import com.exchange.platform.research.api.response.*;
import com.exchange.platform.research.service.AccountService;
import java.util.List;
import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

/** 唯一公开入口固定为日常个人自定义账户，历史上下文不做HTTP绑定。 */
@Validated
@RestController
@RequestMapping("/api/v1/research/accounts")
public class AccountController {
    private final AccountService service;

    /** Controller只绑定协议并委托本域Service事务。 */
    public AccountController(AccountService service) {
        this.service = service;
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
}
