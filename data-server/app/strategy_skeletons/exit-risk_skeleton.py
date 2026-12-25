"""strategy-custom-v1 / SDK1.0.0 / Python3.11.15 single-file local skeleton.

Only stdlib is available. Context/parameters are readonly; state is invocation-local.
Check samples are not real market coverage. All hooks, including import/validation,
run inside the OS boundary. Never connect to a database, filesystem or trading API.
"""

STRATEGY_DECLARATION = {'schemaVersion': 1,
 'implementationCode': 'custom-exit-risk',
 'version': '1.0.0',
 'name': 'exit-risk开发骨架',
 'source': 'CANDIDATE',
 'kind': 'STAGE',
 'stage': 'EXIT_RISK',
 'protocolVersion': 'strategy-declaration-v1',
 'inputContract': 'strategy-context-v1',
 'outputContract': 'exit-signal-v1',
 'validator': 'isolated-python-v1',
 'parameters': [{'code': 'enabled',
                 'name': '启用示例计算',
                 'type': 'BOOLEAN',
                 'required': False,
                 'missingPolicy': 'DEFAULT',
                 'defaultValue': False},
                {'code': 'window',
                 'name': '窗口',
                 'type': 'INTEGER',
                 'required': True,
                 'missingPolicy': 'DEFAULT',
                 'defaultValue': 0,
                 'min': 0,
                 'max': 64},
                {'code': 'exposure',
                 'name': '目标仓位',
                 'type': 'DECIMAL',
                 'required': True,
                 'missingPolicy': 'DEFAULT',
                 'defaultValue': '0',
                 'min': '0',
                 'max': '1'}],
 'environments': ['INDEPENDENT_PORTFOLIO', 'DAILY_ACCOUNT', 'HISTORICAL_BACKTEST'],
 'events': ['DECISION', 'EXIT_RISK'],
 'assetTypes': ['STOCK'],
 'dataDependencies': [{'code': 'market-assets', 'required': True, 'capability': 'CURRENT'}],
 'runtimeDependencies': [{'name': 'python', 'version': '3.11.15'}]}


def validate_parameters(parameters):
    """Generic defaults/types are resolved first; raise ValueError for custom business rules."""
    if parameters["window"] < 0:
        raise ValueError("窗口不能为负")


def initialize(context, parameters):
    """Return fresh JSON state. Never use module-global state across checks or instances."""
    return {"events": 0}


def on_event(context, parameters, state, sdk):
    """Return exactly output/state/evidence; SDK only reads declared bounded logical data."""
    state["events"] += 1
    return {
        "output": {'exitAssets': [], 'buyAllowed': False},
        "state": state,
        "evidence": {"sample": context["sample"]},
    }


def finish(context, state):
    """Release local calculation resources; return None without external effects."""
    return None
