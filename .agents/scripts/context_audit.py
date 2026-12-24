#!/usr/bin/env python3
"""只读盘点AI协作文档，按显式清单计算可复现的字符读取预算。"""
import argparse
import collections
import json
import math
from pathlib import Path
import re
import subprocess
from urllib.parse import unquote


def git(root, *args):
    return subprocess.check_output(['git', '-C', str(root), *args]).decode('utf-8')


def read(root, path, ref=None):
    return git(root, 'show', ref + ':' + path) if ref else (root / path).read_text()


def select(text, spec):
    """完整章节包括子节；按行筛选仅用于状态表的具体行。"""
    lines = text.splitlines(keepends=True)
    if 'lines' in spec:
        start, end = spec['lines']
        if start < 1 or end < start or end > len(lines):
            raise ValueError('行范围越界: ' + str(spec['lines']))
        return ''.join(lines[start - 1:end])
    if 'heading' in spec:
        pattern = re.compile(spec['heading'])
        starts = [i for i, line in enumerate(lines) if pattern.search(line.rstrip())]
        if len(starts) != 1:
            raise ValueError('章节须唯一: ' + spec['heading'])
        start = starts[0]
        depth = len(lines[start]) - len(lines[start].lstrip('#'))
        end = next((i for i in range(start + 1, len(lines))
                    if re.match(r'^#{1,%d} ' % depth, lines[i])), len(lines))
        return ''.join(lines[start:end])
    if 'rows' in spec:
        if any(not any(s in line for line in lines) for s in spec['rows']):
            raise ValueError('筛选行不存在: ' + str(spec['rows']))
        return ''.join(line for line in lines if any(s in line for s in spec['rows']))
    return text


def measure(root, entries, ref):
    rows = []
    for entry in entries:
        body = select(read(root, entry['path'], ref), entry)
        rows.append(dict(entry, chars=len(body), bytes=len(body.encode()),
                         line_count=len(body.splitlines()), estimate_tokens=math.ceil(len(body) / 2)))
    count = sum(r['chars'] for r in rows)
    return {'files': len(set(r['path'] for r in rows)), 'selections': len(rows),
            'chars': count, 'estimate_tokens': math.ceil(count / 2), 'items': rows}


def inventory(root, ref, omit):
    if ref:
        paths = git(root, 'ls-tree', '-rz', '--name-only', ref, '--',
                    'AGENTS.md', 'docs', '.agents').split('\0')[:-1]
    else:
        paths = ['AGENTS.md'] + sorted(str(p.relative_to(root)) for base in ('docs', '.agents')
                                     for p in (root / base).rglob('*')
                                     if p.is_file() and not p.is_symlink()
                                     and '__pycache__' not in p.parts)
    groups = collections.defaultdict(lambda: {'files': 0, 'chars': 0})
    count = 0
    for path in paths:
        if path in omit:
            continue
        body = read(root, path, ref)
        key = '/'.join(path.split('/')[:2]) if path.startswith('docs/') else path.split('/')[0]
        groups[key]['files'] += 1
        groups[key]['chars'] += len(body)
        count += 1
    return {'files': count, 'chars': sum(g['chars'] for g in groups.values()),
            'groups': dict(groups)}


def missing_links(root):
    """只查Markdown本地文件路径；不伪称已验证锚点或链接目标内容。"""
    missing = []
    checked = 0
    for path in [root / 'AGENTS.md', root / 'README.md'] + sorted((root / 'docs').rglob('*.md')) + sorted((root / '.agents').rglob('SKILL.md')):
        body = path.read_text()
        for match in re.finditer(r'(?<!!)\[[^\]]*\]\(([^)]+)\)', body):
            target = unquote(match.group(1).split('#')[0].strip('<>'))
            if not target or '://' in target or target.startswith(('mailto:', '/')):
                continue
            checked += 1
            if not (path.parent / target).exists():
                missing.append({'path': str(path.relative_to(root)),
                                'line': body.count('\n', 0, match.start()) + 1,
                                'target': target})
    return {'checked_local_paths': checked, 'missing': missing,
            'scope': 'local file paths only; not headings, semantics, or remote URLs'}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--root', type=Path, default=Path.cwd())
    parser.add_argument('--baseline', default='HEAD')
    parser.add_argument('--manifest', type=Path, help='显式before/after读取集JSON；不递归展开引用')
    parser.add_argument('--output', type=Path, help='省略则仅向stdout输出；不会更新任务/业务状态')
    args = parser.parse_args()
    root = args.root.resolve()
    omit = []
    if args.output and root in args.output.resolve().parents:
        omit = [str(args.output.resolve().relative_to(root))]
    data = {'baseline': git(root, 'rev-parse', args.baseline).strip(),
            'token_method': 'ceil(Unicode characters / 2); estimate, not actual model tokens',
            'before_inventory': inventory(root, args.baseline, omit),
            'after_inventory': inventory(root, None, omit), 'links': missing_links(root)}
    if args.manifest:
        manifest = json.loads(args.manifest.read_text())
        if 'read_sets' in manifest:
            manifest = {view: {phase: [{k: v for k, v in row.items()
                                        if k in ('path', 'heading', 'rows', 'lines')}
                                       for row in result['items']]
                               for phase, result in phases.items()}
                        for view, phases in manifest['read_sets'].items()}
        data['read_sets'] = {view: {phase: measure(root, entries, args.baseline if view == 'before' else None)
                                    for phase, entries in phases.items()}
                             for view, phases in manifest.items()}
    output = json.dumps(data, ensure_ascii=False, indent=2) + '\n'
    if args.output:
        args.output.write_text(output)
    else:
        print(output, end='')


if __name__ == '__main__':
    main()
