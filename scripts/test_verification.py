"""Exercise the acceptance runner with disposable processes and report fixtures only."""

import os
import shlex
import shutil
import subprocess
import sys
import tempfile
import time
import unittest
from pathlib import Path
from unittest.mock import patch

if __package__:
    from .isolated import stop
    from .reports import verify_reports
else:
    from isolated import stop
    from reports import verify_reports


class ReportTest(unittest.TestCase):
    def setUp(self):
        work = tempfile.TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.path = Path(work.name) / 'results.xml'
        self.suite = ('<testsuite name="core" tests="1" errors="0" failures="0" skipped="0">'
                      '<testcase name="example"/></testsuite>')
        self.report = '<testsuites tests="1" errors="0" failures="0">' + self.suite + '</testsuites>'

    def test_accepts_single_and_aggregate_reports_with_new_tests(self):
        for xml in (self.suite, self.report, self.report.replace('tests="1"', 'tests="2"')
                    .replace('</testsuite>', '<testcase name="new"/></testsuite>')):
            self.path.write_text(xml)
            verify_reports('sample', [self.path], {'core'})

    def test_rejects_invalid_or_incomplete_reports(self):
        for reason, xml in [
            ('missing report', None),
            ('invalid XML', '<bad'),
            ('invalid root', '<unrelated/>'),
            ('no suites', '<testsuites tests="0" errors="0" failures="0"/>'),
            ('missing suite', self.suite.replace('core', 'other')),
            ('empty suite', self.suite.replace('tests="1"', 'tests="0"').replace('<testcase name="example"/>', '')),
            ('test count', self.suite.replace('tests="1"', 'tests="2"')),
            ('test count', self.report.replace('tests="1"', 'tests="2"', 1)),
            ('invalid counter', self.suite.replace('errors="0"', 'errors="x"')),
            ('invalid counter', self.suite.replace('skipped="0"', '')),
            ('skipped', self.suite.replace('skipped="0"', 'skipped="1"')),
            ('failures', self.report.replace('failures="0"', 'failures="1"', 1)),
            ('errors', self.suite.replace('errors="0"', 'errors="1"')),
        ]:
            with self.subTest(reason=reason, xml=xml):
                if xml is not None:
                    self.path.write_text(xml)
                with self.assertRaisesRegex(RuntimeError, reason):
                    verify_reports('sample', [self.path], {'core'})

    def test_case_outcomes_cannot_hide_behind_zero_counters(self):
        for outcome in ('skipped', 'error', 'failure'):
            with self.subTest(outcome=outcome):
                xml = self.report.replace('name="example"/>', f'name="example"><{outcome}/></testcase>')
                self.path.write_text(xml)
                with self.assertRaisesRegex(RuntimeError, outcome):
                    verify_reports('sample', [self.path], {'core'})


class GroupTest(unittest.TestCase):
    def test_exit_race_is_rechecked_but_permission_denial_is_not_success(self):
        with subprocess.Popen([sys.executable, '-c', 'pass'], start_new_session=True) as leader:
            leader.wait(timeout=5)
            with patch.object(os, 'killpg', side_effect=[PermissionError(), ProcessLookupError()]):
                stop(leader)
            with patch.object(os, 'killpg', side_effect=PermissionError()):
                with self.assertRaises(PermissionError):
                    stop(leader)


