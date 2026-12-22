"""Disposable loopback services for local Maven verification and browser acceptance."""

import argparse
import json
import locale
import os
import secrets
import shutil
import signal
import socket
import subprocess as sp
import sys
import tempfile
import time
import urllib.request
from pathlib import Path

if __package__:
    from .reports import BACKEND_SUITES, E2E_SUITES, UNIT_SUITES, verify_reports
else:
    from reports import BACKEND_SUITES, E2E_SUITES, UNIT_SUITES, verify_reports

ROOT = Path(__file__).resolve().parents[1]
WEB = ROOT / 'frontend'
HOST = '127.0.0.1'
FRONTEND = {
    'ci': ['npm', 'ci'],
    'verify': ['npm', 'run', 'verify'],
    'test:checks': ['npm', 'run', 'test:checks'],
    'build': ['npm', 'run', 'build'],
    'chromium': ['./node_modules/.bin/playwright', 'install', 'chromium'],
}
# Don't inherit Spring configuration, developer credentials or a client config file.
ENV = {k: os.environ[k] for k in ('PATH', 'HOME', 'JAVA_HOME', 'TMPDIR', 'PLAYWRIGHT_BROWSERS_PATH') if k in os.environ}


def child_locale():
    # Redis validates all categories at startup. C.UTF-8 is not installed on every macOS host.
    previous = locale.setlocale(locale.LC_ALL)
    requested = os.environ.get('LANG')
    try:
        for candidate in (requested, 'C.UTF-8', 'en_US.UTF-8', 'C'):
            if not candidate:
                continue
            try:
                locale.setlocale(locale.LC_ALL, candidate)
            except locale.Error:
                continue
            if candidate != requested:
                print(f'Using {candidate} for isolated child processes (LANG unavailable)', flush=True)
            return candidate
        raise RuntimeError('No usable child locale')
    finally:
        locale.setlocale(locale.LC_ALL, previous)


def ports():
    with socket.socket() as db, socket.socket() as cache, socket.socket() as api, socket.socket() as web:
        sockets = [db, cache, api, web]
        for sock in sockets:
            sock.bind((HOST, 0))
        return [str(sock.getsockname()[1]) for sock in sockets]


def signal_group(process, sig):
    # Every tracked Popen starts a new session. Reap its leader, but check the
    # group independently: workers may still exist after wait() has returned.
    for attempt in range(6):
        process.poll()
        try:
            leader_group = os.getpgid(process.pid)
        except ProcessLookupError:
            pass
        else:
            if process.returncode is not None or leader_group != process.pid:
                raise PermissionError('Process identity changed; refusing to signal group')
        try:
            os.killpg(process.pid, sig)
            return True
        except ProcessLookupError:
            return False
        except PermissionError:
            # macOS can return EPERM while the last process is exiting. Never
            # count it as ESRCH: recheck identity and fail if denial persists.
            if attempt == 5:
                raise
            time.sleep(.05)


def stop(process):
    for sig, seconds in ((signal.SIGTERM, 12), (signal.SIGKILL, 5)):
        if not signal_group(process, sig):
            return
        deadline = time.monotonic() + seconds
        while time.monotonic() < deadline:
            if not signal_group(process, 0):
                return
            time.sleep(.05)
    if signal_group(process, 0):
        raise sp.TimeoutExpired('process group', 17)


