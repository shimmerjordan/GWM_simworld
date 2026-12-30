/* 仪表或 HUD 那一页：?s=cluster|hud。调试用的参数：demo=场景，at=固定时刻，theme=主题，meter=power 动力表显示电功率，fix={信号} */
'use strict';
Soft.probe(function () {
  const Q = new URLSearchParams(location.search), s = Q.get('s') || 'cluster', st = window.stage = Stage(document.getElementById('s'), s, {gl: Q.get('shot') ? {preserveDrawingBuffer: true} : null, now: !!(Q.get('shot') || Q.get('at'))});
  if (Q.get('demo') != null) { Live.demo(true, Q.get('demo')); if (Q.get('at')) { Live.at = +Q.get('at'); Live.step = .1; } if (Q.get('fix')) Live.fix = JSON.parse(Q.get('fix')); } else Live.connect(Q.get('live'));
  const own = Q.get('theme') ? {theme: Q.get('theme'), hud: Q.get('theme'), clusterNav: Q.get('nav') || 'turn', hudNav: Q.get('nav') || 'turn', car: Q.get('car') || 'tank400', paint: Q.get('paint') || null, hudFree: Q.get('free') === '1', hudCustom: Q.get('custom') === '1', hudZones: Q.get('zones') || undefined} : null; if (own) st.config(own); if (Q.get('map')) st.mapOk = true; if (Q.get('meter')) Live.meter = Q.get('meter'); if (Q.get('view')) st.force = Q.get('view');
  let on = 0; function tick() { requestAnimationFrame(tick); if (window.held) return; Live.frame(); if (Live.set && !own) st.config(Live.set); if (Live.set) st.mapOk = !!Live.set.mapOk; else if (!own) return; st.frame(); if (!on) { on = 1; if (window.Bridge && Bridge.ready) Bridge.ready(); } } requestAnimationFrame(tick);
  setInterval(() => { if (window.Bridge && Bridge.stat) Bridge.stat(JSON.stringify({fps: st.fps, ms: +(st.cost || 0).toFixed(1), q: st.q, view: st.view, theme: st.id, gl: st.car ? 1 : 0, tris: st.car ? st.car.tris : 0, soft: (Soft.two ? 2 : 0) + (Soft.three ? 3 : 0), err: st.glError || ''})); }, 2000);
});
