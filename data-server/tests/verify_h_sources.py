"""显式启用的 H/G2 真实来源核验；只读既有配置、元数据和选定样本。"""

import argparse
import asyncio
import json
import sys
from datetime import date, datetime, timezone
from decimal import Decimal
from pathlib import Path
from urllib.parse import urlsplit


ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "data-server"))
CODE = "600000.SH"
DATASET = "DS_STOCK_DAILY_PRICE"
FIELDS = ("full_symbol", "trade_date", "close", "pre_close")
DAYS = (
    "2026-07-15", "2026-07-16", "2026-07-17",
    "2026-12-15", "2026-12-16", "2026-12-17",
    "2026-12-18", "2026-12-21", "2026-12-22",
)


def load_binding() -> dict:
    """按 M 执行视图的字段来源读取绑定，绝不输出连接配置或密钥。"""
    import pymysql
    import yaml

    config = ROOT / (
        "backend/data-collection/data-collection-server/"
        "src/main/resources/application.yml"
    )
    source = yaml.safe_load(config.read_text())["spring"]["datasource"]
    address = urlsplit(source["url"].removeprefix("jdbc:"))
    connection = pymysql.connect(
        host=address.hostname,
        port=address.port or 3306,
        database=address.path.lstrip("/"),
        user=source["username"],
        password=source["password"],
        cursorclass=pymysql.cursors.DictCursor,
        connect_timeout=10,
    )
    try:
        with connection.cursor() as cursor:
            cursor.execute("START TRANSACTION READ ONLY")
            cursor.execute(
                "SELECT d.id, d.dataset_code, d.asset_type, d.dataset_status, "
                "m.storage_mapping_code, m.mapping_status, m.data_source_code, "
                "m.physical_schema_name, m.physical_table_name, "
                "s.data_source_type, s.status AS source_status, "
                "v.field_schema_content "
                "FROM dataset d JOIN storage_mapping m "
                "ON BINARY m.storage_mapping_code=BINARY d.storage_mapping_code "
                "JOIN data_source_config s "
                "ON BINARY s.data_source_code=BINARY m.data_source_code "
                "JOIN data_type_version v "
                "ON BINARY v.data_type_code=BINARY d.data_type_code "
                "AND v.version=d.data_type_version_no "
                "WHERE d.dataset_code=%s", (DATASET,),
            )
            rows = cursor.fetchall()
            if len(rows) != 1:
                raise ValueError("expected one M Dataset binding")
            binding = rows[0]
            cursor.execute(
                "SELECT metadata_key, metadata_value FROM dataset_metadata "
                "WHERE dataset_id=%s AND metadata_group='BUSINESS'",
                (binding.pop("id"),),
            )
            metadata = {
                row["metadata_key"]: row["metadata_value"]
                for row in cursor.fetchall()
            }
            grain = json.loads(metadata.get("data_granularity", "{}"))
            if (
                binding["dataset_status"] != 1
                or binding["asset_type"] != "STOCK"
                or binding["data_source_type"] != "MYSQL"
                or metadata.get("data_time_field") != "trade_date"
                or grain.get("unit") != "DAY"
                or grain.get("interval") != 1
            ):
                raise ValueError("M Dataset identity/status/time binding invalid")
            cursor.execute(
                "SELECT data_type_field_code, physical_column_name "
                "FROM storage_column_mapping WHERE storage_mapping_code=%s",
                (binding["storage_mapping_code"],),
            )
            current = {
                item["fieldCode"]
                for item in json.loads(binding.pop("field_schema_content"))
            }
            columns = {
                row["data_type_field_code"]: row["physical_column_name"]
                for row in cursor.fetchall()
                if row["data_type_field_code"] in FIELDS
                and row["data_type_field_code"] in current
            }
            if set(columns) != set(FIELDS):
                raise ValueError("M Dataset current field mapping incomplete")
            binding["columns"] = columns
            binding["time_field"] = metadata["data_time_field"]
            binding["granularity"] = grain
            return binding
    finally:
        connection.rollback()
        connection.close()


def read_plan(binding: dict, day: str) -> dict:
    """复现 DailyPriceData 单标的、单日期、双行检测计划；非 fixture 表。"""
    return {
        "targetType": "STOCK", "datasetCode": DATASET,
        "storageType": binding["data_source_type"],
        "dataSourceCode": binding["data_source_code"],
        "schemaName": binding["physical_schema_name"],
        "tableName": binding["physical_table_name"],
        "targetCodeColumn": binding["columns"]["full_symbol"],
        "dataTimeColumn": binding["columns"]["trade_date"],
        "fieldCodes": list(FIELDS), "physicalColumns": binding["columns"],
        "filters": {"trade_date": day}, "assetCodes": [CODE],
        "pageNo": 1, "pageSize": 2,
    }


