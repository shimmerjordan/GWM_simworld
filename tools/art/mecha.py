"""机甲：旧化的装甲板、铆钉、黄黑警示条、发光缝，窗口里是机库。"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from kit import *

ONLY = [a for a in ARGS if a in ('scene', 'frame')] or ['scene', 'frame']
if 'scene' in ONLY:                                     # 机库长廊
    W, H = 900, 480; s = start(W, H, 110, '#0a141c', .7, view=1); eye((0, -13, 2.5), (0, 40, 4.4), 52); arm = mat('arm', '#3a454e', .7, .5, .3, 3, wear=.4, vary=.3); fl = mat('floor', '#20282e', .5, .35, .2, 2, vary=.4); cy = glow('cy', '#5fe6ff', 9); am = glow('am', '#ff9d3c', 9)
    plate([(-3000, -12000), (3000, -12000), (3000, 2000), (-3000, 2000)], -4, 0, fl, .1)
    for i in range(12):
        y = 200 + i * 760; p = [(-1050, 0), (-1150, 420), (-760, 900), (760, 900), (1150, 420), (1050, 0)]
        for a, b in zip(p, p[1:]): rod([(a[0], -y, a[1]), (b[0], -y, b[1])], 42, arm, 2, smooth=False)
        for sd in (-1, 1): rod([(sd * 1080, -y - 30, 70), (sd * 1110, -y - 30, 330)], 9, cy if i % 3 else am, 2, smooth=False); rod([(sd * 260, -y, 892), (sd * 560, -y, 892)], 10, cy, 2, smooth=False)
    for sd in (-1, 1):
        plate([(sd * 1240 - 60, -9600), (sd * 1240 + 60, -9600), (sd * 1240 + 60, 200), (sd * 1240 - 60, 200)], 0, 1000, arm, 4); rod([(sd * 700, 300, 2), (sd * 700, -9000, 2)], 5, am if sd < 0 else cy, 2, smooth=False)
        random.seed(6 + sd); [plate([(sd * x - w, -y - w), (sd * x + w, -y - w), (sd * x + w, -y + w), (sd * x - w, -y + w)], 0, h, random.choice([arm, mat('box', '#6b5a35', .4, .6, .2, 4, wear=.5)]), 8) for x, y, w, h in [(random.uniform(830, 1000), random.uniform(500, 6000), random.uniform(40, 90), random.uniform(80, 240)) for _ in range(14)]]
    plate([(-1300, -9700), (1300, -9700), (1300, -9640), (-1300, -9640)], 0, 1000, glow('end', '#3f86a8', .10), 1); area(0, -2600, 850, 700, 3600, '#9fdcff', (0, -3000, 0), 5000); a = shoot('out')
    yy, xx = np.mgrid[0:H, 0:W]; fog = np.exp(-(((yy / H - .56) / .16) ** 2 + ((xx / W - .5) / .22) ** 2))[..., None]; a[..., :3] = a[..., :3] + np.array(lin('#4fb7d8')) * fog * .07; finish(a, 'scene.webp', 1.25, .45, 9, .9, .35, .006, 1.05, 1.08, quality=86)

if 'frame' in ONLY:
    s = start(1920, 720, 170, '#0e151b', .95, '#92a7b8'); random.seed(9); A = mat('A', '#4d5a64', .75, .46, .18, 9, wear=.75, wearc='#cfdbe3', vary=.22); B = mat('B', '#2b343b', .75, .5, .2, 11, wear=.6, wearc='#93a3ae', vary=.2); Cc = mat('C', '#11171c', .5, .5, .15, 14, vary=.2); blk = mat('blk', '#04070a', .2, .45); yel = mat('yel', '#d99a1b', .2, .5, .15, 20, wear=.7, wearc='#3a3f44', vary=.2); org = mat('org', '#b9541c', .3, .45, .1, 20, wear=.6, vary=.2); st = mat('st', '#9aa6af', 1, .3, .1, 30, wear=.5); cy = glow('cy', '#4fe3ff', 7); am = glow('am', '#ff9a2e', 7); rd = glow('rd', '#ff3b28', 8)
    WIN = [(668, 128), (1246, 128), (1330, 230), (1382, 356), (1330, 482), (1246, 574), (668, 574), (584, 482), (532, 356), (584, 230)]; W2 = rounded(WIN, 10)
    LU, LD = [(560, 132), (516, 132), (424, 340), (470, 340)], [(470, 372), (424, 372), (516, 580), (560, 580)]; mir = lambda q: [(1914 - x, y) for x, y in q]; CH = [LU, LD, mir(LU), mir(LD)]
    HX = [(330, 208), (262, 356), (330, 504)]; HEX = [circle(x, y, 66, 6) for x, y in HX] + [circle(1914 - x, y, 66, 6) for x, y in HX]; TOP = rounded([(556, 48), (1216, 48), (1180, 108), (592, 108)], 6); BOT = [rounded([(250, 602), (640, 602), (664, 636), (250, 636)], 5), rounded([(690, 602), (1224, 602), (1200, 636), (714, 636)], 5), rounded([(1274, 602), (1664, 602), (1664, 636), (1250, 636)], 5)]
    plate([(0, 0), (1920, 0), (1920, 720), (0, 720)], -40, -8, Cc, 1, [W2] + CH + HEX + [TOP] + BOT); plate([(150, 30), (1780, 30), (1780, 700), (150, 700)], -60, -42, blk, .5, [W2])
    big = lambda q, d: [((lambda cx, cy_: (cx + (x - cx) * (1 + d / max(1, math.hypot(x - cx, y - cy_))), cy_ + (y - cy_) * (1 + d / max(1, math.hypot(x - cx, y - cy_)))))(sum(p[0] for p in q) / len(q), sum(p[1] for p in q) / len(q))) for x, y in q]
    # 外层大装甲：左右各三块，中间留缝，缝里发光
    for m in (0, 1):
        f = (lambda q: q) if not m else mir
        for q, mt, h in (([(96, 60), (470, 60), (520, 118), (404, 334), (344, 270), (210, 120), (96, 150)], B, 10), ([(96, 164), (200, 134), (252, 190), (190, 330), (190, 390), (252, 520), (200, 578), (96, 548)], A, 14), ([(96, 562), (210, 590), (350, 448), (404, 378), (520, 594), (96, 594)], B, 10)): plate(f(q), -6, h, mt, 4, [k for k in HEX if False])
        plate(f([(486, 60), (548, 60), (580, 118), (534, 118)]), -6, 20, yel, 3)
        for k in range(6): plate(f([(488 + k * 9, 62), (492 + k * 9, 62), (540 + k * 7, 116), (536 + k * 7, 116)]), 19.5, 20.6, blk, .1)
    for k, q in enumerate(HEX): cx, cy_ = sum(p[0] for p in q) / 6, sum(p[1] for p in q) / 6; plate(circle(cx, cy_, 86, 6), -6, 26, A if k % 3 == 1 else B, 6, [circle(cx, cy_, 67, 6)]); rod([(p[0], p[1], 20) for p in circle(cx, cy_, 71, 6)], 1.8, cy if k < 3 else am, 3, True, False); plate(circle(cx, cy_, 69, 6), -20, 16, blk, .5); [bolt(*p, 26, 4.5, st) for p in circle(cx, cy_, 78, 6)]
    for q, g in zip(CH, (cy, cy, cy, am)): plate(big(q, 13), -10, 14, B, 4, [q]); plate(q, -50, -30, blk, .5); rod([(p[0], p[1], 10) for p in big(q, 5)], 1.6, g, 3, True, False)
    plate(rounded(big(WIN, 30), 12), -8, 24, A, 7, [rounded(big(WIN, 9), 10)]); plate(rounded(big(WIN, 14), 10), -8, 14, B, 4, [W2]); rod([(p[0], p[1], 13) for p in rounded(big(WIN, 3), 10)], 1.7, cy, 3, True, False)
    for x, y in big(WIN, 24): bolt(x, y, 24, 6.5, st, blk)
    for x0, x1, y in ((760, 900, 108), (1014, 1154, 108), (760, 900, 594), (1014, 1154, 594)): plate([(x0, y - 7), (x1, y - 7), (x1 - 10, y + 7), (x0 + 10, y + 7)], 10, 30, org, 3)
    plate(big(TOP, 12), -8, 18, B, 4, [TOP]); [plate(big(q, 9), -8, 12, B, 3, [q]) for q in BOT]; plate([(240, 598), (1680, 598), (1680, 640), (240, 640)], -50, -32, blk, .5); plate([(550, 40), (1220, 40), (1220, 112), (550, 112)], -50, -32, blk, .5)
    for x, y in ((180, 250), (180, 460), (1734, 250), (1734, 460), (300, 96), (1614, 96), (420, 92), (1494, 92)): bolt(x, y, 10, 5.5, st, blk)
    for sd in (0, 1):                                    # 散热缝、线缆、指示灯
        fx = (lambda x: x) if not sd else (lambda x: 1914 - x)
        for k in range(5): plate([(fx(118 + k * 13), 300), (fx(124 + k * 13), 300), (fx(124 + k * 13), 412), (fx(118 + k * 13), 412)], 13, 17, blk, .6)
        for k in range(3): rod([(fx(400 + k * 7), 150, 14), (fx(396 + k * 7), 220, 24), (fx(356 + k * 8), 270, 18), (fx(350 + k * 9), 300, 6)], 3.2, [blk, org, st][k], 4)
        for k in range(4): plate(circle(fx(214 + k * 14), 152 - k * 10, 3.2, 16), 13, 17, [cy, cy, am, rd][k], .4)
    for x, y, r in ((449, 128, 34), (216, 568, 29), (1348, 128, 33), (1744, 268, 26), (1701, 521, 32)): plate(circle(x, y, r + 5, 6), -4, 34, B, 3, [circle(x, y, r - 1, 6)]); plate(circle(x, y, r, 6), -4, 25, blk, .5)
    area(500, -900, 900, 1000, 1900, '#e8f4ff', (760, 330, 0)); area(2700, 200, 800, 600, 900, '#7fd0ff', (1400, 380, 0)); area(-700, 700, 600, 500, 420, '#ffb06a', (420, 420, 0)); a = shoot('frame', True); finish(a, 'frame.webp', 1.2, .5, 7, 1.0, 0, .004, 1.05, 1.1, quality=90)
