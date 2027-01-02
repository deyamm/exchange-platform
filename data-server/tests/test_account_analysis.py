"""D8实际账户分析：独立金额预期、原件校验和HTTP契约。"""

import copy
import json
import unittest
from fastapi import FastAPI
from fastapi.testclient import TestClient
from app.api.v1.account_analysis_api import router
from app.schemas.account_analysis import AccountAnalysisPlan
from app.service.account_analysis import calculate_account_analysis
from tests.test_account_returns import base, calculate, snapshot, event, flow, DATES


def analysis(original=None):
    """H计算提供原件夹具；P实际贡献预期由各测试独立指定。"""
    original = original or base()
    details = []
    for row in original["snapshots"]:
        details.append(dict(id=row["snapshotId"], revision=1, **{
            key: row[key] for key in ("tradeDate", "accountVersion", "totalAssets", "cash")},
            positions=[dict(p, assetName="原股票", evidenceJson=json.dumps(dict(evidence=dict(datasetRows=[
                dict(date=row["tradeDate"], fields=dict(close=p["price"], pre_close="10"))])))) for p in row["positions"]]))
    return dict(schemaVersion=1, accountId="H1", currency="CNY", returnId="R1", sourceStatus="CURRENT",
                returnPlan=original, returnResult=calculate(original).model_dump(mode="json", by_alias=True),
                snapshots=details, movements=[dict(eventId=e["id"], version=e["version"], eventType=e["eventType"],
                    assetCode="600000.SH", cashDelta=e["cashDelta"], fee="0.00", referenceId="ORDER")
                    for e in original["events"] if e["eventType"] in {"SETTLEMENT", "TRADE_PROCEEDS", "DIVIDEND"}])


def run(value):
    return calculate_account_analysis(AccountAnalysisPlan.model_validate(value))


