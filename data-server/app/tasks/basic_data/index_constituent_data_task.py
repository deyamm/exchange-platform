import asyncio
import logging
import datetime
from typing import Any, AsyncIterator, cast

import numpy as np
import pandas as pd
from sqlalchemy import MetaData, Table, delete, insert

from app.core.registry import registry
from app.schemas.collection_task.task_template import ExecutionContext, OutputField, TaskRunRequest, TaskRunResult, TaskTemplateInfo
from app.tasks.pipeline import BaseCollectTask, TaskRuntime
from app.core.providers import ts_provider
from app.core.db import get_engine_by_schema
from app.core.config import settings
from app.core.common.enum import AssetType

from app.utils.datetime_utils import get_first_day_of_month, get_last_day_of_month
from app.utils.db_utils import quote_identifier

logger = logging.getLogger(__name__)

class IndexConstituentDataTask(BaseCollectTask):
    """普通指数按代码采集，行业分类按体系全量采集。"""

    # 若存储映射将 index_code 映射为其他物理列名，在此调整。
    physical_index_column = "index_code"

    def __init__(self):
        super().__init__()
        self.task_code = "index_constituent_data"
        self.ts = ts_provider
        self._refresh_codes: set[str] = set()
        self._expected_count = 0
        self._expected_index_codes: set[str] = set()

    @staticmethod
    def _parse_codes(value: Any) -> list[str]:
        if value is None:
            return []
        if isinstance(value, str):
            value = value.split(",")
        if not isinstance(value, (list, tuple, set)):
            raise ValueError("参数必须为逗号分隔字符串或代码列表")
        if any(not isinstance(item, str) for item in value):
            raise ValueError("代码必须为字符串")
        return list(dict.fromkeys(
            item.strip().upper() for item in value if item.strip()
        ))

    @staticmethod
    def _to_records(df: pd.DataFrame) -> list[dict[str, Any]]:
        columns = ["index_code", "constituent_code", "trade_date", "weight"]
        if df.empty:
            return []
        df = df[columns].replace([np.inf, -np.inf], np.nan)
        for column in ("index_code", "constituent_code"):
            if df[column].isna().any() or df[column].astype(str).str.strip().eq("").any():
                raise RuntimeError(f"成分股数据存在无效字段: {column}")
        df = df.drop_duplicates(
            subset=["index_code", "constituent_code", "trade_date"]
        )
        df = df.astype(object).where(df.notnull(), None)
        return cast(list[dict[str, Any]], df.to_dict("records"))

    async def _get_sw_industry(self) -> pd.DataFrame:
        frames = []
        for level in ("L1", "L2", "L3"):
            df = await self.ts.index_classify(src="SW2021", level=level)
            if df.empty or df["index_code"].isna().any():
                raise RuntimeError(f"获取申万 {level} 行业分类失败")
            if not df["level"].eq(level).all():
                raise RuntimeError(f"申万行业分类等级异常: {level}")
            frames.append(df)
            await asyncio.sleep(1)
        return pd.concat(frames, ignore_index=True)

    async def _collect_standard(
        self, ts_codes: list[str], start_date: Any, end_date: Any
    ) -> AsyncIterator[list[dict[str, Any]]]:
        for ts_code in ts_codes:
            logger.info("采集普通指数成分股: %s", ts_code)
            df = await self.ts.index_weight(
                index_code=ts_code, start_date=start_date, end_date=end_date
            )
            records = self._to_records(df.rename(
                columns={"con_code": "constituent_code"}
            ))
            if not records:
                raise RuntimeError(f"指数 {ts_code} 未返回成分股，保留旧数据")
            if any(row["index_code"] != ts_code for row in records):
                raise RuntimeError(f"指数 {ts_code} 返回了其他指数的数据")
            logger.info("采集普通指数成分股完成: %s, 记录数=%s", ts_code, len(records))
            yield records
            await asyncio.sleep(1)

    async def _collect_sw2021(
        self, industry_df: pd.DataFrame
    ) -> AsyncIterator[list[dict[str, Any]]]:
        l1_codes = [
            str(code) for code in industry_df.loc[
                industry_df["level"] == "L1", "index_code"
            ].dropna().unique().tolist()
        ]
        known_codes = set(industry_df["index_code"])
        for l1_code in l1_codes:
            logger.info("采集申万行业成分股: %s", l1_code)
            df = await self.ts.index_member_all(l1_code=l1_code, is_new="Y")
            if df.empty:
                raise RuntimeError(f"申万一级行业 {l1_code} 返回为空")
            if len(df) >= 2000:
                raise RuntimeError(f"申万行业 {l1_code} 达到接口上限，需细分查询")
            if not df["l1_code"].eq(l1_code).all():
                raise RuntimeError(f"申万一级行业 {l1_code} 返回范围异常")
            logger.info("采集申万行业成分股完成: %s, 记录数=%s", l1_code, len(df))
            df = df.melt(
                id_vars=["ts_code", "in_date"],
                value_vars=["l1_code", "l2_code", "l3_code"],
                value_name="index_code"
            ).rename(columns={
                "ts_code": "constituent_code", "in_date": "trade_date"
            })
            df["weight"] = None
            records = self._to_records(df)
            if any(row["index_code"] not in known_codes for row in records):
                raise RuntimeError("申万成分股包含未识别的行业代码")
            yield records
            await asyncio.sleep(1)

    async def collect_batches(
        self, params: dict[str, Any], ctx: ExecutionContext
    ) -> AsyncIterator[list[dict[str, Any]]]:
        # 先完成全部采集，再交由基类清洗、映射和写入。
        self._refresh_codes.clear()
        self._expected_count = 0
        self._expected_index_codes.clear()

        ts_codes = self._parse_codes(params.get("ts_codes"))
        industry_sources = self._parse_codes(params.get("industry_sources"))
        if not ts_codes and not industry_sources:
            raise ValueError("ts_codes和industry_sources至少填写一项")
        unsupported = set(industry_sources) - {"SW2021"}
        if unsupported:
            raise ValueError(f"不支持的行业分类体系: {sorted(unsupported)}")

        today = datetime.date.today()
        start_date = params.get("start_date") or get_first_day_of_month(today)
        end_date = params.get("end_date") or get_last_day_of_month(today)

        industry_df = pd.DataFrame()
        if "SW2021" in industry_sources or any(
            code.endswith(".SI") for code in ts_codes
        ):
            industry_df = await self._get_sw_industry()
            sw_codes = set(industry_df["index_code"])
            if sw_codes.intersection(ts_codes) and "SW2021" not in industry_sources:
                industry_sources.append("SW2021")
            ts_codes = [code for code in ts_codes if code not in sw_codes]

        records = []
        self._refresh_codes.update(ts_codes)
        async for batch in self._collect_standard(ts_codes, start_date, end_date):
            records.extend(batch)

        for source in industry_sources:
            if source == "SW2021":
                # 删除范围来自分类清单，而非有成分股的返回记录。
                self._refresh_codes.update(industry_df["index_code"])
                async for batch in self._collect_sw2021(industry_df):
                    records.extend(batch)

        if not records:
            raise RuntimeError("本次未采集到成分股，保留旧数据")

        records = self._to_records(pd.DataFrame(records))
        self._expected_count = len(records)
        self._expected_index_codes = {row["index_code"] for row in records}
        logger.info(
            "采集完成，刷新指数数=%s，记录数=%s",
            len(self._refresh_codes), self._expected_count
        )
        yield records

    async def write(
        self, ctx: ExecutionContext, rows: list[dict[str, Any]],
        runtime: TaskRuntime
    ) -> int:
        """在同一数据库事务中按指数范围删除并插入。"""
        if not rows or len(rows) != self._expected_count:
            raise RuntimeError("清洗或映射后记录数变化，取消替换以保护旧数据")
        if runtime.problems:
            raise RuntimeError("存在清洗或映射问题，取消替换以保护旧数据")

        mapping = ctx.storage_mapping
        schema_name = mapping.physical_schema_name
        table_name = mapping.physical_table_name
        if schema_name not in settings.allowed_schema_set:
            raise ValueError(f"不允许写入的 schema: {schema_name}")

        quote_identifier(schema_name)
        quote_identifier(table_name)
        index_column = self.physical_index_column
        quote_identifier(index_column)

        if any(index_column not in row for row in rows):
            raise RuntimeError(f"映射结果缺少物理指数列: {index_column}")
        if {row[index_column] for row in rows} != self._expected_index_codes:
            raise RuntimeError("映射后的指数范围发生变化，取消替换")
        if not self._expected_index_codes.issubset(self._refresh_codes):
            raise RuntimeError("写入范围超出本次刷新范围")

        engine = get_engine_by_schema(schema_name)
        async with engine.begin() as conn:
            # 反射真实表结构，使用 SQLAlchemy 绑定参数及类型处理。
            table = await conn.run_sync(
                lambda sync_conn: Table(
                    table_name, MetaData(), schema=schema_name,
                    autoload_with=sync_conn
                )
            )
            if index_column not in table.c:
                raise RuntimeError(f"目标表缺少物理指数列: {index_column}")
            keys = set(rows[0])
            if not keys.issubset(set(table.c.keys())) or any(
                set(row) != keys for row in rows
            ):
                raise RuntimeError("物理字段与目标表不一致，取消替换")

            codes = sorted(self._refresh_codes)
            for i in range(0, len(codes), 500):
                await conn.execute(
                    delete(table).where(
                        table.c[index_column].in_(codes[i:i + 500])
                    )
                )
            for i in range(0, len(rows), 1000):
                await conn.execute(insert(table), rows[i:i + 1000])

        logger.info("指数成分股范围替换完成，记录数=%s", len(rows))
        return len(rows)


