#!/usr/bin/env python3
"""摄像头自检：在车机模拟器里看远程画面、转向小窗、悬浮窗是不是真的出来、该收的时候收掉。
摄像头是模拟器自带的两路假画面，挡位和转向灯从电脑上假的 QNX 来，和实车走同一条路。
先构建 python tools/build.py car-test sim，再 python tools/emu.py start。

  python tools/smoke_cam.py

截图和录下来的一小段放在 out/smoke/ 里。
"""
import io
import json
import re
import struct
import subprocess
import sys
import threading
import time
import traceback
import urllib.request

import emu
import smoke
from car import OPEN, Refused
from smoke import AT, CAR, OUT, TOKEN, adb, apk, b64, finish, link, note, paired, press, say, sh, shot

DASH, SIDE = '座舱工坊 转向', '座舱工坊 小窗'


def windows():
    """屏上现在有本应用的哪些小窗：[(标题, 左, 上, 右, 下)]"""
    out = []
    for b in sh('dumpsys window windows').split('Window #')[1:]:
        t = re.search(r'(座舱工坊 (?:转向|小窗))', b.split('\n')[0])
        f = re.search(r'mFrame=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', b) or re.search(r'\bframe=\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]', b)
        # 刚加上、还没摆好的先不算
        if t and f and f[3] != f[1]:
            out.append((t[1], *map(int, f.groups())))
    return out


def wait(f, limit=12, gap=.4):
    end = time.time() + limit
    while True:
        r = f()
        if r or time.time() > end:
            return r
        time.sleep(gap)


