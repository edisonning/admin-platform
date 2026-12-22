"""Decide from GitHub metadata only; never execute or check out the candidate."""

import json
import os
import re
import subprocess

REPO = 'edisonning/admin-platform'
OWNER_ID = 12489741


def ordinary(change):
    path = change['filename']
    if change['status'] == 'added' and re.fullmatch(
        r'frontend/(tests/\w+\.test\.ts|e2e/\w+\.spec\.ts)|'
        r'backend/boot/src/test/java/com/example/admin/\w+Test\.java', path
    ):
        return True
    if change['status'] not in ('added', 'modified'):
        return False
    if re.search(r'auth|login|permission|session|security|identity|access|role|bootstrap', path, re.I):
        return False
    return bool(re.fullmatch(
        r'frontend/src/(style\.css|(?:views|components|api)/(?!generated/)[\w/-]+\.(?:vue|css|ts))|'
        r'backend/modules/src/main/java/com/example/admin/modules/(?!system/)\w+/'
        r'(?:controller|domain/(?:dto|vo|entity)|service(?:/impl)?|mapper)/\w+\.java', path
    ))


def trusted_run(run):
    return (run['event'] == 'pull_request' and run['status'] == 'in_progress' and run['conclusion'] is None
            and run['path'] == '.github/workflows/verify-all.yml'
            and run['head_repository']['full_name'] == REPO and len(run['pull_requests']) == 1)


def current_owner_pr(pr, base, head):
    return (pr['state'] == 'open' and not pr['draft'] and pr['user']['id'] == OWNER_ID
            and pr['base']['ref'] == 'main' and pr['base']['repo']['full_name'] == REPO
            and pr['head']['repo']['full_name'] == REPO and pr['base']['sha'] == base
            and pr['head']['sha'] == head)


def strict_rules(rules):
    if not any(rule['type'] == 'pull_request' for rule in rules):
        return False
    for rule in rules:
        if rule['type'] != 'required_status_checks':
            continue
        params = rule['parameters']
        if params['strict_required_status_checks_policy'] and any(
            check['context'] == 'verify-all' for check in params['required_status_checks']
        ):
            return True
    return False


def decide(run, api):
    if not trusted_run(run):
        return 'Not a unique verified same-repository PR'
    candidate = run['pull_requests'][0]
    number = candidate['number']
    base, head = candidate['base']['sha'], candidate['head']['sha']
    pr = api(f'pulls/{number}')
    if run['head_sha'] != head or not current_owner_pr(pr, base, head):
        return 'Manual: PR owner, branch, state or revision mismatch'
    if any(label['name'].casefold() == 'manual-review' for label in pr['labels']):
        return 'Manual: requested by manual-review label'
    main = api('branches/main')
    if not main['protected'] or main['commit']['sha'] != base:
        return 'Manual: main is not protected or has advanced'
    if not strict_rules(api('rules/branches/main')):
        return 'Manual: main needs active PR and strict verify-all rules'
    attempt = f"actions/runs/{run['id']}/attempts/{run['run_attempt']}"
    jobs = api(f'{attempt}/jobs')['jobs']
    if not any(job['name'] == 'verify-all' and job['conclusion'] == 'success' for job in jobs):
        return 'Manual: verify-all did not succeed'
    # Compare immutable commits, not the mutable PR files endpoint. GitHub caps this at 300 files.
    diff = api(f'compare/{base}...{head}')
    if (diff['status'] != 'ahead' or not 0 < len(diff['files']) == pr['changed_files'] <= 300
            or not all(ordinary(change) for change in diff['files'])):
        return 'Manual: update branch or review sensitive, unknown or incomplete changes'
    result = api(f'pulls/{number}/merge', {'sha': head, 'merge_method': 'squash'})
    if not result['merged']:
        raise RuntimeError('GitHub rejected squash merge')
    return 'Squash merged'


def github(path, body=None):
    cmd = ['gh', 'api', f'repos/{REPO}/{path}']
    if body is not None:
        cmd.extend(['--method', 'PUT', '--input', '-'])
    try:
        return json.loads(subprocess.check_output(cmd, input=json.dumps(body) if body else None, text=True))
    except (subprocess.CalledProcessError, json.JSONDecodeError) as error:
        raise SystemExit('GitHub API request failed; inspect the PR manually') from error


if __name__ == '__main__':
    if os.environ['GITHUB_REPOSITORY'] != REPO or os.environ['GITHUB_EVENT_NAME'] != 'pull_request':
        raise SystemExit('Unexpected repository or event')
    current = github(f"actions/runs/{os.environ['GITHUB_RUN_ID']}")
    if str(current['run_attempt']) != os.environ['GITHUB_RUN_ATTEMPT']:
        raise SystemExit('The verification attempt has changed')
    print(decide(current, github))
