"""手工构建适配：只读取实际行业，纯权重算法仍由 CAP-13 承担。"""

from datetime import date, datetime
from typing import Annotated, Literal
from zoneinfo import ZoneInfo

from pydantic import Field

from app.repository.basic_data_repo import BasicDataRepo
from app.schemas.portfolio_weights import Number, StockIdentity, WeightRequest
from app.service.investment.portfolio_weights import calculate_weights


class ManualStock(StockIdentity):
    """上游只提交选择和依据，不能注入行业。"""

    basis: Number | None = None


class ManualPreviewRequest(WeightRequest):
    """D1-G4 受控协议；评分和市值真实取数留后续任务。"""

    mode: Literal["ABSOLUTE", "RELATIVE", "EQUAL"]
    selected: Annotated[tuple[ManualStock, ...], Field(max_length=100000)]


def _day(value: object) -> date:
    """严格读取来源日期，不将空日期当作最新。"""
    if isinstance(value, datetime):
        return value.date()
    if isinstance(value, date):
        return value
    return date.fromisoformat(str(value))


def _industry(members: list[dict], tree: list[dict], today: date) -> tuple[dict | None, str, list[dict]]:
    """最新实际三级归属必须唯一，并有完整已发布 SW 父级链。"""
    if not members:
        return None, "MISSING_MEMBERSHIP", []
    try:
        latest = max(_day(row.get("trade_date")) for row in members)
    except (ValueError, TypeError):
        return None, "INVALID_MEMBERSHIP_DATE", []
    if latest > today:
        return None, "FUTURE_MEMBERSHIP", []
    current = [row for row in members if _day(row.get("trade_date")) == latest]
    if len(current) != 1:
        return None, "AMBIGUOUS_MEMBERSHIP", current
    chain = [current[0]]
    for expected, parent_level in (("L3", "L2"), ("L2", "L1")):
        child = chain[-1]
        if child.get("src") != "SW" or child.get("level") != expected or child.get("is_pub") != 1:
            return None, "INVALID_INDUSTRY_TREE", chain
        parents = [row for row in tree if row.get("industry_code") == child.get("parent_code")
                   and row.get("level") == parent_level and row.get("src") == "SW" and row.get("is_pub") == 1]
        if len(parents) != 1:
            return None, "MISSING_OR_AMBIGUOUS_PARENT", chain
        chain.append(parents[0])
    return {"publisherCode": "SW", "level": 1, "code": chain[-1]["index_code"]}, "RESOLVED", chain


async def preview_manual(request: ManualPreviewRequest, repository: BasicDataRepo) -> dict:
    """按完整身份批量读取行业，保存观察依据后调用无状态纯内核。"""
    observed = datetime.now(ZoneInfo("Asia/Shanghai"))
    codes = [item.code for item in request.selected]
    # 全现金无需行业数据；任何来源读取异常交给 HTTP 边界明确失败。
    rows = await repository.get_stock_sw_industry_memberships_by_codes(codes) if codes else []
    tree = await repository.get_sw_industry_level_rows() if codes else []
    payload = request.model_dump(mode="json", by_alias=True)
    evidence = []
    for selected in payload["selected"]:
        code = selected["code"]
        # 旧 repository 为展示兼容后缀别名，投资适配必须只认完整相同代码。
        actual = [row for row in rows if row.get("stock_code") == code]
        industry, status, chain = _industry(actual, tree, observed.date())
        selected["industry"] = industry
        evidence.append({"targetType": "STOCK", "code": code, "status": status,
                         "membershipRows": actual, "industryChain": chain})
    result = calculate_weights(payload)
    return {"result": result.model_dump(mode="json", by_alias=True),
            "industryEvidence": {"source": "index_constituent_data+index_industry_level",
                                 "resolvedAt": observed.isoformat(), "members": evidence}}
