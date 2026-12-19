package com.exchange.platform.research.controller;

import javax.servlet.http.HttpServletRequest;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;

/**
 * 仅处理本模块的绑定错误，沿用公共业务异常及字段校验异常协议。
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {PortfolioController.class, AssetAllocationController.class,
        PortfolioBuildController.class})
public class PortfolioRequestAdvice {

    /**
     * 将畸形 JSON 和路径或查询参数类型错误统一转换为客户端可识别的响应。
     */
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ApiResponse<Void>> invalidRequest(Exception failure, HttpServletRequest request) {
        return ResponseEntity.badRequest().body(
                ApiResponse.fail(4001, "请求格式或参数类型无效", RequestIdHolder.getRequestId(request)));
    }
}
