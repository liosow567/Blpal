/* 贪吃蛇 - 纯 ES5 + Canvas */
(function (window) {
  'use strict';
  window.BP.register('snake', function (stage, BP) {
    var N = 20, timer = null, raf = null, unbinds = [];
    var snake, dir, nextDir, food, score, dead, paused, cell, size;

    stage.innerHTML =
      '<div class="panel">' +
        '<div class="score-row">' +
          '<div class="score-box"><span>得分</span><b id="sSnake">0</b></div>' +
          '<div class="score-box"><span>最高</span><b id="bSnake">' + BP.best('snake') + '</b></div>' +
        '</div>' +
        '<div id="snakeWrap" style="position:relative;margin:0 auto;"></div>' +
        '<div class="dpads">' +
          '<button class="dpad" data-d="left" type="button">‹</button>' +
          '<button class="dpad" data-d="up" type="button">︿</button>' +
          '<button class="dpad" data-d="down" type="button">﹀</button>' +
          '<button class="dpad" data-d="right" type="button">›</button>' +
        '</div>' +
        '<div class="btn-row">' +
          '<button class="btn gray" id="pauseSnake" type="button">暂停</button>' +
          '<button class="btn" id="rSnake" type="button">重新开始</button>' +
        '</div>' +
        '<div class="tip">滑动画面或使用方向键控制，吃到粉色方块得分</div>' +
      '</div>';

    var wrap = stage.querySelector('#snakeWrap');
    var sEl = stage.querySelector('#sSnake');
    var bEl = stage.querySelector('#bSnake');
    var pauseBtn = stage.querySelector('#pauseSnake');
    var avail = Math.min(stage.clientWidth - 28, 320);
    cell = Math.floor(avail / N);
    size = cell * N;
    wrap.style.width = size + 'px';
    wrap.style.height = size + 'px';

    var cv = window.document.createElement('canvas');
    cv.width = size; cv.height = size;
    cv.style.width = size + 'px'; cv.style.height = size + 'px';
    wrap.appendChild(cv);
    var ctx = cv.getContext('2d');

    function placeFood() {
      var free = [], r, c, i, hit;
      for (r = 0; r < N; r++) {
        for (c = 0; c < N; c++) {
          hit = false;
          for (i = 0; i < snake.length; i++) { if (snake[i].x === c && snake[i].y === r) { hit = true; break; } }
          if (!hit) { free.push({ x: c, y: r }); }
        }
      }
      if (!free.length) { return; }
      food = free[BP.util.rand(0, free.length - 1)];
    }
    function reset() {
      snake = [{ x: 6, y: 10 }, { x: 5, y: 10 }, { x: 4, y: 10 }];
      dir = 'right'; nextDir = 'right'; score = 0; dead = false; paused = false;
      pauseBtn.innerHTML = '暂停';
      placeFood();
      sEl.innerHTML = '0';
      bEl.innerHTML = '' + BP.best('snake');
      clearOverlay();
      draw();
      restartTimer();
    }
    function restartTimer() {
      if (timer) { window.clearInterval(timer); }
      var speed = Math.max(85, 165 - Math.floor(score / 5) * 8);
      timer = window.setInterval(tick, speed);
    }
    function tick() {
      if (dead || paused) { return; }
      dir = nextDir;
      var head = { x: snake[0].x, y: snake[0].y };
      if (dir === 'left') { head.x--; } else if (dir === 'right') { head.x++; }
      else if (dir === 'up') { head.y--; } else { head.y++; }
      if (head.x < 0 || head.x >= N || head.y < 0 || head.y >= N) { gameOver(); return; }
      var i;
      for (i = 0; i < snake.length; i++) { if (snake[i].x === head.x && snake[i].y === head.y) { gameOver(); return; } }
      snake.unshift(head);
      if (food && head.x === food.x && head.y === food.y) {
        score += 10;
        sEl.innerHTML = '' + score;
        BP.setBest('snake', score);
        bEl.innerHTML = '' + BP.best('snake');
        placeFood();
        restartTimer();
      } else {
        snake.pop();
      }
      draw();
    }
    function draw() {
      ctx.fillStyle = '#FAFBFC';
      ctx.fillRect(0, 0, size, size);
      ctx.strokeStyle = '#EFF1F3';
      ctx.lineWidth = 1;
      var i;
      for (i = 1; i < N; i++) {
        ctx.beginPath(); ctx.moveTo(i * cell, 0); ctx.lineTo(i * cell, size); ctx.stroke();
        ctx.beginPath(); ctx.moveTo(0, i * cell); ctx.lineTo(size, i * cell); ctx.stroke();
      }
      if (food) {
        ctx.fillStyle = '#FB7299';
        ctx.fillRect(food.x * cell + 2, food.y * cell + 2, cell - 4, cell - 4);
      }
      for (i = snake.length - 1; i >= 0; i--) {
        ctx.fillStyle = (i === 0) ? '#23A98E' : '#4CD9B4';
        ctx.fillRect(snake[i].x * cell + 1, snake[i].y * cell + 1, cell - 2, cell - 2);
      }
    }
    function clearOverlay() {
      var o = wrap.querySelector('.overlay-win');
      if (o) { wrap.removeChild(o); }
    }
    function gameOver() {
      dead = true;
      if (timer) { window.clearInterval(timer); timer = null; }
      var o = window.document.createElement('div');
      o.className = 'overlay-win';
      o.innerHTML = '<h2>撞到了！</h2><p>本局得分 ' + score + ' · 最高 ' + BP.best('snake') + '</p>' +
                    '<button class="btn" id="againSnake" type="button">再来一局</button>';
      wrap.appendChild(o);
      o.querySelector('#againSnake').addEventListener('click', reset, false);
    }
    function setDir(d) {
      var opp = { left: 'right', right: 'left', up: 'down', down: 'up' };
      if (opp[dir] === d) { return; }
      nextDir = d;
    }

    unbinds.push(BP.swipe(cv, setDir));
    var dpads = stage.querySelector('.dpads');
    function onDpad(e) {
      var n = e.target;
      while (n && n !== dpads) {
        if (n.getAttribute && n.getAttribute('data-d')) { setDir(n.getAttribute('data-d')); return; }
        n = n.parentNode;
      }
    }
    dpads.addEventListener('click', onDpad, false);
    unbinds.push(function () { dpads.removeEventListener('click', onDpad, false); });

    function onKey(e) {
      var map = { 37: 'left', 38: 'up', 39: 'right', 40: 'down' };
      if (map[e.keyCode]) { e.preventDefault(); setDir(map[e.keyCode]); }
    }
    window.document.addEventListener('keydown', onKey, false);
    unbinds.push(function () { window.document.removeEventListener('keydown', onKey, false); });

    pauseBtn.addEventListener('click', function () {
      if (dead) { return; }
      paused = !paused;
      pauseBtn.innerHTML = paused ? '继续' : '暂停';
    }, false);
    stage.querySelector('#rSnake').addEventListener('click', reset, false);

    reset();

    return function () {
      if (timer) { window.clearInterval(timer); timer = null; }
      if (raf) { window.cancelAnimationFrame(raf); }
      var i;
      for (i = 0; i < unbinds.length; i++) { unbinds[i](); }
    };
  });
})(window);
