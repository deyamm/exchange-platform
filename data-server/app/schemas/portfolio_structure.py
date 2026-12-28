"""P-05只读统计协议；Java提供原P事实，不接收页面自造的行情。"""

from datetime import date
from typing import Any, Literal

from pydantic import Field, model_validator

from app.schemas.portfolio_valuation import PortfolioModel, ValuationMember, ValuationResult


class StructureClassification(PortfolioModel):
    """只有带对应日期证据的分类才可传入；None表示未覆盖。"""

    asset_code: str
    basis_date: date
    evidence: str = Field(min_length=1, max_length=500)
    market: str | None = None
    industry: str | None = None
    boards: list[str] | None = Field(default=None, max_length=100)


class StructureSnapshot(PortfolioModel):
    """原快照身份和有效修订，由Java核对所属组合。"""

    snapshot_id: str
    revision: int = Field(ge=1)
    result: ValuationResult


class PortfolioStructurePlan(PortfolioModel):
    """按原配置日期及有界区间组织，无持久化或估值副作用。"""

    schema_version: Literal[1] = 1
    portfolio_id: str
    source: Literal["INDEPENDENT"] = "INDEPENDENT"
    as_of_date: date
    from_date: date
    to_date: date
    weight_basis: Literal["TOTAL", "SECURITIES"] = "TOTAL"
    top_n: int = Field(default=5, ge=1, le=500)
    configuration_id: str
    effective_date: date
    asset_type: Literal["STOCK", "INDEX"]
    members: list[ValuationMember] = Field(max_length=500)
    snapshot: StructureSnapshot | None
    observations: list[StructureSnapshot] = Field(max_length=366)
    expected_dates: list[date] = Field(max_length=366)
    calendar_diagnostic: str | None = None
    classifications: list[StructureClassification] = Field(max_length=500)

    @model_validator(mode="after")
    def validate_basis(self):
        """日期、原对象及唯一身份不允许静默纠正。"""
        if not self.from_date <= self.to_date <= self.as_of_date:
            raise ValueError("P-05 invalid observation interval")
        if (self.to_date - self.from_date).days >= 366:
            raise ValueError("P-05 interval exceeds 366 calendar days")
        if self.effective_date > self.as_of_date:
            raise ValueError("P-05 configuration is not effective")
        codes = [item.asset_code for item in self.members]
        if len(codes) != len(set(codes)):
            raise ValueError("P-05 duplicate configuration identity")
        classified = [item.asset_code for item in self.classifications]
        if len(classified) != len(set(classified)) or not set(classified) <= set(codes):
            raise ValueError("P-05 classification identity mismatch")
        if any(item.basis_date != self.as_of_date for item in self.classifications):
            raise ValueError("P-05 classification date mismatch")
        dates = [item.result.trade_date for item in self.observations]
        if dates != sorted(set(dates)) or any(
            not self.from_date <= day <= self.to_date for day in dates
        ):
            raise ValueError("P-05 invalid/duplicate observation date")
        if self.expected_dates != sorted(set(self.expected_dates)) or any(
            not self.from_date <= day <= self.to_date for day in self.expected_dates
        ):
            raise ValueError("P-05 invalid expected dates")
        if self.snapshot and (
            self.snapshot.result.trade_date != self.as_of_date
            or self.snapshot.result.configuration_id != self.configuration_id
            or {item.asset_code for item in self.snapshot.result.members} != set(codes)
        ):
            raise ValueError("P-05 structure snapshot does not match configuration/date")
        return self


class PortfolioStructureResult(PortfolioModel):
    """比率18位Decimal文本，空值配原因；嵌套明细不含业务实体。"""

    schema_version: Literal[1] = 1
    calculation_version: Literal["p-structure-v1"] = "p-structure-v1"
    portfolio_id: str
    source: Literal["INDEPENDENT"] = "INDEPENDENT"
    as_of_date: date
    from_date: date
    to_date: date
    configuration_id: str
    effective_date: date
    snapshot_id: str | None
    snapshot_revision: int | None
    weight_basis: Literal["TOTAL", "SECURITIES"]
    rules: dict[str, Any]
    members: list[dict[str, Any]]
    cash: dict[str, Any]
    distributions: dict[str, list[dict[str, Any]]]
    concentration: dict[str, Any]
    correlation: dict[str, Any]
    diagnostics: list[str]
