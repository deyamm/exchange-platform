"""D1-G3 golden allocations and hard constraints; no external services or mocks."""

from concurrent.futures import ThreadPoolExecutor
from copy import deepcopy
from decimal import Decimal, localcontext
from fractions import Fraction
import json
import subprocess
import sys
import unittest

from app.schemas.portfolio_weights import WeightRequest
from app.service.investment.portfolio_weights import calculate_weights


def request(mode="EQUAL", basis=None):
    codes = ["000001.SZ", "000002.SZ", "600000.SH", "600001.SH"]
    selected = [dict(targetType="STOCK", code=code, industry=dict(
        publisherCode="SW", level=1, code="801010.SI" if index < 2 else "801020.SI"
    )) for index, code in enumerate(codes)]
    if basis is not None:
        for stock, value in zip(selected, basis):
            stock["basis"] = value
    return dict(
        protocolVersion="portfolio-weights-v1", mode=mode, exposure="0.8",
        allowedScope=[dict(targetType="STOCK", code=code) for code in codes], selected=selected,
        constraints=dict(assetTypes=["STOCK", "CASH"], stock=dict(target="0.8", min="0", max="1"),
                         cash=dict(target="0.2", min="0", max="1"), maxSingleWeight="1",
                         maxIndustryWeight="1", minHoldings=0, maxHoldings=10, minCashWeight="0"),
    )


