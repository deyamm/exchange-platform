"""D1-G3 pure weight calculation protocol; no business or data-source state."""

from decimal import Decimal, InvalidOperation
from typing import Annotated, Literal

from pydantic import BaseModel, BeforeValidator, ConfigDict, Field, field_validator
from pydantic.alias_generators import to_camel


def finite_decimal(value: object) -> Decimal:
    """Accept explicit decimal values, never booleans, floats or missing data.

    JSON callers should send strings (or integers); floats have already lost
    information before reaching this pure boundary.
    """
    if isinstance(value, bool) or not isinstance(value, (str, int, Decimal)):
        raise ValueError("use a finite decimal string, integer or Decimal")
    if isinstance(value, str) and len(value) > 128:
        raise ValueError("decimal input is too long")
    try:
        number = Decimal(value)
    except InvalidOperation as exc:
        raise ValueError("invalid decimal") from exc
    if not number.is_finite():
        raise ValueError("decimal must be finite")
    # Bound coefficients and exponents before exact arithmetic. Do not round.
    if len(number.as_tuple().digits) > 38 or not -18 <= number.as_tuple().exponent <= 20:
        raise ValueError("decimal exceeds 38 digits or supported exponent [-18,20]")
    return number


Number = Annotated[Decimal, BeforeValidator(finite_decimal), Field(ge=0)]
Ratio = Annotated[Number, Field(le=1, decimal_places=8)]
Count = Annotated[int, Field(strict=True, ge=0, le=100000)]
Code = Annotated[str, Field(strict=True, min_length=3, max_length=64, pattern=r"^[A-Z0-9]+\.[A-Z0-9]+$")]


class WeightModel(BaseModel):
    model_config = ConfigDict(
        alias_generator=to_camel, populate_by_name=True, extra="forbid", frozen=True,
        revalidate_instances="always",
    )


class StockIdentity(WeightModel):
    target_type: Literal["STOCK"]
    code: Code


class IndustryIdentity(WeightModel):
    """One actual SW level-1 membership; source resolution is outside G3."""

    publisher_code: Literal["SW"]
    level: Literal[1]
    code: Annotated[str, Field(pattern=r"^[0-9]{6}\.SI$")]

    @field_validator("level", mode="before")
    @classmethod
    def strict_level(cls, value: object) -> object:
        if type(value) is not int:
            raise ValueError("industry level must be the integer 1")
        return value


class SelectedStock(StockIdentity):
    basis: Number | None = None
    industry: IndustryIdentity | None = None


class AllocationBand(WeightModel):
    target: Ratio
    min: Ratio
    max: Ratio


class WeightConstraints(WeightModel):
    asset_types: Annotated[tuple[Literal["STOCK", "CASH"], ...], Field(min_length=1, max_length=2)]
    stock: AllocationBand
    cash: AllocationBand
    max_single_weight: Ratio
    max_industry_weight: Ratio
    min_holdings: Count
    max_holdings: Count
    min_cash_weight: Ratio


class WeightRequest(WeightModel):
    protocol_version: Literal["portfolio-weights-v1"]
    mode: Literal["ABSOLUTE", "RELATIVE", "EQUAL", "SCORE", "MARKET_CAP"]
    exposure: Ratio
    allowed_scope: Annotated[tuple[StockIdentity, ...], Field(max_length=100000)]
    selected: Annotated[tuple[SelectedStock, ...], Field(max_length=100000)]
    constraints: WeightConstraints


class RuleCheck(WeightModel):
    rule: str
    subject: str
    passed: bool
    actual: str
    expected: str


class TargetWeight(WeightModel):
    target_type: Literal["STOCK"] = "STOCK"
    code: str
    weight: str | None
    exact_numerator: str
    exact_denominator: str
    basis: str
    industry: IndustryIdentity | None


class IndustryWeight(WeightModel):
    industry: IndustryIdentity
    weight: str


class WeightResult(WeightModel):
    algorithm_version: Literal["portfolio-weights-v1"] = "portfolio-weights-v1"
    status: Literal["SUCCESS", "INVALID_INPUT", "CONSTRAINT_FAILED", "PRECISION_FAILED"]
    input: WeightRequest | None
    targets: tuple[TargetWeight, ...] = ()
    stock_weight: str | None = None
    cash_weight: str | None = None
    exact_stock_weight: str | None = None
    exact_cash_weight: str | None = None
    industry_weights: tuple[IndustryWeight, ...] = ()
    checks: tuple[RuleCheck, ...]
