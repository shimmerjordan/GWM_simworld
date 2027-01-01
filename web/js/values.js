/* 车上读到的数据，一项一行：名字、现在是多少、多久以前的。上车核对哪一项对、哪一项没有，看这一页。
   Values.html() 画出来，Values.tick() 只改数字，每秒几次。表里没写到的也列在最后，显示原始的名字。
   键写成 use.kw 的，是 use 那一组数里的 kw。名字会变的写成函数。 */
'use strict';
const Values = (function () {
  const on = ['关', '开'], door = ['关着', '开着'], ok = ['没有', '有'], M = 1e3;
  /* 高德的转向编号 */
  const TURN = {1: '沿路行驶', 2: '左转', 3: '右转', 4: '左前方', 5: '右前方', 6: '左后方', 7: '右后方', 8: '左掉头', 9: '直行', 10: '途经点', 11: '进入环岛', 12: '驶出环岛', 13: '服务区', 14: '收费站', 15: '目的地', 16: '隧道', 19: '右掉头'};
  const time = v => v >= 3600 ? Math.floor(v / 3600) + ' 小时 ' + Math.round(v % 3600 / 60) + ' 分' : Math.floor(v / 60) + ' 分 ' + Math.round(v % 60) + ' 秒';
  const SPENT = {drive: '这次行驶用了', charge: '这次充进'};
  /* [键, 名字, 单位 | 几个字 | 函数, 几位小数] */
  const SETS = [
    ['行驶', [['ignition', '电源', ['--', '锁车', '关', '附件', '通电', '启动']], ['speed', '实际车速', 'km/h', 1], ['shown', '仪表车速', 'km/h'], ['gear', '挡位'], ['mode', '驾驶模式', v => ({std: '标准', '4h': '标准四驱', snow: '雪地', mud: '泥地', sand: '沙地', low: '4L 低速'}[v] || v)], ['four', '四驱', v => ({2: '2H', 3: '4H', 4: '4L'}[v] || v)], ['steer', '方向盘', v => Math.abs(v).toFixed(1) + '° ' + (v > 0 ? '往左' : v < 0 ? '往右' : '')], ['brake', '刹车', ['松开', '踩着']], ['epb', '手刹', ['松开', '拉着']], ['espOff', '车身稳定', ['开', '关了']], ['acc', '自适应巡航', on], ['accSet', '巡航车速', 'km/h']]],
    ['发动机和电', [['rpm', '转速', 'rpm'], ['pedal', '油门踏板', '%', 1], ['throttle', '节气门', '%', 1], ['torque', '扭矩', '%', 1], ['eng', '发动机', v => v > 0 && v < 8 ? '转着' : '停着'], ['hyb', '动力模式', ['混动', '纯电', '智能']], ['output', '能量输出', '%'], ['power', '电功率', 'kW', 1], ['volt', '电池电压', 'V', 1], ['amp', '电池电流', 'A', 1], ['regen', '能量回收']]],
    ['油、电、里程', [['fuel', '油量', '%', 1], ['soc', '电量', '%', 1], ['range', '燃油续航', 'km'], ['ev', '纯电续航', 'km'], ['kwh', '电池里还有', 'kWh', 1], ['odo', '总里程', 'km'], ['tripKm', '本次里程', 'km', 1], ['tripMin', '本次用时', v => time(v * 60)], ['tripV', '本次均速', v => v < 0 ? null : Math.round(v) + ' km/h'], ['tripFuel', '本次油耗', v => v < 0 ? null : v.toFixed(1) + ' L/100 km'], ['fuelAvg', '长期油耗', 'L/100 km', 1], ['speedAvg', '长期均速', 'km/h'], ['fuelNow', '现在油耗', () => { const v = Live.get('fuelNow'); return v == null ? null : v.toFixed(1) + (Live.get('fuelIdle') > 0 ? ' L/h' : ' L/100 km'); }]]],
    ['用电', [['use.kw', '现在用电', 'kW', 2], ['use.ac', '空调功率', 'kW', 2], ['use.low', '低压电器功率', 'kW', 2], ['use.out', '对外放电功率', 'kW', 2], ['use.kwh', () => SPENT[(Live.get('use') || {}).k] || '这次停车用了', 'kWh', 2], ['use.back', '充回来', 'kWh', 2], ['use.min', '测了多久', v => v < 60 ? v + ' 分' : time(v * 60)], ['use.avg', '平均', 'kW', 2], ['use.left', '还能用多久', '小时', 1], ['use.per', '百公里电耗', 'kWh', 1]]],
    ['车自己记的用电（上电以来）', [['acKwh', '空调', 'kWh', 2], ['lowKwh', '低压电器', 'kWh', 2], ['outKwh', '对外放电', 'kWh', 2]]],
    ['车轮', [['w', '轮速', 'km/h', 1], ['tp', '胎压', v => (v / 100).toFixed(2) + ' bar'], ['tt', '胎温', '°C']].reduce((l, q) => l.concat(['左前', '右前', '左后', '右后'].map((n, i) => [q[0] + i, n + q[1], q[2], q[3]])), [])],
    ['车门和灯', [['dFL', '左前门', door], ['dFR', '右前门', door], ['dRL', '左后门', door], ['dRR', '右后门', door], ['dT', '尾门', door], ['dH', '机盖', door], ['belt', '主驾安全带', ['系好', '没系']], ['lock', '车锁', v => v === 1 ? '锁着' : '原始数 ' + v], ['turn', '转向灯', ['关', '右', '左', '双闪']], ['pos', '示廓灯', on], ['low', '近光', on], ['high', '远光', on], ['lockR', '后桥锁', on]]],
    ['空调', [['acOn', '前排空调', on], ['acFan', '风量', '挡'], ['acAuto', '自动', on], ['acComp', '压缩机', on], ['cabin', '车内温度', '°C', 1], ['outTemp', '车外温度', '°C', 1], ['coolant', '水温', '°C'], ['steerHeat', '方向盘加热', on], ['hudSw', 'HUD', on], ['hudFw', '原厂 HUD', ['全部显示', '只有车速和限速']]]],
    ['周围和姿态', [['bsdL', '左盲区', ok], ['bsdR', '右盲区', ok], ['pitch', '坡度', '°', 1], ['roll', '侧倾', '°', 1], ['heading', '方向', '°'], ['altitude', '海拔', 'm'], ['sats', '卫星', '颗']]],
    ['导航和音乐', [['navIcon', '转向', v => TURN[v] || '编号 ' + v], ['navDist', '离转向', 'm'], ['navLeft', '剩余路程', v => (v / M).toFixed(1) + ' km'], ['navTime', '剩余时间', time], ['limit', '限速', 'km/h'], ['camDist', '离电子眼', 'm'], ['light', '红绿灯', v => (['', '红', '绿', '黄'][v.c] || '') + (v.s == null ? '' : ' ' + Math.round(v.s) + ' 秒')], ['lanes', '车道', v => v.length + ' 条'], ['title', '歌名'], ['mPos', '放到', v => time(v / M)], ['lyrics', '整首歌词', v => v.length + ' 句']]]
  ];
  /* 不用列的：路名是隐私，其余是别的项已经说过的 */
  const SKIP = {use: 1, steps: 1, tgt: 1, lane: 1, navRoad: 1, navCur: 1, navNext: 1, artist: 1, mPic: 1, mDur: 1, mPlay: 1, lyric: 1, lights: 1, blink: 1, fuelIdle: 1, tmc: 1, accel: 1, demo: 1, avmView: 1, trip: 1, tripT: 1, tja: 1, hudDrv: 1, hudNavi: 1, evLamp: 1, lag: 1, why: 1}, known = {}; for (const s of SETS) for (const q of s[1]) known[q[0]] = 1;
  const say = (q, v) => { if (v == null) return '--'; const f = q[2]; if (typeof f === 'function') { const t = f(v); return t == null ? '--' : '' + t; } if (Array.isArray(f)) return f[+v] == null ? '' + v : f[+v]; if (typeof v === 'number') return v.toFixed(q[3] || 0).replace(/^-(0(\.0+)?)$/, '$1') + (f ? (f === '°' ? '' : ' ') + f : ''); return typeof v === 'string' ? v : JSON.stringify(v).slice(0, 40); };
  const ago = r => { const s = Math.max(0, (Live.now() - r[1]) / 1000); return s < 2 ? '刚刚' : s < 90 ? Math.round(s) + ' 秒前' : s < 5400 ? Math.round(s / 60) + ' 分钟前' : Math.round(s / 3600) + ' 小时前'; };
  /* 总线上的那几项没有数时，车机那边说得出原因 */
  const why = k => { const r = Live.raw.why; return r && r[0] && r[0][k]; };
  const rest = () => Object.keys(Live.raw).filter(k => !known[k] && !SKIP[k]).sort(), name = q => typeof q[1] === 'function' ? q[1]() : q[1], one = q => '<div class=val data-k="' + Sheet.esc(q[0]) + '"><label>' + Sheet.esc(name(q)) + '</label><b></b><small></small></div>';
  const box = (t, l) => '<div class=box><h3>' + t + '</h3><div class=vals>' + l.map(one).join('') + '</div></div>', find = {}; for (const s of SETS) for (const q of s[1]) find[q[0]] = q;
  return {
    html() { const l = rest(); return SETS.map(s => box(s[0], s[1])).join('') + (l.length ? box('别的', l.map(k => [k, k])) : ''); },
    tick(host) { for (const e of host.querySelectorAll('.val')) { const k = e.dataset.k, p = k.split('.'), q = find[k] || [k, k], r = Live.raw[p[0]], all = Live.get(p[0]), v = p[1] && all ? all[p[1]] : all, t = say(q, v), n = name(q), a = v == null ? why(k) || (all != null ? '现在没有' : r && r[1] ? '断了，' + ago(r) : '没有收到') : ago(r), b = e.children; if (b[0].textContent !== n) b[0].textContent = n; if (b[1].textContent !== t) b[1].textContent = t; if (b[2].textContent !== a) b[2].textContent = a; const c = 'val' + (v == null ? ' off' : ''); if (e.className !== c) e.className = c; } }
  };
})();
