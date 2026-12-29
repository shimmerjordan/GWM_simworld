"""复古：胡桃木、镀铬表圈、奶油色表盘、皮革缝线，窗外是傍晚的海边。"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from kit import *

ONLY = [a for a in ARGS if a in ('scene', 'frame', 'props')] or ['scene', 'frame', 'props']
if 'scene' in ONLY:
    W, H = 1000, 470; s = start(W, H, 100, '#7d8fc0', .7, view=1); eye((0, -13, 3.0), (0, 40, 3.2), 50); random.seed(3); n = 240; Y, X = np.mgrid[0:n, 0:n]; x = X / (n - 1) * 2 - 1; y = Y / (n - 1); r1, r2 = noise(n, n, 5, 8, 5), noise(n, n, 9, 18, 5); cl = smooth(.28, .55, -x + .22 * (r1 - .5)) * smooth(.12, .4, y)
    h = -1.2 * smooth(.02, .20, x) + cl * (6 + 13 * r1 * smooth(.2, .8, y)) + .4 * r2; c0, c1, c2 = np.array(lin('#8f8a4c')), np.array(lin('#b5895a')), np.array(lin('#d9bb86')); t = smooth(.4, .6, r2)[..., None]; sl = smooth(-.05, .06, x)[..., None]; col = (c0 * (1 - t) + c1 * t) * (1 - sl) + c2 * sl; terrain(h, -70, 70, -6, 150, vcol('land', .95, .5, 1.5), colors=col)
    sea = mat('sea', '#1f5268', 0, .12, .55, 1.1, stretch=(1, 3.5, 1), coat=.3); plate([(200, -60000), (60000, -60000), (60000, 3000), (200, 3000)], -60, -50, sea, .1); sun(38, 7, 5.5, '#ffb46a', 1.5); fogged('#ffb98a', 420, .8); a = shoot('out', True)
    yy, xx = np.mgrid[0:H, 0:W]; v = yy / H; u = xx / W; sky = np.stack([np.interp(v, [0, .22, .40, .50], [lin(k)[i] for k in ('#38507f', '#a8728c', '#f7a067', '#ffd694')]) for i in range(3)], -1); d = np.hypot((u - .80) * W / H, v - .40); sky = sky + np.array(lin('#ffcf8a')) * np.exp(-(d / .22) ** 2)[..., None] * .8; sn = smooth(.056, .050, d)[..., None]; sky = sky * (1 - sn) + np.array([2.6, 1.9, 1.0]) * sn
    c = noise(H, W * 3, 7, 6, 6)[:, :W]; b = smooth(.52, .72, c) * smooth(.02, .12, v) * smooth(.46, .30, v); sky = sky * (1 - b[..., None] * .5) + np.array(lin('#ff9f86')) * b[..., None] * .62; finish(np.concatenate([a[..., :3] + sky * (1 - a[..., 3:4]), np.ones((H, W, 1))], -1), 'scene.webp', 1.0, .22, 16, .9, .16, .012, 1.05, 1.04, quality=86)
if 'frame' in ONLY:
    s = start(1920, 720, 180, '#1a140f', 1.0, '#c9c0b4'); wood = mat('wood', '#5b2f17', 0, .30, .05, 1.0, coat=.55); nt = wood.node_tree; b = next(q for q in nt.nodes if q.type == 'BSDF_PRINCIPLED'); N, L = nt.nodes.new, nt.links.new; tc = N('ShaderNodeTexCoord'); mp = N('ShaderNodeMapping'); mp.inputs['Scale'].default_value = (.10, 1., 1); L(tc.outputs['Object'], mp.inputs[0])
    ns = N('ShaderNodeTexNoise'); ns.inputs['Scale'].default_value = 1.1; ns.inputs['Detail'].default_value = 3; L(mp.outputs[0], ns.inputs['Vector']); fac = lambda q: next(o for o in q.outputs if o.name in ('Fac', 'Factor', 'Height')); mu = N('ShaderNodeMath'); mu.operation = 'MULTIPLY'; mu.inputs[1].default_value = 22; L(fac(ns), mu.inputs[0]); sn = N('ShaderNodeMath'); sn.operation = 'SINE'; L(mu.outputs[0], sn.inputs[0]); fi = N('ShaderNodeTexNoise'); fi.inputs['Scale'].default_value = 34; fi.inputs['Detail'].default_value = 5; L(mp.outputs[0], fi.inputs['Vector'])
    ma = N('ShaderNodeMath'); ma.operation = 'MULTIPLY_ADD'; ma.inputs[1].default_value = .15; L(sn.outputs[0], ma.inputs[0]); L(fac(fi), ma.inputs[2]); rp = N('ShaderNodeValToRGB'); e = rp.color_ramp.elements; e[0].position = .22; e[1].position = .80; e[0].color = (*lin('#33170c'), 1); e[1].color = (*lin('#7a3f1e'), 1); L(ma.outputs[0], rp.inputs[0]); L(rp.outputs[0], b.inputs['Base Color'])
    chrome = mat('chrome', '#d6d9dc', 1, .09, .02, 40); cream = mat('cream', '#efe2c2', 0, .5, .04, 60, coat=.3, vary=.06); blk = mat('blk', '#0c0a08', .1, .45); lea = mat('lea', '#2a1710', 0, .55, .5, 34, coat=.1, vary=.2); thr = mat('thr', '#d8b57e', 0, .8); brass = mat('brass', '#c79a4a', 1, .22, .05, 40)
    WIN = rounded([(612, 146), (1302, 146), (1316, 356), (1302, 566), (612, 566), (598, 356)], 34); SL = [rounded([(x0, 600), (x1, 600), (x1, 638), (x0, 638)], 10) for x0, x1 in ((280, 640), (668, 1246), (1274, 1634))]; TOP = rounded([(552, 46), (1222, 46), (1222, 108), (552, 108)], 26)
    plate([(0, 0), (1920, 0), (1920, 592), (0, 592)], -30, 0, wood, 1, [WIN, circle(CL, CY, 192, 160), circle(CR, CY, 192, 160), TOP]); plate([(0, 588), (1920, 588), (1920, 720), (0, 720)], -30, 5, lea, 4, SL); plate([(540, 40), (1234, 40), (1234, 114), (540, 114)], -46, -26, blk, .5); plate([(270, 592), (1644, 592), (1644, 650), (270, 650)], -46, -24, blk, .5); rod([(60, 590, 4), (1860, 590, 4)], 4, chrome, 6, smooth=False)
    for i in range(110): x = 70 + i * 16.3; rod([(x, 654, 4), (x + 5, 652.5, 7.5), (x + 10.5, 654, 4)], 1.7, thr, 3)
    ring = lambda q, w, z=3: rod([(p[0], p[1], z) for p in q], w, chrome, 8, True, False); ring(WIN, 8, 4); ring(TOP, 3.4); [ring(q, 2.4, 6) for q in SL]
    for cx in (CL, CR):
        revolve([(226, -2), (226, 8), (221, 20), (211, 27), (201, 24), (195, 14), (191, 2), (190, -30)], cx, CY, chrome, 220); plate(circle(cx, CY, 191, 160), -34, -14, cream, .5); revolve([(190, -6), (188, -2), (185, -8), (184, -14)], cx, CY, brass, 160)
        revolve([(118, -15), (117, -7), (113, -4), (109, -7), (107, -15)], cx, CY, chrome, 160); plate(circle(cx, CY, 109, 96), -20, -13.5, blk, .3)
    for x, y in ((160, 110), (1754, 110), (120, 545), (1794, 545)): bolt(x, y, 0, 7, brass, blk)
    for x, y, r in ((449, 128, 31), (216, 568, 28), (1348, 128, 31), (1744, 268, 24), (1701, 521, 30)): revolve([(r + 6, -2), (r + 6, 5), (r + 2, 9), (r - 1, 5), (r - 2, -4)], x, y, chrome, 64); plate(circle(x, y, r, 48), -4, 4, blk, .5)
    area(600, -950, 900, 1100, 1700, '#fff0da', (800, 320, 0)); area(2700, 100, 800, 600, 700, '#ffd2a0', (1450, 340, 0)); area(960, 1500, 600, 1600, 160, '#ffb070', (960, 560, 0), 200); a = shoot('frame', True); finish(a, 'frame.webp', 1.0, .10, 9, .95, 0, .004, 1.04, 1.06, quality=90)
if 'props' in ONLY:
    def palm(f):
        def g():
            tk, lf = mat('tk', '#8a6a48', 0, .9, .8, 14, stretch=(1, 1, 5)), mat('lf', '#5f7a3a', 0, .7, .2, 10, vary=.4); p = [(0, 0, 0), (6 * f, 0, 50), (18 * f, 0, 100), (36 * f, 0, 146)]; rod(p, 5, tk, 4, taper=[1.4, 1, .85, .8]); random.seed(2)
            for i in range(15): a = i * 2.4; l = random.uniform(48, 66); u = random.uniform(.1, 1.); q = [(36 * f + math.cos(a) * l * t, math.sin(a) * l * t, 146 + 34 * u * math.sin(t * 2.2) - 46 * t * t * (1.2 - u)) for t in np.linspace(0, 1, 9)]; rod(q, 5, lf, 1, taper=[.5, .9, 1.2, 1.3, 1.2, 1, .8, .5, .1])
        return g
    def rail(): w = mat('w', '#efe6d4', 0, .6); [rod([(x, 0, 0), (x, 0, 44)], 5, w, 3, smooth=False) for x in (-66, 0, 66)]; [rod([(-96, 0, z), (96, 0, z)], 3.4, w, 3, smooth=False) for z in (24, 40)]
    def agave(): m = mat('ag', '#7f9a74', 0, .6, .1, vary=.3); random.seed(6); [rod([(0, 0, 4), (math.cos(a) * 34, math.sin(a) * 34, 40 * e), (math.cos(a) * 66, math.sin(a) * 66, 58 * e)], 7, m, 2, taper=[1, 1, .1]) for a, e in ((i * 2.4, random.uniform(.5, 1.6)) for i in range(16))]
    sprites([palm(1), palm(-1), rail, agave], 256, 64, '#a8a6c0', .9, '#ffbe80', 3.8, 45, 22, 1.0, 1.05)