async def index_constituent_data_handler(request: TaskRunRequest) -> TaskRunResult:
    """采集任务的handler，负责调用task的execute方法并返回结果"""
    task = IndexConstituentDataTask()
    
    return await task.execute(request)


def register_index_constituent_data_task():
    """注册task和handler到registry中"""
    registry.register_handler('index_constituent_data_handler', index_constituent_data_handler)

    registry.register_task_template(
        TaskTemplateInfo(
            task_code='index_constituent_data',
            task_name='指数成分股数据采集',
            task_desc=(
                "按指定指数代码采集普通指数成分及权重，或按行业分类体系全量采集行业成分股。"
                "申万SW2021覆盖L1、L2、L3，权重为空；传入已识别的申万代码自动触发全量采集。"
                "采集成功后按本次指数范围事务替换，其他指数数据保持不变。"
            ),
            handler_name='index_constituent_data_handler',
            data_source='TUSHARE',
            asset_type=AssetType.INDEX,
            biz_type='基本数据',
            params_schema=[
                OutputField(
                    field_code="ts_codes",
                    field_name="指数代码",
                    field_type="STRING",
                    required=False,
                    unique_key=True,
                    sort_no=1,
                    field_desc="指数代码列表，英文逗号分隔；已识别的申万行业代码触发SW2021全量采集。与industry_sources至少填写一项"
                ),
                OutputField(
                    field_code="start_date",
                    field_name="开始日期",
                    field_type="DATE",
                    required=False,
                    unique_key=False,
                    sort_no=2,
                    field_desc="开始日期，一般为当月第一天，格式为YYYYMMDD，选填，默认为当月第一天"
                ),
                OutputField(
                    field_code="end_date",
                    field_name="结束日期",
                    field_type="DATE",
                    required=False,
                    unique_key=False,
                    sort_no=3,
                    field_desc="结束日期，一般为当月最后一天，格式为YYYYMMDD，选填，默认为当月最后一天"
                ),
                OutputField(
                    field_code="industry_sources",
                    field_name="行业分类体系",
                    field_type="STRING",
                    required=False,
                    unique_key=True,
                    sort_no=4,
                    field_desc="英文逗号分隔，当前支持SW2021；与ts_codes至少填写一项"
                )
            ],
            output_fields = [
                OutputField(
                    field_code="index_code",
                    field_name="指数代码",
                    field_type="STRING",
                    required=True,
                    unique_key=True,
                    sort_no=1,
                    field_desc="指数代码全称，包含交易所后缀"
                ),
                OutputField(
                    field_code="constituent_code",
                    field_name="成分股代码",
                    field_type="STRING",
                    required=True,
                    unique_key=True,
                    sort_no=2,
                    field_desc="成分股代码全称，包含交易所后缀"
                ),
                OutputField(
                    field_code="trade_date",
                    field_name="交易日期",
                    field_type="DATE",
                    required=False,
                    unique_key=True,
                    sort_no=3,
                    field_desc="普通指数为交易日期，申万行业为接口返回的纳入日期，格式为YYYYMMDD"
                ),
                OutputField(
                    field_code="weight",
                    field_name="权重",
                    field_type="DECIMAL",
                    required=False,
                    unique_key=False,
                    sort_no=4,
                    field_desc="成分股的权重，单位为百分比，保留4位小数"
                )
            ]

                
        )
    )