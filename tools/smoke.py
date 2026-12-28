#!/usr/bin/env python3
"""把安装包装进模拟器，像在车上一样采集，再打开采集包，看该有的是不是都有。GitHub Actions 每次推送都跑，电脑上也能跑。

  python tools/smoke.py car      车机模拟器（安卓 9 车机版）。先构建 car-test 和 sim，再 python tools/emu.py start
                                 安卓、车辆接口、ADB 都是真的，只有 QNX 是假的
  python tools/smoke.py phone    手机模拟器，要能 root。先构建 car、phone 和 sim。两个应用都装上，在手机界面上点着做完一次
                                 模拟器里原来装着的这两个应用会先被卸掉
  python tools/smoke.py ask      安卓 11 以上、带应用商店的手机模拟器。只试一件事：系统真的弹出“允许 USB 调试”，点了允许才读得到

截图、日志和采集包放在 out/smoke/ 里。
"""
import base64
import hashlib
import html
import io
import json
import os
import re
import secrets
import subprocess
import sys
import time
import zipfile
from pathlib import Path

import build
import emu
import look
from car import Car

ROOT = build.ROOT
OUT = ROOT / 'out/smoke'
CAR, PHONE = 'com.cockpitlab.car', 'com.cockpitlab.phone'
TOKEN, ME = secrets.token_hex(24), 'smoke'
AT = '127.0.0.1:47501'
CI = bool(os.environ.get('GITHUB_ACTIONS'))
# 64×32，左红右蓝，照片信息里写着要顺时针转 90 度、2026-12-28 09:30 拍的
PHOTO = ('/9j/4QBCRXhpZgAASUkqAAgAAAACABIBAwABAAAABgAAADIBAgAUAAAAJgAAAAAAAAAyMDI2OjEyOjI4IDA5OjMwOjAwAP/gABBKRklGAAECAAABAAEAAP/bAEMAFA4PEg8NFBIQEhcV'
         'FBgeMiEeHBwePSwuJDJJQExLR0BGRVBac2JQVW1WRUZkiGVtd3uBgoFOYI2XjH2Wc36BfP/bAEMBFRcXHhoeOyEhO3xTRlN8fHx8fHx8fHx8fHx8fHx8fHx8fHx8fHx8fHx8fHx8fHx8'
         'fHx8fHx8fHx8fHx8fHx8fP/AABEIACAAQAMBIgACEQEDEQH/xAAfAAABBQEBAQEBAQAAAAAAAAAAAQIDBAUGBwgJCgv/xAC1EAACAQMDAgQDBQUEBAAAAX0BAgMABBEFEiExQQYT'
         'UWEHInEUMoGRoQgjQrHBFVLR8CQzYnKCCQoWFxgZGiUmJygpKjQ1Njc4OTpDREVGR0hJSlNUVVZXWFlaY2RlZmdoaWpzdHV2d3h5eoOEhYaHiImKkpOUlZaXmJmaoqOkpaanqKmqsrO0'
         'tba3uLm6wsPExcbHyMnK0tPU1dbX2Nna4eLj5OXm5+jp6vHy8/T19vf4+fr/xAAfAQADAQEBAQEBAQEBAAAAAAAAAQIDBAUGBwgJCgv/xAC1EQACAQIEBAMEBwUEBAABAncAAQID'
         'EQQFITEGEkFRB2FxEyIygQgUQpGhscEJIzNS8BVictEKFiQ04SXxFxgZGiYnKCkqNTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqCg4SFhoeIiYqSk5SVlpeYmZqi'
         'o6Slpqeoqaqys7S1tre4ubrCw8TFxsfIycrS09TV1tfY2dri4+Tl5ufo6ery8/T19vf4+fr/2gAMAwEAAhEDEQA/AMqiiivPPsAooooAzKKKK/QD4cKKKKANOiiivz8+4CiiigDMooor'
         '9APhwooooA//2Q==')
