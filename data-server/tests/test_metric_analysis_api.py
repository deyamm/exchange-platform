import unittest
from unittest.mock import patch
from fastapi import FastAPI
from fastapi.testclient import TestClient
from app.api.v1.metric_analysis_api import router
from test_metric_analysis_service import request, Engine
from decimal import Decimal
import os


class HttpContractTest(unittest.TestCase):
    def test_http_preserves_decimal_strings_and_rejects_invalid_plan(self):
        app = FastAPI()
        app.include_router(router, prefix='/api/v1/data-analytics')
        body = request().model_dump(by_alias=True, mode='json', exclude_unset=True)
        engine = Engine([dict(target_code='A',period_key='2026-12-02',source_time='2026-12-02',source_version=1,
                             metric_0=Decimal('100.123456789012345678'),input_rank=1)])
        with patch.dict(os.environ, {'ANALYTICS_SOURCE_TYPE_EXCHANGE_DATA':'exchange'}), patch(
                'app.service.analytics.metric_analysis_service.get_engine_by_schema',return_value=engine), TestClient(app) as client:
            response = client.post('/api/v1/data-analytics/metric-analysis/evaluate', json=body)
            self.assertEqual(response.status_code,200,response.text)
            body_result = response.json()
            target = body_result['targets'][0]
            value = target['expressionValues']['close']
            self.assertEqual(value['value'], '100.123456789012345678')
            self.assertNotIn('dataType', value)
            self.assertNotIn('financial', body_result['metadata']['expressions']['close'])
            body['expressions'][0]['metricCode']='TAMPERED'
            invalid = client.post('/api/v1/data-analytics/metric-analysis/evaluate',json=body)
            self.assertEqual(invalid.status_code,422)
            self.assertIn('planHash',invalid.text)


if __name__ == '__main__': unittest.main()
