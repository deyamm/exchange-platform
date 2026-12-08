"""统一 Dataset 读取：截至时间内的最新指标值与按条件分页的标准行。"""
from datetime import date, datetime
import re
from typing import Any

from sqlalchemy import text

from app.core.db import get_engine_by_schema
from app.schemas.analytics.dataset_rows import DatasetRow, DatasetRowsQuery
from app.schemas.analytics.metric_value import DatasetMetricValueQuery, MetricValue


_IDENTIFIER = re.compile(r"^[A-Za-z_][A-Za-z0-9_]{0,63}$")


class DatasetReadService:
    """每次只读取一个受控物理 Dataset，共用连接执行与标识符校验。"""

    async def query_dataset_values(self, query: DatasetMetricValueQuery) -> list[MetricValue]:
        self._validate_metric_query(query)
        sql, params = self._build_latest_value_query(query)
        rows = await self._read_rows(query.schema_name, sql, params)

        rows_by_target = {str(row["target_code"]): row for row in rows}
        values: list[MetricValue] = []
        # 即使某个标的截至时间内没有记录，也显式返回 null，绝不以 0 替代。
        for target_code in query.target_codes:
            row = rows_by_target.get(target_code)
            for index, metric in enumerate(query.metrics):
                values.append(MetricValue(
                    target_type=query.target_type,
                    target_code=target_code,
                    metric_code=metric.metric_code,
                    value=None if row is None else row[f"metric_{index}"],
                    data_time=None if row is None else self._to_iso_time(row["data_time"]),
                ))
        return values

    def _build_latest_value_query(self, query: DatasetMetricValueQuery) -> tuple[str, dict[str, Any]]:
        target_params = {f"target_code_{index}": code for index, code in enumerate(query.target_codes)}
        placeholders = ", ".join(f":{name}" for name in target_params)
        table = self._qualified_identifier(query.schema_name, query.table_name)
        target_column = self._quoted_identifier(query.target_code_column)
        data_time_column = self._quoted_identifier(query.data_time_column)
        metric_columns = ", ".join(
            f"source.{self._quoted_identifier(metric.physical_column)} AS metric_{index}"
            for index, metric in enumerate(query.metrics)
        )
        as_of_predicate = ""
        params: dict[str, Any] = dict(target_params)
        if query.as_of_time is not None:
            as_of_predicate = f" AND {data_time_column} <= :as_of_time"
            params["as_of_time"] = query.as_of_time

        sql = f"""
            SELECT source.{target_column} AS target_code,
                   source.{data_time_column} AS data_time,
                   {metric_columns}
            FROM {table} source
            INNER JOIN (
                SELECT {target_column} AS target_code,
                       MAX({data_time_column}) AS data_time
                FROM {table}
                WHERE {target_column} IN ({placeholders}){as_of_predicate}
                GROUP BY {target_column}
            ) latest
                ON source.{target_column} = latest.target_code
               AND source.{data_time_column} = latest.data_time
            ORDER BY source.{target_column}
        """
        return sql, params

    def _validate_metric_query(self, query: DatasetMetricValueQuery) -> None:
        if not query.target_type or not query.dataset_code:
            raise ValueError("targetType and datasetCode are required")
        if any(not code.strip() for code in query.target_codes):
            raise ValueError("targetCodes must not contain blank values")
        metric_codes: set[str] = set()
        for metric in query.metrics:
            if not metric.metric_code or metric.metric_code in metric_codes:
                raise ValueError("metrics must contain unique metricCode values")
            metric_codes.add(metric.metric_code)

    async def query_rows(self, query: DatasetRowsQuery) -> list[DatasetRow]:
        self._validate_rows_query(query)
        table = self._qualified_identifier(query.schema_name, query.table_name)
        selected = []
        for field_code in query.field_codes:
            physical = query.physical_columns.get(field_code)
            if not physical:
                raise ValueError(f"missing physical mapping for fieldCode: {field_code}")
            selected.append(f"source.{self._quoted_identifier(physical)} AS `{field_code}`")
        predicates: list[str] = []
        params: dict[str, Any] = {}
        if query.asset_codes:
            if not query.target_code_column:
                raise ValueError("targetCodeColumn is required when assetCodes are specified")
            placeholders = []
            for index, code in enumerate(query.asset_codes):
                key = f"asset_code_{index}"
                placeholders.append(f":{key}")
                params[key] = code
            predicates.append(f"source.{self._quoted_identifier(query.target_code_column)} IN ({', '.join(placeholders)})")
        if query.from_time is not None:
            if not query.data_time_column:
                raise ValueError("dataTimeColumn is required when from is specified")
            predicates.append(f"source.{self._quoted_identifier(query.data_time_column)} >= :from_time")
            params["from_time"] = query.from_time
        if query.to_time is not None:
            if not query.data_time_column:
                raise ValueError("dataTimeColumn is required when to is specified")
            predicates.append(f"source.{self._quoted_identifier(query.data_time_column)} <= :to_time")
            params["to_time"] = query.to_time
        # filters 只接受 fieldCode -> scalar，字段映射仍由 Java 侧解析为物理列。
        for index, (field_code, value) in enumerate(query.filters.items()):
            physical = query.physical_columns.get(field_code)
            if not physical:
                raise ValueError(f"missing physical mapping for filter fieldCode: {field_code}")
            key = f"filter_{index}"
            predicates.append(f"source.{self._quoted_identifier(physical)} = :{key}")
            params[key] = value
        where = f" WHERE {' AND '.join(predicates)}" if predicates else ""
        # 对于排序字段，优先使用 orderBy，其次使用 dataTimeColumn，最后使用第一个 fieldCode。
        if query.order_by:
            order = self._quoted_identifier(query.order_by)
        elif query.data_time_column:
            order = self._quoted_identifier(query.data_time_column)
        else:
            order = self._quoted_identifier(query.field_codes[0])
        limit = min(max(query.page_size, 1), 2000)
        offset = max(query.page_no - 1, 0) * limit
        sql = f"SELECT {', '.join(selected)} FROM {table} source{where} ORDER BY source.{order} DESC LIMIT :limit OFFSET :offset"
        params.update(limit=limit, offset=offset)
        rows = await self._read_rows(query.schema_name, sql, params)
        return [DatasetRow(fields=row) for row in rows]

    def _validate_rows_query(self, query: DatasetRowsQuery) -> None:
        if not query.dataset_code or not query.field_codes:
            raise ValueError("datasetCode and fieldCodes are required")
        if query.page_no < 1 or query.page_size < 1:
            raise ValueError("pageNo/pageSize must be positive")

    async def _read_rows(self, schema: str, sql: str, params: dict[str, Any]) -> list[dict[str, Any]]:
        engine = get_engine_by_schema(schema)
        async with engine.connect() as connection:
            result = await connection.execute(text(sql), params)
            return [dict(row) for row in result.mappings().all()]

    def _qualified_identifier(self, schema: str, table: str) -> str:
        return f"{self._quoted_identifier(schema)}.{self._quoted_identifier(table)}"

    def _quoted_identifier(self, identifier: str) -> str:
        if not _IDENTIFIER.fullmatch(identifier or ""):
            raise ValueError(f"invalid SQL identifier: {identifier}")
        return f"`{identifier}`"

    def _to_iso_time(self, value: Any) -> str | None:
        if value is None:
            return None
        if isinstance(value, (datetime, date)):
            return value.isoformat()
        return str(value)
