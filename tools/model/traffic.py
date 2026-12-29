"""周围的车：一辆普通轿车、一辆厢式货车。先搭粗框，再细分成曲面，轮拱用圆柱挖出来。

坐标同 shape.py：x 向右，y 向前，z 向上，单位米。外形是自己画的，不像任何一款车。
"""
import math
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import bmesh
import bpy
import numpy as np
from mathutils import Vector
from mathutils.bvhtree import BVHTree

import shape

NAMES = ['paint', 'glass', 'black']


def cage(name, rings, glass, crease):
    """rings：从车尾到车头，每圈是右半边从底到顶的点 (x, y, z)。glass(i, j) 说第 i 段第 j 条是不是玻璃"""
    m = len(rings[0]); full = [[(-x, y, z) for x, y, z in r[1:-1]][::-1] for r in rings]
    bm = bmesh.new(); V = []
    for r, l in zip(rings, full): V.append([bm.verts.new(p) for p in r] + [bm.verts.new(p) for p in l])
    n = len(V[0]); cl = bm.edges.layers.float.new('crease_edge')
    seg = lambda j: j if j < m - 1 else n - 1 - j                       # 左右两边同一条带同一个号
    for i in range(len(V) - 1):
        for j in range(n):
            k = (j + 1) % n; f = bm.faces.new((V[i][j], V[i][k], V[i + 1][k], V[i + 1][j])); f.material_index = 1 if glass(i, seg(j)) else 0
    for r in (V[0], V[-1]):
        f = bm.faces.new(r if r is V[-1] else r[::-1]); f.material_index = 0
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    for e in bm.edges:
        a = [f.material_index for f in e.link_faces]
        e[cl] = .92 if len(set(a)) > 1 else crease(e)
    me = bpy.data.meshes.new(name); bm.to_mesh(me); bm.free(); ob = bpy.data.objects.new(name, me); bpy.context.collection.objects.link(ob)
    for k in NAMES: me.materials.append(bpy.data.materials.get(k) or bpy.data.materials.new(k))
    s = ob.modifiers.new('s', 'SUBSURF'); s.levels = s.render_levels = 2
    return ob


def drill(ob, y, r, w):
    """挖轮拱"""
    bpy.ops.mesh.primitive_cylinder_add(vertices=36, radius=r, depth=w * 2 + .4, location=(0, y, .335), rotation=(0, math.pi / 2, 0)); c = bpy.context.object
    for k in NAMES: c.data.materials.append(bpy.data.materials[k])
    for f in c.data.polygons: f.material_index = 2
    b = ob.modifiers.new('b', 'BOOLEAN'); b.operation = 'DIFFERENCE'; b.object = c; b.solver = 'EXACT'; c.hide_render = True
    return c


def bake(part, ob, extra=(), deg=38, keep=.5):
    d = ob.modifiers.new('d', 'DECIMATE'); d.ratio = keep
    dg = bpy.context.evaluated_depsgraph_get(); ev = ob.evaluated_get(dg); me = ev.to_mesh(); me.calc_loop_triangles()
    P = np.array([v.co[:] for v in me.vertices]); by = {}
    for t in me.loop_triangles: by.setdefault(NAMES[t.material_index], []).append(tuple(t.vertices))
    # 法线按整车一起算，玻璃和车漆的接缝才不会断
    for mat, F in by.items():
        F = np.array(F); tri = P[F]; shape.flat_or(part, mat, P, F, np.cross(tri[:, 1] - tri[:, 0], tri[:, 2] - tri[:, 0]), deg)
    tree = BVHTree.FromPolygons([tuple(p) for p in P], [tuple(t.vertices) for t in me.loop_triangles]); ev.to_mesh_clear()
    for o in (ob,) + tuple(extra): bpy.data.objects.remove(o, do_unlink=True)
    return tree


def strip(part, mat, tree, xs, z, h, d, out=.010):
    """贴着车头（d=1）或车尾（d=-1）表面的一条灯。z、h 可以随 x 变"""
    R = []
    for x in xs:
        zz = z(x) if callable(z) else z; hh = h(x) if callable(h) else h; q = []
        for k, o in ((-1, -.02), (-1, out * .6), (-.6, out), (.6, out), (1, out * .6), (1, -.02)):
            p = tree.ray_cast(Vector((x, d * 6, zz + k * hh / 2)), Vector((0, -d, 0)))[0]
            if p is None: p = Vector((x, d * 2.2, zz + k * hh / 2))
            q.append((x, p.y + d * o, zz + k * hh / 2))
        R.append(q)
    shape.loft(part, mat, R, smooth=30)


