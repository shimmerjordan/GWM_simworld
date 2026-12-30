/* 低耗零拷贝媒体轮播层：静态图用原生 <img>、短视频用单实例硬件 <video>，严禁每帧拷进 Canvas。兼容 Chrome 66。 */
'use strict';
function MediaDeck(layer, which, base) {
  const hud = which === 'hud';
  let key = '', list = [], slots = [], els = [], idx = 0, timer = 0, paused = false, curVideo = null, sec = 8, fit = 'cover', ver = '', frame = false;

  function clearTimer() {
    if (timer) { clearTimeout(timer); timer = 0; }
  }

  function dropVideo() {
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
    if (!loopOnly) {
      v.onended = function () { if (curVideo === v) advance(); };
      v.onerror = function () { if (curVideo === v) advance(); };
    }
    v.src = urlOf(item);
    curVideo = v;
    box.appendChild(v);
    if (!paused) {
      try {
        const p = v.play();
        if (p && p.catch) p.catch(function () { });
      } catch (e) { }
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
    let k = nSec + '|' + nFit + '|' + nVer + '|' + (nFrame ? 1 : 0) + '|' + nextList.length;
    for (let i = 0; i < nextSlots.length; i++) k += ';' + nextSlots[i].x + ',' + nextSlots[i].y + ',' + nextSlots[i].w + ',' + nextSlots[i].h;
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
      layer.appendChild(d);
      els.push(d);
    }
    show();
  }

  function setPaused(on) {
    paused = !!on;
    if (paused) {
      clearTimer();
      if (curVideo) try { curVideo.pause(); } catch (e) { }
    } else if (els.length && list.length) {
      if (curVideo) {
        try {
          const p = curVideo.play();
          if (p && p.catch) p.catch(function () { });
        } catch (e) { }
        if (list.length > 1) timer = setTimeout(advance, Math.max(sec, 45) * 1000);
      } else if (list.length > 1) {
        timer = setTimeout(advance, sec * 1000);
      }
    }
  }

  return {sync: sync, pause: setPaused, stop: stop};
}
