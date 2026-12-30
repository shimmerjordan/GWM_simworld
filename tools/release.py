#!/usr/bin/env python3
"""发布新版。签名密钥只在自己的电脑上，不进仓库，也不交给 GitHub。

  python tools/release.py            在有 keys/ 的电脑上跑。先把版本号、CHANGELOG.md 改好推到 main，等 Actions 变绿
  python tools/release.py --check    只检查能不能发，不打包也不推送
  python tools/release.py publish    只在 GitHub Actions 里跑，见 .github/workflows/release.yml

第一条会用正式签名打两个包，放进 main 上面的一个临时提交，推到 release/v<版本> 分支。
接着 Actions 核对：签名、版本、代码和自检过的那一份是不是一样。都对才发布，最后删掉临时分支。main 上不会出现安装包。
"""
import hashlib
import json
import os
import re
import subprocess
import sys
import tempfile
import urllib.request
from pathlib import Path

import build

ROOT = build.ROOT
# 正式签名的证书指纹。换了签名，已经装着的就不能覆盖升级
CERT = 'ded214075732bdc319b48b23e85f0c880f6a762ae4fff81942371b23562e21e9'
APPS = {'car': ('com.cockpitlab.car', '车机装这个'), 'phone': ('com.cockpitlab.phone', '手机装这个')}


def die(why):
    if os.environ.get('GITHUB_ACTIONS'):
        print('::error::没有发布：' + why.replace('\n', '%0A'))
    raise SystemExit('没有发布：' + why)


def run(*cmd, env=None, check=True):
    p = subprocess.run([str(c) for c in cmd], cwd=ROOT, capture_output=True, text=True, encoding='utf-8', errors='replace', env=env)
    if check and p.returncode:
        die(f'{" ".join(map(str, cmd))[:200]} 出错：{(p.stderr or p.stdout).strip()[:1500]}')
    return p.stdout.strip()


def git(*a, **kw):
    return run('git', *a, **kw)


def manifest(module, text=None):
    text = text or (ROOT / module / 'AndroidManifest.xml').read_text(encoding='utf-8')
    return re.search(r'versionName="([^"]+)"', text)[1], int(re.search(r'versionCode="(\d+)"', text)[1])


def version():
    v, c = manifest('car')
    if (v, c) != manifest('phone'):
        die('车机端和手机端的版本号不一样')
    if not re.fullmatch(r'\d+\.\d+\.\d+', v):
        die(f'版本号要写成 1.2.3 这样：{v}')
    return v, c


def notes(v):
    m = re.search(rf'(?ms)^## {re.escape(v)}[^\n]*\n(.*?)(?=^## |\Z)', (ROOT / 'CHANGELOG.md').read_text(encoding='utf-8'))
    if not m or not m[1].strip():
        die(f'CHANGELOG.md 里还没写 {v}')
    return m[1].strip()


def name(app, v):
    return f'cockpit-{app}-{v}.apk'


def side(v, text, files):
    """和安装包放在一起的 update.json。GitHub 接口不让查的时候，应用看它，格式见 core 里的 Release.side。files：{car: 安装包, phone: 安装包}"""
    return json.dumps({'version': v, 'notes': text, **{a: {'name': name(a, v), 'size': f.stat().st_size, 'sha256': hashlib.sha256(f.read_bytes()).hexdigest()}
                                                       for a, f in files.items()}}, ensure_ascii=False, indent=1)


def check_apk(f, app, v, code):
    """签名、包名、版本都要对，而且不能是可调试版"""
    java, bt = build.java('java'), build.BT
    certs = set(re.findall(r'certificate SHA-256 digest: ([0-9a-f]+)', run(java, '-jar', bt / 'lib/apksigner.jar', 'verify', '--print-certs', f)))
    if certs != {CERT}:
        die(f'{f.name} 不是用正式签名签的')
    info = run(bt / f'aapt2{build.EXE}', 'dump', 'badging', f)
    if not info.startswith(f"package: name='{APPS[app][0]}' versionCode='{code}' versionName='{v}' "):
        die(f'{f.name} 的包名或版本不对：{info[:160]}')
    if 'application-debuggable' in info:
        die(f'{f.name} 是可调试版')


