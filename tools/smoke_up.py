#!/usr/bin/env python3
"""更新自检：在模拟器里装一个很旧的版本，让它自己换成现在的，再给它几个坏的，看会不会退回来。
新版从电脑上假的国内镜像和假的 GitHub 下载，不碰真的发布页。先构建一次 python tools/build.py ladder。

  python tools/smoke_up.py car      车机模拟器，先 python tools/emu.py start
  python tools/smoke_up.py phone    手机模拟器，要能 root。两个应用都装，手机先更新自己，再把新版送去车机

模拟器里原来装着的应用会先被卸掉。截图和日志放在 out/smoke/ 里。
"""
import hashlib
import html
import http.server
import json
import re
import sys
import threading
import time
import traceback
from pathlib import Path

import build
import release
import smoke
import smoke_cam
from car import Car
from smoke import CAR, CI, ME, OUT, PHONE, TOKEN, adb, apk, finish, note, nodes, own, paired, press, say, screen, seek, sh, shot, tap

PORT = 47403
NOTES = '- 新：应用自己会更新了\n- 修：**几处**小问题，[说明](https://example.com)'
# 界面上看到的更新说明，已经去掉排版符号
PLAIN = '修：几处小问题，说明'


# ---------------------------------------------------------------- 假的 GitHub 和国内镜像


class Site(http.server.ThreadingHTTPServer):
    """接口、发布页和下载，回的内容和真的一样。从 ADB 的通道连过来：Windows 上模拟器自己的网络，大文件会丢字节"""
    daemon_threads = True

    def __init__(self):
        super().__init__(('127.0.0.1', PORT), Page)
        self.files, self.version, self.shut, self.cut, self.near, self.log = {}, '', False, 0, True, []
        threading.Thread(target=self.serve_forever, daemon=True).start()
        smoke.WIRES.append(('reverse', f'tcp:{PORT}', f'tcp:{PORT}'))
        smoke.wire()

    def offer(self, kind, shut=False, cut=0, near=True):
        """最新一版换成 kind 这一种。shut 是接口说查得太勤，cut 是下载时断几次线，near 是国内镜像上有没有这一版"""
        self.files = {a: apk(f'up-{a}-{kind}-*.apk') for a in ('car', 'phone') if a == 'car' or kind != 'blank'}
        self.version = re.search(r'-([\d.]+)\.apk$', self.files['car'].name)[1]
        self.shut, self.cut, self.near, self.log = shut, cut, near, []
        return self.version


