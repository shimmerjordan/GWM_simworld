"""霓虹：雨夜的城市、霓虹灯管表圈、湿路面。整幅都是外景，表盘浮在上面。"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from kit import *

ONLY = [a for a in ARGS if a in ('scene', 'frame', 'props')] or ['scene', 'frame', 'props']


def windows(name, wall, lit, sx=3.2, sz=2.4, dens=.17, power=2.6):
    """外墙：一格一格的窗户，随机亮着"""
    m = mat(name, wall, .3, .4, .1, 4); nt = m.node_tree; N, L = nt.nodes.new, nt.links.new; b = next(q for q in nt.nodes if q.type == 'BSDF_PRINCIPLED'); g = N('ShaderNodeNewGeometry'); sp = N('ShaderNodeSeparateXYZ'); L(g.outputs['Position'], sp.inputs[0]); ad = N('ShaderNodeMath'); ad.operation = 'ADD'; L(sp.outputs[0], ad.inputs[0]); L(sp.outputs[1], ad.inputs[1])
    cx = N('ShaderNodeCombineXYZ'); mu = N('ShaderNodeMath'); mu.operation = 'MULTIPLY'; mu.inputs[1].default_value = sx; mz = N('ShaderNodeMath'); mz.operation = 'MULTIPLY'; mz.inputs[1].default_value = sz; L(ad.outputs[0], mu.inputs[0]); L(sp.outputs[2], mz.inputs[0]); fl = [N('ShaderNodeMath') for _ in range(4)]
    for k, (n, src) in enumerate(((fl[0], mu), (fl[1], mz))): n.operation = 'FLOOR'; L(src.outputs[0], n.inputs[0]); L(n.outputs[0], cx.inputs[k])
    for n, src in ((fl[2], mu), (fl[3], mz)): n.operation = 'FRACT'; L(src.outputs[0], n.inputs[0])
    wn = N('ShaderNodeTexWhiteNoise'); L(cx.outputs[0], wn.inputs['Vector']); on = N('ShaderNodeMath'); on.operation = 'LESS_THAN'; on.inputs[1].default_value = dens; L(wn.outputs['Value'], on.inputs[0]); acc = on
    for n, lo, hi in ((fl[2], .18, .82), (fl[3], .25, .78)):
        for op, v in (('GREATER_THAN', lo), ('LESS_THAN', hi)): c = N('ShaderNodeMath'); c.operation = op; c.inputs[1].default_value = v; L(n.outputs[0], c.inputs[0]); q = N('ShaderNodeMath'); q.operation = 'MULTIPLY'; L(acc.outputs[0], q.inputs[0]); L(c.outputs[0], q.inputs[1]); acc = q
    pw = N('ShaderNodeMath'); pw.operation = 'MULTIPLY'; pw.inputs[1].default_value = power; L(acc.outputs[0], pw.inputs[0]); L(pw.outputs[0], b.inputs['Emission Strength']); rp = N('ShaderNodeValToRGB'); L(wn.outputs['Color'], rp.inputs[0]); rp.color_ramp.elements[0].color = (*lin(lit[0]), 1); rp.color_ramp.elements[1].color = (*lin(lit[1]), 1); L(rp.outputs[0], b.inputs['Emission Color']); return m


def tower(x, y, w, d, h, m): bm = bmesh.new(); bmesh.ops.create_cube(bm, size=1); return link(bm, 'tower', m, False, loc=(x, y, h / 2), scale=(w, d, h))


if 'scene' in ONLY:
    W, H = 1920, 720; s = start(W, H, 100, '#0a0620', .9, view=1); eye((0, -14, 2.6), (0, 40, 1.62), 78); random.seed(11)
    ms = [windows('w1', '#0b0d1c', ('#4fd8ff', '#9ab4ff')), windows('w2', '#120b1e', ('#ff5fc8', '#ffb46a'), 2.6, 2.2, .12), windows('w3', '#0a1020', ('#7f9cff', '#ffd9a0'), 3.6, 2.6, .15, 2.2)]; sg = [glow('s' + str(i), c, 13) for i, c in enumerate(('#ff2fae', '#21e0ff', '#9a5bff', '#ffcf3a'))]
    for i in range(210):
        y = random.uniform(18, 170); sd = random.choice([-1, 1]); x = sd * random.uniform(9 + y * .05, 26 + y * .75); w = random.uniform(3.5, 8); h = random.uniform(5, 17) * (1.5 if y > 60 else .62) * (1.5 if random.random() > .88 else 1); tower(x, y, w, random.uniform(4, 8), h, random.choice(ms))
        if random.random() > .72 and y < 95: t = random.choice([0, 1]); a, b_ = (.35, random.uniform(2, 4.5)) if t else (random.uniform(1.4, 2.8), .5); tower(x - sd * (w / 2 + .1), y - 4.2, a, .15, b_, random.choice(sg)).location.z = random.uniform(3, max(3.5, h * .7))
        if random.random() > .8: tower(x, y - 3, w * .98, .1, .16, random.choice(sg)).location.z = h
    for i in range(34): y = random.uniform(120, 230); tower(random.uniform(-26, 26), y, random.uniform(4, 9), 6, random.uniform(5, 13) * (1.9 if random.random() > .75 else 1), random.choice(ms))
    fl = mat('wet', '#0b0d18', .2, .10, .35, 1.4, coat=.6); plate([(-20000, -20000), (20000, -20000), (20000, 3000), (-20000, 3000)], -2, 0, fl, .1); fogged('#3a1a63', 95, .55); a = shoot('out', True)
    yy, xx = np.mgrid[0:H, 0:W]; v = yy / H; u = xx / W - .5; sky = np.stack([np.interp(v, [0, .26, .47], [lin(k)[i] for k in ('#0b0724', '#2a1158', '#7a2a86')]) for i in range(3)], -1); cl = noise(H, W, 7, 4, 6); sky = sky * (.7 + .7 * cl[..., None]); hz = np.exp(-((v - .47) / .09) ** 2)[..., None]; sky = sky + np.array(lin('#ff5fae')) * hz * .22 * np.exp(-(u / .34) ** 2)[..., None]; img = a[..., :3] * (1 - hz * .35) + sky * (1 - a[..., 3:4]) + np.array(lin('#a03a9e')) * hz * a[..., 3:4] * .22
    rain = np.zeros((H, W)); r = np.random.default_rng(3)
    for _ in range(900): x, y, l = r.integers(0, W), r.integers(0, H - 60), r.integers(14, 46); rain[y:y + l, x] += r.uniform(.02, .07)
    img = img + rain[..., None] * np.array(lin('#b9d4ff')); finish(np.concatenate([img, np.ones((H, W, 1))], -1), 'scene.webp', 1.05, .55, 8, .8, .45, .006, 1.1, 1.05, quality=84)

if 'frame' in ONLY:
    s = start(1920, 720, 170, '#0a0a1c', .9, '#5a5aa8'); gl = mat('gl', '#04050e', .2, .22, coat=.6); body = mat('body', '#14162a', .7, .38, .08, 20, wear=.4, wearc='#6f78b8'); cy, pk, vi = glow('cy', '#27e6ff', 9), glow('pk', '#ff2fb4', 9), glow('vi', '#8a5bff', 7); tube = mat('tube', '#8fdcff', 0, .05, trans=1, coat=1)
    for cx, c1, c2 in ((CL, cy, vi), (CR, pk, cy)):
        plate(circle(cx, CY, 206, 200), -30, -6, gl, 2); revolve([(222, -20), (222, -2), (218, 5), (210, 7), (205, 3), (204, -20)], cx, CY, body, 200)
        for r, w, m, a0, a1 in ((214, 3.2, c1, 0, 360), (196, 1.6, c2, 132, 408), (120, 2.6, c2, 0, 360), (108, 1.2, c1, 20, 160), (108, 1.2, c1, 200, 340)): p = circle(cx, CY, r, 140, a0, a1); rod([(x, y, 9) for x, y in p], w, m, 5, a1 - a0 >= 360, False)
        for a in range(0, 360, 30): t = math.radians(a); bolt(cx + 230 * math.cos(t), CY + 230 * math.sin(t), -2, 4, body)
    TOP = rounded([(548, 40), (1224, 40), (1190, 112), (582, 112)], 10); plate(TOP, -12, 0, gl, 3); rod([(p[0], p[1], 3) for p in TOP], 1.8, vi, 4, True, False)
    for x0, x1, m in ((262, 640, cy), (668, 1246, vi), (1274, 1652, pk)): q = rounded([(x0, 598), (x1, 598), (x1, 640), (x0, 640)], 12); plate(q, -12, 0, gl, 3); rod([(p[0], p[1], 3) for p in q], 1.5, m, 4, True, False)
    for x, y, r in ((449, 128, 33), (216, 568, 29), (1348, 128, 33), (1744, 268, 25), (1701, 521, 31)): plate(circle(x, y, r, 48), -4, 9, gl, 2); rod([(p[0], p[1], 9) for p in circle(x, y, r, 48)], 1.2, vi, 3, True, False)
    for sd in (0, 1):                                    # 电路走线
        fx = (lambda x: x) if not sd else (lambda x: 1914 - x)
        for k in range(5): rod([(fx(120), 200 + k * 16, 0), (fx(150 + k * 5), 200 + k * 16, 0), (fx(176 + k * 4), 226 + k * 12, 0)], .9, vi, 2, smooth=False); plate(circle(fx(178 + k * 4), 228 + k * 12, 2.6, 12), 0, 2, cy, .3)
    area(600, -900, 900, 1000, 900, '#b9b4ff', (760, 330, 0)); area(2700, 200, 800, 600, 600, '#ff9ae0', (1400, 380, 0)); a = shoot('frame', True); finish(a, 'frame.webp', 1.15, .7, 8, .9, 0, 0, 1.08, 1.05, quality=90)

if 'props' in ONLY:
    def lamp(c): return lambda: (rod([(0, 0, 0), (0, 0, 150), (26, 0, 178), (66, 0, 180)], 3.4, mat('pole', '#2a2d4a', .7, .4), 4), plate([(36, -8), (84, -8), (84, 8), (36, 8)], 172, 177, glow('l' + c, c, 3), 1))
    def sign(c, d): return lambda: (rod([(0, 0, 0), (0, 0, 120)], 4, mat('pole', '#2a2d4a', .7, .4), 4), [rod([(p[0] * k, 0, 128 + p[1] * k) for p in ((-44, -34), (44, -34), (44, 34), (-44, 34))], w, glow('n' + q, q, 2.2), 4, True, False) for k, w, q in ((1, 3.4, c), (.78, 1.8, d))], [rod([(x - 14, 0, 112), (x + 6, 0, 128), (x - 14, 0, 144)], 4, glow('n' + d, d, 2.2), 4, smooth=False) for x in (-14, 14)])
    def tree():
        rod([(0, 0, 0), (4, 0, 80)], 5, mat('tk', '#2a2440', 0, .8), 4); random.seed(8); lump(mat('lv', '#3a2a78', 0, .8, .5, 12, vary=.5), .5, (.03, 0, 1.2), (1, .9, 1.1), .35, 2.6, 5); [ball(random.uniform(-44, 44), 42, random.uniform(82, 160), 2.6, glow('dot', '#ff7fd6', 3), seg=8) for _ in range(26)]
    sprites([lamp('#4fdcff'), sign('#ff2fb4', '#4fe3ff'), sign('#21e0ff', '#ffcf3a'), tree], 256, 64, '#5a4fa0', .9, '#ff9ae0', 1.4, 60, 30, 1.2, 1.1)