def wheels(part, ys, x, r=.335, w=.115):
    for s in (1, -1):
        for y in ys:
            shape.spin(part, 'rubber', [(s * a, b) for a, b in ((-w, .001), (-w, r - .02), (-w + .02, r), (w - .02, r), (w, r - .025), (w, r - .105))], 24, (s * (x - w), y, r))
            shape.spin(part, 'rim', [(s * (w - .004), r - .11), (s * (w - .012), r - .135), (s * (w - .045), r - .15), (s * (w - .03), .05), (s * (w - .02), .001)], 20, (s * (x - w), y, r), deg=25)


def sedan():
    # 每站：y、半宽、底、腰线高、车顶（或机盖、后备箱盖）高、顶边半宽
    S = [(-2.36, .70, .36, .86, .93, .60), (-2.28, .84, .27, .93, 1.02, .70), (-1.92, .905, .21, .955, 1.075, .72), (-1.30, .925, .19, .965, 1.355, .60), (-.62, .93, .18, .955, 1.455, .585), (.05, .93, .18, .940, 1.435, .585), (.62, .925, .18, .925, 1.215, .63), (1.10, .915, .19, .905, .985, .70), (1.75, .895, .20, .860, .915, .70), (2.16, .83, .25, .770, .815, .64), (2.32, .66, .33, .660, .690, .50)]
    R = []
    for y, w, a, b, t, e in S:
        k = min(1, max(0, (t - b - .06) / .25))                          # 有车窗的那几站，腰线以上往里收
        R.append([(0, y, a), (w * .86, y, a), (w * .985, y, a + .10), (w * 1.005, y, (a + b) / 2 + .02), (w * .985, y, b - .05), (w * (.965 - .02 * k), y, b + .005), (e + .035 * k + .02, y, t - .035 - .02 * k), (e * .72, y, t), (0, y, t + .014)])
    # 段：0–9；条：0 底 … 4 腰线下 5 侧窗 6 顶边 7 顶
    glass = lambda i, j: (2 <= i <= 6 and j == 5) or (i in (1, 2) and j in (6, 7)) and i == 2 or (i in (5, 6) and j in (6, 7))
    ob = cage('sedan', R, glass, lambda e: .45 if abs(e.verts[0].co.z - e.verts[1].co.z) < .06 and .7 < e.verts[0].co.z < 1.0 and abs(e.verts[0].co.y - e.verts[1].co.y) > .1 and abs(e.verts[0].co.x) > .5 else .0)
    c = [drill(ob, y, .385, 1.0) for y in (-1.40, 1.42)]
    T = bake('other', ob, c)
    shape.box('other', 'black', (0, -.0, .33), (1.50, 2.3, .20), .02)
    wheels('other', (-1.40, 1.42), .915)
    for s in (1, -1):
        shape.box('other', 'black', (s * .955, .66, .985), (.17, .10, .085), .03, shape.rotz(-s * .1))
        strip('other', 'drl', T, [s * x for x in np.linspace(.40, .80, 7)], lambda x: .690 + .05 * abs(x), .026, 1)
        strip('other', 'low', T, [s * x for x in np.linspace(.50, .78, 5)], lambda x: .640 + .05 * abs(x), .046, 1, .006)
    strip('other', 'black', T, np.linspace(-.46, .46, 7), .440, .11, 1)
    strip('other', 'tail', T, np.linspace(-.80, .80, 13), lambda x: .815 - .02 * abs(x), lambda x: .034 + .05 * abs(x) ** 2, -1)      # 贯穿尾灯
    strip('other', 'black', T, np.linspace(-.60, .60, 7), .430, .13, -1)
    strip('other', 'black', T, np.linspace(-.24, .24, 3), .640, .11, -1, .004)
    shape.box('other', 'brake', (0, -1.60, 1.232), (.34, .03, .020), .005, shape.rotx(.5))


