/* 每屏一个静音视频，车机用原生播放器，仿真器用 HTML 视频。图片和视频都不逐帧拷进 Canvas。 */
'use strict';
function MediaDeck(layer, which, base) {
  const hud = which === 'hud';
  let key = '', list = [], slots = [], els = [], idx = 0, timer = 0, paused = false, curVideo = null, sec = 8, fit = 'cover', ver = '', frame = false;

  const native = !!(window.Bridge && typeof Bridge.video === 'function');
  let serial = 0, active = 0, dim = 1, zoom = 1, dx = 0, dy = 0;
  if (native) window.mediaEnded = function (id, why) {
    if (id !== active || !id) return;
    active = 0;
    if (why) failed(why);
    else if (list.length > 1) advance();
  };
  function failed(why) {
    clearTimer();
    dropVideo();
    if (window.Bridge && Bridge.log && !native) Bridge.log(why);
    if (!els.length) return;
    const note = document.createElement('div');
    note.style.cssText = 'color:white;background:rgba(0,0,0,.55);font:14px sans-serif;padding:6px';
    note.textContent = '视频无法播放，请试用 H.264 MP4';
    els[0].appendChild(note);
    if (list.length > 1 && !paused) timer = setTimeout(advance, 3000);
  }

  function clearTimer() {
    if (timer) { clearTimeout(timer); timer = 0; }
  }

  function dropVideo() {
    if (active) { active = 0; Bridge.video(''); }
    if (!curVideo) return;
    const v = curVideo;
    curVideo = null;
    v.onended = null;
    v.onerror = null;
    try { v.pause(); } catch (e) { }
    try { v.removeAttribute('src'); v.load(); } catch (e) { }
    if (v.parentNode) v.parentNode.removeChild(v);
  }

  function stop() {
    clearTimer();
    dropVideo();
    els = [];
    slots = [];
    list = [];
    key = '';
    layer.innerHTML = '';
    layer.style.display = 'none';
  }

  function urlOf(item) {
    return base + 'media/' + encodeURIComponent(item.n) + (ver ? '?v=' + encodeURIComponent(ver) : '');
  }

  function mountImg(box, item) {
    let img = box._img;
    const u = urlOf(item);
    if (img && img.dataset.u === u) return;
    box.innerHTML = '';
    img = document.createElement('img');
    img.dataset.u = u;
    img.alt = '';
    img.decoding = 'async';
    img.style.cssText = 'display:block;width:100%;height:100%;object-fit:' + fit + ';opacity:0;transition:opacity .22s;pointer-events:none';
    img.onload = function () { img.style.opacity = '1'; };
    img.onerror = function () { img.style.opacity = '0'; };
    img.src = u;
    box._img = img;
    box.appendChild(img);
  }

  function mountVideo(box, item, loopOnly) {
    dropVideo();
    box.innerHTML = '';
    box._img = null;
    if (native) {
      if (paused) return;
      const z = slots[0], cx = hud ? 240 : 960, cy = hud ? 120 : 360;
      active = ++serial;
      Bridge.video(JSON.stringify({name: item.n, seq: active, loop: loopOnly, contain: fit === 'contain',
        x: (z.x - cx) * zoom + cx + dx, y: (z.y - cy) * zoom + cy + dy,
        w: z.w * zoom, h: z.h * zoom, opacity: (z.opacity == null ? 100 : z.opacity) * dim, feather: z.feather}));
      return;
    }
    const v = document.createElement('video');
    v.muted = true;
    v.defaultMuted = true;
    v.autoplay = true;
    v.playsInline = true;
    v.setAttribute('playsinline', '');
    v.setAttribute('muted', '');
    v.loop = !!loopOnly;
    v.preload = 'auto';
    v.style.cssText = 'display:block;width:100%;height:100%;object-fit:' + fit + ';background:#000;pointer-events:none';
    if (!loopOnly) v.onended = function () { if (curVideo === v) advance(); };
    v.onerror = function () { if (curVideo === v) failed('视频解码错误 ' + (v.error && v.error.code)); };
    v.src = urlOf(item);
    curVideo = v;
    box.appendChild(v);
    if (!paused) {
      try {
        const p = v.play();
        if (p && p.catch) p.catch(function () { if (curVideo === v && !paused) failed('视频播放被拒绝'); });
      } catch (e) { failed('视频无法播放'); }
    }
  }

  function show() {
    clearTimer();
    if (!els.length || !list.length) return;
    if (idx >= list.length) idx = 0;
    const item = list[idx], single = list.length === 1;
    if (item.k === 'v') {
      mountVideo(els[0], item, single);
      if (!single && !paused) timer = setTimeout(advance, Math.max(sec, 45) * 1000);
    } else {
      dropVideo();
      mountImg(els[0], item);
      if (!single && !paused) timer = setTimeout(advance, sec * 1000);
    }
    /* 若同一屏画了多个媒体框，其余框只贴静态图，严格保证每块屏最多 1 个硬解视频实例 */
    if (els.length > 1) {
      const imgs = [];
      for (let i = 0; i < list.length; i++) if (list[i].k !== 'v') imgs.push(list[i]);
      for (let s = 1; s < els.length; s++) {
        if (imgs.length) mountImg(els[s], imgs[(idx + s) % imgs.length]);
        else { els[s].innerHTML = ''; els[s]._img = null; }
      }
    }
  }

  function advance() {
    if (paused || list.length <= 1) return;
    idx = (idx + 1) % list.length;
    show();
  }

  function sync(nextSlots, nextList, opt) {
    opt = opt || {};
    const p = !!opt.paused;
    if (p !== paused) setPaused(p);
    if (!nextSlots || !nextSlots.length || !nextList || !nextList.length) {
      if (key) stop();
      return;
    }
    const nSec = Math.max(3, Math.min(60, Math.round(+opt.sec || 8)));
    const nFit = opt.fit === 'contain' ? 'contain' : 'cover';
    const nVer = '' + (opt.ver || '');
    const nFrame = !!opt.frame;
    zoom = +opt.zoom || 1; dx = +opt.dx || 0; dy = +opt.dy || 0;
    dim = +opt.dim || 1;
    let k = [dim, zoom, dx, dy].join() + '|' + nSec + '|' + nFit + '|' + nVer + '|' + (nFrame ? 1 : 0) + '|' + nextList.length;
    for (let i = 0; i < nextSlots.length; i++) k += ';' + nextSlots[i].x + ',' + nextSlots[i].y + ',' + nextSlots[i].w + ',' + nextSlots[i].h + ',' + nextSlots[i].opacity + ',' + nextSlots[i].feather;
    for (let i = 0; i < nextList.length; i++) k += ',' + nextList[i].n + ':' + nextList[i].k;
    if (k === key) return;
    key = k;
    sec = nSec;
    fit = nFit;
    ver = nVer;
    frame = nFrame;
    slots = nextSlots.slice();
    list = nextList.slice();
    if (idx >= list.length) idx = 0;
    clearTimer();
    dropVideo();
    layer.innerHTML = '';
    layer.style.display = '';
    els = [];
    const rad = frame ? (hud ? '6px' : '16px') : '0';
    for (let i = 0; i < slots.length; i++) {
      const z = slots[i], d = document.createElement('div');
      d.style.cssText = 'position:absolute;left:' + z.x + 'px;top:' + z.y + 'px;width:' + z.w + 'px;height:' + z.h + 'px;overflow:hidden;border-radius:' + rad + ';background:transparent;pointer-events:none';
      ZoneFX.style(d, z);
      layer.appendChild(d);
      els.push(d);
    }
    show();
  }

  function setPaused(on) {
    if (!!on === paused) return;
    paused = !!on;
    if (paused) {
      clearTimer();
      if (active) dropVideo();
      if (curVideo) try { curVideo.pause(); } catch (e) { }
    } else if (els.length && list.length) {
      if (native && list[idx].k === 'v') { show(); return; }
      if (curVideo) {
        try {
          const v = curVideo, p = v.play();
          if (p && p.catch) p.catch(function () { if (curVideo === v && !paused) failed('视频恢复播放被拒绝'); });
        } catch (e) { failed('视频无法恢复'); return; }
        if (list.length > 1) timer = setTimeout(advance, Math.max(sec, 45) * 1000);
      } else if (list.length > 1) {
        timer = setTimeout(advance, sec * 1000);
      }
    }
  }

  return {sync: sync, pause: setPaused, stop: stop};
}