class Stack:
    def __init__(self, args):
        self.local = args.local
        self.backend = args.stage == 'backend'
        self.database, self.user = ('admin_platform_test', 'admin_test') if self.backend else ('admin_platform', 'admin_app')
        port_info = ''
        if args.stage in ('e2e', 'manual') or (self.backend and self.local):
            self.db, self.cache, self.api, self.web = ports()
            port_info = f'; ports {self.db} {self.cache} {self.api} {self.web}'
        self.name = 'e2e-' + secrets.token_hex(8)
        self.password = secrets.token_hex(20)
        self.admin = secrets.token_hex(16)
        self.children = []
        self.containers = []
        self.work = Path(tempfile.mkdtemp(prefix=self.name + '-'))
        print(f'{self.name}: private directory {self.work}{port_info}', flush=True)

    def launch(self, label, command, cwd=None, env=None, quiet=True):
        with (self.work / f'{label}.log').open('ab') as log:
            process = sp.Popen(command, start_new_session=True, cwd=cwd or self.work, env=env or ENV,
                               stdout=log if quiet else None, stderr=sp.STDOUT if quiet else None)
        self.children.append((label, process))
        return process

    def check(self):
        for label, process in self.children:
            if process.poll() is not None:
                raise RuntimeError(f'{label} exited {process.returncode}')

    def wait(self, label, ready, seconds=90):
        end = time.monotonic() + seconds
        while time.monotonic() < end:
            self.check()
            if ready():
                return
            time.sleep(.3)
        raise RuntimeError(f'{label} not ready in {seconds}s')

    def container(self, kind, port, target, image, options, args):
        name = self.name + '-' + kind
        self.containers.append(name)
        sp.run(['docker', 'run', '-d', '--name', name, '--label', f'admin.run={self.name}',
                '-p', f'{HOST}:{port}:{target}', *options, image, *args], check=True, timeout=300,
               env={**os.environ, 'MYSQL_ROOT_PASSWORD': self.password, 'MYSQL_PASSWORD': self.password,
                    'REDIS_PASSWORD': self.password}, stdout=sp.DEVNULL)
        return name

    def start(self):
        if self.local:
            mysqld = shutil.which('mysqld') or '/usr/local/mysql/bin/mysqld'
            if not Path(mysqld).is_file() or not shutil.which('redis-server') or not shutil.which('mysql'):
                raise RuntimeError('Need mysqld (MySQL 8), mysql and redis-server on PATH')
            data = self.work / 'mysql'
            server = [mysqld, '--no-defaults', f'--datadir={data}', '--skip-log-bin', '--mysqlx=OFF',
                      '--innodb-buffer-pool-size=32M', '--performance-schema=OFF', '--secure-file-priv=NULL']
            with (self.work / 'init.log').open('wb') as log:
                sp.run([*server, '--initialize-insecure'], cwd=self.work, env=ENV, check=True,
                       stdout=log, stderr=sp.STDOUT, timeout=90)
            init = self.work / 'init.sql'
            test_databases = ''.join(
                f"CREATE DATABASE {name} CHARACTER SET utf8mb4;\n"
                f"GRANT ALL ON {name}.* TO 'admin_test'@'127.0.0.1';\n"
                for name in ('admin_platform_upgrade', 'admin_platform_bootstrap')
            ) if self.backend else ''
            init.write_text(f"ALTER USER 'root'@'localhost' IDENTIFIED BY '{self.password}';\n"
                            f"CREATE DATABASE {self.database} CHARACTER SET utf8mb4;\n"
                            f"CREATE USER '{self.user}'@'127.0.0.1' IDENTIFIED BY '{self.password}';\n"
                            f"GRANT ALL ON {self.database}.* TO '{self.user}'@'127.0.0.1';\n" + test_databases)
            self.launch('mysql', [*server, f'--port={self.db}', '--socket=admin.sock', '--pid-file=admin.pid',
                                  f'--bind-address={HOST}', f'--init-file={init}'])
            redis = self.work / 'redis.conf'
            redis.write_text(f'bind {HOST}\nport {self.cache}\nrequirepass {self.password}\nsave ""\nappendonly no\n')
            self.launch('redis', ['redis-server', str(redis)])
            self.client = ['mysql', '--no-defaults', '--protocol=TCP', '-h', HOST, '-P', self.db]
        else:
            mysql = self.container('db', self.db, 3306, 'mysql:8.4', [
                '--tmpfs', '/var/lib/mysql', '-e', 'MYSQL_ROOT_PASSWORD', '-e', 'MYSQL_PASSWORD',
                '-e', f'MYSQL_DATABASE={self.database}', '-e', f'MYSQL_USER={self.user}'], [])
            self.container('cache', self.cache, 6379, 'redis:8.6-alpine', ['--tmpfs', '/data', '-e', 'REDIS_PASSWORD'],
                           ['sh', '-ec', 'exec redis-server --requirepass "$REDIS_PASSWORD" --save ""'])
            self.client = ['docker', 'exec', '-i', '-e', 'MYSQL_PWD', mysql, 'mysql', '--no-defaults', '--protocol=TCP']
        self.wait('MySQL', lambda: self.sql('SELECT 1;', required=False) == '1')
        self.wait('Redis', self.ping)

    def sql(self, statement, required=True):
        result = sp.run([*self.client, '--default-character-set=utf8mb4', '--connect-timeout=2', '-Ns', '-u', self.user,
                         self.database], input=statement, text=True, capture_output=True, timeout=10,
                        env={**(ENV if self.local else os.environ), 'MYSQL_PWD': self.password})
        if result.returncode and required:
            raise RuntimeError('Isolated SQL fixture failed: ' + result.stderr[-300:])
        return result.stdout.strip()

    def ping(self):
        try:
            with socket.create_connection((HOST, int(self.cache)), timeout=2) as sock:
                sock.sendall(f'AUTH {self.password}\r\nPING\r\n'.encode())
                with sock.makefile('rb') as reply:
                    return reply.readline() == b'+OK\r\n' and reply.readline() == b'+PONG\r\n'
        except OSError:
            return False

    def run(self, label, command, cwd, env):
        child = self.launch(label, command, cwd, env, quiet=False)
        status = child.wait()
        stop(child)
        self.children.pop()
        if status:
            raise RuntimeError(f'{label} failed ({status})')
        self.check()

    def maven(self):
        # User settings can activate export/skip profiles even with an empty MAVEN_ARGS.
        settings = self.work / 'settings.xml'
        settings.write_text('<settings/>')
        command = ['./mvnw', 'clean', 'verify', '-B', '-ntp', '-P!openapi-export', '-s', str(settings)]
        env = {**ENV, 'MAVEN_SKIP_RC': 'true'}
        if 'MAVEN_USER_HOME' in os.environ:
            home = Path(os.environ['MAVEN_USER_HOME']).resolve()
            env['MAVEN_USER_HOME'] = str(home)
            command.append(f'-Dmaven.repo.local={home / "repository"}')
        if self.local:
            self.start()
            command.append('-Dit.services=local')
            env.update(IT_PASSWORD=self.password, IT_MYSQL_PORT=self.db, IT_REDIS_PORT=self.cache)
        else:
            for key in ('DOCKER_HOST', 'DOCKER_TLS_VERIFY', 'DOCKER_CERT_PATH', 'DOCKER_CONFIG'):
                if key in os.environ:
                    env[key] = os.environ[key]
        started = time.time_ns()
        self.run('Maven', command, ROOT / 'backend', env)
        reports = sorted((ROOT / 'backend').glob('*/target/surefire-reports/TEST-*.xml'))
        for report in reports:
            if report.stat().st_mtime_ns < started:
                raise RuntimeError(f'Surefire: stale report {report.name}')
        verify_reports('Surefire', reports, BACKEND_SUITES)

    def unit(self):
        report = self.work / 'vitest.xml'
        self.run('Vitest', ['npm', 'run', 'test:unit'], WEB, {**ENV, 'ADMIN_VITEST_XML': str(report)})
        verify_reports('Vitest', [report], UNIT_SUITES)

    def browser(self, manual):
        jar = ROOT / 'backend/boot/target/admin-platform.jar'
        if not jar.is_file() or not (WEB / 'dist/index.html').is_file():
            raise RuntimeError('Build backend and frontend first')
        url = f'http://{HOST}:{self.web}'
        self.launch('api', ['java', '-jar', jar], env={**ENV, 'SERVER_ADDRESS': HOST, 'SERVER_PORT': self.api,
                    'ADMIN_CORS_ALLOWED_ORIGINS': url,
                    'SPRING_PROFILES_ACTIVE': 'dev', 'ADMIN_BOOTSTRAP_PASSWORD': self.admin, 'ADMIN_DB_PORT': self.db,
                    'ADMIN_DB_PASSWORD': self.password, 'ADMIN_REDIS_PORT': self.cache, 'ADMIN_REDIS_PASSWORD': self.password})
        self.wait('bootstrap', lambda: self.sql("SELECT count(*) FROM sys_user WHERE username='admin';", False) == '1')
        reader = f'{self.name}-reader'
        self.client.append(f'--init-command=SET @run = CONVERT(0x{self.name.encode().hex()} USING utf8mb4)')
        self.sql("""START TRANSACTION;
            INSERT INTO sys_role(id,code,name) VALUES (2,'reader','只读用户'),(3,'operator','受托编辑');
            INSERT INTO sys_role_permission SELECT 3,id FROM sys_permission WHERE code IN ('system:user:query','system:user:list','system:user:edit');
            INSERT INTO sys_role_menu SELECT 3,id FROM sys_menu WHERE route_name='SystemUser';
            INSERT INTO sys_user(username,nickname,password_hash,created_at,updated_at)
                SELECT CONCAT(@run,'-operator'),'受托编辑',password_hash,NOW(),NOW() FROM sys_user WHERE username='admin';
            INSERT INTO sys_user_role SELECT id,3 FROM sys_user WHERE username=CONCAT(@run,'-operator');
            INSERT INTO sys_role_permission SELECT 2,id FROM sys_permission WHERE code IN ('system:user:query','system:user:list');
            INSERT INTO sys_role_menu SELECT 2,id FROM sys_menu WHERE route_name='SystemUser';
            INSERT INTO sys_user(username,nickname,password_hash,created_at,updated_at)
                SELECT CONCAT(@run,'-reader'),'只读测试',password_hash,NOW(),NOW() FROM sys_user WHERE username='admin';
            INSERT INTO sys_user_role SELECT id,2 FROM sys_user WHERE username=CONCAT(@run,'-reader');
            INSERT INTO sys_user(username,nickname,password_hash,created_at,updated_at)
                WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i+1 FROM n WHERE i<21)
                SELECT CONCAT(@run,'-page-',i),CONCAT('分页样例 ',i),password_hash,NOW(),NOW()
                FROM sys_user CROSS JOIN n WHERE username='admin';
            COMMIT;""")
        self.launch('preview', ['node', 'scripts/preview.mjs'], WEB,
                    {**ENV, 'E2E_WEB_PORT': self.web, 'E2E_API_PORT': self.api})
        opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))

        def healthy():
            try:
                with opener.open(url + '/api/v1/health', timeout=2) as response:
                    return response.status == 200 and json.load(response)['code'] == 0
            except (OSError, ValueError):
                return False

        self.wait('same-origin health', healthy, 30)
        self.check()
        (self.work / 'ready').write_text(f'{self.name}\n{url}')
        if manual:
            password = self.work / 'password'
            password.write_text(self.admin)
            print(f'{url}/system/user · admin or {reader} · password file: {password} · Ctrl+C to stop', flush=True)
            while True:
                self.check()
                time.sleep(1)
        self.run('Playwright', ['npm', 'run', 'test:e2e'], WEB, {**ENV, 'E2E_DIR': str(self.work), 'E2E_RUN_ID': self.name,
                 'E2E_PASSWORD': self.admin, 'E2E_READER': reader, 'E2E_BASE_URL': url})
        verify_reports('Playwright', [self.work / 'playwright.xml'], E2E_SUITES)

    def close(self):
        failed = []
        for label, process in reversed(self.children):
            try:
                stop(process)
            except (OSError, sp.TimeoutExpired) as error:
                failed.append(f'{type(error).__name__}: check {label} group {process.pid} for {self.name}; '
                              'verify ownership before stopping it')
        for name in reversed(self.containers):
            try:
                # Match both the run label and exact name, including interrupted starts.
                ids = sp.check_output(['docker', 'ps', '-aq', '--no-trunc', '--filter', f'label=admin.run={self.name}',
                                       '--filter', f'name=^/{name}$'], text=True, timeout=15).split()
                for identity in ids:
                    sp.run(['docker', 'rm', '-fv', identity], check=True, timeout=30, stdout=sp.DEVNULL)
            except (OSError, sp.SubprocessError):
                failed.append(f'check docker ps -a --filter label=admin.run={self.name}, then docker rm -fv {name}')
        if not failed:
            try:
                shutil.rmtree(self.work)
            except OSError as error:
                failed.append(str(error))
        if failed:
            raise RuntimeError(f'Cleanup incomplete: {failed}; then remove only {self.work}')
        print(f'{self.name}: cleaned', flush=True)