class PortfolioWeightsTest(unittest.TestCase):
    def assert_status(self, payload, status, rule=None):
        result = calculate_weights(payload)
        self.assertEqual(result.status, status, result.model_dump_json(by_alias=True))
        if rule is not None:
            self.assertIn(rule, [check.rule for check in result.checks if not check.passed])
        return result

    def test_equal_golden(self):
        result = self.assert_status(request(), "SUCCESS")
        self.assertEqual([target.weight for target in result.targets], ["0.200000000000000000"] * 4)
        self.assertEqual(result.stock_weight, "0.800000000000000000")
        self.assertEqual(result.cash_weight, "0.200000000000000000")
        self.assertEqual([item.weight for item in result.industry_weights], ["0.400000000000000000"] * 2)

    def test_relative_equivalent_scalings(self):
        results = [self.assert_status(request("RELATIVE", values), "SUCCESS")
                   for values in (["1"] * 4, ["25"] * 4, ["10000"] * 4)]
        self.assertEqual([[t.weight for t in r.targets] for r in results],
                         [["0.200000000000000000"] * 4] * 3)

    def test_absolute_preserves_original_weights(self):
        values = ["0.1", "0.3", "0.25", "0.15"]
        result = self.assert_status(request("ABSOLUTE", values), "SUCCESS")
        self.assertEqual([Decimal(t.weight) for t in result.targets], list(map(Decimal, values)))
        # Absolute values retain all accepted 18 fractional digits as well.
        values = ["0.100000000000000001", "0.299999999999999999", "0.25", "0.15"]
        result = self.assert_status(request("ABSOLUTE", values), "SUCCESS")
        self.assertEqual([Decimal(t.weight) for t in result.targets], list(map(Decimal, values)))

    def test_score_golden_exact_and_display_are_separate(self):
        result = self.assert_status(request("SCORE", [90, 80, 70, 60]), "SUCCESS")
        self.assertEqual([t.weight for t in result.targets], [
            "0.240000000000000000", "0.213333333333333333", "0.186666666666666667", "0.160000000000000000"])
        self.assertEqual([Fraction(int(t.exact_numerator), int(t.exact_denominator)) for t in result.targets],
                         [Fraction(6, 25), Fraction(16, 75), Fraction(14, 75), Fraction(4, 25)])
        display = [(Decimal(t.weight) * 100).quantize(Decimal("0.01")) for t in result.targets]
        self.assertEqual(display, list(map(Decimal, ["24.00", "21.33", "18.67", "16.00"])))

    def test_market_cap_golden_and_limit_rejection(self):
        payload = request("MARKET_CAP", [400, 300, 200, 100])
        result = self.assert_status(payload, "SUCCESS")
        self.assertEqual([Decimal(t.weight) for t in result.targets], list(map(Decimal, [".32", ".24", ".16", ".08"])))
        payload["constraints"]["maxSingleWeight"] = "0.25"
        result = self.assert_status(payload, "CONSTRAINT_FAILED", "SINGLE_WEIGHT")
        self.assertEqual(result.targets[0].exact_numerator, "8")
        self.assertEqual(result.targets[0].exact_denominator, "25")
        self.assertIsNone(result.targets[0].weight)

    def test_single_stock_fifteen_percent_is_not_relaxed(self):
        payload = request()
        payload["constraints"]["maxSingleWeight"] = "0.15"
        result = self.assert_status(payload, "CONSTRAINT_FAILED", "SINGLE_WEIGHT")
        self.assertEqual(sum(not c.passed and c.rule == "SINGLE_WEIGHT" for c in result.checks), 4)
        self.assertEqual(result.input.constraints.max_single_weight, Decimal(".15"))

    def test_absolute_total_and_overdraft_rejected_without_normalization(self):
        self.assert_status(request("ABSOLUTE", ["0.1"] * 4), "CONSTRAINT_FAILED", "EXPOSURE")
        result = self.assert_status(request("ABSOLUTE", ["0.4"] * 4), "CONSTRAINT_FAILED", "TOTAL_FUNDS")
        self.assertEqual(result.exact_stock_weight, "8/5")
        self.assertEqual(result.exact_cash_weight, "-3/5")

    def test_stock_cash_bands_and_minimum_cash(self):
        for key, field, value, rule in (
            ("stock", "max", "0.7", "STOCK_BAND"),
            ("stock", "min", "0.9", "STOCK_BAND"),
            ("cash", "min", "0.3", "CASH_BAND"),
            ("cash", "max", "0.1", "CASH_BAND"),
        ):
            with self.subTest(key=key, field=field):
                payload = request()
                # Keep the configuration itself valid, fail the computed target.
                payload["constraints"][key][field] = value
                payload["constraints"][key]["target"] = value
                other = "cash" if key == "stock" else "stock"
                payload["constraints"][other]["target"] = str(1 - Decimal(value))
                self.assert_status(payload, "CONSTRAINT_FAILED", rule)
        payload = request()
        payload["exposure"] = "0.9"
        payload["constraints"]["minCashWeight"] = "0.15"
        self.assert_status(payload, "CONSTRAINT_FAILED", "MIN_CASH")

    def test_exposure_may_differ_from_intended_target_inside_bands(self):
        payload = request()
        payload["exposure"] = "0.6"
        result = self.assert_status(payload, "SUCCESS")
        self.assertEqual(result.stock_weight, "0.600000000000000000")
        self.assertEqual(result.cash_weight, "0.400000000000000000")

    def test_industry_concentration_uses_sum_not_each_stock(self):
        payload = request()
        payload["constraints"]["maxIndustryWeight"] = "0.35"
        result = self.assert_status(payload, "CONSTRAINT_FAILED", "INDUSTRY_WEIGHT")
        self.assertEqual([c.actual for c in result.checks if not c.passed], ["2/5", "2/5"])

    def test_unknown_industry_cannot_bypass_even_one_hundred_percent_limit(self):
        payload = request()
        del payload["selected"][0]["industry"]
        self.assert_status(payload, "CONSTRAINT_FAILED", "INDUSTRY_REQUIRED")

    def test_zero_basis_valid_but_does_not_count_as_holding(self):
        payload = request("SCORE", [1, 1, 1, 0])
        del payload["selected"][3]["industry"]
        payload["constraints"]["minHoldings"] = 3
        payload["constraints"]["maxHoldings"] = 3
        result = self.assert_status(payload, "SUCCESS")
        self.assertEqual(result.targets[3].weight, "0.000000000000000000")
        payload["constraints"]["minHoldings"] = 4
        payload["constraints"]["maxHoldings"] = 4
        self.assert_status(payload, "CONSTRAINT_FAILED", "HOLDING_COUNT")

    def test_count_minimum_and_maximum(self):
        for limits in ((0, 3), (5, 5)):
            with self.subTest(limits=limits):
                payload = request()
                payload["constraints"]["minHoldings"], payload["constraints"]["maxHoldings"] = limits
                self.assert_status(payload, "CONSTRAINT_FAILED", "HOLDING_COUNT")

    def test_out_of_scope_and_duplicate_identities(self):
        payload = request()
        payload["allowedScope"].pop()
        self.assert_status(payload, "INVALID_INPUT", "ALLOWED_SCOPE")
        payload = request()
        payload["selected"].append(deepcopy(payload["selected"][0]))
        self.assert_status(payload, "INVALID_INPUT", "DUPLICATE_SELECTION")
        payload = request()
        payload["allowedScope"].append(deepcopy(payload["allowedScope"][0]))
        self.assert_status(payload, "INVALID_INPUT", "DUPLICATE_SCOPE")

    def test_missing_negative_nonfinite_and_zero_basis_all_modes(self):
        for mode in ("ABSOLUTE", "RELATIVE", "SCORE", "MARKET_CAP"):
            for value in (None, "-1", "NaN", "Infinity", True, "", "bad", 0.1, "1e1000000", "1e-1000000"):
                with self.subTest(mode=mode, value=value):
                    result = self.assert_status(request(mode, [value, 1, 1, 1]), "INVALID_INPUT")
                    self.assertFalse(result.targets)
            self.assert_status(request(mode, [0] * 4), "INVALID_INPUT", "BASIS_TOTAL")
            self.assert_status(request(mode), "INVALID_INPUT", "BASIS_MODE")
        self.assert_status(request("EQUAL", [1] * 4), "INVALID_INPUT", "BASIS_MODE")

    def test_schema_rejects_malformed_or_ambiguous_requests(self):
        mutations = (
            lambda p: p.update(extra="ignored?"),
            lambda p: p.update(protocolVersion="v2"),
            lambda p: p.update(mode="OPTIMIZE"),
            lambda p: p.update(exposure="1.01"),
            lambda p: p.update(exposure="-0.1"),
            lambda p: p.update(exposure="0.800000001"),
            lambda p: p.update(exposure=True),
            lambda p: p.update(exposure=0.8),
            lambda p: p["constraints"].update(minHoldings=True),
            lambda p: p["constraints"].update(maxHoldings=4.0),
            lambda p: p["constraints"].update(maxIndustryWeight=None),
            lambda p: p["selected"][0].update(targetType="INDEX"),
            lambda p: p["selected"][0].update(code="000001"),
            lambda p: p["selected"][0].update(name="untrusted"),
            lambda p: p["selected"][0]["industry"].update(publisherCode="EM"),
            lambda p: p["selected"][0]["industry"].update(level=2),
            lambda p: p["selected"][0]["industry"].update(level=True),
        )
        for index, mutate in enumerate(mutations):
            with self.subTest(index=index):
                payload = request()
                mutate(payload)
                self.assert_status(payload, "INVALID_INPUT", "INPUT_SCHEMA")
        for payload in (None, [], "not a request", {}):
            self.assert_status(payload, "INVALID_INPUT", "INPUT_SCHEMA")

    def test_invalid_configuration_is_not_treated_as_usable(self):
        for mutate, rule in (
            (lambda p: p["constraints"]["stock"].update(min="0.9"), "BAND"),
            (lambda p: p["constraints"]["cash"].update(target="0.3"), "TARGET_SUM"),
            (lambda p: p["constraints"].update(assetTypes=["STOCK", "STOCK"]), "ASSET_TYPES"),
            (lambda p: p["constraints"].update(assetTypes=["STOCK"]), "DISALLOWED_ASSET_CONFIG"),
            (lambda p: p["constraints"].update(assetTypes=["CASH"]), "CASH_ONLY_CONFIG"),
            (lambda p: p["constraints"].update(minHoldings=5, maxHoldings=3), "COUNT_CONFIG"),
            (lambda p: p["constraints"].update(minCashWeight="0.3"), "CASH_CONFIG"),
            (lambda p: p.update(allowedScope=[]), "SCOPE_CONFIG"),
        ):
            with self.subTest(rule=rule):
                payload = request()
                mutate(payload)
                self.assert_status(payload, "INVALID_INPUT", rule)

    def test_empty_selection_and_all_cash_no_market_or_industry_dependency(self):
        for mode in ("EQUAL", "ABSOLUTE", "RELATIVE", "SCORE", "MARKET_CAP"):
            with self.subTest(mode=mode):
                payload = request(mode)
                payload.update(exposure="0", allowedScope=[], selected=[])
                payload["constraints"].update(assetTypes=["CASH"], stock=dict(target="0", min="0", max="0"),
                                              cash=dict(target="1", min="1", max="1"), maxHoldings=0)
                result = self.assert_status(payload, "SUCCESS")
                self.assertEqual(result.cash_weight, "1.000000000000000000")
                self.assertFalse(result.targets)
        payload = request()
        payload["selected"] = []
        self.assert_status(payload, "INVALID_INPUT", "EMPTY_SELECTION")

    def test_full_exposure_requires_zero_cash_and_works_without_cash_asset(self):
        payload = request()
        payload["exposure"] = "1"
        payload["constraints"].update(assetTypes=["STOCK"], stock=dict(target="1", min="1", max="1"),
                                      cash=dict(target="0", min="0", max="0"))
        result = self.assert_status(payload, "SUCCESS")
        self.assertEqual(result.cash_weight, "0.000000000000000000")

    def test_exact_constraints_have_no_floating_point_tolerance(self):
        payload = request("ABSOLUTE", ["0.200000000000000001", "0.199999999999999999", "0.2", "0.2"])
        payload["constraints"]["maxSingleWeight"] = "0.2"
        self.assert_status(payload, "CONSTRAINT_FAILED", "SINGLE_WEIGHT")

    def test_quantization_preserves_total_and_has_identity_tie_break(self):
        payload = request()
        payload["selected"].pop()
        result = self.assert_status(payload, "SUCCESS")
        self.assertEqual([t.weight for t in result.targets],
                         ["0.266666666666666667", "0.266666666666666667", "0.266666666666666666"])
        self.assertEqual(sum(Decimal(t.weight) for t in result.targets) + Decimal(result.cash_weight), 1)

    def test_precision_cannot_remove_tiny_positive_holding(self):
        payload = request("SCORE", ["0.000000000000000001", "100", "100", "100"])
        self.assert_status(payload, "PRECISION_FAILED", "PRECISION_POSITIVE")

    def test_quantization_cannot_silently_exceed_industry_cap(self):
        # Six equal stocks, each 2/15; the first three form an exact .4 industry.
        # Its first two identities win both remainder ticks, exceeding .4 by 1e-18.
        payload = request()
        payload["selected"] = [dict(targetType="STOCK", code=f"{i:06d}.SZ", industry=dict(
            publisherCode="SW", level=1, code="801010.SI" if i < 3 else "801020.SI"
        )) for i in range(6)]
        payload["allowedScope"] = [dict(targetType="STOCK", code=stock["code"]) for stock in payload["selected"]]
        payload["constraints"]["maxIndustryWeight"] = "0.4"
        result = self.assert_status(payload, "PRECISION_FAILED", "INDUSTRY_WEIGHT")
        self.assertTrue(all(c.passed for c in result.checks if c.subject.startswith("exact")))
        self.assertEqual(result.industry_weights[0].weight, "0.400000000000000001")

    def test_zero_exposure_with_valid_basis_has_no_positive_holdings(self):
        payload = request("RELATIVE", [1, 2, 3, 4])
        payload["exposure"] = "0"
        for stock in payload["selected"]:
            stock.pop("industry")
        payload["constraints"]["maxHoldings"] = 0
        result = self.assert_status(payload, "SUCCESS")
        self.assertEqual([t.weight for t in result.targets], ["0.000000000000000000"] * 4)
        self.assertFalse(result.industry_weights)

    def test_decimal_context_does_not_affect_output(self):
        payload = request("SCORE", [90, 80, 70, 60])
        expected = calculate_weights(payload)
        with localcontext() as ctx:
            ctx.prec = 3
            self.assertEqual(calculate_weights(payload), expected)
            self.assertEqual(ctx.prec, 3)

    def test_deterministic_order_concurrent_calls_and_no_input_mutation(self):
        payload = request("SCORE", [90, 80, 70, 60])
        before = deepcopy(payload)
        expected = calculate_weights(payload)
        shuffled = deepcopy(payload)
        shuffled["selected"].reverse()
        shuffled["allowedScope"].reverse()
        self.assertEqual(calculate_weights(shuffled), expected)
        with ThreadPoolExecutor(max_workers=4) as executor:
            self.assertTrue(all(r == expected for r in executor.map(calculate_weights, [payload] * 24)))
        self.assertEqual(payload, before)
        calculate_weights(request("MARKET_CAP", [400, 300, 200, 100]))
        self.assertEqual(calculate_weights(payload), expected)

    def test_json_round_trip_and_model_cannot_bypass_validation(self):
        payload = request()
        model = WeightRequest.model_validate_json(json.dumps(payload))
        result = self.assert_status(model, "SUCCESS")
        self.assertEqual(json.loads(result.model_dump_json(by_alias=True))["cashWeight"], "0.200000000000000000")
        self.assertEqual(calculate_weights(WeightRequest.model_validate(result.input.model_dump())), result)
        bad = model.model_copy(update={"exposure": "1.5"})
        self.assert_status(bad, "INVALID_INPUT", "INPUT_SCHEMA")

    def test_import_needs_no_application_database_or_network_bootstrap(self):
        script = """
import sys
from app.service.investment.portfolio_weights import calculate_weights
assert not any(m.startswith(('app.core', 'sqlalchemy', 'redis', 'fastapi')) for m in sys.modules)
assert calculate_weights({}).status == 'INVALID_INPUT'
"""
        completed = subprocess.run([sys.executable, "-c", script], capture_output=True, text=True, timeout=10)
        self.assertEqual(completed.returncode, 0, completed.stderr)


if __name__ == "__main__":
    unittest.main()
