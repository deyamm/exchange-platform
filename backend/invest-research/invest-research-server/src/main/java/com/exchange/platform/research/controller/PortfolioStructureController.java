package com.exchange.platform.research.controller;

import java.time.LocalDate;
import javax.servlet.http.HttpServletRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import com.exchange.platform.research.service.PortfolioStructureService;
import com.fasterxml.jackson.databind.JsonNode;

/** P-05日期明确的独立组合只读入口，无计算保存或估值动作。 */
@RestController
@RequestMapping("/api/v1/research/portfolios/{id}/structure")
public class PortfolioStructureController {
    private final PortfolioStructureService service;

    /** 控制器仅绑定业务条件，受信原事实由服务读取。 */
    public PortfolioStructureController(PortfolioStructureService service) {
        this.service = service;
    }

    /** 数量排除现金；权重分母显式指定；区间日收益来自原P快照。 */
    @GetMapping
    public ApiResponse<JsonNode> analyze(@PathVariable String id,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOfDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "TOTAL") String weightBasis,
            @RequestParam(defaultValue = "5") int topN, HttpServletRequest http) {
        return ApiResponse.success(service.analyze(id, asOfDate, fromDate, toDate, weightBasis, topN),
            RequestIdHolder.getRequestId(http));
    }
}
