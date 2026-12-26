"""Rebuild only the explicit 2.1.1 builtin artifacts after a reviewed runtime change.

Old 2.0.x bytes are immutable. Registration never invokes this build tool.
Run from data-server with the existing Python environment.
"""

import copy
import hashlib
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
from app.service.strategy_custom_runner import runtime_sources


def build():
    """Publish reproducible new-build bytes and append exact templates without touching legacy entries."""
    templates_path = ROOT.parent / 'backend/invest-research/invest-research-server/src/main/resources/strategy_templates/builtin-v1.json'
    templates = json.loads(templates_path.read_text())
    originals = [copy.deepcopy(item) for item in templates if item['version'] == '2.0.1']
    templates = [item for item in templates if item['version'] != '2.1.1']
    for name in ('selection', 'timing', 'position', 'exit-risk', 'complete', 'composite'):
        filename = name.replace('-', '_')
        source = ROOT / 'app/strategy_builtins' / (filename + '_v2_0_1.json')
        bundle = json.loads(source.read_text())
        bundle['declaration']['version'] = '2.1.1'
        bundle['configurationChecker'] = bundle['configurationChecker'].replace('2.0.1', '2.1.1')
        bundle['execution']['runtimeSources'] = runtime_sources()
        content = (json.dumps(bundle, ensure_ascii=False, indent=2) + '\n').encode()
        (source.parent / (filename + '_v2_1_1.json')).write_bytes(content)
        template = next(item for item in originals if item['implementationCode'] == 'builtin-' + name)
        template.update(version='2.1.1', implementationVersion='2.1.1', implementationDigest=hashlib.sha256(content).hexdigest())
        templates.append(template)
    templates_path.write_text(json.dumps(templates, ensure_ascii=False, indent=2) + '\n')


if __name__ == '__main__':
    build()
