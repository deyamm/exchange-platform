from fastapi import APIRouter
from .collection import collection_task_router
from .analytics import analytics_router
from .portfolio_valuation_api import router as portfolio_valuation_router

# /api/v1
router = APIRouter(prefix='/v1')

router.include_router(collection_task_router)

router.include_router(analytics_router)
router.include_router(portfolio_valuation_router)

from .account_cash_flow_api import router as account_cash_flow_router
router.include_router(account_cash_flow_router)

from .account_calculation_api import router as account_calculation_router
router.include_router(account_calculation_router)

from .account_returns_api import router as account_returns_router
router.include_router(account_returns_router)

from .strategy_implementation_api import router as strategy_implementation_router
router.include_router(strategy_implementation_router)

from .strategy_runner_api import router as strategy_runner_router
router.include_router(strategy_runner_router)

from .backtest_analysis_api import router as backtest_analysis_router
router.include_router(backtest_analysis_router)

from .portfolio_structure_api import router as portfolio_structure_router
router.include_router(portfolio_structure_router)

from app.api.v1.portfolio_performance_api import router as performance_router
router.include_router(performance_router)

from .account_analysis_api import router as account_analysis_router
router.include_router(account_analysis_router)
