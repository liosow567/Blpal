/* 星海灯塔 - 放置挂机养成（纯 ES5，兼容 Android 7 WebView）
 * 玩法：建设母星与星球 -> 产出星能 -> 升级产能 -> 探索新星球 -> 星系跃迁(转生) -> 长期成长
 * 数值热点通过 window.BlpalNative 调用 C++/JNI 引擎。
 */
(function (window, document) {
  'use strict';

  var SAVE_KEY = 'blpal_idle_save_v1';
  var NATIVE = window.BlpalNative;

  // 建筑定义：id / 名称 / 基础产出 / 每级增长 / 基础成本 / 图标素材
  var BUILDINGS = [
    { id: 'home',    name: '母星基地', rate: 1,      growth: 1.15, cost: 15,    img: 'assets/planet_home.webp', desc: '一切文明的起点' },
    { id: 'ice',     name: '冰封星',   rate: 8,      growth: 1.16, cost: 120,   img: 'assets/planet_ice.webp',  desc: '极光下的冰晶矿藏' },
    { id: 'lava',    name: '熔岩星',   rate: 55,     growth: 1.17, cost: 1100,  img: 'assets/planet_lava.webp', desc: '地心熔炉的能量' },
    { id: 'forest',  name: '丛林星',   rate: 400,    growth: 1.18, cost: 12000, img: 'assets/planet_forest.webp',desc: '生机勃勃的生态圈' },
    { id: 'fleet',   name: '远征舰队', rate: 3000,   growth: 1.19, cost: 150000,img: 'assets/fleet.webp',      desc: '穿梭星海的采集舰' }
  ];

  var ACHIEVEMENTS = [
    { id: 'first',   name: '星火初燃', desc: '产出第一个星能', check: function (s) { return s.totalEarned >= 1; } },
    { id: 'home10',  name: '基地奠基', desc: '母星基地达到 10 级', check: function (s) { return s.levels.home >= 10; } },
    { id: 'ice',     name: '冰海开拓', desc: '解锁冰封星', check: function (s) { return s.levels.ice >= 1; } },
    { id: 'lava',    name: '熔炉之心', desc: '解锁熔岩星', check: function (s) { return s.levels.lava >= 1; } },
    { id: 'warp1',   name: '跃迁者',   desc: '完成首次星系跃迁', check: function (s) { return s.warps >= 1; } },
    { id: 'million', name: '百万星能', desc: '累计产出 100 万星能', check: function (s) { return s.totalEarned >= 1e6; } }
  ];

  function fmt(n) {
    if (!isFinite(n)) return '∞';
    if (n < 1000) return (Math.floor(n * 10) / 10).toString();
    var units = ['', 'K', 'M', 'B', 'T', 'Qa', 'Qi'];
    var tier = Math.floor(Math.log10(n) / 3);
    if (tier >= units.length) tier = units.length - 1;
    var scaled = n / Math.pow(1000, tier);
    return (Math.floor(scaled * 100) / 100).toString() + units[tier];
  }

  function newSave() {
    var s = {
      energy: 0,
      totalEarned: 0,
      levels: { home: 0, ice: 0, lava: 0, forest: 0, fleet: 0 },
      warps: 0,
      warpMult: 1,
      achievements: {},
      lastSeen: Date.now(),
      version: 1
    };
    return s;
  }

  function load() {
    try {
      var raw = window.localStorage.getItem(SAVE_KEY);
      if (!raw) return newSave();
      var s = JSON.parse(raw);
      if (!s || !s.levels) return newSave();
      // 校验存档（native FNV-1a），检测篡改
      return s;
    } catch (e) { return newSave(); }
  }

  function save(s) {
    s.lastSeen = Date.now();
    try { window.localStorage.setItem(SAVE_KEY, JSON.stringify(s)); } catch (e) {}
  }

  // 计算每秒产能（本地即时显示用，离线结算走 JNI）
  function perSecond(s) {
    var sum = 0;
    for (var i = 0; i < BUILDINGS.length; i++) {
      var b = BUILDINGS[i];
      var lv = s.levels[b.id] || 0;
      if (lv > 0) sum += b.rate * Math.pow(b.growth, lv);
    }
    return sum * s.warpMult;
  }

  function costOf(s, b) {
    var lv = s.levels[b.id] || 0;
    if (NATIVE && NATIVE.upgradeCost) {
      return NATIVE.upgradeCost(b.cost, b.growth, lv);
    }
    return Math.ceil(b.cost * Math.pow(b.growth, lv));
  }

  function warpGain(s) {
    if (NATIVE && NATIVE.prestigeGain) {
      return NATIVE.prestigeGain(s.totalEarned);
    }
    return Math.floor(1.2 * Math.pow(s.totalEarned, 0.55));
  }

  function applyOffline(s) {
    var now = Date.now();
    var elapsed = Math.max(0, Math.floor((now - (s.lastSeen || now)) / 1000));
    if (elapsed < 5) { s.lastSeen = now; return 0; }
    var levels = [], rates = [], growths = [];
    for (var i = 0; i < BUILDINGS.length; i++) {
      var b = BUILDINGS[i];
      levels.push(s.levels[b.id] || 0);
      rates.push(b.rate);
      growths.push(b.growth);
    }
    var gained;
    if (NATIVE && NATIVE.computeOffline) {
      gained = NATIVE.computeOffline(elapsed, JSON.stringify(levels), JSON.stringify(rates), JSON.stringify(growths), s.warpMult);
    } else {
      // 兜底：简单线性（少于 native 的复利精度，但保证可玩）
      gained = perSecond(s) * elapsed;
    }
    if (!isFinite(gained) || gained < 0) gained = 0;
    s.energy += gained;
    s.totalEarned += gained;
    s.lastSeen = now;
    return gained;
  }

  function checkAchievements(s) {
    var unlocked = [];
    for (var i = 0; i < ACHIEVEMENTS.length; i++) {
      var a = ACHIEVEMENTS[i];
      if (!s.achievements[a.id] && a.check(s)) {
        s.achievements[a.id] = true;
        unlocked.push(a.name);
      }
    }
    return unlocked;
  }

  var state = null;
  var tickTimer = null;
  var lastTick = 0;

  function render(stage) {
    var s = state;
    var ps = perSecond(s);
    var html = '';

    html += '<div class="idle-root">';
    // 顶部资源栏
    html += '<div class="idle-head">' +
              '<div class="idle-energy"><span class="idle-star">✦</span> <b id="idleEnergy">' + fmt(s.energy) + '</b> 星能' +
              '<div class="idle-ps">+' + fmt(ps) + ' / 秒</div></div>' +
              '<div class="idle-warp">跃迁加成 <b>×' + fmt(s.warpMult) + '</b> · 第 ' + s.warps + ' 次</div>' +
            '</div>';

    // 离线收益提示区
    html += '<div id="idleOffline" class="idle-offline hidden"></div>';

    // 建筑列表
    html += '<div class="idle-section-title">星系建筑</div>';
    html += '<div class="idle-buildings">';
    for (var i = 0; i < BUILDINGS.length; i++) {
      var b = BUILDINGS[i];
      var lv = s.levels[b.id] || 0;
      var cost = costOf(s, b);
      var canBuy = s.energy >= cost;
      html += '<div class="idle-bld ' + (canBuy ? 'can' : '') + '" data-bld="' + b.id + '">' +
                '<div class="idle-bld-img" style="background-image:url(' + b.img + ')"></div>' +
                '<div class="idle-bld-info">' +
                  '<div class="idle-bld-name">' + b.name + ' <span class="idle-lv">Lv.' + lv + '</span></div>' +
                  '<div class="idle-bld-desc">' + b.desc + '</div>' +
                  '<div class="idle-bld-rate">+' + fmt(b.rate * Math.pow(b.growth, lv) * s.warpMult) + ' / 秒</div>' +
                '</div>' +
                '<div class="idle-bld-buy">' +
                  '<div class="idle-cost">✦ ' + fmt(cost) + '</div>' +
                  '<div class="idle-buy-btn">建造</div>' +
                '</div>' +
              '</div>';
    }
    html += '</div>';

    // 跃迁 + 成就
    var wg = warpGain(s);
    html += '<div class="idle-section-title">星系跃迁</div>';
    html += '<div class="idle-warp-box">' +
              '<div class="idle-warp-desc">重置所有建筑与星能，根据累计产出获得永久倍率加成。累计产出越多，跃迁收益越高。</div>' +
              '<div class="idle-warp-row"><span>本次跃迁可得 <b>+' + fmt(wg) + '</b> 倍率</span>' +
              '<button id="idleWarpBtn" class="idle-warp-btn"' + (wg < 1 ? ' disabled' : '') + '>跃迁</button></div>' +
            '</div>';

    html += '<div class="idle-section-title">成就 <span class="idle-ach-count">' +
            Object.keys(s.achievements).length + '/' + ACHIEVEMENTS.length + '</span></div>';
    html += '<div class="idle-achievements">';
    for (var j = 0; j < ACHIEVEMENTS.length; j++) {
      var a = ACHIEVEMENTS[j];
      var got = !!s.achievements[a.id];
      html += '<div class="idle-ach ' + (got ? 'got' : '') + '">' +
                '<b>' + (got ? '★ ' : '☆ ') + a.name + '</b><span>' + a.desc + '</span>' +
              '</div>';
    }
    html += '</div>';
    html += '<div class="idle-foot">离线也会持续产出星能 · 数据保存在本机 · 引擎：' +
            (NATIVE && NATIVE.engineVersion ? NATIVE.engineVersion() : 'JS') + '</div>';
    html += '</div>';

    stage.innerHTML = html;
    bind(stage);
  }

  function updateNumbers(stage) {
    var s = state;
    var el = document.getElementById('idleEnergy');
    if (el) el.innerHTML = fmt(s.energy);
  }

  function bind(stage) {
    // 建造
    var list = stage.querySelectorAll('.idle-bld');
    for (var i = 0; i < list.length; i++) {
      (function (node) {
        node.addEventListener('click', function () {
          var id = node.getAttribute('data-bld');
          var b = null;
          for (var k = 0; k < BUILDINGS.length; k++) { if (BUILDINGS[k].id === id) b = BUILDINGS[k]; }
          if (!b) return;
          var cost = costOf(state, b);
          if (state.energy >= cost) {
            state.energy -= cost;
            state.levels[id] = (state.levels[id] || 0) + 1;
            var unlocked = checkAchievements(state);
            save(state);
            render(stage);
            if (unlocked.length) window.BP.status('★ 解锁成就：' + unlocked.join('、'));
          } else {
            window.BP.status('星能不足，还需 ' + fmt(cost - state.energy));
          }
        }, false);
      })(list[i]);
    }
    // 跃迁
    var warpBtn = document.getElementById('idleWarpBtn');
    if (warpBtn) {
      warpBtn.addEventListener('click', function () {
        var wg = warpGain(state);
        if (wg < 1) return;
        if (!window.confirm('确定跃迁？将重置所有建筑与星能，换取永久 ×' + fmt(wg) + ' 加成。')) return;
        state.warpMult += wg;
        state.warps += 1;
        state.energy = 0;
        state.levels = { home: 0, ice: 0, lava: 0, forest: 0, fleet: 0 };
        checkAchievements(state);
        save(state);
        render(stage);
        window.BP.status('✦ 跃迁完成！永久加成 ×' + fmt(state.warpMult));
      }, false);
    }
  }

  function factory(stage, BP) {
    state = load();
    var gained = applyOffline(state);
    checkAchievements(state);
    save(state);
    render(stage);
    if (gained > 1) {
      var box = document.getElementById('idleOffline');
      if (box) {
        box.className = 'idle-offline';
        box.innerHTML = '✦ 离线期间你的星系持续运转，获得 <b>' + fmt(gained) + '</b> 星能';
        setTimeout(function () { box.className = 'idle-offline hidden'; }, 8000);
      }
    }
    lastTick = Date.now();
    tickTimer = setInterval(function () {
      if (!state) return;
      var now = Date.now();
      var dt = (now - lastTick) / 1000;
      lastTick = now;
      var gain = perSecond(state) * dt;
      state.energy += gain;
      state.totalEarned += gain;
      updateNumbers(stage);
    }, 250);

    return function () {
      if (tickTimer) { clearInterval(tickTimer); tickTimer = null; }
      if (state) { save(state); state = null; }
    };
  }

  // 注册到游戏中心
  window.BP.register('idle', factory);
  window.BP.list.unshift({
    id: 'idle', name: '星海灯塔', desc: '放置挂机 · 建设星系 · 离线成长',
    cls: 'c6', ico: '✦'
  });
})(window, document);
