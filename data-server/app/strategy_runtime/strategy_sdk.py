"""strategy-sdk 1.0.0: bounded readonly sample capability, without any transport."""

import copy
from types import MappingProxyType


SDK_VERSION = "1.0.0"


def readonly(value):
    """Recursively protect context; state changes use a separate per-invocation object."""
    if isinstance(value, dict):
        return MappingProxyType({key: readonly(item) for key, item in value.items()})
    if isinstance(value, list):
        return tuple(readonly(item) for item in value)
    return value


class ReadOnlyData:
    """Only pre-authorized rows exist in this process; no SQL, URL, file or later data retrieval."""

    def __init__(self, rows, logical_time):
        """Rows and time are supplied by trusted checking code, never candidate request fields."""
        self._rows = copy.deepcopy(rows)
        self._time = logical_time
        self._reads = 0

    def read(self, asset, field, as_of):
        """Reject unknown assets/fields, future time and more than 64 scalar reads."""
        self._reads += 1
        if self._reads > 64 or as_of != self._time or asset not in self._rows or field not in self._rows[asset]:
            raise ValueError("SDK_SCOPE_OR_READ_LIMIT")
        return copy.deepcopy(self._rows[asset][field])