def truck():
    P = 'truck'
    shape.box(P, 'trim', (0, -1.0, .78), (.90, 7.0, .22), .03)
    shape.box(P, 'paint', (0, -1.55, 2.14), (2.34, 5.75, 2.36), .05)     # 货厢
    for z in (1.02, 3.27): shape.box(P, 'trim', (0, -1.55, z), (2.38, 5.79, .07), .02)
    for x in (-.585, .0, .585): shape.box(P, 'trim', (x, -4.435, 2.14), (.030, .03, 2.2), .008)
    S = [(1.52, 1.10, .62, 2.46, 1.02), (1.66, 1.13, .58, 2.58, 1.04), (2.50, 1.14, .54, 2.60, 1.04), (2.98, 1.13, .50, 2.36, 1.00), (3.22, 1.10, .50, 1.56, 1.04), (3.31, 1.04, .54, 1.30, 1.00)]
    R = [[(0, y, a), (w * .95, y, a), (w, y, a + .12), (w, y, 1.10), (w, y, 1.44 if t > 1.6 else t - .06), (w * .985, y, 1.52 if t > 1.6 else t - .03), (e, y, t - .05), (e * .8, y, t), (0, y, t + .01)] for y, w, a, t, e in S]
    ob = cage('cab', R, lambda i, j: (j == 5 and i in (1, 2)) or (i == 3 and j in (6, 7)), lambda e: .55)
    c = [drill(ob, 2.45, .56, 1.3)]; bake(P, ob, c)
    for s in (1, -1):
        for y, d in ((2.45, 1), (-2.9, 1), (-3.85, 1)):
            shape.spin(P, 'rubber', [(s * a, b) for a, b in ((-.15, .001), (-.15, .46), (-.12, .49), (.12, .49), (.15, .46), (.15, .30))], 22, (s * .98, y, .49)); shape.spin(P, 'rim', [(s * .145, .30), (s * .12, .27), (s * .06, .10), (s * .09, .001)], 18, (s * .98, y, .49), deg=25)
        shape.box(P, 'black', (s * 1.30, 2.95, 2.02), (.16, .09, .42), .03); shape.box(P, 'drl', (s * .80, 3.30, .92), (.34, .05, .10), .02); shape.box(P, 'tail', (s * .92, -4.47, .86), (.34, .05, .12), .015); shape.box(P, 'trim', (s * 1.10, -.4, .66), (.05, 3.6, .30), .02)
    shape.box(P, 'brake', (0, -4.47, 3.18), (.5, .03, .03), .006); shape.box(P, 'black', (0, 3.30, .68), (2.0, .08, .26), .03); shape.box(P, 'black', (0, -4.46, .62), (2.1, .07, .14), .02)


def shade(V, F, reach=1.1, N=44):
    """每个顶点朝外看，被自己和地面挡住多少"""
    tree = BVHTree.FromPolygons([tuple(p) for p in V[0]], [tuple(int(i) for i in f) for f in F]); i = np.arange(N) + .5; ph = np.arccos(1 - 2 * i / N); th = math.pi * (1 + 5 ** .5) * i
    D = np.stack([np.cos(th) * np.sin(ph), np.sin(th) * np.sin(ph), np.cos(ph)], -1); out = np.zeros(len(V[0]))
    for a, (p, n) in enumerate(zip(V[0], V[1])):
        got = tot = 0.; o = Vector(p + n * .008)
        for d in D:
            c = float(n @ d)
            if c < .08: continue
            tot += c
            if d[2] < 0 and o.z / -d[2] < reach: got += c * .4; continue
            h = tree.ray_cast(o, Vector(d), reach)
            if h[0] is not None: got += c * (1 - h[3] / reach * .8)
        out[a] = 1 - got / max(tot, 1e-6)
    return out


def main(path):
    import pack
    for o in list(bpy.data.objects): bpy.data.objects.remove(o, do_unlink=True)
    sedan(); truck(); mesh = []
    for part, k in (('other', 1.), ('truck', .5)):                       # 坐标存成 16 位，最远 3.27 米，货车缩一半存
        L = [(m, np.concatenate(b[0]), np.concatenate(b[1]), np.concatenate(b[2])) for (p, m), b in shape.buckets.items() if p == part]; F, c = [], 0
        for _, v, n, f in L: F.append(f + c); c += len(v)
        V = np.concatenate([q[1] for q in L]); N = np.concatenate([q[2] for q in L]); N /= np.maximum(np.linalg.norm(N, axis=1, keepdims=True), 1e-9)
        if not (np.isfinite(V).all() and np.isfinite(N).all()): raise SystemExit('顶点里有无效数字')      # 射线碰到无效数字会死循环
        ao = shade((V, N), np.concatenate(F)); c = 0
        for m, v, n, f in L: mesh.append((part, m, np.stack([v[:, 0], v[:, 2], -v[:, 1]], -1) * k, np.stack([n[:, 0], n[:, 2], -n[:, 1]], -1), ao[c:c + len(v)], None, f)); c += len(v)
    pack.write(path, mesh, {'scale': {'other': 1, 'truck': 2}})


if __name__ == '__main__':
    main(sys.argv[sys.argv.index('--') + 1])
