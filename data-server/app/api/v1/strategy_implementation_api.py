"""S-04受信部署目录和纯静态检查入口；无上传、导入、执行行为。"""

from fastapi import APIRouter

from app.schemas.strategy_implementation import ImplementationInspection
from app.service.strategy_implementation import builtin_catalog, inspect_implementation


router = APIRouter(prefix="/research/strategy-implementations", tags=["S-04"])


@router.get("/builtins")
def builtins():
    """返回受信目录身份，不自动登记Java业务事实。"""
    return builtin_catalog()


@router.post("/inspect")
def inspect(request: ImplementationInspection):
    """阻塞文件/AST检查在线程池执行，不阻塞ASGI事件循环。"""
    return inspect_implementation(request)
