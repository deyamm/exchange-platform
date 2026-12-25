"""S-04 candidate inspection is a separate protocol from retained BUILTIN bundles."""

from typing import Annotated, Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator
from pydantic.alias_generators import to_camel


class CandidateInspection(BaseModel):
    """No caller paths, executable entry names, environment, data or resource overrides."""

    model_config = ConfigDict(alias_generator=to_camel, populate_by_name=True, extra="forbid", strict=True)
    schema_version: Literal[1]
    check_id: Annotated[str, Field(pattern=r"^[a-f0-9]{32}$")]
    implementation_code: Annotated[str, Field(pattern=r"^[a-z][a-z0-9-]{0,63}$")]
    version: Annotated[str, Field(pattern=r"^[0-9]{1,4}\.[0-9]{1,4}\.[0-9]{1,4}$")]
    source_base64: Annotated[str, Field(min_length=4, max_length=174764)]
    expected_digest: Annotated[str, Field(pattern=r"^[a-f0-9]{64}$")]
    values: dict

    @field_validator("schema_version", mode="before")
    @classmethod
    def integer_schema_token(cls, value):
        """Literal equality alone also accepts Python bool/float values equal to 1."""
        if type(value) is not int:
            raise ValueError("schema version must be an integer")
        return value