class AccountAnalysisTest(unittest.TestCase):
    def test_inconsistent_original_return_cannot_supply_structure_or_market_denominator(self):
        original = base()
        original["snapshots"][0]["totalAssets"] = "1000.00"
        result = run(analysis(original))
        self.assertEqual(result["points"][0]["status"], "INCONSISTENT")
        self.assertEqual(result["structure"]["status"], "UNAVAILABLE")
        self.assertIn("核对", result["structure"]["reason"])
        self.assertEqual(result["componentMarketPerformance"]["daily"], [])

    def test_actual_structure_one_day_and_unknown_classification(self):
        result = run(analysis())
        self.assertEqual(result["structure"]["cash"], "900.00")
        self.assertEqual(result["structure"]["distributions"]["industry"][0]["label"], "UNKNOWN")
        self.assertIsNone(result["structure"]["members"][0]["configuredWeight"])
        self.assertEqual(result["contributions"]["contributionSum"], "10.00")
        self.assertEqual(result["metrics"]["intervalReturn"]["value"], "0.010000000000000000")

    def test_first_day_loss_counts_in_drawdown(self):
        """第一天从1000降至990，最大回撤必须包含这1%。"""
        original = base()
        original["snapshots"][0].update(marketValue="90.00", totalAssets="990.00")
        original["snapshots"][0]["positions"][0].update(price="9", marketValue="90.00")
        result = run(analysis(original))
        self.assertEqual(result["metrics"]["maxDrawdown"]["value"], "0.010000000000000000")
        self.assertEqual(result["contributions"]["investmentPnl"], "-10.00")

    def test_external_deposit_is_not_profit_and_stale_keeps_original_values(self):
        original = base()
        original.update(endDate=DATES[1], dates=DATES[:2])
        original["events"].append(flow(8, "DEPOSIT", "900.00", "1000", "101.00", "1001.00", "1100", securities="110.00"))
        original["snapshots"].append(snapshot(DATES[1], 8, 4, cash="1001.00", assets="1121.00", market="120.00", shares="1100"))
        original["snapshots"][-1]["positions"][0]["price"] = "12"
        value = analysis(original)
        value["sourceStatus"] = "STALE"
        result = run(value)
        contribution = result["contributions"]
        self.assertEqual((contribution["contributionSum"], contribution["investmentPnl"], contribution["externalNetFlow"]), ("20.00", "20.00", "101.00"))
        self.assertTrue(contribution["reconciled"])
        self.assertEqual(contribution["assetTypes"], [dict(label="STOCK", contribution="20.00"), dict(label="CASH", contribution="0.00")])
        self.assertEqual(contribution["industries"], [dict(label="UNKNOWN", contribution="20.00")])
        self.assertEqual(result["sourceStatus"], "STALE")

    def test_liquidation_fee_in_cash_once_and_exited_stock_retained(self):
        original = base()
        original.update(endDate=DATES[1], dates=DATES[:2])
        original["events"].append(event(4, "TRADE_PROCEEDS", "900.00", "1019.00", "119.00"))
        last = snapshot(DATES[1], 4, 4, cash="1019.00", market="0.00", assets="1019.00")
        last["positions"] = []
        last["holdings"][0].update(quantity="0", averageCost="0", realizedPnl="19.00", fees="1.00")
        original["snapshots"].append(last)
        value = analysis(original)
        next(m for m in value["movements"] if m["eventId"] == "4")["fee"] = "1.00"
        contribution = run(value)["contributions"]
        self.assertEqual((contribution["contributionSum"], contribution["feesIncluded"], contribution["reconciliationDifference"]), ("19.00", "1.00", "0.00"))
        self.assertEqual(contribution["members"][0]["endValue"], "0.00")

    def test_dividend_value_transfer_not_double_counted(self):
        original = base()
        original.update(endDate=DATES[1], dates=DATES[:2])
        original["events"].append(event(4, "DIVIDEND", "900.00", "910.00", "10.00"))
        last = snapshot(DATES[1], 4, 4, cash="910.00", market="100.00")
        last["positions"][0]["price"] = "10"
        original["snapshots"].append(last)
        result = run(analysis(original))["contributions"]
        self.assertEqual((result["contributionSum"], result["members"][0]["netInvestmentCash"]), ("10.00", "-90.00"))
        self.assertTrue(result["reconciled"])

    def test_zero_net_sale_discloses_fee_without_inventing_cash_posting(self):
        original = base()
        original.update(endDate=DATES[1], dates=DATES[:2])
        last = snapshot(DATES[1], 4, 3, cash="900.00", market="0.00", assets="900.00")
        last["positions"] = []
        last["holdings"][0].update(quantity="0", averageCost="0", realizedPnl="-100.00", fees="110.00")
        original["snapshots"].append(last)
        result = run(analysis(original))["contributions"]
        self.assertEqual((result["contributionSum"], result["feesIncluded"], result["members"][0]["netInvestmentCash"]), ("-100.00", "110.00", "-100.00"))
        self.assertTrue(result["reconciled"])

    def test_missing_snapshot_and_zero_assets_are_unavailable(self):
        original = base()
        original.update(endDate=DATES[1], dates=DATES[:2])
        result = run(analysis(original))
        self.assertEqual(result["contributions"]["status"], "UNAVAILABLE")
        self.assertEqual(result["structure"]["status"], "UNAVAILABLE")
        original = base()
        original["origin"] = None
        original["events"] = [flow(1, "INITIAL", "0.00", "0", "0.00", "0.00", "0", segment=0, before_segment=0)]
        original["snapshots"] = [snapshot(DATES[0], 1, 1, cash="0.00", market="0.00", assets="0.00", shares="0", segment=0)]
        original["snapshots"][0].update(holdings=[], positions=[])
        result = run(analysis(original))
        self.assertEqual(result["points"][0]["status"], "SEGMENT_ENDED")
        self.assertEqual(result["structure"]["cashWeight"]["status"], "UNAVAILABLE")

    def test_corrupt_originals_and_missing_movement_rejected(self):
        for mutate in (
            lambda p: p["returnResult"]["summary"].update(intervalReturn="99"),
            lambda p: p["snapshots"][0].update(id="other"),
            lambda p: p["movements"].clear(),
            lambda p: p["movements"][0].update(cashDelta="-99"),
            lambda p: p["snapshots"][0]["positions"].append(copy.deepcopy(p["snapshots"][0]["positions"][0])),
        ):
            value = analysis()
            mutate(value)
            with self.assertRaises(ValueError):
                run(value)

    def test_market_evidence_absent_and_correlation_limit_not_truncated(self):
        from types import SimpleNamespace
        from app.service.account_analysis import market_performance
        value = analysis()
        value["snapshots"][0]["positions"][0]["evidenceJson"] = "{}"
        result = run(value)["componentMarketPerformance"]
        self.assertIsNone(result["daily"][0]["value"]["value"])
        row = dict(assetCode="X", evidenceJson=json.dumps(dict(evidence=dict(datasetRows=[dict(date=DATES[0], fields=dict(close="11", pre_close="10"))]))))
        originals = {"S": dict(positions=[dict(row, assetCode=str(i)) for i in range(51)])}
        result = market_performance(SimpleNamespace(snapshots=[SimpleNamespace(status="VALID", snapshot_id="S", trade_date=__import__('datetime').date.fromisoformat(DATES[0]), total_assets="100", positions=[])]), originals, {DATES[0]: "VALID"})
        self.assertEqual(result["correlation"]["pairs"], [])
        self.assertIn("50", result["correlation"]["reason"])

    def test_http_strict_protocol_and_tampered_benchmark(self):
        app = FastAPI()
        app.include_router(router)
        with TestClient(app) as client:
            value = analysis()
            self.assertEqual(client.post("/research/account-analysis/evaluate", json=value).status_code, 200)
            value["cash"] = "forged"
            self.assertEqual(client.post("/research/account-analysis/evaluate", json=value).status_code, 422)
            del value["cash"]
            value["returnResult"]["benchmark"].update(status="AVAILABLE", seriesType="UNKNOWN")
            self.assertEqual(client.post("/research/account-analysis/evaluate", json=value).status_code, 422)
