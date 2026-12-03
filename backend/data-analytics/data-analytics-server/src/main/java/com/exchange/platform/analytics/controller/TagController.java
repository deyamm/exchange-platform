package com.exchange.platform.analytics.controller;

import javax.servlet.http.HttpServletRequest;
import javax.validation.Valid;
import org.springframework.web.bind.annotation.*;
import com.exchange.platform.analytics.api.enums.CommonStatus;
import com.exchange.platform.analytics.api.request.*;
import com.exchange.platform.analytics.service.TagService;
import com.exchange.platform.common.core.enums.MarketAssetType;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;

/**
 * 标签管理、来源查询和规则标签刷新接口，统一复用分析模块的响应与请求 ID。
 */
@RestController
@RequestMapping("/api/v1/analytics")
public class TagController {
    private final TagService service;

    /** 注入标签业务服务。 */
    public TagController(TagService service) {
        this.service = service;
    }

    /**
     * 为标签接口返回统一响应信封，并关联本次请求 ID。
     */
    private <T> ApiResponse<T> ok(T value, HttpServletRequest r) {
        return ApiResponse.success(value, RequestIdHolder.getRequestId(r));
    }

    /**
     * 只使用服务端认证主体记录操作人；未接入身份时记录 anonymous，不接受客户端自报身份。
     */
    private String actor(HttpServletRequest r) {
        return r.getUserPrincipal() == null ? "anonymous" : r.getUserPrincipal().getName();
    }

    /**
     * 按类型、分类和来源分页查询共享标签。
     */
    @GetMapping("/tags")
    public Object list(@ModelAttribute TagQueryRequest q, HttpServletRequest r) {
        return ok(service.list(q), r);
    }

    /**
     * 查询指定标签定义。
     */
    @GetMapping("/tags/{code}")
    public Object get(@PathVariable String code, HttpServletRequest r) {
        return ok(service.get(code), r);
    }

    /**
     * 校验请求并保存标签定义，由服务端补充审计身份。
     */
    @PostMapping("/tags")
    public Object save(@Valid @RequestBody TagSaveRequest q, HttpServletRequest r) {
        return ok(service.save(q, actor(r)), r);
    }

    /**
     * 标签启停请求，业务层负责限制允许的状态。
     */
    public record StatusRequest(
            CommonStatus status) {
    }

    /**
     * 启用或停用标签，保留现有来源及证据。
     */
    @PostMapping("/tags/{code}/status")
    public Object status(@PathVariable String code, @RequestBody StatusRequest q, HttpServletRequest r) {
        return ok(service.status(code, q.status(), actor(r)), r);
    }

    /**
     * 删除从未使用的标签。
     */
    @DeleteMapping("/tags/{code}")
    public Object delete(@PathVariable String code, HttpServletRequest r) {
        service.delete(code);
        return ok(null, r);
    }

    /**
     * 对所选标的原子保存手工标签及特征描述。
     */
    @PostMapping("/tags/{code}/manual-targets")
    public Object manual(@PathVariable String code, @Valid @RequestBody ManualTagRequest q, HttpServletRequest r) {
        return ok(service.manual(code, q, actor(r)), r);
    }

    /**
     * 按标的类型和编码撤销手工来源。
     */
    @DeleteMapping("/tags/{code}/manual-targets/{target}")
    public Object remove(@PathVariable String code, @PathVariable String target,
            @RequestParam MarketAssetType targetType, HttpServletRequest r) {
        service.removeManual(code, targetType, target, actor(r));
        return ok(null, r);
    }

    /**
     * 分页查询指定标签下的有效、待确认或失效标的。
     */
    @GetMapping("/tags/{code}/targets")
    public Object targets(@PathVariable String code, @ModelAttribute TagQueryRequest q, HttpServletRequest r) {
        return ok(service.targets(code, q), r);
    }

    /**
     * 按完整标的身份分页查询其标签汇总结果。
     */
    @GetMapping("/target-tags")
    public Object targetTags(@ModelAttribute TagQueryRequest q, HttpServletRequest r) {
        return ok(service.targets(null, q), r);
    }

    /**
     * 按需分页展开某个标的的标签来源。
     */
    @GetMapping("/tags/{code}/targets/{target}/sources")
    public Object sources(@PathVariable String code, @PathVariable String target,
            @RequestParam MarketAssetType targetType, @RequestParam(defaultValue = "1") int pageNo,
            @RequestParam(defaultValue = "20") int pageSize, HttpServletRequest r) {
        return ok(service.sources(code, targetType, target, pageNo, pageSize), r);
    }

    /**
     * 读取指定来源保存的计算依据，避免列表加载完整证据。
     */
    @GetMapping("/tags/{code}/sources/{id}/evidence")
    public Object evidence(@PathVariable String code, @PathVariable Long id, HttpServletRequest r) {
        return ok(service.evidence(code, id), r);
    }

    /**
     * 分页查询标签关联的共享规则。
     */
    @GetMapping("/tags/{code}/rules")
    public Object rules(@PathVariable String code, @RequestParam(defaultValue = "1") int pageNo,
            @RequestParam(defaultValue = "20") int pageSize, HttpServletRequest r) {
        return ok(service.rules(code, pageNo, pageSize), r);
    }

    /**
     * 接受规则标签刷新请求；返回待处理数量，不同步执行指标计算。
     */
    @PostMapping("/alert-rules/{code}/tag-refresh")
    public Object refresh(@PathVariable String code, HttpServletRequest r) {
        return ok(service.refresh(code), r);
    }
}
