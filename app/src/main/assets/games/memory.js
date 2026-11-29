/* 记忆翻牌 - 纯 ES5 */
(function (window) {
  'use strict';
  window.BP.register('memory', function (stage, BP) {
    var WORDS = ['弹幕', '投币', '点赞', '收藏', '追番', '直播', '评论', '分享'];
    var cards = [], first = -1, lock = false, steps = 0, seconds = 0, matched = 0;
    var clock = null, flipTimer = null, finished = false;

    stage.innerHTML =
      '<div class="panel">' +
        '<div class="score-row">' +
          '<div class="score-box"><span>步数</span><b id="sMem">0</b></div>' +
          '<div class="score-box"><span>最高分</span><b id="bMem">' + BP.best('memory') + '</b></div>' +
        '</div>' +
        '<div id="memWrap" style="position:relative;max-width:320px;margin:0 auto;">' +
          '<div id="memGrid" class="mem-grid"></div>' +
        '</div>' +
        '<div class="btn-row"><button class="btn gray" id="rMem" type="button">重新开始</button></div>' +
        '<div class="tip">点开两张卡片，找出 8 对相同的弹幕词</div>' +
      '</div>';

    var grid = stage.querySelector('#memGrid');
    var wrap = stage.querySelector('#memWrap');
    var sEl = stage.querySelector('#sMem');
    var bEl = stage.querySelector('#bMem');

    function fmt(t) { return BP.util.pad2(Math.floor(t / 60)) + ':' + BP.util.pad2(t % 60); }
    function updateStatus() {
      BP.status('用时 ' + fmt(seconds) + ' · ' + steps + ' 步');
    }
    function render() {
      var html = '', i, c;
      for (i = 0; i < cards.length; i++) {
        c = cards[i];
        html += '<div class="mem-card" data-i="' + i + '">' +
                  '<div class="mem-in ' + (c.done ? 'done' : (c.open ? 'open' : '')) + '">' +
                    '<div class="mem-face">' + c.word + '</div>' +
                    '<div class="mem-back"><div class="mem-q">?</div></div>' +
                  '</div>' +
                '</div>';
      }
      grid.innerHTML = html;
      sEl.innerHTML = '' + steps;
      if (finished) {
        var o = window.document.createElement('div');
        o.className = 'overlay-win';
        o.innerHTML = '<h2>全部配对！</h2><p>' + steps + ' 步 · 用时 ' + fmt(seconds) + ' · 得分 ' + scoreOf() + '</p>' +
                      '<button class="btn" id="againMem" type="button">再来一局</button>';
        wrap.appendChild(o);
        o.querySelector('#againMem').addEventListener('click', reset, false);
      }
    }
    function scoreOf() {
      var v = 1000 - steps * 12 - seconds * 3;
      return v < 50 ? 50 : v;
    }
    function reset() {
      var pool = [], i;
      for (i = 0; i < WORDS.length; i++) { pool.push(WORDS[i]); pool.push(WORDS[i]); }
      pool = BP.util.shuffle(pool);
      cards = [];
      for (i = 0; i < pool.length; i++) { cards.push({ word: pool[i], open: false, done: false }); }
      first = -1; lock = false; steps = 0; seconds = 0; matched = 0; finished = false;
      if (clock) { window.clearInterval(clock); }
      if (flipTimer) { window.clearTimeout(flipTimer); }
      var old = wrap.querySelector('.overlay-win');
      if (old) { wrap.removeChild(old); }
      bEl.innerHTML = '' + BP.best('memory');
      updateStatus();
      render();
      clock = window.setInterval(function () {
        if (finished) { return; }
        seconds++;
        updateStatus();
      }, 1000);
    }
    function onFlip(e) {
      var n = e.target, idx = -1;
      while (n && n !== grid) {
        if (n.getAttribute && n.getAttribute('data-i') !== null) { idx = parseInt(n.getAttribute('data-i'), 10); break; }
        n = n.parentNode;
      }
      if (idx < 0 || finished || lock) { return; }
      var c = cards[idx];
      if (c.done || c.open) { return; }
      c.open = true;
      if (first < 0) {
        first = idx;
        render();
        return;
      }
      steps++;
      var a = cards[first], b = c;
      if (a.word === b.word) {
        a.done = true; b.done = true; a.open = false; b.open = false;
        first = -1; matched++;
        if (matched === WORDS.length) {
          finished = true;
          if (clock) { window.clearInterval(clock); clock = null; }
          BP.setBest('memory', scoreOf());
          bEl.innerHTML = '' + BP.best('memory');
          updateStatus();
        }
        render();
      } else {
        lock = true;
        render();
        var f = first;
        flipTimer = window.setTimeout(function () {
          cards[f].open = false; c.open = false;
          first = -1; lock = false;
          render();
        }, 700);
      }
    }
    grid.addEventListener('click', onFlip, false);
    stage.querySelector('#rMem').addEventListener('click', reset, false);
    reset();

    return function () {
      if (clock) { window.clearInterval(clock); }
      if (flipTimer) { window.clearTimeout(flipTimer); }
      grid.removeEventListener('click', onFlip, false);
    };
  });
})(window);
