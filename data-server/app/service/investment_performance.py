"""P/B共用的无状态风险计算；调用方负责原净值链及完整区间校验。"""

from decimal import Decimal
from app.service.account_returns import number, text

ONE = Decimal(1)
ZERO = Decimal(0)


def metric(value=None, reason=None):
    """不可用指标必须保留原因，合法零值仍为AVAILABLE。"""
    return dict(
        status="UNAVAILABLE" if value is None else "AVAILABLE",
        value=None if value is None else text(value),
        reason=reason,
    )


def deviation(samples):
    """样本标准差；调用方先保证至少两个有效日收益。"""
    mean = sum(samples, ZERO) / len(samples)
    return (
        sum(((value - mean) ** 2 for value in samples), ZERO) / (len(samples) - 1)
    ).sqrt()


def risk_metrics(daily, end_nav, risk_free_daily=None, risk_free_config_id=None):
    """252交易日，至少两收益；无风险参数缺失不能默认零。"""
    metrics = {}
    if len(daily) < 2:
        for key in (
            "maxDrawdown",
            "annualizedReturn",
            "annualizedVolatility",
            "sharpe",
        ):
            metrics[key] = metric(
                reason="至少需要两个有效日收益样本（含INITIAL至首日日终）"
            )
    else:
        exponent = Decimal(252) / len(daily)
        try:
            annual = end_nav**exponent - ONE
            # The public decimal contract has at most 38 integer digits.
            metrics["annualizedReturn"] = (
                metric(annual)
                if abs(annual) < Decimal("1e38")
                else metric(reason="年化结果超出十进制契约范围")
            )
        except ArithmeticError:
            metrics["annualizedReturn"] = metric(reason="年化结果超出计算域")
        metrics["annualizedVolatility"] = metric(deviation(daily) * Decimal(252).sqrt())
        rate = risk_free_daily
        identity = risk_free_config_id
        if rate is None or identity is None or not identity.strip():
            metrics["sharpe"] = metric(reason="缺少固化的无风险日收益配置BD-20")
        else:
            risk_free = number(rate)
            if risk_free <= -ONE:
                raise ValueError("invalid configured daily risk-free return")
            excess = [value - risk_free for value in daily]
            sigma = deviation(excess)
            metrics["sharpe"] = (
                metric(sum(excess, ZERO) / len(excess) / sigma * Decimal(252).sqrt())
                if sigma > 0
                else metric(reason="日超额收益样本标准差为零")
            )
    return metrics