def pixels(screen, box=None):
    """一块屏上取一格一格的点：[(r, g, b, a)]。box 是左上右下"""
    if screen == 'center':
        d = adb('exec-out', 'screencap', raw=True)
        w, h = struct.unpack('<II', d[:8])
        d = d[len(d) - w * h * 4:]
    else:
        w, h = 1920, 720
        d = emu.ask('raw ' + screen)
    l, t, r, b = box or (0, 0, w, h)
    return [tuple(d[(y * w + x) * 4:(y * w + x) * 4 + 4]) for y in range(t + 6, b - 6, max(1, (b - t) // 24)) for x in range(l + 6, r - 6, max(1, (r - l) // 40))]


def rich(p):
    """有画面：颜色够杂。纯黑、纯色的一块不算"""
    return len({(r >> 3, g >> 3, b >> 3) for r, g, b, a in p}) > 12


def stream(cam, sec=4, w=640):
    """收几秒远程画面：[(种类, 时刻, 内容)]"""
    r = urllib.request.Request(f'http://{AT}/api/cam?id={cam}&w={w}', headers={'Authorization': 'Bearer ' + TOKEN})
    out, end = [], time.time() + sec
    with OPEN.open(r, timeout=20) as x:
        while time.time() < end:
            h = x.read(13)
            if len(h) < 13:
                break
            k, n, us = struct.unpack('>cIQ', h)
            out.append((k.decode(), us, x.read(n)))
    return out


def told(c):
    return c.get('/api/state')['cams']


def refused(f):
    try:
        f()
        return ''
    except Refused as e:
        return str(e)
    except urllib.error.HTTPError as e:
        return f'{e.code} {json.loads(e.read().decode()).get("error", "")}'


class Qnx:
    """假的 QNX。转向灯和真车一样，0.36 秒亮、0.36 秒灭"""

    def __init__(self):
        log = open(OUT / 'qnx.txt', 'wb')
        self.p = smoke.sim('FakeQnx', stdin=subprocess.PIPE, stdout=log, stderr=log)
        self.side = ''
        threading.Thread(target=self.blink, daemon=True).start()

    def say(self, k, v):
        self.p.stdin.write(f'{k} {v}\n'.encode())
        self.p.stdin.flush()

    def blink(self):
        on = 0
        while True:
            time.sleep(.36)
            on = 1 - on
            for k in ('turnL', 'turnR'):
                self.say(k, on if k == self.side else 0)

    def gear(self, g):
        self.say('lever', {'P': 0, 'D': 5, 'N': 6, 'R': 7}[g])

    def turn(self, side):
        self.side = {'左': 'turnL', '右': 'turnR', '': ''}[side]


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    q = Qnx()
    try:
        return go(q)
    finally:
        q.p.kill()


def go(q):
    f, me = apk('test-car-*.apk'), sh('am get-current-user') or '0'
    sh(f'pm uninstall {CAR}')
    say('Success' in adb('install', '-r', '-g', f, timeout=180, check=False), '装上车机应用')
    sh(f'pm revoke --user {me} {CAR} android.permission.CAMERA; appops set --user {me} {CAR} SYSTEM_ALERT_WINDOW ignore; logcat -G 8M; logcat -c')
    sh(f"run-as {CAR} --user {me} sh -c 'mkdir -p files/cockpit && echo {b64(paired())} | base64 -d > files/cockpit/settings.json'")
    sh(f'am start -W -n {CAR}/.MainActivity')
    c = link()
    c.do('qnxlink', on=True)
    time.sleep(3)

    # ---------------------------------------------------------------- 权限
    s = told(c)
    say(len(s['list']) == 2, '认出两路摄像头', json.dumps(s, ensure_ascii=False)[:600])
    note('；'.join(f'{x["name"]}：{x["about"]}' for x in s['list']))
    say(s['trouble'] == '还没有允许使用摄像头', '没有权限时说得明白', s['trouble'])
    c.do('camAsk')
    say(press('ALLOW|Allow|允许', 15), '弹出系统的权限窗，点了允许')
    say(wait(lambda: told(c)['trouble'] is None), '允许以后马上能用', str(told(c)['trouble']))
    a, b = (x['id'] for x in told(c)['list'][:2])

    # ---------------------------------------------------------------- 远程看
    q.gear('D')
    say(wait(lambda: '挂 P 挡' in (told(c)['hold'] or '')), '第一次打开要先停车挂 P 挡', str(told(c)['hold']))
    say('挂 P 挡' in refused(lambda: stream(a, 1)), '开着车时第一次打不开')
    q.gear('P')
    say(wait(lambda: told(c)['hold'] is None), '停好车就可以了', str(told(c)['hold']))
    t0 = time.time()
    got = stream(a, 6)
    kinds = ''.join(k for k, _, _ in got)
    v = [(u, d) for k, u, d in got if k in 'KPJ']
    note(f'收到 {len(v)} 张，{sum(len(d) for _, d in v) // 1024} KB，种类 {"".join(sorted(set(kinds)))}，开头 {kinds[:12]}')
    say(len(v) > 25, '远程画面在动', kinds[:80] + ' ' + ' '.join(d.decode() for k, _, d in got if k in 'NE')[:200])
    say('C' in kinds and kinds.index('C') < kinds.index('K') if 'K' in kinds else 'J' in kinds, '解码要用的参数在第一张画面前面', kinds[:40])
    (OUT / '远程画面.h264').write_bytes(b''.join(d for k, _, d in got if k in 'CKP'))
    s = [u for u, _ in v]
    say(s == sorted(s), '时刻是往前走的')
    j = c.raw('GET', '/api/shot?screen=center&w=1200&type=jpg')
    (OUT / '摄像头-中控.jpg').write_bytes(j)

    # ---------------------------------------------------------------- 转向小窗
    say('各选一路' in refused(lambda: c.do('camSet', set={'turn': True})), '左右没选好时开不了转向小窗')
    c.do('camSeat', id=a, seat='left')
    c.do('camSeat', id=b, seat='right')
    say('悬浮窗' in refused(lambda: c.do('camSet', set={'turn': True})) or '上层' in refused(lambda: c.do('camSet', set={'turn': True})), '没有悬浮窗权限时说得明白')
    sh(f'appops set --user {me} {CAR} SYSTEM_ALERT_WINDOW allow')
    sh(f'am start -n {CAR}/.MainActivity')
    time.sleep(1.5)
    c.do('camSet', set={'turn': True, 'turnKeep': 0})
    say(not windows(), '没打转向时没有小窗', str(windows()))
    sh('am start -a android.settings.SETTINGS')
    time.sleep(2.5)
    for name, half in (('左', 0), ('右', 1)):
        t0 = time.time()
        q.turn(name)
        w = wait(lambda: [x for x in windows() if x[0] == SIDE])
        say(w and (w[0][1] + w[0][3] > 2880) == bool(half), f'别的应用在前面时，打{name}转，{name}边弹出小窗', str(w))
        ok = w and wait(lambda: rich(pixels('center', w[0][1:])), 10)
        note(f'{name}：{time.time() - t0:.1f} 秒后有画面')
        shot(f'摄像头-{name}转')
        say(ok, f'{name}边的小窗里有画面')
        q.turn('')
        say(wait(lambda: not windows()), f'回正以后，{name}边的小窗收掉', str(windows()))
    say('先在“仪表”里投一次' in refused(lambda: c.do('camSet', set={'turnAt': 'both'})), '仪表没投过，不能弹到仪表上')

    # 投过一次、确认过的屏才能用
    sh(f'am start -n {CAR}/.MainActivity')
    time.sleep(1.5)
    at = next(o['pick'] for o in c.get('/api/state')['outs'] if o['id'] == 'cluster')
    c.do('project', out='cluster', display=at, parked=True)
    c.do('confirm', out='cluster')
    c.do('stop', out='cluster')
    time.sleep(2)
    c.do('camSet', set={'turnAt': 'both'})
    sh('am start -a android.settings.SETTINGS')
    time.sleep(2)
    say(not any(p[3] for p in pixels('cluster')), '没打转向时，仪表上什么都没有盖')
    q.turn('右')
    w = wait(lambda: [x for x in windows() if x[0] == DASH])
    say(w, '打转向，仪表上开了小窗', str(windows()))
    if w:
        box = w[0][1:]
        say(wait(lambda: rich(pixels('cluster', box)), 10), '仪表上的小窗有画面', str(box))
        (OUT / '摄像头-仪表右转.png').write_bytes(emu.ask('shot cluster'))
        out = [p for p in pixels('cluster', (0, 0, box[0], 720)) if p[3]]
        say(not out, '小窗外面还是原厂仪表', str(out[:3]))
    say(wait(lambda: len(windows()) == 2), '中控上也同时有', str(windows()))
    shot('摄像头-两块屏')
    q.turn('')
    say(wait(lambda: not windows()), '回正以后两边都收掉', str(windows()))
    say(wait(lambda: not any(p[3] for p in pixels('cluster'))), '仪表上收得干净，没有留下最后一张')

    # 点一下就收，这一次转向不再弹
    c.do('camSet', set={'turnAt': 'center'})
    q.turn('左')
    w = wait(lambda: [x for x in windows() if x[0] == SIDE])
    if w:
        smoke.tap((w[0][1] + w[0][3]) // 2, (w[0][2] + w[0][4]) // 2)
    say(wait(lambda: not windows(), 5), '点一下小窗就收', str(windows()))
    time.sleep(2)
    say(not windows(), '这一次转向不再弹', str(windows()))
    q.turn('')
    time.sleep(3)
    q.turn('左')
    say(wait(windows), '下一次打转向又会弹')
    q.gear('R')
    say(wait(lambda: not windows()), '挂 R 挡时让给原厂的倒车影像', str(windows()))
    q.gear('P')
    q.turn('')
    time.sleep(3)

    # ---------------------------------------------------------------- 悬浮窗
    c.do('camSet', set={'float': True, 'floatWhat': 'gauge'})
    w = wait(lambda: [x for x in windows() if x[0] == SIDE])
    say(w, '悬浮窗开出来了')
    q.gear('D')
    time.sleep(3)
    say(w and rich(pixels('center', w[0][1:])), '悬浮窗里是小仪表')
    shot('摄像头-悬浮仪表')
    l, t, r, b2 = w[0][1:]
    sh(f'input swipe {(l + r) // 2} {(t + b2) // 2} {(l + r) // 2 - 900} {(t + b2) // 2 + 300} 500')
    n = wait(lambda: [x for x in windows() if x[1] < l - 500])
    say(n, '能拖到别处', str(windows()))
    c.do('camSet', set={'floatWhat': 'left'})
    w = wait(lambda: [x for x in windows() if x[0] == SIDE])
    say(w and wait(lambda: rich(pixels('center', w[0][1:]))), '换成左边的摄像头，也有画面')
    shot('摄像头-悬浮左边')
    say(w and abs(w[0][1] - n[0][1]) < 400, '位置记得住', f'{n} {w}')
    sh('input keyevent 223; sleep 1; input keyevent 224')
    say(wait(windows), '熄屏再亮，悬浮窗还在')
    sh(f'am force-stop com.android.car.settings; am kill {CAR}')
    time.sleep(2)
    say(wait(windows), '从后台清掉界面，悬浮窗还在')

    # 有人远程看时，车上看得见
    seen = []
    t = threading.Thread(target=lambda: seen.append(stream(b, 5)))
    t.start()
    note('同时开第二路：' + str(wait(lambda: told(c)['list'][1]['bad'], 4)))
    say(len(wait(lambda: windows() if len(windows()) > 1 else [])) == 2, '手机在看的时候，中控上面有一条提示', str(windows()))
    shot('摄像头-有人在看')
    t.join()
    say(wait(lambda: len(windows()) == 1), '不看了，提示就没了', str(windows()))
    c.do('camSet', set={'float': False, 'turn': False})
    say(wait(lambda: not windows()), '关掉悬浮窗')
    say(wait(lambda: 'Active Camera Clients:\n[]' in sh('dumpsys media.camera'), 8), '没人看以后摄像头关掉了')
    smoke.clean()
    return finish('摄像头自检')


if __name__ == '__main__':
    if hasattr(sys.stdout, 'reconfigure'):
        sys.stdout.reconfigure(encoding='utf-8', errors='replace')
    try:
        code = main()
    except Exception:
        say(False, '脚本出错', traceback.format_exc()[-2500:])
        code = finish('摄像头自检')
    sys.exit(code)
