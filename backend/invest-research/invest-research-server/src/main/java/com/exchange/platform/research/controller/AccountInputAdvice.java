package com.exchange.platform.research.controller;

import com.exchange.platform.common.core.result.ApiResponse;
import com.exchange.platform.common.server.support.RequestIdHolder;
import javax.servlet.http.HttpServletRequest;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** H严格JSON边界只影响本控制器，避免修改其他域的既有交换行为。 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = AccountController.class)
public class AccountInputAdvice {
    /** 类型错误/未授权字段明确为输入失败，不泄露完整金额请求或内部栈。 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiResponse<Void>> invalidJson(HttpMessageNotReadableException failure, HttpServletRequest request) {
        return ResponseEntity.badRequest().body(ApiResponse.fail(40001,
            "账户请求字段或类型不合法，金额必须为十进制文本", RequestIdHolder.getRequestId(request)));
    }
}
