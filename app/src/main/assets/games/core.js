/* BiliPai Games - 公共核心（纯 ES5，兼容 Android 7 WebView） */
(function (window, document) {
  'use strict';

  var STORE_KEY = 'bp_games_v1';
  var cache = null;
  var currentCleanup = null;
  var currentId = null;

  function load() {
    if (cache) { return cache; }
    cache = {};
    try {
      var raw = window.localStorage.getItem(STORE_KEY);
      if (raw) { cache = JSON.parse(raw) || {}; }
    } catch (e) { cache = {}; }
    return cache;
  }
  function save() {
    try { window.localStorage.setItem(STORE_KEY, JSON.stringify(cache)); } catch (e) {}
  }

  var BP = {
    games: {},
    list: [
      { id: '2048',    name: '2048',      desc: '滑动合并，冲到 2048',   cls: 'c1', ico: '2' },
      { id: 'snake',   name: '贪吃蛇',    desc: '经典格子蛇，别撞墙',   cls: 'c2', ico: 'S' },
      { id: 'memory',  name: '记忆翻牌',  desc: '8 对弹幕词，考验记性', cls: 'c3', ico: 'M' },
      { id: 'breakout',name: '打砖块',    desc: '拖动挡板，接住小球',   cls: 'c4', ico: 'B' },
      { id: 'taprush', name: '弹幕速点',  desc: '30 秒极限手速挑战',     cls: 'c5', ico: '⚡' }
    ],
    best: function (id) {
      var d = load();
      return (d['best_' + id]) || 0;
    },
    setBest: function (id, v) {
      var d = load();
      if (v > (d['best_' + id] || 0)) { d['best_' + id] = v; save(); return true; }
      return false;
    },
    plays: function () {
      return load().plays || 0;
    },
    addPlay: function () {
      var d = load();
      d.plays = (d.plays || 0) + 1;
      save();
      return d.plays;
    },
    register: function (id, factory) { this.games[id] = factory; },
    status: function (text) {
      var el = document.getElementById('gameStatus');
      if (el) { el.innerHTML = text || ''; }
    },
    setTitle: function (name) {
      var el = document.getElementById('gameTitle');
      if (el) { el.innerHTML = name; }
    },
    stage: function () { return document.getElementById('stage'); },
    util: {
      rand: function (a, b) { return a + Math.floor(Math.random() * (b - a + 1)); },
      shuffle: function (arr) {
        var a = arr.slice(0), i, j, t;
        for (i = a.length - 1; i > 0; i--) {
          j = Math.floor(Math.random() * (i + 1));
          t = a[i]; a[i] = a[j]; a[j] = t;
        }
        return a;
      },
      pad2: function (n) { return n < 10 ? '0' + n : '' + n; }
    },
    /* 绑定滑动手势，返回解绑函数 */
    swipe: function (el, handler, minDist) {
      var sx = 0, sy = 0, tracking = false;
      minDist = minDist || 24;
      function down(e) {
        var t = e.touches ? e.touches[0] : e;
        sx = t.clientX; sy = t.clientY; tracking = true;
      }
      function move(e) {
        if (!tracking) { return; }
        if (e.cancelable) { e.preventDefault(); }
      }
      function up(e) {
        if (!tracking) { return; }
        tracking = false;
        var t = e.changedTouches ? e.changedTouches[0] : e;
        var dx = t.clientX - sx, dy = t.clientY - sy;
        if (Math.abs(dx) < minDist && Math.abs(dy) < minDist) { return; }
        if (Math.abs(dx) > Math.abs(dy)) { handler(dx > 0 ? 'right' : 'left'); }
        else { handler(dy > 0 ? 'down' : 'up'); }
      }
      el.addEventListener('touchstart', down, false);
      el.addEventListener('touchmove', move, false);
      el.addEventListener('touchend', up, false);
      el.addEventListener('mousedown', down, false);
      el.addEventListener('mouseup', up, false);
      return function () {
        el.removeEventListener('touchstart', down, false);
        el.removeEventListener('touchmove', move, false);
        el.removeEventListener('touchend', up, false);
        el.removeEventListener('mousedown', down, false);
        el.removeEventListener('mouseup', up, false);
      };
    },
    cleanupCurrent: function () {
      if (currentCleanup) {
        try { currentCleanup(); } catch (e) {}
        currentCleanup = null;
      }
      currentId = null;
    },
    home: function () {
      this.cleanupCurrent();
      document.getElementById('game').className = 'page hidden';
      document.getElementById('home').className = 'page';
      if (window.location.hash !== '#home') { window.location.hash = '#home'; }
      window.scrollTo(0, 0);
    },
    start: function (id) {
      var factory = this.games[id];
      if (!factory) { this.home(); return; }
      if (currentId === id) { return; }
      this.cleanupCurrent();
      var meta = null, i;
      for (i = 0; i < this.list.length; i++) { if (this.list[i].id === id) { meta = this.list[i]; } }
      if (!meta) { this.home(); return; }
      currentId = id;
      document.getElementById('home').className = 'page hidden';
      document.getElementById('game').className = 'page';
      this.setTitle(meta.name);
      this.status('');
      var stage = this.stage();
      stage.innerHTML = '';
      this.addPlay();
      currentCleanup = factory(stage, this) || null;
      window.scrollTo(0, 0);
    }
  };

  window.BP = BP;
})(window, document);