# ---------------------------------------------------------------- 自己的电脑上


def ready(v):
    """返回要发布的提交"""
    notes(v)
    if git('status', '--porcelain'):
        die('还有没提交的改动')
    git('fetch', '-q', 'origin', 'main')
    head = git('rev-parse', 'HEAD')
    if head != git('rev-parse', 'FETCH_HEAD'):
        die('这里的提交和 GitHub 上的 main 不一样，先推上去')
    if git('ls-remote', 'origin', f'refs/tags/v{v}'):
        die(f'{v} 已经发布过了，先改版本号')
    if git('ls-remote', 'origin', f'refs/heads/release/v{v}'):
        die(f'上次推的 release/v{v} 还在，等它发布完。要是卡住了，先删掉：git push origin --delete release/v{v}')
    repo = re.sub(r'\.git$', '', re.sub(r'^.*github\.com[:/]', '', git('remote', 'get-url', 'origin')))
    q = urllib.request.Request(f'https://api.github.com/repos/{repo}/actions/runs?head_sha={head}', headers={'User-Agent': 'release-script', 'Accept': 'application/vnd.github+json'})
    try:
        with urllib.request.urlopen(q, timeout=30) as r:
            runs = [x for x in json.load(r)['workflow_runs'] if x['path'].startswith('.github/workflows/build.yml')]
    except OSError as e:
        # 不登录每小时只能查 60 次。查不到也能推，那边发布前会再核对一次
        print(f'查不到这次提交的 Actions 结果（{e}）。没全绿的话，GitHub 那边不会发布')
        return head, repo
    if not runs or runs[0]['conclusion'] != 'success':
        die(f'这次提交的 Actions 还没有全绿（{runs[0]["conclusion"] or runs[0]["status"] if runs else "没有跑过"}）')
    return head, repo


def push():
    v, code = version()
    if not (build.KEYS / 'cockpitlab.jks').is_file():
        die('这台电脑上没有签名密钥 keys/cockpitlab.jks')
    head, repo = ready(v)
    if '--check' in sys.argv:
        return print(f'可以发布 {v}')
    p = subprocess.run([sys.executable, str(ROOT / 'tools/build.py'), 'car', 'phone'], cwd=ROOT)
    if p.returncode:
        die('打包失败')
    for a in APPS:
        check_apk(ROOT / 'dist' / name(a, v), a, v, code)
    # 不动工作区和 main：借一个临时的暂存区，做出“main 加两个安装包”这样一个提交
    with tempfile.TemporaryDirectory() as t:
        env = dict(os.environ, GIT_INDEX_FILE=str(Path(t) / 'index'))
        git('read-tree', head, env=env)
        for a in APPS:
            blob = git('hash-object', '-w', '--no-filters', ROOT / 'dist' / name(a, v))
            git('update-index', '--add', '--cacheinfo', f'100644,{blob},release/{name(a, v)}', env=env)
        c = git('commit-tree', git('write-tree', env=env), '-p', head, '-m', os.environ.get('MSG') or f'{v} 的安装包，发布完就删')
    git('push', '-q', 'origin', f'{c}:refs/heads/release/v{v}')
    for a in APPS:
        print(hashlib.sha256((ROOT / 'dist' / name(a, v)).read_bytes()).hexdigest(), name(a, v))
    print(f'推上去了，GitHub 正在核对和发布：https://github.com/{repo}/actions/workflows/release.yml')


# ---------------------------------------------------------------- GitHub Actions 里


