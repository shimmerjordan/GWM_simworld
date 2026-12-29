"""跑车：碳纤维面板、中间一个大黄表、镀金表圈，左边两个小表，右边一个圆窗。"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from kit import *


def carbon(name='carbon', cell=11):
    """2×2 斜纹编织，外面一层清漆"""
    n = 256; k = n // 8; y, x = np.mgrid[0:n, 0:n]; i, j = x // k, y // k; over_ = ((i + j) % 4) < 2; fx, fy = (x % k) / k, (y % k) / k; t = np.where(over_, np.sin(fx * math.pi), np.sin(fy * math.pi)); l = np.where(over_, .030, .010) * (.45 + .75 * t); c = np.stack([l * .95, l, l * 1.08, np.ones_like(l)], -1)
    im = bpy.data.images.new(name, n, n, float_buffer=True); im.pixels.foreach_set(c.astype(np.float32).ravel()); m = mat(name, '#111111', .3, .36, coat=1); nt = m.node_tree; b = next(q for q in nt.nodes if q.type == 'BSDF_PRINCIPLED'); tx = nt.nodes.new('ShaderNodeTexImage'); tx.image = im; tc = nt.nodes.new('ShaderNodeTexCoord'); mp = nt.nodes.new('ShaderNodeMapping'); mp.inputs['Scale'].default_value = (100 / (cell * 8),) * 3; nt.links.new(tc.outputs['Object'], mp.inputs[0]); nt.links.new(mp.outputs[0], tx.inputs[0]); nt.links.new(tx.outputs[0], b.inputs['Base Color'])
    bp = nt.nodes.new('ShaderNodeBump'); bp.inputs['Strength'].default_value = .25; bp.inputs['Distance'].default_value = .02; nt.links.new(tx.outputs[0], bp.inputs['Height']); nt.links.new(bp.outputs[0], b.inputs['Normal']); return m


if __name__ == '__main__':
    s = start(1920, 720, 170, '#0d1118', 1.0, '#aab4c2'); cf = carbon(); gold = mat('rim', '#e9b53a', 1, .17, .02, 40, wear=.6, wearc='#fff2c4'); dark = mat('dark', '#1b1f25', .8, .34, .06, 30, wear=.4, wearc='#7b858f'); chrome = mat('chrome', '#c9d0d8', 1, .12, .02, 40); yel = mat('yellow', '#f2b705', .15, .42, .03, 60, coat=.5, stretch=(1, 40, 1)); blk = mat('blk', '#07090c', .1, .5, .05, 40); red = mat('red', '#a5140f', .1, .3, coat=1); stitch = mat('stitch', '#d5a326', 0, .7)
    C = (957, 350); G = [(404, 254, 100), (404, 468, 92)]; WR = (1530, 322, 178); SL = [rounded([(560, 602), (1354, 602), (1334, 640), (580, 640)], 8), rounded([(1330, 522), (1734, 522), (1700, 600), (1376, 600)], 10)]
    PL = rounded([(516, 170), (724, 170), (668, 350), (724, 536), (516, 536), (492, 350)], 16); TOP = rounded([(560, 48), (1212, 48), (1186, 106), (586, 106)], 12)
    plate([(0, 0), (1920, 0), (1920, 720), (0, 720)], -30, 0, cf, 1, [circle(*C, 205, 200), circle(*WR, 160), TOP] + [circle(x, y, r, 128) for x, y, r in G] + SL + [PL]); plate([(300, 40), (1800, 40), (1800, 700), (300, 700)], -44, -24, blk, .5, [circle(*WR, 160)])
    # 大黄表
    revolve([(238, -4), (238, 14), (233, 30), (224, 38), (214, 38), (207, 28), (203, 14), (202, -30)], *C, gold, 240); revolve([(244, -2), (244, 8), (238, 11), (236, -2)], *C, dark, 200); plate(circle(*C, 204, 200), -30, -14, yel, .5, [circle(*C, 116, 128)]); revolve([(120, -16), (119, -6), (114, -2), (108, -6), (107, -26)], *C, chrome, 160); plate(circle(*C, 112, 96), -34, -24, blk, .5)
    for x, y, r in G: revolve([(r + 16, -2), (r + 16, 10), (r + 11, 19), (r + 4, 21), (r, 14), (r - 2, -24)], x, y, chrome, 160); revolve([(r + 20, -2), (r + 20, 5), (r + 15, 8)], x, y, dark, 120)
    x, y, r = WR; revolve([(r + 20, -2), (r + 20, 12), (r + 14, 24), (r + 5, 27), (r, 18), (r - 2, -30)], x, y, gold, 200); revolve([(r + 26, -2), (r + 26, 6), (r + 18, 9)], x, y, dark, 160)
    for q in SL + [PL, TOP]: cx = sum(p[0] for p in q) / len(q); cy = sum(p[1] for p in q) / len(q); plate([(cx + (p[0] - cx) * 1.03 + (6 if p[0] > cx else -6), cy + (p[1] - cy) * 1.0 + (6 if p[1] > cy else -6)) for p in q], -2, 8, dark, 3, [q])
    # 红色饰条和缝线
    for sd in (-1, 1): bx = 957; rod([(bx + sd * 262, 560, 2), (bx + sd * 300, 590, 2), (bx + sd * 350, 591, 2), (bx + sd * 366, 591, 2)], 3.2, red, 4, smooth=False)
    for i in range(46): x = 600 + i * 16; rod([(x, 662, 1), (x + 9, 660, 3), (x + 10, 662, 1)], 1.3, stitch, 2)
    for x, y in ((520, 120), (1310, 120), (1310, 480), (640, 578), (1276, 578), (270, 360)): bolt(x, y, 0, 7, chrome, blk)
    for x, y, r in ((449, 128, 30), (216, 568, 30), (1348, 128, 30), (1744, 268, 25), (1701, 521, 0)):
        if r: plate(circle(x, y, r, 48), -4, 5, blk, 1.5)
    area(600, -950, 900, 1100, 1700, '#ffffff', (800, 320, 0)); area(2700, 100, 800, 600, 900, '#cfe0ff', (1450, 340, 0)); area(960, 1400, 500, 1500, 200, '#ffc26a', (960, 560, 0), 160); a = shoot('frame', True); finish(a, 'frame.webp', 1.05, .16, 9, .95, 0, .003, 1.08, 1.08, quality=90)
    # 圆窗里的外景：夜里的赛道旁，灯带和看台
    W, H = 420, 420; s = start(W, H, 96, '#0a1020', .5, view=1); eye((0, -12, 2.2), (0, 40, 5.0), 48); asp = mat('asp', '#15181d', 0, .32, .3, 3); plate([(-9000, -20000), (9000, -20000), (9000, 2000), (-9000, 2000)], -2, 0, asp, .1)
    for i in range(14): y_ = 6 + i * 6; [rod([(sd * 900, -y_ * 100, 0), (sd * 900, -y_ * 100, 520), (sd * 560, -y_ * 100, 560)], 7, mat('pole', '#2b3038', .8, .4), 2, smooth=False) for sd in (-1, 1)]; [plate([(sd * 700 - 90, -y_ * 100 - 14), (sd * 700 + 90, -y_ * 100 - 14), (sd * 700 + 90, -y_ * 100 + 14), (sd * 700 - 90, -y_ * 100 + 14)], 540, 548, glow('lamp', '#ffd9a0', 26), .5) for sd in (-1, 1)]
    for sd in (-1, 1): plate([(sd * 1100 - 40, -9000), (sd * 1100 + 40, -9000), (sd * 1100 + 40, -300), (sd * 1100 - 40, -300)], 0, 90, mat('wall', '#9aa2ab', .1, .6), 2); rod([(sd * 1050, -300, 60), (sd * 1050, -9000, 60)], 4, glow('strip', '#ff3524' if sd < 0 else '#2f8bff', 8), 2, smooth=False)
    area(0, -4000, 2600, 3000, 9000, '#30508a', (0, -4000, 0)); a = shoot('out'); finish(a, 'scene.webp', 1.2, .5, 8, .8, .3, .006, 1.1, 1.05, quality=86)
