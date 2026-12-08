"""Contract and reader tests with fixture connections, no application settings/DB."""
import asyncio
from datetime import datetime, timedelta
from decimal import Decimal
import os
import unittest
from unittest.mock import patch

from pydantic import ValidationError
from app.schemas.analytics.metric_analysis import MetricAnalysisQuery, AnalysisBinding, TemporalMetadata
from app.service.analytics.metric_analysis_service import MetricAnalysisService, history_sql
from app.service.analytics.expression_evaluator import VERSION, digest, expression_key, visible_time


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
    def test_history_probe_reuses_normalized_rows_and_compiled_definition(self):
        binding = request().bindings[0].model_dump(by_alias=True, exclude_none=True)
        binding['temporal'].update(dailyClose=False, availableDateOnly=False)
        binding['metrics'][0]['capabilities'].update(
            periods=[dict(unit='DAY', bases=['CALENDAR'])], inputScale='10000')
        expression = dict(id='close', metricCode='CLOSE', aggregation=dict(
            method='AVG', window=dict(length=20, unit='DAY', basis='CALENDAR')))
        query = request(bindings=[binding], expressions=[], conditionGroups=[dict(conditions=[dict(
            id='c', left=expression, operator='GT', right=dict(kind='CONSTANT', value='100000'),
            observation=dict(mode='ALL', window=dict(length=2, unit='DAY', basis='CALENDAR')))])])
        calls = []

        class ExpandingEngine(Engine):
            async def execute(self, sql, params):
                calls.append(params['max_rows'])
                return Rows([
                    dict(target_code=code, period_key=str(query.effective_as_of_time.date() - timedelta(days=rank-1)),
                         source_time=str(query.effective_as_of_time.date() - timedelta(days=rank-1)),
                         source_version='1', metric_0=Decimal(rank), input_rank=rank)
                    for code in query.target_codes for rank in range(1, min(params['max_rows'], 25)+1)
                ])

        with patch('app.service.analytics.metric_analysis_service.get_engine_by_schema', return_value=ExpandingEngine([])), \
             patch('app.service.analytics.expression_evaluator.expression_key', wraps=expression_key) as keys, \
             patch('app.service.analytics.expression_evaluator.visible_time', wraps=visible_time) as times:
            result = asyncio.run(MetricAnalysisService().evaluate(query))
        self.assertEqual(calls, [17, 33])
        self.assertEqual(keys.call_count, 1)
        # The 17th row is only a cutoff probe; each target normalizes 16 + 25 rows.
        self.assertEqual(sum(isinstance(c.args[0], str) for c in times.call_args_list), 2 * (16 + 25))
        for target in result['targets']:
            self.assertEqual(target['groupTruth'], 'TRUE')
            self.assertEqual(target['expressionValues']['close']['value'], '105000.000000000000000000')
            self.assertEqual(len(target['observationPoints']['c']), 2)
            self.assertNotIn('metadata', target)

    def test_internal_schema_rejects_versions_and_unknown_fields(self):
        for change in [dict(schemaVersion=1),dict(timezone="UTC"),dict(script="danger")]:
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

    def test_reader_rejects_unknown_schema(self):
        q = request()
        q.bindings[0].schema_name = 'unregistered'
        with self.assertRaisesRegex(ValueError, 'unsupported data schema'):
            history_sql(q.bindings[0], ['A'], q.effective_as_of_time, 20)

    def test_decimal_results_identity_and_missing_target_preserved(self):
        engine=Engine([dict(target_code="A",period_key="2026-12-02",source_time="2026-12-02",source_version="1",metric_0=Decimal("100.123456789012345678"),input_rank=1)])
        with patch.dict(os.environ, {'ANALYTICS_SOURCE_TYPE_EXCHANGE_DATA':'exchange'}), patch('app.service.analytics.metric_analysis_service.get_engine_by_schema',return_value=engine):
            result=asyncio.run(MetricAnalysisService().evaluate(request()))
        self.assertEqual(result['executionId'],'execution')
        self.assertEqual(result['planHash'],request().plan_hash)
        self.assertEqual(result['calculationVersion'],VERSION)
        first, missing = result['targets']
        self.assertEqual(first['expressionValues']['close']['value'], '100.123456789012345678')
        self.assertEqual(missing['expressionValues']['close']['status'], 'MISSING')
        self.assertIsNone(missing['expressionValues']['close']['value'])
        self.assertEqual(result['metadata']['expressions']['close']['dataType'], 'NUMBER')
        self.assertEqual(set(result['metadata']['metrics']), {'CLOSE'})
        self.assertNotIn('evidence', first)
        self.assertNotIn('targetType', first)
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
