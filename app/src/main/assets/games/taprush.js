/* 弹幕速点 - 纯 ES5 */
(function (window) {
  'use strict';
  window.BP.register('taprush', function (stage, BP) {
    var DURATION = 30;
    var size = Math.min(stage.clientWidth - 28, 340);
    var score = 0, left = DURATION, ended = false, clock = null, mover = null;

    stage.innerHTML =
      '<div class="panel">' +
        '<div class="score-row">' +
          '<div class="score-box"><span>分数</span><b id="sRush">0</b></div>' +
          '<div class="score-box"><span>最高</span><b id="bRush">' + BP.best('taprush') + '</b></div>' +
        '</div>' +
        '<div id="rushArea" class="rush-area"></div>' +
        '<div class="btn-row"><button class="btn gray" id="rRush" type="button">重新开始</button></div>' +
        '<div class="tip">30 秒内点中粉色「哔」+10 分，点空 -5 分；目标会自动换位</div>' +
      '</div>';

    var area = stage.querySelector('#rushArea');
    var sEl = stage.querySelector('#sRush');
    var bEl = stage.querySelector('#bRush');
    area.style.width = size + 'px';
    area.style.height = size + 'px';

    var target = window.document.createElement('div');
    target.className = 'rush-target';
    target.innerHTML = '哔';
    area.appendChild(target);

    function place() {
      var pad = 38;
      target.style.left = BP.util.rand(pad, size - pad) + 'px';
      target.style.top = BP.util.rand(pad, size - pad) + 'px';
    }
    function update() {
      BP.status('剩余 ' + left + 's · ' + score + ' 分');
      sEl.innerHTML = '' + score;
    }
    function clearTimers() {
      if (clock) { window.clearInterval(clock); clock = null; }
      if (mover) { window.clearInterval(mover); mover = null; }
    }
    function reset() {
      clearTimers();
      score = 0; left = DURATION; ended = false;
      var old = area.querySelector('.rush-over');
      if (old) { area.removeChild(old); }
      bEl.innerHTML = '' + BP.best('taprush');
      place();
      update();
      clock = window.setInterval(function () {
        left--;
        if (left <= 0) { finish(); } else { update(); }
      }, 1000);
      mover = window.setInterval(function () { if (!ended) { place(); } }, 1100);
    }
    function finish() {
      ended = true;
      clearTimers();
      left = 0;
      update();
      BP.setBest('taprush', score);
      bEl.innerHTML = '' + BP.best('taprush');
      var o = window.document.createElement('div');
      o.className = 'rush-over';
      o.innerHTML = '<h2>时间到！</h2><p>本局 ' + score + ' 分 · 最高 ' + BP.best('taprush') + ' 分</p>' +
                    '<button class="btn" id="againRush" type="button">再来一局</button>';
      area.appendChild(o);
      o.querySelector('#againRush').addEventListener('click', reset, false);
    }
    function onClick(e) {
      if (ended) { return; }
      if (e.target === target) {
        score += 10;
        place();
      } else {
        score = score - 5;
        if (score < 0) { score = 0; }
      }
      update();
    }
    area.addEventListener('click', onClick, false);
    stage.querySelector('#rRush').addEventListener('click', reset, false);
    reset();

    return function () {
      clearTimers();
      area.removeEventListener('click', onClick, false);
    };
  });
})(window);