async def verify() -> dict:
    """调用未替换的生产 reader/provider 和 H 服务，不写任何业务数据。"""
    from app.core.db import exchange_data_engine
    from app.core.providers import ts_provider
    from app.schemas.account_calculation import AccountMarketPlan
    from app.schemas.analytics.dataset_rows import DatasetRowsQuery
    from app.service.account_market import AccountMarketService
    from app.service.analytics.dataset_read_service import DatasetReadService
    from app.service.portfolio_valuation import clean_records, source_date

    binding = load_binding()
    reader = DatasetReadService()
    report = {
        "observedAt": datetime.now(timezone.utc).isoformat(),
        "assetCode": CODE, "binding": binding,
        "scope": "single stock; selected dates; read-only; no collection",
        "datasetRows": [], "checks": [],
    }
    try:
        local = {}
        for day in DAYS:
            rows = await reader.query_rows(
                DatasetRowsQuery.model_validate(read_plan(binding, day)),
            )
            if len(rows) > 1:
                raise ValueError("duplicate real daily rows")
            local[day] = rows
            report["datasetRows"].append({
                "date": day, "rows": [row.fields for row in rows],
            })
        comparisons = []
        for start, end in (("20260715", "20260717"), ("20261215", "20261222")):
            frame = await ts_provider.stock_daily(
                ts_code=CODE, start_date=start, end_date=end,
            )
            comparisons.extend(clean_records(frame))
        report["supplierDailyRows"] = comparisons
        if (
            len(comparisons) != len(DAYS)
            or {source_date(row["trade_date"]).isoformat() for row in comparisons} != set(DAYS)
            or any(row["ts_code"] != CODE for row in comparisons)
        ):
            raise ValueError("supplier daily sample identity/date coverage incomplete")
        for row in comparisons:
            day = source_date(row["trade_date"]).isoformat()
            for stored in local.get(day, []):
                for field in ("close", "pre_close"):
                    if Decimal(str(stored.fields[field])) != Decimal(row[field]):
                        raise ValueError("local/supplier daily price mismatch")
        service = AccountMarketService()
        for purpose, day, days, expected in (
            ("REFERENCE", "2026-07-16", ["2026-07-15"], "8.89"),
            ("VALUATION", "2026-07-16", ["2026-07-15", "2026-07-16"], "8.85"),
            ("VALUATION", "2026-12-22", ["2026-12-21", "2026-12-22"], None),
        ):
            plan = AccountMarketPlan(
                schemaVersion=1, assetCode=CODE, effectiveDate=date.fromisoformat(day),
                visibleAt=datetime.fromisoformat(
                    f"{day}T{'09:15' if purpose == 'REFERENCE' else '16:00'}:00+08:00",
                ),
                purpose=purpose, reads=[read_plan(binding, item) for item in days],
            )
            check = {
                "purpose": purpose, "effectiveDate": day,
                "visibleAt": plan.visible_at.isoformat(),
            }
            try:
                result = await service.evaluate(plan)
            except ValueError as failure:
                if expected is not None or str(failure) != (
                    "missing H daily price without suspension evidence"
                ):
                    raise
                check.update(outcome="REJECTED_MISSING_PRICE", diagnostic=str(failure))
            else:
                if expected is not None and Decimal(result.reference_price) != Decimal(expected):
                    raise ValueError("unexpected real sample price")
                # 来源全历史响应已由生产服务取得；保留少量真实送转字段样本，
                # 不扩大本地行情日期范围，也不把它写作对应除权日的端到端验证。
                report.setdefault("supplierBonusExamples", [
                    row for row in result.evidence["events"]
                    if row["div_proc"] == "实施" and row.get("stk_div") is not None
                    and Decimal(row["stk_div"]) > 0
                ][:2])
                check.update(
                    outcome="AVAILABLE", sourceDate=result.source_date,
                    close=result.close, referencePrice=result.reference_price,
                    suspended=result.suspended, events=result.events,
                    dividendResponseRows=result.evidence["eventRows"],
                )
            report["checks"].append(check)
        return report
    finally:
        await exchange_data_engine.dispose()


def main() -> None:
    """常规 unittest 不会联网；人工运行必须显式传入 --live。"""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--live", action="store_true", required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    report = asyncio.run(verify())
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(
        json.dumps(report, ensure_ascii=False, indent=2, default=str) + "\n",
    )
    print(json.dumps(report["checks"], ensure_ascii=False, default=str))


if __name__ == "__main__":
    main()
