"""REV-007 contract regressions for ISSUE-027; failures remain visible until its FIX."""

import unittest

from app.service.strategy_custom_runner import StrategyCustomRunner
from tests.test_strategy_custom_runner import current, custom
from tests.test_strategy_runner import plan, model


class StrategyCustomRunnerScaleReviewTest(unittest.IsolatedAsyncioTestCase):
    """Use legal complete scopes and the production coordinator, without truncating its inputs."""

    async def test_small_scope_control_executes_the_same_custom_implementation(self):
        document = plan(count=1000)
        custom(current(document["versions"]["ROOT"]))
        result = await StrategyCustomRunner().evaluate(model(document))
        self.assertEqual("VALID", result["status"], result)
        self.assertEqual({"000001.SZ": "0.4"}, result["configuration"]["weights"])

    async def test_supported_complete_stock_scopes_execute_without_input_limit_failure(self):
        for count in (2000, 10000):
            with self.subTest(asset_count=count):
                document = plan(count=count)
                custom(current(document["versions"]["ROOT"]))
                result = await StrategyCustomRunner().evaluate(model(document))
                self.assertEqual("VALID", result["status"], result)
                self.assertEqual({"000001.SZ": "0.4"}, result["configuration"]["weights"])

    async def test_supported_actual_holdings_fit_even_without_declared_sdk_rows(self):
        document = plan(count=10000)
        custom(current(document["versions"]["ROOT"]), source_change=lambda source: source.replace(
            "'dataDependencies': [{'code': 'market-assets', 'required': True, 'capability': 'CURRENT'}]",
            "'dataDependencies': []"))
        self.assertEqual([], document["versions"]["ROOT"]["snapshot"]["implementations"]["COMPLETE"]["dataDependencies"])
        document["investmentState"].update(cashWeight="0", holdings={
            asset["assetCode"]: {"weight": "0.0001", "holdingDays": 1} for asset in document["assets"]})
        result = await StrategyCustomRunner().evaluate(model(document))
        self.assertEqual("VALID", result["status"], result)
        self.assertEqual({"000001.SZ": "0.4"}, result["configuration"]["weights"])


if __name__ == "__main__":
    unittest.main()