class RunnerTest(unittest.TestCase):
    def setUp(self):
        work = tempfile.TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.root = Path(work.name)
        shutil.copytree(Path(__file__).parent, self.root / 'scripts')
        self.backend = self.root / 'backend'
        self.backend.mkdir()
        self.wrapper = self.backend / 'mvnw'
        self.wrapper.write_text('#!/bin/sh\nexit 0\n')
        self.wrapper.chmod(0o700)
        self.xml = '<testsuite name="other" tests="1" errors="0" failures="0" skipped="0"><testcase name="ok"/></testsuite>'

    def rejected(self, stage, reason, env=None):
        run = subprocess.run([sys.executable, '-B', 'scripts/isolated.py', stage],
                             cwd=self.root, capture_output=True, text=True, timeout=15, env=env)
        self.assertEqual(run.returncode, 1, run.stdout + run.stderr)
        self.assertIn(reason, run.stderr)
        self.assertIn(': cleaned', run.stdout)

    def test_successful_command_without_fresh_surefire_reports_is_rejected(self):
        self.rejected('backend', 'Surefire: missing report')

    def test_previous_build_cannot_supply_a_report(self):
        reports = self.backend / 'boot/target/surefire-reports'
        reports.mkdir(parents=True)
        report = reports / 'TEST-other.xml'
        report.write_text(self.xml)
        os.utime(report, ns=(0, 0))
        self.rejected('backend', 'Surefire: stale report TEST-other.xml')

    def test_missing_architecture_suite_is_rejected(self):
        # A fast write can inherit a filesystem timestamp older than the runner's start.
        self.wrapper.write_text(f"""#!/bin/sh
exec {shlex.quote(sys.executable)} - <<'PY'
import os, time
from pathlib import Path

report = Path('boot/target/surefire-reports/TEST-other.xml')
report.parent.mkdir(parents=True)
with report.open('x') as output:
    output.write({self.xml!r})
now = time.time_ns()
os.utime(report, ns=(now, now))
PY
""")
        self.rejected('backend', 'architecture.ArchitectureTest')

    def test_vitest_without_report_is_rejected(self):
        web = self.root / 'frontend'
        web.mkdir()
        (web / 'package.json').write_text('{"scripts":{"test:unit":"exit 0"}}')
        self.rejected('unit', 'Vitest: missing report')

    def test_frontend_command_failure_is_propagated(self):
        web = self.root / 'frontend'
        web.mkdir()
        (web / 'package.json').write_text('{"scripts":{"verify":"exit 6"}}')
        self.rejected('verify', 'npm run verify failed (6)')

    def test_relative_playwright_installer_runs_from_web_directory(self):
        web = self.root / 'frontend'
        binary = web / 'node_modules/.bin/playwright'
        binary.parent.mkdir(parents=True)
        binary.write_text('#!/bin/sh\necho "$@" > invocation\n')
        binary.chmod(0o700)
        run = subprocess.run([sys.executable, '-B', 'scripts/isolated.py', 'chromium'],
                             cwd=self.root, capture_output=True, text=True, timeout=15)
        self.assertEqual(run.returncode, 0, run.stderr)
        self.assertEqual((web / 'invocation').read_text().strip(), 'install chromium')
        self.assertIn(': cleaned', run.stdout)

    def test_child_locale_is_valid_and_valid_input_is_preserved(self):
        self.wrapper.write_text(f"""#!{sys.executable}
import locale, os
from pathlib import Path
locale.setlocale(locale.LC_ALL, '')
Path('child-lang').write_text(os.environ['LANG'])
""")
        for lang in ('C', 'invalid_LOCALE_for_probe'):
            with self.subTest(lang=lang):
                env = dict(os.environ, LANG=lang, LC_ALL='C')
                self.rejected('backend', 'Surefire: missing report', env)
                actual = (self.backend / 'child-lang').read_text()
                if lang == 'C':
                    self.assertEqual(actual, 'C')
                else:
                    self.assertNotEqual(actual, lang)

    def run_with_descendant(self, interrupt):
        # The worker outlives the leader and needs time to finish after SIGTERM.
        worker = """
import os, signal, time
from pathlib import Path
def finish(*args):
    time.sleep(.3)
    Path('finished').touch()
    raise SystemExit
signal.signal(signal.SIGTERM, finish)
Path('ready').write_text(str(os.getpgrp()))
time.sleep(6)
"""
        self.wrapper.write_text(f"""#!{sys.executable}
import subprocess, sys, time
from pathlib import Path
subprocess.Popen([sys.executable, '-c', {worker!r}], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
while not Path('ready').exists():
    time.sleep(.01)
time.sleep({6 if interrupt else 0})
sys.exit(7)
""")
        with subprocess.Popen([sys.executable, '-B', 'scripts/isolated.py', 'backend'], cwd=self.root,
                              stdout=subprocess.PIPE, stderr=subprocess.PIPE, text=True) as owner:
            if interrupt:
                end = time.monotonic() + 5
                while not (self.backend / 'ready').exists() and time.monotonic() < end:
                    time.sleep(.02)
                owner.terminate()
            out, err = owner.communicate(timeout=20)
            self.assertEqual(owner.returncode, 130 if interrupt else 1, out + err)
            if not interrupt:
                self.assertIn('Maven failed (7)', err)
            self.assertIn(': cleaned', out)
            self.assertTrue((self.backend / 'finished').exists(), 'cleanup returned before worker finished')
            group = int((self.backend / 'ready').read_text())
            with self.assertRaises(ProcessLookupError):
                os.killpg(group, 0)

    def test_failed_leader_cannot_leave_a_worker(self):
        self.run_with_descendant(False)

    def test_interrupt_waits_for_the_entire_group(self):
        self.run_with_descendant(True)


if __name__ == '__main__':
    result = unittest.main(exit=False).result
    if not result.testsRun or result.skipped or not result.wasSuccessful():
        sys.exit('Verification runner tests must run without failures or skips')
