/* 会动的背景：一张画，加一张小图（写着每一处的远近、会不会飘、灯在哪、哪里是湿地面），在显卡上让它动起来。
   镜头慢慢移，近的比远的移得多；头发衣角跟着车速飘；灯会闪；另外每个主题自己加雨、火花、光带。
   主题里写 wall: {...}，stage.js 管开关。显卡画布用不了的机器上，底下那张不动的画还在。 */
'use strict';
function Wall(canvas, opt) {
  const gl = canvas.getContext('webgl', Object.assign({alpha: true, antialias: false, depth: false, stencil: false}, opt || {})), me = {ready: false, bad: '', ms: 0};
  if (!gl) throw new Error('车机的浏览器不支持（没有 WebGL）');
  const VS = 'attribute vec2 aQ;varying vec2 vP;void main(){vP=vec2(aQ.x*.5+.5,.5-aQ.y*.5);gl_Position=vec4(aQ,0.,1.);}';
  /* vP 是屏上的位置，左上角是 (0,0)，右下角是 (1,1)。图里上半张 a：远近、飘动、灯；下半张 b：湿地面、第二组灯、挡在雨前面的东西 */
  const HEAD = `precision highp float;varying vec2 vP;uniform sampler2D uPic,uMap,uGlow;uniform vec2 uPan;uniform vec4 uHole[4],uSoft[4],uA,uB,uC;uniform vec2 uZoom;uniform float uT,uWind,uRun,uIn,uFoc;
const vec2 AS=vec2(2.6667,1.);
float h1(vec2 p){p=fract(p*vec2(123.34,456.21));p+=dot(p,p+45.32);return fract(p.x*p.y);}
float n2(vec2 p){vec2 i=floor(p),f=fract(p);f=f*f*(3.-2.*f);return mix(mix(h1(i),h1(i+vec2(1.,0.)),f.x),mix(h1(i+vec2(0.,1.)),h1(i+vec2(1.,1.)),f.x),f.y);}
float fog(vec2 p){return n2(p)*.55+n2(p*2.1+7.3)*.3+n2(p*4.3+1.7)*.15;}
vec3 mA(vec2 p){return texture2D(uMap,vec2(p.x,clamp(p.y,.002,.998)*.5)).rgb;}
vec3 mB(vec2 p){return texture2D(uMap,vec2(p.x,.5+clamp(p.y,.002,.998)*.5)).rgb;}
float rain(vec2 p,float s,float v,float k){p.x+=p.y*v;vec2 g=vec2(p.x*s,p.y*k);float c=floor(g.x),r=h1(vec2(c,3.7));g.y-=uT*(2.2+1.4*r)*k*.62+r*19.;float q=h1(vec2(c,floor(g.y))),y=fract(g.y);return step(.55,q)*smoothstep(.16,.0,abs(fract(g.x)-.5))*smoothstep(.0,.30,y)*smoothstep(.42,.30,y);}
float dots(vec2 p,float s,vec2 v,float r0){p=p*s+v;vec2 i=floor(p),f=fract(p)-.5;float r=h1(i);vec2 o=(vec2(h1(i+3.1),h1(i+7.7))-.5)*.72;return step(.62,r)*smoothstep(r0,0.,length(f-o))*(.55+.45*sin(uT*(1.3+4.*r)+r*40.));}
`;
  /* 给底下的原生画面（地图、视频、摄像头）让位。uSoft：不透明度、左右和上下各淡多宽、圆角 */
  const TAIL = `
float dig(vec2 p){float k=0.;for(int i=0;i<4;i++){if(uHole[i].z<=0.)continue;vec2 d=(uHole[i].zw-abs(p-uHole[i].xy))*vec2(1920.,720.);if(d.x<=0.||d.y<=0.)continue;float r=uSoft[i].w,m;if(r>0.)m=step(length(max(r-d,0.)),r);else m=clamp(d.x/max(uSoft[i].y,.5),0.,1.)*clamp(d.y/max(uSoft[i].z,.5),0.,1.);k=max(k,m*uSoft[i].x);}return k;}
void main(){vec2 p=vP;float cut=dig(p);if(cut>.995){gl_FragColor=vec4(0.);return;}
vec2 z=(p-.5)*uZoom+.5,q=z;vec3 a=mA(q);q=z+uPan*(a.r-uFoc);a=mA(q);q=z+uPan*(a.r-uFoc);a=mA(q);
q+=a.g*uWind*.0042*vec2(sin(uT*1.9+q.y*17.+q.x*9.)+.5*sin(uT*3.3+q.y*31.),.45*sin(uT*1.6+q.x*23.));
vec3 b=mB(q);if(b.r>.01){float w=n2(vec2(q.x*34.,q.y*95.-uT*1.1))-.5;q+=b.r*vec2(w*.0062,w*.0030);}
vec3 c=fx(p,q,texture2D(uPic,q).rgb,a,b,texture2D(uGlow,q).rgb);
if(uIn<1.){float s=p.x-(uIn*1.7-.35)-(p.y-.5)*.16;c*=smoothstep(.0,.75,uIn-p.x*.25+.02);c+=vec3(.75,.85,1.)*smoothstep(.05,0.,abs(s))*(1.-uIn)*.9;}
c+=(h1(gl_FragCoord.xy+fract(uT))-.5)/255.;gl_FragColor=vec4(c,1.)*(1.-cut);}`;
  const buf = gl.createBuffer(); let prog = null, U = {}, tex = [], cut = [1, 1], def = null, need = 0, key = '', gone = false, t = Math.random() * 100, run = 0, wind = .3, sx = 0, sy = 0, th = 0, br = 0, turn = 0;
  const near = (a, b, s, dt) => b + (a - b) * Math.exp(-dt / s);
  function sh(type, src) { const s = gl.createShader(type); gl.shaderSource(s, src); gl.compileShader(s); if (!gl.getShaderParameter(s, gl.COMPILE_STATUS) && !gl.isContextLost()) throw new Error('背景着色器：' + gl.getShaderInfoLog(s)); return s; }
  function make(fx) {
    const p = gl.createProgram(), v = sh(gl.VERTEX_SHADER, VS), f = sh(gl.FRAGMENT_SHADER, HEAD + fx + TAIL); gl.attachShader(p, v); gl.attachShader(p, f); gl.bindAttribLocation(p, 0, 'aQ'); gl.linkProgram(p); gl.deleteShader(v); gl.deleteShader(f);
    if (!gl.getProgramParameter(p, gl.LINK_STATUS) && !gl.isContextLost()) throw new Error('背景着色器：' + gl.getProgramInfoLog(p)); U = {}; for (let i = 0, n = gl.getProgramParameter(p, gl.ACTIVE_UNIFORMS) || 0; i < n; i++) { const u = gl.getActiveUniform(p, i); U[u.name] = gl.getUniformLocation(p, u.name); } return p;
  }
  /* 画的边长不是 2 的整数次方，所以不做缩小用的分级图 */
  function put(i, src) {
    if (tex[i]) gl.deleteTexture(tex[i]); const x = tex[i] = gl.createTexture(); gl.activeTexture(gl.TEXTURE0 + i); gl.bindTexture(gl.TEXTURE_2D, x); gl.pixelStorei(gl.UNPACK_COLORSPACE_CONVERSION_WEBGL, gl.NONE);
    if (src.length) gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGB, 1, 2, 0, gl.RGB, gl.UNSIGNED_BYTE, src); else gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGB, gl.RGB, gl.UNSIGNED_BYTE, src);
    for (const [k, v] of [[gl.TEXTURE_MIN_FILTER, gl.LINEAR], [gl.TEXTURE_MAG_FILTER, gl.LINEAR], [gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE], [gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE]]) gl.texParameteri(gl.TEXTURE_2D, k, v);
  }
  /* 换一张画。d: {pic, map, glow, fx, pan, over, set}；at 是图片所在的地址，done 在能画第一帧时叫 */
  me.use = function (d, at, done) {
    const k = at + '|' + d.pic + '|' + (d.fx || '').length; if (k === key && me.ready) { def = d; if (done) done(); return; } key = k; def = d; me.ready = false; me.bad = ''; need = 0;
    gl.pixelStorei(gl.UNPACK_ALIGNMENT, 1); const fail = m => { if (key === k) { me.bad = m; if (done) done(m); } }, all = [d.pic, d.map, d.glow], got = [];
    const end = () => { if (key !== k || gone) return; try { if (prog) gl.deleteProgram(prog); prog = make(d.fx || Wall.PLAIN); put(0, got[0]); put(1, got[1] || new Uint8Array([128, 0, 0, 0, 0, 0])); put(2, got[2] || new Uint8Array(6)); const r = got[0].width / got[0].height * 720 / 1920; cut = r > 1 ? [1 / r, 1] : [1, r]; me.ready = true; if (done) done(); } catch (e) { fail(e.message); } };
    all.forEach((s, i) => { if (!s) return; need++; const m = new Image(); m.onload = () => { got[i] = m; if (!--need) end(); }; m.onerror = () => fail('背景图打不开 ' + s); m.src = at + s; });
  };
  me.size = function (w, h) { if (canvas.width !== w || canvas.height !== h) { canvas.width = w; canvas.height = h; } };
  /* 画一帧。S: {holes: [{x, y, w, h, a 不透明度, f 淡化, fs 淡哪几边, r 圆角}]（1920×720 里的像素，最多四个）, intro: 0 到 1} */
  me.draw = function (D, dt, S) {
    if (!me.ready || gone) return false; const v = Math.min(1.4, D.real / 100); t = (t + dt) % 3600; run = (run + D.real / 3.6 * dt) % 4096; wind = near(wind, .30 + v * .95, .9, dt); sx = near(sx, Math.max(-1, Math.min(1, D.steerF / 160)), .5, dt); sy = near(sy, Math.max(-1, Math.min(1, D.g[0] * 2.4)), .4, dt);
    th = near(th, D.pw && D.pw.on ? D.pw.k : 0, .25, dt); br = near(br, D.braking ? 1 : 0, .07, dt); turn = D.blink ? (D.turnL ? 1 : 0) + (D.turnR ? 2 : 0) : 0;
    const pan = def.pan == null ? .012 : def.pan, e = .55 + .45 * Math.sin(t * .13), sway = [(Math.sin(t * .21) * .62 + Math.sin(t * .083 + 1) * .38 - sx * .55) * pan, (Math.sin(t * .17 + 2) * .5 + sy * .5) * pan * .8 + (D.off && D.real > 1 ? Math.sin(t * 9) * pan * .10 : 0)];
    gl.viewport(0, 0, canvas.width, canvas.height); gl.disable(gl.BLEND); gl.useProgram(prog); gl.bindBuffer(gl.ARRAY_BUFFER, buf); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW); gl.enableVertexAttribArray(0); gl.vertexAttribPointer(0, 2, gl.FLOAT, false, 0, 0);
    for (let i = 0; i < 3; i++) { gl.activeTexture(gl.TEXTURE0 + i); gl.bindTexture(gl.TEXTURE_2D, tex[i]); } gl.uniform1i(U.uPic, 0); gl.uniform1i(U.uMap, 1); gl.uniform1i(U.uGlow, 2);
    const hs = S && S.holes || [], at = new Float32Array(16), so = new Float32Array(16), f = (n, x) => { if (U[n]) gl.uniform1f(U[n], x); }, f4 = (n, x) => { if (U[n]) gl.uniform4f(U[n], x[0], x[1], x[2], x[3]); }; if (U.uPan) gl.uniform2f(U.uPan, sway[0], sway[1]);
    for (let i = 0; i < 4 && i < hs.length; i++) { const h = hs[i], w = Math.min(h.w, h.h) * (h.f || 0) / 100; at.set([(h.x + h.w / 2) / 1920, (h.y + h.h / 2) / 720, h.w / 3840, h.h / 1440], i * 4); so.set([h.a == null ? 1 : h.a / 100, h.fs === 'tb' ? 0 : w, h.fs === 'lr' ? 0 : w, w ? 0 : h.r || 0], i * 4); }
    if (U['uHole[0]']) gl.uniform4fv(U['uHole[0]'], at); if (U['uSoft[0]']) gl.uniform4fv(U['uSoft[0]'], so); f('uT', t); f('uFoc', def.focus == null ? .5 : def.focus); const z = 1 - 2 * (def.over == null ? .02 : def.over) - .012 * e - .010 * v; if (U.uZoom) gl.uniform2f(U.uZoom, z * cut[0], z * cut[1]); f('uWind', wind); f('uRun', run); f('uIn', S && S.intro != null ? S.intro : 1);
    f4('uA', [v, th, br, turn]); f4('uB', [D.lamp.turnL, D.lamp.turnR, Math.max(D.lamp.low, D.lamp.high), D.lamp.back]); f4('uC', def.set ? def.set(D, t, dt) : [0, 0, 0, 0]); gl.drawArrays(gl.TRIANGLES, 0, 3); return true;
  };
  /* 换到不用它的主题时把图放掉 */
  me.drop = function () { key = ''; me.ready = false; def = null; for (const x of tex) if (x) gl.deleteTexture(x); tex = []; if (prog) gl.deleteProgram(prog); prog = null; me.size(16, 16); };
  canvas.addEventListener('webglcontextlost', e => { e.preventDefault(); gone = true; me.ready = false; key = ''; tex = []; prog = null; }); canvas.addEventListener('webglcontextrestored', () => { gone = false; if (me.back) me.back(); });
  me.clock = x => { t = x; }; me.gl = gl; return me;
}
/* 没有专门画遮罩的画（比如自己的照片）：只慢慢推移，再加一样小东西。uC.x：0 没有，1 光点，2 雨，3 雪 */
Wall.PLAIN = `vec3 fx(vec2 p,vec2 q,vec3 c,vec3 a,vec3 b,vec3 g){vec2 s=p*AS;float r=uRun*.02;
if(uC.x>2.5){float k=dots(s,7.,vec2(uT*.10+r,-uT*.55),.10)+dots(s+3.3,12.,vec2(uT*.16+r*1.4,-uT*.8),.13)*.8+dots(s+8.1,21.,vec2(uT*.2+r*2.,-uT*1.1),.16)*.6;c=mix(c,vec3(1.),clamp(k,0.,1.)*.85);}
else if(uC.x>1.5){float k=rain(s,64.,.10+uA.x*.35,2.1)*.55+rain(s+5.7,110.,.12+uA.x*.35,3.2)*.35;c=c*.94+vec3(.62,.74,.86)*k*.5;}
else if(uC.x>.5){float k=dots(s,5.,vec2(uT*.03+r,uT*.10),.05)+dots(s+2.7,9.,vec2(-uT*.05+r*1.3,uT*.14),.07)*.7;c+=vec3(1.,.86,.62)*k*.55;}
return c;}`;
