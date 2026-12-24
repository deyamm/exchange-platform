"""S-04受信静态检查协议；外部登记请求由Java收敛为固定身份。"""

from typing import Annotated, Literal

from pydantic import BaseModel, ConfigDict, Field, model_validator
from pydantic.alias_generators import to_camel


class ImplementationInspection(BaseModel):
    """原字节只允许内部复核使用，不接受文件路径或执行入口。"""

    model_config = ConfigDict(
        alias_generator=to_camel, populate_by_name=True, extra="forbid", strict=True
    )
    schema_version: Literal[1]
    implementation_code: Annotated[str, Field(pattern=r"^[a-z][a-z0-9-]{0,63}$")]
    version: Annotated[str, Field(pattern=r"^[0-9]{1,4}\.[0-9]{1,4}\.[0-9]{1,4}$")]
    artifact_base64: str | None = Field(default=None, max_length=174764)
    expected_digest: Annotated[str, Field(pattern=r"^[a-f0-9]{64}$")] | None = None

    @model_validator(mode="after")
    def original_pair(self):
        """禁止把目录来源和原字节摘要语义混用。"""
        if (self.artifact_base64 is None) != (self.expected_digest is None):
            raise ValueError("artifactBase64与expectedDigest必须同时提供")
        return self


class StrategyParameterCheck(BaseModel):
    """Internal immutable-artifact validation request; no physical bindings or paths."""

    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True,
                              extra="forbid", strict=True)
    inspection: ImplementationInspection
    values: dict
