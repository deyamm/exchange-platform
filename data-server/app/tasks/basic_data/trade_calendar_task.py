import logging
from typing import Any, cast

import numpy as np
import pandas as pd

from app.core.registry import registry
from app.schemas.collection_task.task_template import ExecutionContext, OutputField, TaskRunRequest, TaskRunResult, TaskTemplateInfo
from app.tasks.pipeline import BaseCollectTask
from app.core.providers import ts_provider
from app.core.common.enum import AssetType


logger = logging.getLogger(__name__)

class TradeCalTask(BaseCollectTask):
    """
    采集A股交易日历。沪深北三大交易所使用统一交易日历，仅采集SSE数据，通过cal_date来更新。
    """

    def __init__(self):

        super().__init__()

        self.task_code = 'trade_cal'

        self.ts = ts_provider

    async def collect(self, params: dict[str, Any], ctx: ExecutionContext) -> list[dict[str, Any]]:

        trade_cal = await self.ts.trade_cal(exchange='SSE')

        trade_cal = trade_cal.replace([np.inf, -np.inf], np.nan)

        # 将日期字段从YYYYMMDD标准化为YYYY-MM-DD
        for field in ('cal_date', 'pretrade_date'):
            trade_cal[field] = pd.to_datetime(
                trade_cal[field], format='%Y%m%d', errors='raise'
            ).dt.strftime('%Y-%m-%d')

        trade_cal = trade_cal.astype(object).where(trade_cal.notnull(), None)

        trade_cal['is_open'] = trade_cal['is_open'].astype(int)

        return cast(list[dict[str, Any]], trade_cal.rename(columns=str).to_dict("records"))


async def trade_cal_handler(request: TaskRunRequest) -> TaskRunResult:
    """采集任务的handler，负责调用task的execute方法并返回结果"""
    task = TradeCalTask()

    return await task.execute(request)


def register_trade_cal_task():
    """注册task和handler到registry中"""
    registry.register_handler('trade_cal_handler', trade_cal_handler)

    registry.register_task_template(
        TaskTemplateInfo(
            task_code='trade_cal',
            task_name='交易日历采集',
            task_desc='采集A股交易日历，统一使用上交所交易日历（3个交易所拥有相同的交易日历）。',
            handler_name='trade_cal_handler',
            data_source='TUSHARE',
            asset_type=AssetType.STOCK,
            biz_type='基本数据',
            params_schema=[],
            output_fields = [
                OutputField(
                    field_code="exchange",
                    field_name="交易所代码",
                    field_type="STRING",
                    required=True,
                    unique_key=True,
                    sort_no=1,
                    field_desc="交易所代码，SSE上交所"
                ),
                OutputField(
                    field_code="cal_date",
                    field_name="日历日期",
                    field_type="DATE",
                    required=True,
                    unique_key=True,
                    sort_no=2,
                    field_desc="日历日期，格式YYYY-MM-DD"
                ),
                OutputField(
                    field_code="is_open",
                    field_name="是否交易",
                    field_type="INTEGER",
                    required=False,
                    unique_key=False,
                    sort_no=3,
                    field_desc="0休市，1交易"
                ),
                OutputField(
                    field_code="pretrade_date",
                    field_name="上一个交易日",
                    field_type="DATE",
                    required=False,
                    unique_key=False,
                    sort_no=4,
                    field_desc="上一个交易日，格式YYYY-MM-DD"
                ),
            ]
        )
    )