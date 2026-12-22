"""Validate JUnit XML emitted by this run without printing test bodies or captured logs."""

from xml.etree import ElementTree as ET

BACKEND_SUITES = {'com.example.admin.' + name for name in (
    'AuthFlowTest', 'BootstrapTest', 'BootstrapLifecycleTest', 'CacheClientTest', 'DevWebTest', 'ErrorResponseTest',
    'MigrationUpgradeTest', 'MixedProfilesTest', 'OpenApiContractTest', 'OperationLogTest',
    'PersistenceTest', 'ProductionWebTest', 'UserManagementTest', 'WebContractTest',
    'architecture.ArchitectureTest', 'architecture.MapperXmlTest',
)}
UNIT_SUITES = {f'tests/{page}.test.ts' for page in ('request', 'session', 'shell', 'users')}
E2E_SUITES = {'users.spec.ts', 'bfcache.spec.ts'}


def check_counts(node, actual, label):
    for key in ('tests', 'errors', 'failures', 'skipped', 'flakes'):
        # Vitest omits skipped on the aggregate; every file suite still reports it.
        if key not in node.attrib and (key == 'flakes' or (key == 'skipped' and node.tag == 'testsuites')):
            continue
        value = node.get(key, '')
        if not value.isdecimal():
            raise RuntimeError(f'{label}: invalid counter {key}')
        if key == 'tests':
            if int(value) != actual:
                raise RuntimeError(f'{label}: test count mismatch ({value} vs {actual})')
        elif int(value):
            raise RuntimeError(f'{label}: {key}={value}')


def verify_reports(stage, paths, required):
    if not paths:
        raise RuntimeError(f'{stage}: missing report')
    seen = set()
    total = 0
    for path in paths:
        if not path.is_file() or path.is_symlink():
            raise RuntimeError(f'{stage}: missing report {path.name}')
        try:
            root = ET.parse(path).getroot()
        except ET.ParseError as error:
            raise RuntimeError(f'{stage}: invalid XML in {path.name}') from error
        if root.tag not in ('testsuite', 'testsuites'):
            raise RuntimeError(f'{stage}: invalid root in {path.name}')
        suites = [root] if root.tag == 'testsuite' else root.findall('testsuite')
        if not suites:
            raise RuntimeError(f'{stage}: no suites in {path.name}')
        count = 0
        for suite in suites:
            name = suite.get('name', '').strip()
            label = f'{stage} {name}'
            cases = suite.findall('testcase')
            if not name or not cases:
                raise RuntimeError(f'{label}: empty suite')
            check_counts(suite, len(cases), label)
            for case in cases:
                for tag in ('skipped', 'failure', 'error', 'flakyFailure', 'flakyError'):
                    if case.find(tag) is not None:
                        raise RuntimeError(f'{label}: {tag} in testcase')
            seen.add(name)
            count += len(cases)
        if root.tag == 'testsuites':
            check_counts(root, count, stage)
        total += count
    missing = required - seen
    if missing:
        raise RuntimeError(f'{stage}: missing suite {", ".join(sorted(missing))}')
    print(f'{stage}: {total} passed in {len(seen)} suites, zero skipped', flush=True)
