/* 会动的背景：一张画，加一张小图（写着每一处的远近、会不会飘、灯在哪、哪里是湿地面），在显卡上让它动起来。
   镜头慢慢移，近的比远的移得多；头发衣角跟着车速飘；灯会闪；另外每个主题自己加雨、火花、光带。
   主题里写 wall: {...}，stage.js 管开关。显卡画布用不了的机器上，底下那张不动的画还在。
   画不用推移、整片都是自己算的主题写 own: true，fx 只收一个屏上的位置。far 是显卡上真正用的远景（pic 留给动不起来的时候垫底），top 是带透明的前景，tile 是能一直重复下去的图（边长 2 的整数次方，在 uGlow 里读），move 是往后退的景物。
   写了 wall.world 的主题自己画一个立体的小世界，见 world.js：world(gl, 画布) 交回 {draw(D, dt, S, t), drop(), ready()}。它要深度，有的还要抗锯齿，
   所以另开一张画布盖在上面，换主题时扔掉。size 是固定的 [宽, 高]，不写就跟着快慢调；pixel 放大时不抹平；aa 抗锯齿。 */
'use strict';
function Wall(canvas, opt) {
  const gl = canvas.getContext('webgl', Object.assign({alpha: true, antialias: false, depth: Soft.three, stencil: false}, opt || {})), me = {ready: false, bad: '', ms: 0};
  if (!gl) throw new Error('车机的浏览器不支持（没有 WebGL）');
  const VS = 'attribute vec2 aQ;varying vec2 vP;void main(){vP=vec2(aQ.x*.5+.5,.5-aQ.y*.5);gl_Position=vec4(aQ,0.,1.);}';
  /* vP 是屏上的位置，左上角是 (0,0)，右下角是 (1,1)。图里上半张 a：远近、飘动、灯；下半张 b：湿地面、第二组灯、挡在雨前面的东西 */
  /* 给底下的原生画面（地图、视频、摄像头）让位。uSoft：不透明度、左右和上下各淡多宽、圆角。
     四个窗口一个个写出来，不用循环：老版 Chromium 用软件画时，在景物里循环取数组会丢掉整块画布 */
  const DIG = `uniform highp vec4 uHole[4],uSoft[4];
highp float dug(highp vec2 p,highp vec4 h,highp vec4 s){highp vec2 d=(h.zw-abs(p-h.xy))*vec2(1920.,720.);return s.x*(s.w>0.?step(length(max(s.w-d,0.)),s.w):clamp(d.x/max(s.y,.5),0.,1.)*clamp(d.y/max(s.z,.5),0.,1.));}
highp float dig(highp vec2 p){highp float k=0.;if(uHole[0].z>0.){k=dug(p,uHole[0],uSoft[0]);if(uHole[1].z>0.){k=max(k,dug(p,uHole[1],uSoft[1]));if(uHole[2].z>0.)k=max(k,max(dug(p,uHole[2],uSoft[2]),dug(p,uHole[3],uSoft[3])));}}return k;}
`;
  const HEAD = `precision highp float;varying vec2 vP;uniform sampler2D uPic,uMap,uGlow,uTop;uniform vec2 uPan;uniform vec4 uA,uB,uC,uE;uniform vec2 uZoom;uniform float uT,uWind,uRun,uIn,uFoc,uCut;
${DIG}const vec2 AS=vec2(2.6667,1.);
float h1(vec2 p){p=fract(p*vec2(123.34,456.21));p+=dot(p,p+45.32);return fract(p.x*p.y);}
float n2(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);return mix(mix(h1(i),h1(i+vec2(1.,0.)),f.x),mix(h1(i+vec2(0.,1.)),h1(i+vec2(1.,1.)),f.x),f.y);}
float fog(vec2 p){return n2(p)*.55+n2(p*2.1+7.3)*.3+n2(p*4.3+1.7)*.15;}
vec3 mA(vec2 p){return texture2D(uMap,vec2(p.x,clamp(p.y,.002,.998)*.5)).rgb;}
vec3 mB(vec2 p){return texture2D(uMap,vec2(p.x,.5+clamp(p.y,.002,.998)*.5)).rgb;}
float rain(vec2 p,float s,float v,float k){p.x+=p.y*v;vec2 g=vec2(p.x*s,p.y*k);float c=floor(g.x),r=h1(vec2(c,3.7));g.y-=uT*(2.2+1.4*r)*k*.62+r*19.;float q=h1(vec2(c,floor(g.y))),y=fract(g.y);return step(.55,q)*smoothstep(.16,.0,abs(fract(g.x)-.5))*smoothstep(.0,.30,y)*smoothstep(.42,.30,y);}
float dots(vec2 p,float s,vec2 v,float r0){p=p*s+v;vec2 i=floor(p),f=fract(p)-.5;float r=h1(i);vec2 o=(vec2(h1(i+3.1),h1(i+7.7))-.5)*.72;return step(.62,r)*smoothstep(r0,0.,length(f-o))*(.55+.45*sin(uT*(1.3+4.*r)+r*40.));}
`;
  /* 整个透出去的地方不用算。uCut 是 0 时，半透明的那几块留到最后一起擦 */
  const CUT = `float cut=dig(p);if(cut>.995){gl_FragColor=vec4(0.);return;}`;
  const END = `
if(uIn<1.){float s=p.x-(uIn*1.7-.35)-(p.y-.5)*.16;c*=smoothstep(.0,.75,uIn-p.x*.25+.02);c+=vec3(.75,.85,1.)*smoothstep(.05,0.,abs(s))*(1.-uIn)*.9;}
c+=(h1(gl_FragCoord.xy+fract(uT))-.5)/255.;gl_FragColor=vec4(c,1.)*(1.-cut*uCut);}`;
  const OWN = `
void main(){vec2 p=vP;${CUT}
vec3 c=fx(p);` + END;
  const TAIL = `
void main(){vec2 p=vP;${CUT}
vec2 z=(p-.5)*uZoom+.5,q=z;vec3 a=mA(q);q=z+uPan*(a.r-uFoc);a=mA(q);q=z+uPan*(a.r-uFoc);a=mA(q);
q+=a.g*uWind*.0042*vec2(sin(uT*1.9+q.y*17.+q.x*9.)+.5*sin(uT*3.3+q.y*31.),.45*sin(uT*1.6+q.x*23.));
vec3 b=mB(q);if(b.r>.01){float w=n2(vec2(q.x*34.,q.y*95.-uT*1.1))-.5;q+=b.r*vec2(w*.0062,w*.0030);}
vec3 c=fx(p,q,texture2D(uPic,q).rgb,a,b,texture2D(uGlow,q).rgb);` + END;
  let buf = gl.createBuffer(), prog = null, U = {}, tex = [], cut = [1, 1], def = null, need = 0, key = '', gone = false, t = Math.random() * 100, run = 0, wind = .3, sx = 0, sy = 0, th = 0, br = 0, turn = 0;
  const near = (a, b, s, dt) => b + (a - b) * Math.exp(-dt / s);
  function sh(type, src) { const s = gl.createShader(type); if (!s) throw new Error('显卡的画布丢了，等它回来'); gl.shaderSource(s, src); gl.compileShader(s); if (!gl.getShaderParameter(s, gl.COMPILE_STATUS) && !gl.isContextLost()) throw new Error('背景着色器：' + gl.getShaderInfoLog(s)); return s; }
  function link(vs, fs, attr) {
    const p = gl.createProgram(), v = sh(gl.VERTEX_SHADER, vs), f = sh(gl.FRAGMENT_SHADER, fs); gl.attachShader(p, v); gl.attachShader(p, f); attr.forEach((n, i) => gl.bindAttribLocation(p, i, n)); gl.linkProgram(p); gl.deleteShader(v); gl.deleteShader(f);
    if (!gl.getProgramParameter(p, gl.LINK_STATUS) && !gl.isContextLost()) throw new Error('背景着色器：' + gl.getProgramInfoLog(p)); return p;
  }
  function names(p) { const o = {}; for (let i = 0, n = gl.getProgramParameter(p, gl.ACTIVE_UNIFORMS) || 0; i < n; i++) { const u = gl.getActiveUniform(p, i); o[u.name] = gl.getUniformLocation(p, u.name); } return o; }
  function make(fx, own) { const p = link(VS, HEAD + fx + (own ? OWN : TAIL), ['aQ']); U = names(p); return p; }
  /* 画的边长不是 2 的整数次方，所以不做缩小用的分级图。第 4 张起带透明；边长正好是 2 的整数次方的才分级 */
  function put(i, src) {
    if (tex[i]) gl.deleteTexture(tex[i]); const x = tex[i] = gl.createTexture(); gl.activeTexture(gl.TEXTURE0 + i); gl.bindTexture(gl.TEXTURE_2D, x); gl.pixelStorei(gl.UNPACK_COLORSPACE_CONVERSION_WEBGL, gl.NONE);
    if (src.length) gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGB, 1, 2, 0, gl.RGB, gl.UNSIGNED_BYTE, src); else if (i < 3) gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGB, gl.RGB, gl.UNSIGNED_BYTE, src);
    else { gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, true); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, src); gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, false); }
    const til = i === 2 && def && def.tile, mip = (i > 3 || til) && !(src.width & src.width - 1) && !(src.height & src.height - 1); if (mip) { gl.generateMipmap(gl.TEXTURE_2D); const an = gl.getExtension('EXT_texture_filter_anisotropic'); if (an) gl.texParameterf(gl.TEXTURE_2D, an.TEXTURE_MAX_ANISOTROPY_EXT, Math.min(4, gl.getParameter(an.MAX_TEXTURE_MAX_ANISOTROPY_EXT) || 1)); }
    for (const [k, v] of [[gl.TEXTURE_MIN_FILTER, mip ? gl.LINEAR_MIPMAP_LINEAR : gl.LINEAR], [gl.TEXTURE_MAG_FILTER, gl.LINEAR], [gl.TEXTURE_WRAP_S, til && mip ? gl.REPEAT : gl.CLAMP_TO_EDGE], [gl.TEXTURE_WRAP_T, til && mip ? gl.REPEAT : gl.CLAMP_TO_EDGE]]) gl.texParameteri(gl.TEXTURE_2D, k, v);
  }
  /* 往后退的景物：路边立着的图（树、灯、残墙、云）和方块楼，每排从远到近，一次画完，外侧的排写在前面。
     move: {src, f 焦距像素, h 眼睛离地几米, x y 没影点, far, near, thick 几米外开始糊, fog 颜色（可以是函数）, mist 按屏上位置算雾色的式子, tint 着色片段, clip [x,y,w,h] 只画这一块（前景挡住大半时省显卡）, rows}
     一排: {side ±1, x 离路中间几米, wide 再随机往外几米, gap 间隔, jit 间隔的乱, dense 有几成, v 快慢, drift 自己走多快, fade 近处淡出几米, list}
     list 里一样: {u v w h 图里的像素, m 多高, y 离地多高, flip 随机左右翻（2 是总朝着路）, lit 灯多亮, add 1 只加光, sway 叶子晃多少米, flat [往旁边歪几米, 多长] 趴在地上, len deep end:[u,v,w,h] 方块楼} */
  const MV = 'attribute vec4 aP,aT;attribute vec2 aK;uniform vec4 uEye;uniform vec3 uTilt;varying vec4 vT;varying vec3 vK;void main(){vec2 d=vec2(aP.x,-aP.y)*uTilt.z;d=vec2(uTilt.x*d.x-uTilt.y*d.y,uTilt.y*d.x+uTilt.x*d.y);vT=aT;vK=vec3(aK,aP.w);gl_Position=vec4(d.x/960.+uEye.x*aP.z,-d.y/360.+uEye.y*aP.z,aP.z-2.*uEye.z,aP.z);}';
  const MF = `precision mediump float;varying highp vec4 vT;varying vec3 vK;uniform sampler2D uAt,uTop;uniform highp vec2 uPx;uniform highp vec4 uA,uB,uC,uE;uniform highp float uT;uniform float uIn;uniform vec3 uFog;
${DIG}`, ME = `
void main(){highp vec2 p=vec2(gl_FragCoord.x*uPx.x,1.-gl_FragCoord.y*uPx.y);if(dig(p)>.995)discard;
vec4 c=texture2D(uAt,vT.xy);TINTc.rgb=mix(c.rgb,FOG*c.a,vT.z);if(uIn<1.)c.rgb*=smoothstep(.0,.75,uIn-p.x*.25+.02);TOPgl_FragColor=vec4(c.rgb,c.a*(1.-vK.x))*vK.z;}`;
  const rnd = n => { const x = Math.sin(n * 127.1 + 11.7) * 43758.5453; return x - Math.floor(x); }, NQ = 640, vb = new Float32Array(NQ * 40); let ep = null, eu = {}, mp = null, mu = {}, mb = null, mi = null, go = 0, nq = 0, W2 = 1, H2 = 1;
  function pass(c, top) {
    if (mp) gl.deleteProgram(mp); mp = link(MV, MF + ME.replace('TINT', c.tint || 'c.rgb*=vT.w;').replace('FOG', c.mist || 'uFog').replace('TOP', top ? 'c*=1.-texture2D(uTop,p).a;' : ''), ['aP', 'aT', 'aK']); mu = names(mp);
    if (!mb) { mb = gl.createBuffer(); mi = gl.createBuffer(); const ix = new Uint16Array(NQ * 6); for (let i = 0; i < NQ; i++) ix.set([0, 1, 2, 2, 1, 3].map(k => k + i * 4), i * 6); gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, mi); gl.bufferData(gl.ELEMENT_ARRAY_BUFFER, ix, gl.STATIC_DRAW); }
  }
  /* 一个四边形：左上、右上、左下、右下，各是 [x, y, z]；t 是图里的 [u, v, w, h]；k 是 [明暗, 只加光, 灯, 透明] */
  function quad(c, a, b, d, e, t, k) {
    if (nq >= NQ) return; let o = nq++ * 40; const bd = c.bend || 0, th = c.thick || 120, hz = c.haze == null ? 1 : c.haze;
    for (let i = 0; i < 4; i++) { const q = i === 0 ? a : i === 1 ? b : i === 2 ? d : e, z = q[2]; vb[o++] = q[0] + bd * z * z; vb[o++] = q[1] - c.h; vb[o++] = z; vb[o++] = k[3]; vb[o++] = (t[0] + (i & 1 ? t[2] : 0)) / W2; vb[o++] = (t[1] + (i > 1 ? t[3] : 0)) / H2; vb[o++] = z > 0 ? hz * (1 - Math.exp(-z / th)) : 0; vb[o++] = k[0]; vb[o++] = k[1]; vb[o++] = k[2]; }
  }
  function lay(c) {
    nq = 0; const near = c.near || 1, far = c.far || 200;
    c.rows.forEach((r, n) => {
      const sd = r.side || 1, at = go * (r.v == null ? 1 : r.v) + t * (r.drift || 0), gap = r.gap, top = r.far || far;
      for (let i = Math.floor((at + top) / gap), e = Math.floor((at - (r.back || gap)) / gap); i >= e; i--) {
        const id = i * 3.7 + n * 91.3; if (r.dense != null && rnd(id + .37) > r.dense) continue; const it = r.list[Math.floor(rnd(id) * r.list.length)], z = i * gap + rnd(id + .5) * gap * (r.jit || 0) - at, x = sd * (r.x + (r.wide || 0) * rnd(id + .71)), s = it.m * (1 + (r.vary || 0) * (rnd(id + .13) - .5)), y = (it.y || 0) + (r.y || 0) + (r.high || 0) * rnd(id + .23);
        const a = Math.min(1, Math.max(0, (top - z) / (top * .18))) * (r.fade ? Math.min(1, Math.max(0, (z - near) / r.fade)) : 1) * (r.a == null ? 1 : r.a), lit = it.lit == null ? 1 : it.lit, k = [r.lum == null ? 1 : r.lum, it.add || 0, lit, a]; if (a <= 0) continue;
        if (it.len) { const x2 = x + sd * it.deep, z2 = z + it.len, f = [it.u, it.v, it.w, it.h], g = [f[0] + f[2], f[1], -f[2], f[3]]; if (z2 < near) continue; if (it.top && y + s < c.h) quad(c, [x, y + s, z2], [x2, y + s, z2], [x, y + s, z], [x2, y + s, z], it.top, k); quad(c, [x, y + s, z], [x, y + s, z2], [x, y, z], [x, y, z2], sd > 0 ? g : f, k); if (z > near) quad(c, [x, y + s, z], [x2, y + s, z], [x, y, z], [x2, y, z], it.end || f, [k[0] * (it.dark == null ? .6 : it.dark), k[1], k[2], a]); }
        else if (z < near && !it.flat) continue;
        else if (it.flat) { const w = s * it.w / it.h / 2, dx = it.flat[0], z2 = z - it.flat[1]; quad(c, [x + dx - w, .01, Math.max(near, z2)], [x + dx + w, .01, Math.max(near, z2)], [x - w, .01, Math.max(near, z)], [x + w, .01, Math.max(near, z)], [it.u, it.v, it.w, it.h], k); }
        else { const w = s * it.w / it.h / 2 * (it.flip === 2 ? -sd : it.flip && rnd(id + .9) > .5 ? -1 : 1), sw = it.sway ? it.sway * wind * (Math.sin(t * 1.7 + id * 2.3) + .4 * Math.sin(t * 3.1 + id)) : 0; quad(c, [x - w + sw, y + s, z], [x + w + sw, y + s, z], [x - w, y, z], [x + w, y, z], [it.u, it.v, it.w, it.h], k); }
      }
    });
  }
  /* 小世界和它的画布 */
  let wd = null, own = null, ask = [16, 16], wait = null;
  function endWorld() { if (wd && wd.drop) try { wd.drop(); } catch (e) { /* 画布丢了，没什么可收的 */ } wd = wait = null; if (own && own !== canvas) { const x = own.getContext('webgl'), l = x && x.getExtension('WEBGL_lose_context'); own.onlost = null; if (own.parentNode) own.parentNode.removeChild(own); if (l) l.loseContext(); } own = null; }
  function newWorld(d, done) {
    own = canvas; if (!Soft.three) { own = document.createElement('canvas'); own.style.cssText = canvas.style.cssText; own.style.display = 'none'; own.style.imageRendering = d.pixel ? 'pixelated' : ''; own.className = 'world'; canvas.parentNode.insertBefore(own, canvas.nextSibling); }
    const x = own === canvas ? gl : own.getContext('webgl', Object.assign({alpha: true, antialias: !!d.aa, depth: true, stencil: false}, opt || {})), c = own; if (!x) throw new Error('车机的浏览器不支持（没有 WebGL）'); x.pixelStorei(x.UNPACK_ALIGNMENT, 4); wd = d.world(x, own); wait = done; me.size(ask[0], ask[1]);
    if (own !== canvas) { own.onlost = () => { if (own !== c) return; me.ready = false; key = ''; wd = null; }; own.addEventListener('webglcontextlost', e => { e.preventDefault(); if (c.onlost) c.onlost(); }); own.addEventListener('webglcontextrestored', () => { if (own === c && me.back) me.back(); }); }
    me.ready = true; tell();
  }
  /* 近处的地铺好了才算能看 */
  const tell = () => { if (wait && (!wd.ready || wd.ready())) { const f = wait; wait = null; own.style.display = ''; f(); } else if (wait) setTimeout(() => { if (wd && wait) { wd.warm(); tell(); } }, 0); };
  /* 换一张画。d: {pic, map, glow, fx, pan, over, set}；at 是图片所在的地址，done 在能画第一帧时叫 */
  me.use = function (d, at, done) {
    const k = at + '|' + (d.far || d.pic) + '|' + (d.fx || '').length + (d.world ? 'w' : ''); if (k === key && me.ready) { def = d; if (wait) wait = done; else if (done) done(); return; } key = k; def = d; me.ready = false; me.bad = ''; need = 0; endWorld();
    if (d.world) { try { newWorld(d, done || (() => 0)); } catch (e) { endWorld(); me.bad = e.message; if (done) done(e.message); } return; } me.size(ask[0], ask[1]);
    gl.pixelStorei(gl.UNPACK_ALIGNMENT, 1); const fail = m => { if (key === k) { me.bad = m; if (done) done(m); } }, all = [d.far || d.pic, d.map, d.tile || d.glow, d.top, d.move && d.move.src], got = [];
    const end = () => { if (key !== k || gone) return; try { if (prog) gl.deleteProgram(prog); prog = make(d.fx || Wall.PLAIN, d.own); put(0, got[0]); put(1, got[1] || new Uint8Array([128, 0, 0, 0, 0, 0])); put(2, got[2] || new Uint8Array(6)); if (got[3]) put(3, got[3]); if (got[4]) { put(4, got[4]); W2 = got[4].width; H2 = got[4].height; pass(d.move, got[3]); } const r = got[0].width / got[0].height * 720 / 1920; cut = r > 1 ? [1 / r, 1] : [1, r]; me.ready = true; if (done) done(); } catch (e) { fail(e.message); } };
    all.forEach((s, i) => { if (!s) return; need++; const m = new Image(); m.onload = () => { got[i] = m; if (!--need) end(); }; m.onerror = () => fail('背景图打不开 ' + s); m.src = at + s; });
  };
  const fit = () => { const c = wd ? own : canvas, s = wd && def && def.size || ask; if (c.width !== s[0] || c.height !== s[1]) { c.width = s[0]; c.height = s[1]; } if (wd && c !== canvas && canvas.width > 16) canvas.width = canvas.height = 16; };
  /* 换大小会把画布清空。小世界等到下一次开画前才换，不闪 */
  me.size = function (w, h) { ask = [w, h]; if (!wd || !me.ready) fit(); };
  /* 画一帧。S: {holes: [{x, y, w, h, a 不透明度, f 淡化, fs 淡哪几边, r 圆角}]（1920×720 里的像素，最多四个）, intro: 0 到 1} */
  me.draw = function (D, dt, S) {
    if (wd && me.ready) { fit(); t = (t + dt) % 3600; wd.draw(D, dt, S || {}, t); return true; }
    if (!me.ready || gone) return false; const v = Math.min(1.4, D.real / 100); t = (t + dt) % 3600; run = (run + (def.own && D.revs ? -1 : 1) * D.real / 3.6 * dt + 4096) % 4096; go += (D.revs ? -1 : 1) * D.real / 3.6 * dt; wind = near(wind, .30 + v * .95, .9, dt); sx = near(sx, Math.max(-1, Math.min(1, D.steerF / 160)), .5, dt); sy = near(sy, Math.max(-1, Math.min(1, D.g[0] * 2.4)), .4, dt);
    th = near(th, D.pw && D.pw.on ? D.pw.k : 0, .25, dt); br = near(br, D.braking ? 1 : 0, .07, dt); turn = D.blink ? (D.turnL ? 1 : 0) + (D.turnR ? 2 : 0) : 0;
    const pan = def.pan == null ? .012 : def.pan, e = .55 + .45 * Math.sin(t * .13), sway = [(Math.sin(t * .21) * .62 + Math.sin(t * .083 + 1) * .38 - sx * .55) * pan, (Math.sin(t * .17 + 2) * .5 + sy * .5) * pan * .8 + (D.off && D.real > 1 ? Math.sin(t * 9) * pan * .10 : 0)];
    gl.viewport(0, 0, canvas.width, canvas.height); gl.disable(gl.BLEND); gl.useProgram(prog); gl.bindBuffer(gl.ARRAY_BUFFER, buf); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW); gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0);
    for (let i = 0; i < 5; i++) if (tex[i]) { gl.activeTexture(gl.TEXTURE0 + i); gl.bindTexture(gl.TEXTURE_2D, tex[i]); } gl.uniform1i(U.uPic, 0); gl.uniform1i(U.uMap, 1); gl.uniform1i(U.uGlow, 2); if (U.uTop) gl.uniform1i(U.uTop, 3);
    const hs = S && S.holes || [], at = new Float32Array(16), so = new Float32Array(16), mv = def.move && mp && tex[4] ? def.move : null, soft = []; const f = (n, x) => { if (U[n]) gl.uniform1f(U[n], x); }, f4 = (n, x) => { if (U[n]) gl.uniform4f(U[n], x[0], x[1], x[2], x[3]); }; if (U.uPan) gl.uniform2f(U.uPan, sway[0], sway[1]);
    for (let i = 0; i < 4 && i < hs.length; i++) { const h = hs[i], w = Math.min(h.w, h.h) * (h.f || 0) / 100; at.set([(h.x + h.w / 2) / 1920, (h.y + h.h / 2) / 720, h.w / 3840, h.h / 1440], i * 4); so.set([h.a == null ? 1 : h.a / 100, h.fs === 'tb' ? 0 : w, h.fs === 'lr' ? 0 : w, w ? 0 : h.r || 0], i * 4); if (h.a != null && h.a < 99.5 || w) soft.push(h); }
    const dig = u => { if (u['uHole[0]']) gl.uniform4fv(u['uHole[0]'], at); if (u['uSoft[0]']) gl.uniform4fv(u['uSoft[0]'], so); }; dig(U); f('uCut', mv && soft.length ? 0 : 1); f('uT', t); f('uFoc', def.focus == null ? .5 : def.focus); const z = 1 - 2 * (def.over == null ? .02 : def.over) - .012 * e - .010 * v; if (U.uZoom) gl.uniform2f(U.uZoom, z * cut[0], z * cut[1]); f('uWind', wind); f('uRun', run); f('uIn', S && S.intro != null ? S.intro : 1);
    const A = [v, th, br, turn], B = [D.lamp.turnL, D.lamp.turnR, Math.max(D.lamp.low, D.lamp.high), D.lamp.back], C = def.set ? def.set(D, t, dt) : [0, 0, 0, 0], E = C.length > 4 ? C.slice(4) : [0, 0, 0, 0]; f4('uA', A); f4('uB', B); f4('uC', C); f4('uE', E); gl.drawArrays(gl.TRIANGLES, 0, 3);
    if (!mv) return true; lay(mv); const kx = canvas.width / 1920, ky = canvas.height / 720, only = q => { gl.enable(gl.SCISSOR_TEST); gl.scissor(Math.floor(q[0] * kx), Math.floor((720 - q[1] - q[3]) * ky), Math.ceil(q[2] * kx), Math.ceil(q[3] * ky)); };
    if (nq) {
      const g4 = (n, x) => { if (mu[n]) gl.uniform4f(mu[n], x[0], x[1], x[2], x[3]); }, ro = mv.roll || 0, fg = typeof mv.fog === 'function' ? mv.fog() : mv.fog || [.5, .5, .5];
      gl.useProgram(mp); gl.enable(gl.BLEND); gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA); gl.bindBuffer(gl.ARRAY_BUFFER, mb); gl.bufferData(gl.ARRAY_BUFFER, vb.subarray(0, nq * 40), gl.DYNAMIC_DRAW); gl.bindBuffer(gl.ELEMENT_ARRAY_BUFFER, mi); [[0, 4, 0], [1, 4, 16], [2, 2, 32]].forEach(a => { gl.enableVertexAttribArray(a[0]); gl.vertexAttribPointer(a[0], a[1], gl.FLOAT, false, 40, a[2]); });
      g4('uEye', [mv.x / 960 - 1, 1 - mv.y / 360, mv.near || 1, 0]); gl.uniform3f(mu.uTilt, Math.cos(ro), Math.sin(ro), mv.f); gl.uniform1i(mu.uAt, 4); if (mu.uTop) gl.uniform1i(mu.uTop, 3); if (mu.uPx) gl.uniform2f(mu.uPx, 1 / canvas.width, 1 / canvas.height); dig(mu); g4('uA', A); g4('uB', B); g4('uC', C); g4('uE', E); if (mu.uT) gl.uniform1f(mu.uT, t); if (mu.uIn) gl.uniform1f(mu.uIn, S && S.intro != null ? S.intro : 1); if (mu.uFog) gl.uniform3f(mu.uFog, fg[0], fg[1], fg[2]);
      if (mv.clip) only(mv.clip); gl.drawElements(gl.TRIANGLES, nq * 6, gl.UNSIGNED_SHORT, 0); gl.disable(gl.SCISSOR_TEST); gl.disableVertexAttribArray(1); gl.disableVertexAttribArray(2); gl.disable(gl.BLEND);
    }
    if (soft.length) { /* 半透明、边缘淡化的几块：背景和景物都画完了再一起擦淡 */
      if (!ep) { ep = link(VS, 'precision highp float;varying vec2 vP;' + DIG + 'void main(){gl_FragColor=vec4(0.,0.,0.,dig(vP));}', ['aQ']); eu = names(ep); } const x0 = Math.min.apply(null, soft.map(h => h.x)), y0 = Math.min.apply(null, soft.map(h => h.y)), x1 = Math.max.apply(null, soft.map(h => h.x + h.w)), y1 = Math.max.apply(null, soft.map(h => h.y + h.h));
      gl.useProgram(ep); dig(eu); gl.bindBuffer(gl.ARRAY_BUFFER, buf); gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0); gl.enable(gl.BLEND); gl.blendFunc(gl.ZERO, gl.ONE_MINUS_SRC_ALPHA); only([x0, y0, x1 - x0, y1 - y0]); gl.drawArrays(gl.TRIANGLES, 0, 3); gl.disable(gl.SCISSOR_TEST); gl.disable(gl.BLEND);
    }
    return true;
  };
  /* 换到不用它的主题时把图放掉 */
  me.drop = function () { endWorld(); key = ''; me.ready = false; def = null; for (const x of tex) if (x) gl.deleteTexture(x); tex = []; for (const p of [prog, mp, ep]) if (p) gl.deleteProgram(p); prog = mp = ep = null; me.size(16, 16); };
  canvas.addEventListener('webglcontextlost', e => { e.preventDefault(); gone = true; me.ready = false; key = ''; tex = []; prog = mp = ep = mb = mi = null; }); canvas.addEventListener('webglcontextrestored', () => { gone = false; buf = gl.createBuffer(); if (me.back) me.back(); });
  me.clock = x => { t = x; }; me.count = () => nq; me.gl = gl; return me;
}
/* 没有专门画遮罩的画（比如自己的照片）：只慢慢推移，再加一样小东西。uC.x：0 没有，1 光点，2 雨，3 雪 */
Wall.PLAIN = `vec3 fx(vec2 p,vec2 q,vec3 c,vec3 a,vec3 b,vec3 g){vec2 s=p*AS;float r=uRun*.02;
if(uC.x>2.5){float k=dots(s,7.,vec2(uT*.10+r,-uT*.55),.10)+dots(s+3.3,12.,vec2(uT*.16+r*1.4,-uT*.8),.13)*.8+dots(s+8.1,21.,vec2(uT*.2+r*2.,-uT*1.1),.16)*.6;c=mix(c,vec3(1.),clamp(k,0.,1.)*.85);}
else if(uC.x>1.5){float k=rain(s,64.,.10+uA.x*.35,2.1)*.55+rain(s+5.7,110.,.12+uA.x*.35,3.2)*.35;c=c*.94+vec3(.62,.74,.86)*k*.5;}
else if(uC.x>.5){float k=dots(s,5.,vec2(uT*.03+r,uT*.10),.05)+dots(s+2.7,9.,vec2(-uT*.05+r*1.3,uT*.14),.07)*.7;c+=vec3(1.,.86,.62)*k*.55;}
return c;}`;