def publish():
    repo, ref = os.environ['GITHUB_REPOSITORY'], os.environ['GITHUB_REF_NAME']
    v, code = version()
    if ref != f'release/v{v}':
        die(f'分支名和版本号对不上：{ref}')
    try:
        want = sorted(f'release/{name(a, v)}' for a in APPS)
        if sorted(git('diff', '--name-only', 'HEAD~1', 'HEAD').split('\n')) != want:
            die('除了两个安装包还动了别的文件')
        base = git('rev-parse', 'HEAD~1')
        if run('gh', 'api', f'repos/{repo}/compare/{base}...main', '--jq', '.status') not in ('identical', 'ahead'):
            die('打包用的那次提交不在 main 上')
        if run('gh', 'api', f'repos/{repo}/git/ref/tags/v{v}', check=False).startswith('{"ref"'):
            die(f'{v} 已经发布过了，先改版本号')
        last = run('gh', 'api', f'repos/{repo}/releases/latest', '--jq', '.tag_name', check=False)
        if re.fullmatch(r'v[\d.]+', last):
            old, was = manifest('car', run('gh', 'api', '-H', 'Accept: application/vnd.github.raw+json', f'repos/{repo}/contents/car/AndroidManifest.xml?ref={last}'))
            if code <= was:
                die(f'versionCode 是 {code}，要比上一版 {old} 的 {was} 大，不然装不上')
        r = json.loads(run('gh', 'api', f'repos/{repo}/actions/workflows/build.yml/runs?head_sha={base}'))['workflow_runs']
        if not r or r[0]['conclusion'] != 'success':
            die('那次提交的自检没有全过')
        # 自检用的是 Actions 自己打的包，签名不同，里面的内容应该一模一样
        run('gh', 'run', 'download', r[0]['id'], '--repo', repo, '-n', '安装包', '-D', 'tested')
        for a in APPS:
            f = ROOT / 'release' / name(a, v)
            check_apk(f, a, v, code)
            mine, tested = build.inside(f), build.inside(ROOT / 'tested' / name(a, v))
            diff = sorted(k for k in mine.keys() | tested.keys() if mine.get(k) != tested.get(k))
            if diff:
                die(f'{f.name} 和自检过的那一份不一样：{"、".join(diff[:8])}')
            print(f'{f.name}：签名和版本对，内容和自检过的一样')
        # 应用按名字找安装包，更新说明取“怎么用”前面的部分
        (ROOT / 'release/update.json').write_text(side(v, notes(v), {a: ROOT / 'release' / name(a, v) for a in APPS}), encoding='utf-8')
        text = notes(v) + f'\n\n**怎么用：** 车机装 `{name("car", v)}`，手机装 `{name("phone", v)}`。第一次投屏先看[上车测试](https://github.com/{repo}/blob/v{v}/docs/上车测试.md)，录数据看[采集](https://github.com/{repo}/blob/v{v}/docs/采集.md)。'
        run('gh', 'release', 'create', f'v{v}', *want, 'release/update.json', '--repo', repo, '--target', base, '--latest', '--title', f'座舱工坊 {v}', '--notes', text)
        # 发布页上不显示文件名，显示这句话，一看就知道该下哪个
        labels = {'update.json': '应用自己查新版用的，不用下载', **{name(a, v): f'{APPS[a][1]}：{name(a, v)}' for a in APPS}}
        for x in json.loads(run('gh', 'api', f'repos/{repo}/releases/tags/v{v}'))['assets']:
            run('gh', 'api', '-X', 'PATCH', f'repos/{repo}/releases/assets/{x["id"]}', '-f', f'label={labels[x["name"]]}', check=False)
        print(f'::notice::{v} 发布好了：https://github.com/{repo}/releases/tag/v{v}')
    finally:
        # 成没成都删掉临时分支，没成的改好再推
        git('push', '-q', 'origin', '--delete', ref, check=False)


if __name__ == '__main__':
    if hasattr(sys.stdout, 'reconfigure'):
        sys.stdout.reconfigure(encoding='utf-8')
    publish() if sys.argv[1:] == ['publish'] else push() if sys.argv[1:] in ([], ['--check']) else sys.exit(__doc__)