def interrupt(signum, frame):
    raise KeyboardInterrupt


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('stage', choices=['backend', 'unit', 'e2e', 'manual', *FRONTEND])
    parser.add_argument('--local', action='store_true')
    args = parser.parse_args()
    ENV['LANG'] = child_locale()
    os.umask(0o077)
    signals = (signal.SIGINT, signal.SIGTERM, signal.SIGHUP)
    for sig in signals:
        signal.signal(sig, interrupt)
    stack = Stack(args)
    try:
        if stack.backend:
            stack.maven()
        elif args.stage == 'unit':
            stack.unit()
        elif args.stage in FRONTEND:
            command = FRONTEND[args.stage]
            # Preserve npm registry/cache and browser download settings used by the shell.
            env = {k: v for k, v in os.environ.items() if not k.startswith('LC_')}
            label = ' '.join([Path(command[0]).name, *command[1:]])
            stack.run(label, command, WEB, {**env, **ENV})
        else:
            stack.start()
            stack.browser(args.stage == 'manual')
    except KeyboardInterrupt:
        sys.exit(130)
    except Exception as error:
        print(str(error).replace(stack.admin, '[redacted]').replace(stack.password, '[redacted]'), file=sys.stderr)
        for path in stack.work.glob('*.log'):
            text = path.read_text(errors='replace').replace(stack.admin, '[redacted]').replace(stack.password, '[redacted]')
            print(path.name, text[-900:], file=sys.stderr)
        sys.exit(1)
    finally:
        for sig in signals:
            signal.signal(sig, signal.SIG_IGN)
        stack.close()


if __name__ == '__main__':
    main()
