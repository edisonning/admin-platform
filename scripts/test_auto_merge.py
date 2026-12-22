import unittest

from auto_merge import decide

REPO = 'edisonning/admin-platform'
BASE, HEAD = 'a' * 40, 'b' * 40


class AutoMergeTest(unittest.TestCase):
    def setUp(self):
        self.run_info = {
            'id': 7, 'run_attempt': 1, 'event': 'pull_request', 'status': 'in_progress', 'conclusion': None,
            'path': '.github/workflows/verify-all.yml', 'head_repository': {'full_name': REPO},
            'head_sha': HEAD, 'pull_requests': [{'number': 3, 'base': {'sha': BASE}, 'head': {'sha': HEAD}}],
        }
        self.pr = {
            'number': 3, 'user': {'id': 12489741}, 'draft': False, 'state': 'open', 'changed_files': 1,
            'labels': [],
            'head': {'sha': HEAD, 'repo': {'full_name': REPO}},
            'base': {'sha': BASE, 'ref': 'main', 'repo': {'full_name': REPO}},
        }
        self.main = {'protected': True, 'commit': {'sha': BASE}}
        self.checks = {'strict_required_status_checks_policy': True,
                       'required_status_checks': [{'context': 'verify-all'}]}
        self.rules = [{'type': 'pull_request'}, {'type': 'required_status_checks', 'parameters': self.checks}]
        self.files = [{'filename': 'frontend/src/views/system/user/index.vue', 'status': 'modified'}]
        self.job = {'name': 'verify-all', 'conclusion': 'success'}
        self.writes = []

    def github(self, path, body=None):
        if body is not None:
            self.writes.append((path, body))
            return {'merged': True}
        return {
            'pulls/3': self.pr, 'branches/main': self.main, 'rules/branches/main': self.rules,
            'actions/runs/7/attempts/1/jobs': {'jobs': [self.job]},
            f'compare/{BASE}...{HEAD}': {'files': self.files, 'status': 'ahead'},
        }[path]

    def test_requires_current_owner_pr_and_successful_job(self):
        cases = [
            (self.run_info, 'status', 'completed'), (self.run_info, 'event', 'push'), (self.run_info, 'conclusion', 'failure'),
            (self.run_info, 'pull_requests', []), (self.run_info, 'path', '.github/workflows/other.yml'),
            (self.run_info, 'head_sha', BASE), (self.run_info, 'head_repository', {'full_name': 'fork/foo'}),
            (self.pr, 'labels', [{'name': 'manual-review'}]),
            (self.pr, 'draft', True), (self.pr, 'state', 'closed'), (self.pr, 'user', {'id': 7}),
            (self.pr['head'], 'repo', {'full_name': 'fork/foo'}), (self.pr['head'], 'sha', 'c' * 40),
            (self.pr['base'], 'ref', 'dev'), (self.pr['base'], 'sha', 'd' * 40),
            (self.main, 'protected', False), (self.main['commit'], 'sha', 'd' * 40),
            (self.job, 'name', 'other'), (self.job, 'conclusion', 'skipped'),
        ]
        for obj, key, value in cases:
            with self.subTest(key=key, value=value):
                old = obj[key]
                obj[key] = value
                try:
                    decide(self.run_info, self.github)
                    self.assertEqual(self.writes, [])
                finally:
                    obj[key] = old
                    self.writes.clear()

    def test_requires_active_pr_rule_and_strict_verify_all(self):
        self.checks['strict_required_status_checks_policy'] = False
        decide(self.run_info, self.github)
        self.checks['strict_required_status_checks_policy'] = True
        self.checks['required_status_checks'] = [{'context': 'lint'}]
        decide(self.run_info, self.github)
        self.checks['required_status_checks'] = [{'context': 'verify-all'}]
        self.rules.pop(0)
        decide(self.run_info, self.github)
        self.assertEqual(self.writes, [])

    def test_mixed_changes_require_manual_decision(self):
        self.pr['changed_files'] = 2
        for path in (
            'AGENTS.md', 'scripts/verify-all.sh', '.github/workflows/verify-all.yml',
            'backend/pom.xml', 'backend/modules/src/main/resources/db/migration/V4__drop.sql',
            'backend/modules/src/main/java/com/example/admin/modules/system/service/AuthService.java',
            'frontend/src/views/login/index.vue', 'frontend/src/stores/session.ts',
            'frontend/src/views/system/user/AGENTS.md', 'frontend/package.json',
            'frontend/tests/users.test.ts', 'frontend/tests/checks/run.mjs', 'unknown',
        ):
            with self.subTest(path=path):
                self.files[1:] = [{'filename': path, 'status': 'modified'}]
                decide(self.run_info, self.github)
                self.assertEqual(self.writes, [])

    def test_incomplete_diff_removal_and_rename_require_manual_decision(self):
        self.pr['changed_files'] = 2
        decide(self.run_info, self.github)
        self.pr['changed_files'] = 1
        for status in ('removed', 'renamed'):
            self.files[0]['status'] = status
            decide(self.run_info, self.github)
        self.assertEqual(self.writes, [])

    def test_allows_new_business_test_with_page(self):
        self.pr['changed_files'] = 2
        self.files.append({'filename': 'frontend/tests/orders.test.ts', 'status': 'added'})
        decide(self.run_info, self.github)
        self.assertEqual(len(self.writes), 1)

    def test_squashes_only_the_verified_commit(self):
        decide(self.run_info, self.github)
        self.assertEqual(self.writes, [('pulls/3/merge', {'sha': HEAD, 'merge_method': 'squash'})])


if __name__ == '__main__':
    unittest.main()
