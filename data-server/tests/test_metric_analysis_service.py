"""Contract and reader tests with fixture connections, no application settings/DB."""
import asyncio
from datetime import datetime
from decimal import Decimal
import os
import unittest
from unittest.mock import patch

from pydantic import ValidationError
from app.schemas.analytics.metric_analysis import MetricAnalysisQuery, AnalysisBinding, TemporalMetadata
from app.service.analytics.metric_analysis_service import MetricAnalysisService, history_sql, source_allowed
from app.service.analytics.expression_evaluator import VERSION, digest


def request(**changes):
    value = dict(schemaVersion=2, executionId="execution", planHash="hash", targetType="STOCK", targetCodes=["A", "B"],
                 effectiveAsOfTime="2026-12-03T18:00:00", timezone="Asia/Shanghai",
                 bindings=[dict(datasetCode="daily", storageType="MYSQL", dataSourceCode="exchange", schemaName="type_exchange_data",
                     tableName="daily", targetCodeColumn="symbol", dataTimeColumn="trade_date",
                     temporal=dict(periodColumn="trade_date", availableTimeColumn="trade_date", sourceUnit="DAY",
                                   sourceInterval=1, financial=False, availableDateOnly=True, dailyClose=True),
                     metrics=[dict(metricCode="CLOSE",physicalColumn="close",outputUnit="PRICE", capabilities=dict(
                         dataType="NUMBER", semanticType="PRICE", methods=["NONE", "AVG"], geometricModes=["VALUE"],
                         periods=[dict(unit="TRADE_DAY", bases=["CALENDAR", "TRADE_BAR"])], outputUnit="PRICE"))])],
                 expressions=[dict(id="close",metricCode="CLOSE",aggregation=dict(method="NONE"))])
    value.update(changes)
    value['planHash']=digest({k:v for k,v in value.items() if k not in {'planHash','targetCodes'}})
    return MetricAnalysisQuery(**value)


class Rows:
    def __init__(self, rows): self.rows = rows
    def mappings(self): return self
    def all(self): return self.rows


class Engine:
    def __init__(self, rows): self.rows, self.calls = rows, []
    def connect(self): return self
    async def __aenter__(self): return self
    async def __aexit__(self, *args): pass
    async def execute(self, sql, params):
        self.calls.append((str(sql), params))
        return Rows(self.rows)


class ServiceTest(unittest.TestCase):
    def test_internal_schema_rejects_versions_and_unknown_fields(self):
        for change in [dict(schemaVersion=1),dict(timezone="UTC"),dict(script="danger"),dict(targetCodes=[])]:
            with self.assertRaises(ValidationError): request(**change)

    def test_reader_uses_bound_parameters_and_per_target_row_number(self):
        q=request()
        q.bindings[0].temporal=TemporalMetadata(periodColumn="report_date",availableTimeColumn="announcement",availableDateOnly=True,versionColumn="revision", sourceUnit="YEAR",sourceInterval=1,financial=True,dailyClose=False)
        sql,params=history_sql(q.bindings[0], ["A' OR 1=1"], q.effective_as_of_time, 20)
        self.assertIn('PARTITION BY `symbol`',sql)
        self.assertIn('`announcement` < :visible_date',sql)
        self.assertLess(sql.index('`announcement` < :visible_date'),sql.index(') bounded'))
        self.assertNotIn("A' OR",sql)
        self.assertEqual(params['target_0'],"A' OR 1=1")
        q.bindings[0].table_name='daily; DROP TABLE daily'
        with self.assertRaises(ValueError): history_sql(q.bindings[0],["A"],q.effective_as_of_time,20)

    def test_source_routing_requires_deployment_mapping(self):
        with patch.dict(os.environ,{},clear=True):
            with self.assertRaises(ValueError): source_allowed(request().bindings[0])
        with patch.dict(os.environ, {'ANALYTICS_SOURCE_TYPE_EXCHANGE_DATA':'exchange'}):
            source_allowed(request().bindings[0])

    def test_decimal_results_identity_and_missing_target_preserved(self):
        engine=Engine([dict(target_code="A",period_key="2026-12-02",source_time="2026-12-02",source_version="1",metric_0=Decimal("100.123456789012345678"),input_rank=1)])
        with patch.dict(os.environ, {'ANALYTICS_SOURCE_TYPE_EXCHANGE_DATA':'exchange'}), patch('app.service.analytics.metric_analysis_service.get_engine_by_schema',return_value=engine):
            result=asyncio.run(MetricAnalysisService().evaluate(request()))
        self.assertEqual(result['executionId'],'execution')
        self.assertEqual(result['planHash'],request().plan_hash)
        self.assertEqual(result['calculationVersion'],VERSION)
        self.assertEqual(result['targets'][0]['expressionValues']['close']['value'],'100.123456789012345678')
        self.assertEqual(result['targets'][1]['expressionValues']['close']['status'],'MISSING')
        self.assertTrue(result['complete'])
        self.assertFalse(result['truncated'])

    def test_full_limits_explicit_rejection_and_dependency_mismatch(self):
        engine=Engine([dict(target_code="A",period_key="2026-12-02",source_time="2026-12-02",source_version="1",metric_0=1,input_rank=1)])
        with patch.dict(os.environ, {'ANALYTICS_SOURCE_TYPE_EXCHANGE_DATA':'exchange'}), patch('app.service.analytics.metric_analysis_service.get_engine_by_schema',return_value=engine), patch('app.service.analytics.metric_analysis_service.MAX_RESPONSE_POINTS',0):
            with self.assertRaisesRegex(ValueError,'FULL'):
                asyncio.run(MetricAnalysisService().evaluate(request(detailLevel="FULL")))
        with self.assertRaisesRegex(ValueError,'dependencies'):
            q=request(); q.bindings[0].metrics[0].metric_code='OTHER'
            asyncio.run(MetricAnalysisService().evaluate(q))


if __name__=='__main__': unittest.main()