adb = emu.adb
bad, told = [], []
began = time.time()


def say(ok, what, more=''):
    print(f'{time.time() - began:6.0f}  {"通过" if ok else "失败"}  {what}' + (f'　{more}' if more and not ok else ''), flush=True)
    if not ok:
        bad.append(what)
        if CI:
            print('::error::' + f'{what} {more}'[:3000].replace('%', '%25').replace('\n', '%0A'), flush=True)
    return ok


def note(s):
    print(f'{time.time() - began:6.0f}        {s}', flush=True)
    told.append(s)


def sh(cmd, **kw):
    return adb('shell', cmd, check=False, **kw)


def shot(name):
    (OUT / f'{name}.png').write_bytes(adb('exec-out', 'screencap', '-p', raw=True, check=False))


# ---------------------------------------------------------------- 点画面


def nodes():
    """画面上有字的地方：[(字, 中心 x, 中心 y)]。画面一直在动时系统量不出来，过一会儿再试"""
    x = sh('rm -f /data/local/tmp/ui.xml; uiautomator dump /data/local/tmp/ui.xml >/dev/null 2>&1; cat /data/local/tmp/ui.xml 2>/dev/null', timeout=60)
    out = []
    for n in re.findall(r'<node [^>]*>', x):
        a = {k: html.unescape(v).strip() for k, v in re.findall(r'(\S+?)="([^"]*)"', n)}
        b = list(map(int, re.findall(r'-?\d+', a.get('bounds', ''))))
        if len(b) == 4 and b[2] > b[0] and b[3] > b[1]:
            out += [(a[k], (b[0] + b[2]) // 2, (b[1] + b[3]) // 2) for k in ('text', 'content-desc') if a.get(k)]
    return out


def tap(x, y):
    sh(f'input tap {x} {y}')


def seek(want, limit=30, scroll=''):
    """等画面上出现写着这些字的地方，要整个对上。scroll 是一边等一边往哪头翻：down、up。返回它们的位置"""
    r, end, n = re.compile(want), time.time() + limit, 0
    while True:
        l = nodes()
        # 车机应用和手机应用装在同一台模拟器上，ADB 的弹窗会盖住手机的画面，先替人点掉
        yes = [(x, y) for t, x, y in l if re.fullmatch('OK|Ok|ALLOW|Allow|允许|确定', t)]
        if yes and not r.fullmatch('Allow') and any(re.fullmatch(r'Allow USB debugging\?|(要)?允许 ?USB 调试吗？', t) for t, x, y in l):
            note('屏幕上弹出了“允许 USB 调试”，点了允许')
            tap(*yes[0])
            time.sleep(1)
        got = [(x, y) for t, x, y in l if r.fullmatch(t)]
        if got or time.time() > end:
            return got
        n += 1
        if scroll and n > 1:
            sh('input swipe 540 1600 540 900 300' if scroll == 'down' else 'input swipe 540 900 540 1600 300')
        time.sleep(.5)


def press(want, limit=30, must=True, scroll=''):
    got = seek(want, limit, scroll)
    if got:
        tap(*got[0])
        time.sleep(.6)
    elif must:
        shot('没找到')
        say(False, f'点“{want}”', '画面上只有：' + ' | '.join(t for t, x, y in nodes())[:900])
    return bool(got)


# ---------------------------------------------------------------- 准备


def qnx():
    log = open(OUT / 'qnx.txt', 'wb')
    return subprocess.Popen([build.java('java'), '-Dfile.encoding=UTF-8', '-Dstdout.encoding=UTF-8', '-cp', str(ROOT / 'dist/cockpit-sim.jar'), 'com.cockpitlab.sim.FakeQnx'],
                            stdout=log, stderr=log)


def apk(name):
    l = sorted((ROOT / 'dist').glob(name), key=os.path.getmtime)
    if not l:
        raise SystemExit(f'dist 里没有 {name}，先构建')
    return l[-1]


def b64(s):
    return base64.b64encode(s if isinstance(s, bytes) else s.encode()).decode()


def paired():
    """车机应用的设置：手机调试开着，而且已经和这个脚本配过对"""
    return json.dumps({'debug': True, 'port': 47401, 'id': ME, 'carName': '自检',
                       'peers': [{'name': '自检', 'hash': hashlib.sha256(TOKEN.encode()).hexdigest(), 'at': int(time.time() * 1000), 'dev': ME}]}, ensure_ascii=False)


def link(limit=90):
    adb('forward', 'tcp:47501', 'tcp:47401')
    c, end, why = Car(AT, TOKEN), time.time() + limit, None
    while time.time() < end:
        try:
            c.get('/api/state')
            say(True, '车机应用起来了，手机接口能用')
            return c
        except Exception as e:  # 还没起来时什么错都可能有
            why = e
            time.sleep(1)
    shot('没起来')
    say(False, '车机应用起来了，手机接口能用', f'{why}\n' + sh('logcat -d -b crash -t 60'))
    raise SystemExit(finish('没起来'))


def follow(c, step=None, limit=600):
    """一直看着，到采集结束。要在屏幕上点允许时替人点。step 决定每一步怎么走"""
    end, seen, asked = time.time() + limit, None, 0
    while time.time() < end:
        s = c.get('/api/capture')
        ph = s['phase']
        if ph != seen:
            seen = ph
            note(f'进到 {ph}，读到 {s["ok"]} 项，没读到 {s["bad"]} 项，QNX 日志 {s["qnxLines"]} 行')
        if ph == 'idle':
            return s
        if s['adb'].startswith('等'):
            asked += 1
            if asked == 1:
                time.sleep(1.5)
                shot('允许USB调试')
            if press('OK|Ok|ALLOW|Allow|允许|确定', 4, must=False):
                note('屏幕上弹出了“允许 USB 调试”，点了允许')
            elif asked == 4:
                say(False, '“允许 USB 调试”弹出来了', ' | '.join(t for t, x, y in nodes())[:900])
                c.post('/api/capture', {'do': 'skip'} if ph == 'read' else {'do': 'read'})
        elif ph == 'steps' and step:
            step(c, s)
        time.sleep(.25)
    say(False, f'{limit} 秒内采完', json.dumps(s, ensure_ascii=False)[:900])
    return s


def pack(c, name):
    f = OUT / name
    f.write_bytes(c.pull('captures', name))
    look.main([str(f)])
    return zipfile.ZipFile(f)


def text(z, n):
    return z.read(n).decode('utf-8', 'replace') if n in z.namelist() else None


def has(z, *want):
    for n, pattern, what in want:
        s = text(z, n)
        say(s is not None and re.search(pattern, s) is not None, f'{what}（{n}）', '没有这个文件' if s is None else '内容不对：' + s[:300])


def clean():
    """两个应用都没有闪退、没有卡死"""
    l = sh('logcat -d -b crash')
    (OUT / 'crash.txt').write_text(l, encoding='utf-8')
    (OUT / 'logcat.txt').write_text(sh('logcat -d', timeout=90), encoding='utf-8')
    k = l.find('com.cockpitlab')
    say(k < 0, '没有闪退', l[max(0, k - 300):k + 1500])
    a = re.findall(r'ANR in com\.cockpitlab\S*.*', (OUT / 'logcat.txt').read_text(encoding='utf-8'))
    say(not a, '没有卡死', '\n'.join(a[:3]))


def finish(name):
    end = f'{name}：{"全部通过" if not bad else f"{len(bad)} 项没过：" + "；".join(bad)}，用了 {time.time() - began:.0f} 秒'
    print(end)
    if CI:
        print(f'::notice title={name}::' + '\n'.join([end] + told)[:6000].replace('%', '%25').replace('\n', '%0A'))
    return 1 if bad else 0


# ---------------------------------------------------------------- 车机


def up(key=None):
    """装上可调试版的车机应用，替它写好设置，打开。key 是它连 ADB 用的钥匙，不给就让它自己生成"""
    f = apk('test-car-*.apk')
    me = sh('am get-current-user') or '0'
    note(f'安卓 {sh("getprop ro.build.version.release")}，{sh("getprop ro.build.type")} 版，当前用户 {me}，ro.adb.secure={sh("getprop ro.adb.secure")}')
    sh(f'pm uninstall {CAR}')
    say('Success' in adb('install', '-r', '-g', f, timeout=180, check=False), '装上车机应用')
    for n, body in (('settings.json', paired()), ('adb.key', key)):
        if body:
            sh(f"run-as {CAR} --user {me} sh -c 'mkdir -p files/cockpit && echo {b64(body)} | base64 -d > files/cockpit/{n}'")
    # 应用连自己这台机器的 5555，转一圈回到这台模拟器真正的 adbd。新系统的 adbd 自己就在听这个端口，不用转
    adb('reverse', 'tcp:5555', f'tcp:{int(emu.SERIAL[-4:]) + 1}', check=False)
    sh('logcat -c')
    note(sh(f'am start -W -n {CAR}/.MainActivity').replace('\n', '，')[-200:])
    return link()


def car():
    # 谷歌的车机模拟器没有 USB 设备接口，系统弹不出“允许 USB 调试”，只认开机时放进去的那把电脑钥匙，所以让应用用同一把。
    # 真的弹窗由 ask 来试
    pem = next(p for p in (Path.home() / '.android/adbkey', ROOT / 'emu/adbkey') if p.is_file())
    c = up(''.join(l for l in pem.read_text().split('\n') if not l.startswith('---')))
    c.do('tap', x=136 / 2736, y=584 / 980)
    time.sleep(1.5)
    shot('采集页')

    s = c.post('/api/capture', {'do': 'start', 'mode': 'park'})
    say(s['phase'] == 'steps', '开始停车采集', json.dumps(s, ensure_ascii=False)[:600])
    seen = []

    def step(c, s):
        n = s['step']
        if n['id'] == 'turn.left' and not seen:
            seen.append(1)
            shot('采集中')
            sh('settings --user current put system screen_brightness 77')
            time.sleep(1.2)
        # 刚换步骤的 0.3 秒里按了不算，所以没走就再按
        if not n['auto'] and not n['settling']:
            c.post('/api/capture', {'do': 'next'})
    s = follow(c, step)
    shot('采完了')
    say(s['said'].startswith('已存好'), '停车采集存好了', s['said'])
    z = pack(c, s['packs'][0]['name'])
    info = json.loads(text(z, 'info.json'))
    say([x['did'] for x in info['steps']] == ['next'] * 37, '37 个动作都做完了', str([(x['id'], x['did']) for x in info['steps'] if x['did'] != 'next']))
    miss = [f"{x['name']}（{x['file']}）：{x['note']}" for x in info['items'] if x['note'] or not x['ok']]
    note(f'参数一共 {len(info["items"])} 项。没读全的 {len(miss)} 项：\n' + '\n'.join(miss[:60]))
    slow = sorted(info['items'], key=lambda x: -x['ms'])[:6]
    note('最慢的几项：' + '，'.join(f'{x["name"]} {x["ms"] / 1000:.1f} 秒' for x in slow))
    has(z, ('android/displays.txt', r'(?s)1920x720.*480x240|480x240.*1920x720', '仪表和 HUD 两块副屏记下来了'), ('android/window.txt', r'content \d+x\d+', '应用窗口'),
        ('android/build.txt', r'VERSION\.SDK_INT = 28', '系统版本'), ('android/getprop.txt', r'\[ro\.build\.version\.sdk\]: \[28\]', '系统属性'),
        ('android/settings.txt', r'(?s)== system\n\S+ = .*== global\n\S+ = ', '系统设置'), ('android/packages.txt', r'== com\.android\.car ', '应用清单'),
        ('android/services.txt', r'(?m)^car_service$', '服务名单'), ('android/gl.txt', r'renderer ', '显卡'),
        ('props/list.txt', r'共 \d{2,} 个', '车辆属性清单'), ('props/values.txt', r'0x11600207 区域 0 = ', '车辆属性的值'),
        ('qnx/pidin-ar.txt', r'screen', 'QNX 进程表'), ('qnx/slog2info.txt', r'tt_gear', 'QNX 全部日志'),
        ('adb/display.txt', r'DISPLAY MANAGER', '从真的 adbd 读到了显示设备'), ('adb/surfaceflinger.txt', r'Display', '从真的 adbd 读到了显示合成'),
        ('adb/car_service.txt', r'\w', '车辆服务'), ('adb/getprop.txt', r'\[ro\.build\.type\]', '从真的 adbd 读到了系统属性'), ('adb/logcat.txt', r'\d\d-\d\d \d\d:\d\d:\d\d', '安卓日志'))
    say(any(re.match(r'qnx/screen/\d+/dpy-', n) for n in z.namelist()), 'QNX 屏幕参数')
    say((z.read('adb/screen0.png') if 'adb/screen0.png' in z.namelist() else b'')[:8] == b'\x89PNG\r\n\x1a\n', '中控截图是完整的图片')
    t = text(z, 'timeline.txt')
    say(t.count('\nQ ') > 200, 'QNX 日志录进来了', f'{t.count(chr(10) + "Q ")} 行')
    say('screen_brightness' in t and '-> 77' in t, '系统设置一变就记下来', '\n'.join(re.findall(r'\nS .*', t)[:10]))
    say('\nP ' in t, '车辆属性录进来了')
    no = sh('getprop ro.serialno')
    say(not no or no not in t + text(z, 'android/getprop.txt') + (text(z, 'adb/getprop.txt') or ''), '序列号没有进包')

    s = c.post('/api/capture', {'do': 'start', 'mode': 'extra', 'list': ['# 补采', 'qnx od -An -v -tx1 /opt/hmi/res/arrow.png', 'dir /system/media', 'prop 0x11600207', 'adb dumpsys display']})
    say(s['phase'] != 'idle', '开始补采', s['said'])
    s = follow(c)
    z = pack(c, s['packs'][0]['name'])
    has(z, ('extra/001.txt', r'89 50 4e 47', '补采 QNX 上的图片'), ('extra/002.txt', r'/system/media', '补采目录'), ('extra/003.txt', r'0x11600207 区域 0 = ', '补采车辆属性'),
        ('extra/004.txt', r'DISPLAY MANAGER', '补采 ADB 命令'))
    clean()
    return finish('车机自检')


def ask():
    host()
    c = up()
    s = c.post('/api/capture', {'do': 'start', 'mode': 'extra', 'list': ['adb getprop', 'adb dumpsys display']})
    say(s['phase'] != 'idle', '开始补采', s['said'])
    s = follow(c, limit=150)
    say(any('点了允许' in x for x in told), '系统弹出了“允许 USB 调试”')
    z = pack(c, s['packs'][0]['name'])
    has(z, ('extra/001.txt', r'\[ro\.adb\.secure\]: \[1\]', '点了允许，读到系统属性'), ('extra/002.txt', r'DISPLAY MANAGER', '点了允许，读到显示设备'))
    clean()
    return finish('授权弹窗自检')


# ---------------------------------------------------------------- 手机


def own(pkg, path, body):
    """替应用写一个它自己的文件（要 root）"""
    d = f'/data/data/{pkg}'
    sh(f'mkdir -p $(dirname {d}/{path}) && echo {b64(body)} | base64 -d > {d}/{path} && chown -R $(stat -c %u:%g {d}) {d} && restorecon -R {d}')


def host():
    """手机模拟器不是 emu.py 开的，用系统默认的 ADB"""
    emu.SERIAL = os.environ.get('ANDROID_SERIAL', 'emulator-5554')
    emu.ENV['ANDROID_ADB_SERVER_PORT'] = os.environ.get('ANDROID_ADB_SERVER_PORT', '5037')


def phone():
    host()
    adb('root', check=False)
    time.sleep(2)
    adb('wait-for-device')
    api = int(sh('getprop ro.build.version.sdk'))
    note(f'安卓 {sh("getprop ro.build.version.release")}（API {api}），{sh("id")}')
    sh('settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global animator_duration_scale 0')
    for p in (CAR, PHONE):
        sh(f'pm uninstall {p}')
    say('Success' in adb('install', '-r', '-g', apk('cockpit-car-*.apk'), timeout=180, check=False), '装上车机应用')
    # 手机应用不预先给权限，和用户自己装的一样，要的时候再弹窗问
    say('Success' in adb('install', '-r', apk('cockpit-phone-*.apk'), timeout=180, check=False), '装上手机应用')
    own(CAR, 'files/cockpit/settings.json', paired())
    own(PHONE, 'shared_prefs/cars.xml', "<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map><string name=\"dev\">" + ME + '</string><string name="list">'
        + html.escape(json.dumps([{'id': ME, 'name': '自检', 'host': '127.0.0.1', 'port': 47401, 'token': TOKEN}], ensure_ascii=False)) + '</string></map>')
    sh('mkdir -p /sdcard/Pictures; logcat -c')
    (OUT / 'side.jpg').write_bytes(base64.b64decode(PHOTO))
    adb('push', OUT / 'side.jpg', '/sdcard/Pictures/side.jpg')
    sh('am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/side.jpg; content call --uri content://media --method scan_volume --arg external_primary')
    sh(f'am start -W -n {CAR}/.MainActivity')
    c = link()
    shot('车机')
    sh(f'am start -W -n {PHONE}/.MainActivity')

    if press('采集', 60):
        say(bool(seek('开始停车采集')), '手机连上车机，打开了采集页')
        shot('手机-采集页')
    press('开始停车采集')
    press('都好了，开始')
    # 存到手机、显示进度要的权限，第一次会问
    press('Allow|ALLOW|允许|始终允许', 10, must=False)
    big = seek('做完了，下一步', 60)
    say(bool(big), '停车采集开始了，等到了第一个要按的动作')
    shot('手机-动作')
    at = lambda: c.get('/api/capture')['step']['i']
    n = at()
    for i in range(3):
        press('做完了，下一步')
    time.sleep(1.2)
    say(at() == n + 3, '按三下“做完了”，走了三步', f'{n} -> {at()}')
    press('上一步')
    press('跳过')
    press('跳过这组')
    if press('记一句'):
        sh('input text hello-note')
        press('记下')
    press('剩下的不做了')
    press('去读参数')
    time.sleep(1.5)
    shot('手机-读参数')
    s = follow(c)
    say(s['said'].startswith('已存好'), '停车采集存好了', s['said'])
    name = s['packs'][0]['name']
    there = f'/sdcard/Download/座舱助手/{name}'
    end = time.time() + 40
    while time.time() < end and not sh(f'ls "{there}" 2>/dev/null'):
        time.sleep(1)
    want = c.pull('captures', name)
    got = adb('exec-out', f'cat "{there}"', raw=True, check=False)
    say(got == want, '采集包自己存到了手机的“下载/座舱助手”，一个字节不差', f'{len(got)} / {len(want)} 字节，' + sh('ls -lR /sdcard/Download'))
    z = pack(c, name)
    t = text(z, 'timeline.txt')
    did = [x['did'] for x in json.loads(text(z, 'info.json'))['steps']]
    say(all(x in did for x in ('next', 'back', 'skip', 'group', 'read')), '上一步、跳过、跳过这组、剩下的不做了，都记下来了', str(did))
    say('note hello-note' in t, '“记一句”记下来了')
    has(z, ('android/getprop.txt', r'ro\.build', '系统属性'), ('qnx/pidin-ar.txt', r'screen', 'QNX 进程表'))
    say(any(re.match(r'qnx/screen/\d+/dpy-', n) for n in z.namelist()), 'QNX 屏幕参数')
    items = {x['file']: x['note'] for x in json.loads(text(z, 'info.json'))['items']}
    if 'adb/getprop.txt' in items:
        # 有的模拟器自己就开着 ADB，应用连上去读到了
        has(z, ('adb/getprop.txt', r'\[ro\.build\.type\]', '从真的 adbd 读到了系统属性'), ('adb/display.txt', r'DISPLAY MANAGER', '从真的 adbd 读到了显示设备'))
    else:
        say('没有开 USB 调试' in (items.get('adb/') or ''), '没开 USB 调试时说清楚，不影响别的', str(items.get('adb/')))

    if press('加照片', 40, scroll='down'):
        time.sleep(3)
        shot('手机-选照片')
        # 新系统是相册选择器，老系统是文件选择器
        if api >= 33:
            press(r'(?i)(photo|image|media item)\b.*(taken|on|,).*', 30)
            shot('手机-选中照片')
            press(r'(?i)(add|done|select)( *\(\d+\)| \d+.*)?|添加.*|完成', 30)
        else:
            press(r'side\.jpg', 30)
        if say(bool(seek(r'(?s).*加了 1 张照片.*', 60)), '照片加进了采集包', ' | '.join(t for t, x, y in nodes())[:900]):
            f = OUT / '带照片.zip'
            f.write_bytes(adb('exec-out', f'cat "{there[:-4]}_1张照片.zip"', raw=True, check=False))
            m = zipfile.ZipFile(io.BytesIO(f.read_bytes()))
            say(set(z.namelist()) | {'photos/01.jpg', 'photos/list.txt'} == set(m.namelist()), '合并后原来的内容一样不少')
            j = m.read('photos/01.jpg')
            k = j.find(b'\xff\xc0')
            say((j[k + 7] << 8 | j[k + 8], j[k + 5] << 8 | j[k + 6]) == (32, 64) and b'Exif' not in j, '照片转正了，照片信息没带进去', str(j[k:k + 10]))
            say('2026:12:28 09:30:00' in text(m, 'photos/list.txt'), '拍摄时间留下了', text(m, 'photos/list.txt'))
    shot('手机-采完了')
    if press('分享', 20):
        time.sleep(2.5)
        shot('手机-分享')
        say('ResolverActivity' in sh('dumpsys activity activities') or 'ChooserActivity' in sh('dumpsys activity activities'), '分享面板打开了')
        sh('input keyevent BACK')
        time.sleep(1)

    if big and press('开始行车采集', 40, scroll='up'):
        time.sleep(6)
        shot('手机-行车')
        say(c.get('/api/capture')['phase'] == 'drive', '行车采集开始了')
        # 时钟一直在走，系统量不出画面。大按钮的位置是固定的，直接点
        tap(*big[0])
        s = follow(c, limit=60)
        z = pack(c, s['packs'][0]['name'])
        say(text(z, 'timeline.txt').count('\nQ ') > 10, '行车采集录到了 QNX 日志')
    clean()
    return finish(f'手机自检（API {api}）')


if __name__ == '__main__':
    if hasattr(sys.stdout, 'reconfigure'):
        sys.stdout.reconfigure(encoding='utf-8')
    what = {'car': car, 'phone': phone, 'ask': ask}.get(' '.join(sys.argv[1:]))
    if not what:
        raise SystemExit(__doc__)
    OUT.mkdir(parents=True, exist_ok=True)
    fake = qnx()
    try:
        code = what()
    finally:
        fake.kill()
    sys.exit(code)
