"""S-04 static BUILTIN checks plus the separate authorized OS-isolated candidate protocol."""

from fastapi import APIRouter

from app.schemas.strategy_implementation import ImplementationInspection, StrategyParameterCheck
from app.service.strategy_implementation import builtin_catalog, inspect_implementation
from app.api.v1.strategy_candidate_api import router as candidate_router


router = APIRouter(prefix="/research/strategy-implementations", tags=["S-04"])

router.include_router(candidate_router)


@router.get("/builtins")
def builtins():
    """返回受信目录身份，不自动登记Java业务事实。"""
    return builtin_catalog()


@router.post("/inspect")
def inspect(request: ImplementationInspection):
    """阻塞文件/AST检查在线程池执行，不阻塞ASGI事件循环。"""
    return inspect_implementation(request)


@router.post("/parameters/check")
def check_parameters(request: StrategyParameterCheck):
    """Check exact retained declaration with the controlled checker; never exec artifact text."""
    from fastapi import HTTPException
    from app.service.strategy_parameters import validate_declared_parameters

    result = inspect_implementation(request.inspection)
    if (result["declarationStatus"] != "PASSED"
            or result["artifactStatus"] != "PRESENT"
            or result["dependencyStatus"] != "SATISFIED"):
        raise HTTPException(422, "固定制品或受信检查依赖不可用")
    try:
        return {"digest": result["digest"], "effective": validate_declared_parameters(
            result["declaration"], request.values)}
    except ValueError as invalid:
        raise HTTPException(422, str(invalid)) from invalid