class Page(http.server.BaseHTTPRequestHandler):
    protocol_version = 'HTTP/1.1'

    def log_message(self, *a):
        pass

    def back(self, code, body=b'', kind='application/json', **head):
        body = body if isinstance(body, bytes) else body.encode()
        self.send_response(code)
        for k, v in {'Content-Type': kind, 'Content-Length': len(body), **{k.replace('_', '-'): v for k, v in head.items()}}.items():
            self.send_header(k, str(v))
        self.end_headers()
        self.wfile.write(body)

    def do_GET(self):
        s, p = self.server, self.path
        s.log.append((p, self.headers.get('Range', ''), self.headers.get('User-Agent', '')))
        cdn = p.startswith('/cdn/o/r/-/')
        if cdn and not s.near:
            return self.back(404, '{}')
        at = f'http://{self.headers["Host"]}'
        names = {release.name(a, s.version): f for a, f in s.files.items()}
        if p == '/repos/o/r/releases/latest':
            if s.shut:
                return self.back(403, '{"message":"API rate limit exceeded"}')
            return self.back(200, json.dumps({'tag_name': 'v' + s.version, 'body': NOTES + '\n\n**怎么用：** 看说明', 'assets': [
                {'name': n, 'size': f.stat().st_size, 'digest': 'sha256:' + hashlib.sha256(f.read_bytes()).hexdigest(), 'url': f'{at}/repos/o/r/releases/assets/{n}'}
                for n, f in names.items()]}))
        n = p.rsplit('/', 1)[-1]
        if p == '/o/r/releases/latest/download/update.json':
            return self.back(302, Location=f'{at}/o/r/releases/download/v{s.version}/update.json')
        if p in (f'/o/r/releases/download/v{s.version}/update.json', '/cdn/o/r/-/releases/latest/download/update.json'):
            return self.back(200, release.side(s.version, NOTES, s.files))
        if n in names and p in (f'/repos/o/r/releases/assets/{n}', f'/o/r/releases/download/v{s.version}/{n}'):
            return self.back(302, Location=f'{at}/objects/{n}')
        if n in names and p == f'/cdn/o/r/-/releases/download/v{s.version}/{n}':
            return self.back(302, Location=f'{at}/cdn/o/r/-/store/{n}')
        if n in names and p in (f'/objects/{n}', f'/cdn/o/r/-/store/{n}'):
            return self.send(names[n].read_bytes())
        self.back(404, '{}')

    def send(self, all):
        m = re.fullmatch(r'bytes=(\d+)-', self.headers.get('Range', ''))
        a = int(m[1]) if m else 0
        body = all[a:]
        self.send_response(206 if m else 200)
        self.send_header('Content-Length', str(len(body)))
        self.send_header('Content-Type', 'application/octet-stream')
        if m:
            self.send_header('Content-Range', f'bytes {a}-{len(all) - 1}/{len(all)}')
        self.end_headers()
        if self.server.cut:
            self.server.cut -= 1
            self.wfile.write(body[:len(body) // 3])
            self.close_connection = True
            return
        # 慢一点，看得到进度
        step = max(len(body) // 12, 1)
        for i in range(0, len(body), step):
            self.wfile.write(body[i:i + step])
            time.sleep(.12)


# ---------------------------------------------------------------- 看应用


def until(get, ok, limit=60, gap=.5):
    """一直取，取到合意的为止。应用正在重启时取不到，接着等。返回最后取到的"""
    end, v = time.time() + limit, None
    while time.time() < end:
        try:
            v = get()
            if ok(v):
                return v
        except Exception as e:  # 重启时什么错都可能有
            v = v or {'error': repr(e)}
        time.sleep(gap)
    return v or {}


def state(c):
    s = c.get('/api/state')
    return {**{'up': {}}, **s}


def installed(pkg):
    m = re.search(r'versionName=(\S+)', sh(f'dumpsys package {pkg}'))
    return m[1] if m else ''


def front():
    """正显示着的界面"""
    m = re.search(r'(?:mResumedActivity|topResumedActivity|ResumedActivity)[:=] ?\S*\{\S+ \S+ (\S+)', sh('dumpsys activity activities'))
    return m[1] if m else ''


def crashes(want, pkg):
    """只有特意做坏的那一次闪退。看完清掉，后面再有就是真的"""
    l = sh('logcat -d -b crash')
    # 车机镜像自带的桌面有时也闪退，只数我们的
    n = l.count(f'Process: {pkg}')
    say(want in l and n == 1, '闪退的只有做坏的那一版', f'{n} 次：{l[-3000:]}')
    # 清日志偶尔不成，要看着它空了
    for _ in range(6):
        sh('logcat -b crash -c')
        if 'com.cockpitlab' not in sh('logcat -d -b crash'):
            return
        time.sleep(.5)


def clean():
    l = sh('logcat -d -b crash')
    (OUT / '更新-logcat.txt').write_text(sh('logcat -d', timeout=90), encoding='utf-8')
    say('com.cockpitlab' not in l, '没有别的闪退', l[-1500:])
    a = smoke.stuck((OUT / '更新-logcat.txt').read_text(encoding='utf-8'))
    say(not a, '没有卡死', '\n'.join(a[:3]))


def install(f):
    smoke.install(f, f'装上 {f.name}', '-g')


def button(c, words, limit=30):
    """中控页上自己弹出来的窗里，那个按钮在哪：[左右, 上下]，按整个画面的比例，和手机遥控用的一样。没有就是空的"""
    w = smoke_cam.Page('center.html')
    find = '''(()=>{const b=[...document.querySelectorAll('.mask button')].find(e=>e.textContent.trim()==='%s');if(!b)return null;
        const r=b.getBoundingClientRect();return [r.left+r.width/2,r.top+r.height/2,screen.width,screen.height]})()''' % words
    if not until(lambda: w.run(find), bool, limit, .3):
        return None
    # 网页上面还有状态栏，先量一下差多少。量完也过了头 0.6 秒，自己弹出来的窗那时点了不算
    at = smoke.aim(w.run, lambda: c.do('tap', x=.5, y=.5))
    time.sleep(.6)
    x, y, wide, high = w.run(find)
    return [.5 + (x - at[0]) / wide, .5 + (y - at[1]) / high]


# ---------------------------------------------------------------- 车机


def car():
    site, me = Site(), sh('am get-current-user') or '0'
    runas = lambda cmd: sh(f"run-as {CAR} --user {me} sh -c '{cmd}'")
    home = f'-n {CAR}/.MainActivity'
    old, new = apk('up-car-old-*.apk'), site.offer('new', cut=2)
    note(f'安卓 {sh("getprop ro.build.version.release")}，当前用户 {me}，要换到 {new}')
    sh(f'pm uninstall {CAR}')
    install(old)
    runas(f'mkdir -p files/cockpit && echo {smoke.b64(paired("0.0.1"))} | base64 -d > files/cockpit/settings.json')
    sh('logcat -G 8M; logcat -c; logcat -b crash -c')
    sh('am start -W ' + home)
    smoke.link()
    c = Car(smoke.AT, TOKEN)
    look = lambda ok, limit=60: until(lambda: state(c), ok, limit)
    slots = lambda: json.loads(runas('cat no_backup/run/slots.json') or '{}')

    s = look(lambda s: s['up'].get('ask'), 40)
    say(s['version'] == '0.0.1' and s['up'].get('ver') == new and PLAIN in s['up'].get('notes', ''), '打开应用，自己查到了新版', str(s.get('up')))
    # 先投着仪表，看换的时候收不收、换完回不回
    c.do('demo', on=True)
    at = next(o['pick'] for o in s['outs'] if o['id'] == 'cluster')
    c.do('project', out='cluster', display=at, parked=True)
    c.do('confirm', out='cluster')
    on = lambda s: next(o['state'] for o in s['outs'] if o['id'] == 'cluster') == 'on'
    say(on(look(on)), '投着仪表')
    b = button(c, '更新')
    shot('更新-有新版')
    if say(b, '自己弹出来问要不要更新'):
        c.do('tap', x=b[0], y=b[1])
    t = time.time()
    s = until(lambda: state(c), lambda s: s['up'].get('step') == 'get' and s['up'].get('done', 0) > 0, 15, .2)
    if not say(s['up'].get('step') == 'get', '点了更新，开始下载', str(s['up'])):
        c.do('update', do='get')
    shot('更新-下载')
    s = look(lambda s: s['version'] == new, 90)
    say(s.get('version') == new, f'自己换成了 {new}，重新打开了', str(s.get('up')))
    note(f'从点更新到新版能用，{time.time() - t:.0f} 秒')
    got = [r for p, r, ua in site.log if '/store/' in p]
    say(len(got) == 3 and all(got[1:]) and not any(p.startswith('/objects/') for p, r, ua in site.log), '从国内镜像下载，断了两次，都从断的地方接着下', str(site.log))
    say(all(re.fullmatch(r'app-update', ua) for p, r, ua in site.log), '查和下载时不带任何个人信息', str({ua for p, r, ua in site.log}))
    s = look(on, 40)
    say(on(s), '换完以后，仪表自己投回去了', str(s.get('outs')))
    say(installed(CAR) == '0.0.1' and front().endswith('.MainActivity'), '系统里装着的没动，界面开着', f'{installed(CAR)} {front()}')
    time.sleep(2)
    shot('更新-换好了')
    # 界面出来二十秒没事，才算换成功
    m = until(slots, lambda m: m['now'].get('fresh') is False, 40)
    say(m.get('now', {}).get('fresh') is False and 'back' not in m, '新版站稳了', str(m))
    c.do('stop', out='cluster')

    sh(f'am force-stop {CAR}')
    note('再打开一次：' + sh('am start -W ' + home).replace('\n', '，')[-90:])
    s = look(lambda s: s['version'] == new, 40)
    say(s.get('version') == new and not s['up'].get('did'), '关掉再打开，还是新版', str(s.get('up')))

    # 一启动就闪退的。镜像上还没有，接口又不让查，走网页上那一份
    v = site.offer('crash', shut=True, near=False)
    c.do('update', do='look')
    look(lambda s: s['up'].get('ask'), 20)
    say('/o/r/releases/latest/download/update.json' in [p for p, r, ua in site.log], '接口不让查时，改看网页上那一份')
    c.do('update', do='get')
    s = look(lambda s: s['up'].get('back'), 90)
    say(any(p.startswith('/objects/') for p, r, ua in site.log), '镜像上没有的，从 GitHub 下载', str(site.log))
    say(s.get('version') == new and s['up'].get('back') == v and '自检：一启动就闪退' in s['up'].get('fault', ''), '闪退的新版，自己退了回来', str(s.get('up')))
    until(front, lambda f: f.endswith('.MainActivity'), 15)
    say(front().endswith('.MainActivity'), '退回来以后，界面又打开了', front())
    time.sleep(8)
    shot('更新-退回来了')
    c.do('update', do='ok')
    c.do('update', do='look')
    time.sleep(3)
    s = state(c)
    say(not s['up'].get('back'), '说过一次就不再说', str(s['up']))
    crashes('自检：一启动就闪退', CAR)

    # 界面出不来的
    v = site.offer('blank')
    c.do('update', do='look')
    look(lambda s: s['up'].get('ask'), 20)
    c.do('update', do='get')
    s = look(lambda s: s['version'] == v, 60)
    say(s.get('version') == v, f'换上了界面出不来的 {v}', str(s.get('up')))
    s = look(lambda s: s['up'].get('back'), 120)
    say(s.get('version') == new and s['up'].get('back') == v and '界面一直没有出来' in s['up'].get('fault', ''), '界面出不来的新版，也自己退了回来', str(s.get('up')))
    c.do('update', do='ok')

    # 清单变了，只能走系统的安装界面。那时仪表刚投上，系统把应用收掉不能算出事
    v = site.offer('moved')
    c.do('project', out='cluster', display=at, parked=True)
    look(on, 10)
    sh(f'appops set --user {me} {CAR} REQUEST_INSTALL_PACKAGES allow')
    c.do('update', do='look')
    look(lambda s: s['up'].get('ask'), 20)
    c.do('update', do='get')
    s = look(lambda s: s['up'].get('step') in ('told', 'bad'), 60)
    time.sleep(3)
    shot('更新-系统安装界面')
    say(s['up'].get('step') == 'told' and 'packageinstaller' in front(), '清单变了的新版，打开了系统的安装界面', f'{s.get("up")} {front()}')
    if press('(?i)install|update|安装|更新|继续', 15, must=False):
        until(lambda: installed(CAR), lambda x: x == v, 60)
        say(installed(CAR) == v, '在安装界面上点了，就装上了', installed(CAR))
        s = look(lambda s: s['version'] == v and on(s), 40)
        say(s.get('version') == v, '不用点“打开”，新版自己起来了', str(s.get('version')))
        say(on(s), '仪表刚投上就换版本，换完自己投回去了', str(s.get('outs')))
        sh('am start -W ' + home)
        time.sleep(2)
        say(not runas('ls no_backup/run').strip().endswith('.apk'), '以前自己换上的安装包删掉了', runas('ls no_backup/run'))
    clean()
    return finish('车机更新自检')


# ---------------------------------------------------------------- 手机


def ask(f):
    """打开手机设置页里的“更新”，点“检查更新”。车机那一行也有个“更新”，所以要最后一个"""
    f.home()
    f.press('设置')
    # 设置页刚出来时会再画一次，正好那时候点的会落空
    for i in range(3):
        f.press('更新', last=True)
        if f.wait("document.querySelector('.mask')", 6):
            break
    f.press('检查更新|重新检查', 10, must=False)


def phone():
    smoke.host()
    adb('root', check=False)
    time.sleep(2)
    adb('wait-for-device')
    note(f'安卓 {sh("getprop ro.build.version.release")}（API {sh("getprop ro.build.version.sdk")}）')
    smoke.steady()
    site = Site()
    new = site.offer('new', cut=1)
    for a, p in (('car', CAR), ('phone', PHONE)):
        sh(f'pm uninstall {p}')
        install(apk(f'up-{a}-old-*.apk'))
    own(CAR, 'files/cockpit/settings.json', paired('0.0.1'))
    own(PHONE, 'shared_prefs/cars.xml', "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map><string name=\"dev\">" + ME + '</string><string name="list">'
        + html.escape(json.dumps([{'id': ME, 'name': '自检', 'host': '127.0.0.1', 'port': 47401, 'token': TOKEN}], ensure_ascii=False)) + '</string></map>')
    sh('logcat -G 8M; logcat -c; logcat -b crash -c')
    sh(f'am start -W -n {CAR}/.MainActivity')
    smoke.link()
    c = Car(smoke.AT, TOKEN)
    look = lambda ok, limit=60: until(lambda: state(c), ok, limit)
    home = f'am start -W -n {PHONE}/.MainActivity'
    slots = lambda: json.loads(sh(f'cat /data/data/{PHONE}/no_backup/run/slots.json') or '{}')
    v_ = re.escape(new)
    sh(home)

    # 手机自己。先是使用声明和使用引导，都看过了才问要不要更新。使用声明每个版本说一次
    f = smoke.Face()
    f.welcome()
    say(bool(f.seek(f'有新版 {v_}', 40)), '手机打开后，自己查到了新版', f.said)
    shot('手机更新-有新版')
    say(PLAIN in f.said(), '写着新版改了什么', f.said)
    f.press('更新', last=True)
    until(slots, lambda m: m.get('now', {}).get('name') == new, 60)
    f.press('知道了', 60)
    say(slots().get('now', {}).get('name') == new and installed(PHONE) == '0.0.1', '手机跑的是新版，系统里装着的没动', f'{slots()} {installed(PHONE)}')

    # 送去车机
    f.press('设置')
    say(bool(f.seek('车机应用 0.0.1', 30)) and bool(f.seek(f'有新版 {v_}', 30)), '手机换好了自己，设置页说车机也有新版', f.said)
    shot('手机更新-车机有新版')
    f.press('更新')
    say(bool(f.seek('更新车机应用', 10)), '点了更新，说清楚是更新车机', f.said)
    f.press('更新', last=True)
    time.sleep(1.5)
    shot('手机更新-传到车机')
    s = look(lambda s: s['version'] == new, 120)
    say(s.get('version') == new, '新版送到车机，车机自己换上了', str(s.get('up')))
    until(lambda: c.get('/api/files', root='inbox')['items'], lambda l: not l, 20)
    l = c.get('/api/files', root='inbox')['items']
    say(not l, '车机收件夹里没有留下安装包', str(l))
    m = until(slots, lambda m: m['now'].get('fresh') is False, 40)
    say(m.get('now', {}).get('fresh') is False, '手机的新版站稳了', str(m))
    say(bool(f.seek(f'{v_} 已是最新', 30)), '弹窗也说车机已经是新版', f.said)

    # 一启动就闪退的，从 GitHub 下载
    v = site.offer('crash', shut=True, near=False)
    ask(f)
    if say(bool(f.seek(f'有新版 {re.escape(v)}', 30)), '设置页里能检查更新', lambda: f'{f.said()} 来问过：{site.log[-8:]}'):
        shot('手机更新-版本')
        f.press('更新', 20, last=True)
        say(bool(f.seek(f'{re.escape(v)} 更新失败', 90)), '闪退的新版，自己退了回来，还说了一声', f.said)
        shot('手机更新-退回来了')
        f.press('知道了')
        crashes('自检：一启动就闪退', PHONE)

    # 清单变了，只能走系统的安装界面
    v = site.offer('moved')
    ask(f)
    if say(bool(f.seek(f'有新版 {re.escape(v)}', 30)), '又有一个新版', f.said):
        f.press('更新', 20, last=True)
        time.sleep(6)
        shot('手机更新-允许安装')
        say('ExternalSources' in front() or 'settings' in front().lower(), '头一次先打开“允许安装应用”那一页', front())
        sh(f'appops set {PHONE} REQUEST_INSTALL_PACKAGES allow')
        sh(home)
        # 新系统改了这个权限会把应用关掉，回来时重新问要不要更新
        f.press('再试一次|更新', 30, last=True)
        press('(?i)install|update|安装|更新|继续', 30)
        until(lambda: installed(PHONE), lambda x: x == v, 60)
        say(installed(PHONE) == v, '在系统的安装界面上点了，就装上了', installed(PHONE))
        sh(home)
        f.press('知道了', 40)
        say(bool(f.seek('HUD', 30)), '装上的打得开', f.said)
        time.sleep(2)
        say(not sh(f'ls /data/data/{PHONE}/no_backup/run/*.apk 2>/dev/null'), '以前自己换上的安装包删掉了', sh(f'ls /data/data/{PHONE}/no_backup/run'))
    clean()
    return finish(f'手机更新自检（API {sh("getprop ro.build.version.sdk")}）')


if __name__ == '__main__':
    if hasattr(sys.stdout, 'reconfigure'):
        sys.stdout.reconfigure(encoding='utf-8')
    what = {'car': car, 'phone': phone}.get(' '.join(sys.argv[1:]))
    if not what:
        raise SystemExit(__doc__)
    OUT.mkdir(parents=True, exist_ok=True)
    try:
        code = what()
    except Exception:
        say(False, '自检脚本没有出错', traceback.format_exc()[-2500:])
        code = finish('更新自检中断')
    sys.exit(code)
