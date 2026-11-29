/* 打砖块 - 纯 ES5 + Canvas */
(function (window) {
  'use strict';
  window.BP.register('breakout', function (stage, BP) {
    var W = Math.min(stage.clientWidth - 28, 320), H = Math.round(W * 1.25);
    var cv, ctx, paddle, ball, bricks, score, lives, dead, won, paused, stopped = false, raf = null;
    var unbinds = [];
    var COLORS = ['#FB7299', '#FF9BB4', '#7B8CFF', '#FFA726', '#4AB8F5', '#23C9A6'];

    stage.innerHTML =
      '<div class="panel">' +
        '<div class="score-row">' +
          '<div class="score-box"><span>得分</span><b id="sBrk">0</b></div>' +
          '<div class="score-box"><span>生命</span><b id="lBrk">3</b></div>' +
          '<div class="score-box"><span>最高</span><b id="bBrk">' + BP.best('breakout') + '</b></div>' +
        '</div>' +
        '<div id="brkWrap" style="position:relative;margin:0 auto;"></div>' +
        '<div class="btn-row">' +
          '<button class="btn gray" id="pauseBrk" type="button">暂停</button>' +
          '<button class="btn" id="rBrk" type="button">重新开始</button>' +
        '</div>' +
        '<div class="tip">手指 / 鼠标左右移动挡板，接住小球打掉所有砖块</div>' +
      '</div>';

    var wrap = stage.querySelector('#brkWrap');
    var sEl = stage.querySelector('#sBrk');
    var lEl = stage.querySelector('#lBrk');
    var bEl = stage.querySelector('#bBrk');
    var pauseBtn = stage.querySelector('#pauseBrk');
    wrap.style.width = W + 'px';
    wrap.style.height = H + 'px';
    cv = window.document.createElement('canvas');
    cv.width = W; cv.height = H;
    cv.style.width = W + 'px'; cv.style.height = H + 'px';
    wrap.appendChild(cv);
    ctx = cv.getContext('2d');

    function buildBricks() {
      bricks = [];
      var cols = 6, rows = 4, gap = 4, x0 = 8, y0 = 12;
      var bw = (W - x0 * 2 - gap * (cols - 1)) / cols, bh = 16, r, c;
      for (r = 0; r < rows; r++) {
        for (c = 0; c < cols; c++) {
          bricks.push({ x: x0 + c * (bw + gap), y: y0 + r * (bh + gap), w: bw, h: bh, alive: true, color: COLORS[r % COLORS.length] });
        }
      }
    }
    function resetBall() {
      ball = { x: W / 2, y: H - 46, r: 6, vx: 2.3, vy: -2.9 };
    }
    function reset() {
      paddle = { w: Math.round(W * 0.24), h: 9, x: (W - Math.round(W * 0.24)) / 2, y: H - 24 };
      resetBall();
      buildBricks();
      score = 0; lives = 3; dead = false; won = false; paused = false; stopped = false;
      pauseBtn.innerHTML = '暂停';
      sEl.innerHTML = '0'; lEl.innerHTML = '3';
      bEl.innerHTML = '' + BP.best('breakout');
      var old = wrap.querySelector('.overlay-win');
      if (old) { wrap.removeChild(old); }
      draw();
      if (raf) { window.cancelAnimationFrame(raf); }
      raf = window.requestAnimationFrame(frame);
    }
    function frame() {
      if (stopped || dead || won || paused) { return; }
      update();
      draw();
      if (!stopped && !dead && !won) { raf = window.requestAnimationFrame(frame); }
    }
    function update() {
      var i, b, rel;
      ball.x += ball.vx; ball.y += ball.vy;
      if (ball.x - ball.r < 0) { ball.x = ball.r; ball.vx = Math.abs(ball.vx); }
      if (ball.x + ball.r > W) { ball.x = W - ball.r; ball.vx = -Math.abs(ball.vx); }
      if (ball.y - ball.r < 0) { ball.y = ball.r; ball.vy = Math.abs(ball.vy); }
      if (ball.vy > 0 && ball.y + ball.r >= paddle.y && ball.y - ball.r <= paddle.y + paddle.h &&
          ball.x >= paddle.x - ball.r && ball.x <= paddle.x + paddle.w + ball.r) {
        ball.y = paddle.y - ball.r;
        rel = (ball.x - (paddle.x + paddle.w / 2)) / (paddle.w / 2);
        ball.vx = rel * 3.1;
        ball.vy = -Math.abs(ball.vy);
      }
      for (i = 0; i < bricks.length; i++) {
        b = bricks[i];
        if (!b.alive) { continue; }
        if (ball.x + ball.r > b.x && ball.x - ball.r < b.x + b.w &&
            ball.y + ball.r > b.y && ball.y - ball.r < b.y + b.h) {
          b.alive = false;
          ball.vy = -ball.vy;
          score += 10;
          sEl.innerHTML = '' + score;
          BP.setBest('breakout', score);
          bEl.innerHTML = '' + BP.best('breakout');
          break;
        }
      }
      var left = 0;
      for (i = 0; i < bricks.length; i++) { if (bricks[i].alive) { left++; } }
      if (left === 0) { finish(true); return; }
      if (ball.y - ball.r > H) {
        lives--;
        lEl.innerHTML = '' + lives;
        if (lives <= 0) { finish(false); return; }
        resetBall();
      }
    }
    function draw() {
      ctx.fillStyle = '#FAFBFC';
      ctx.fillRect(0, 0, W, H);
      var i, b;
      for (i = 0; i < bricks.length; i++) {
        b = bricks[i];
        if (!b.alive) { continue; }
        ctx.fillStyle = b.color;
        ctx.fillRect(b.x, b.y, b.w, b.h);
      }
      ctx.fillStyle = '#FB7299';
      ctx.fillRect(paddle.x, paddle.y, paddle.w, paddle.h);
      ctx.beginPath();
      ctx.arc(ball.x, ball.y, ball.r, 0, Math.PI * 2);
      ctx.fillStyle = '#23A98E';
      ctx.fill();
    }
    function finish(success) {
      won = success; dead = !success;
      var o = window.document.createElement('div');
      o.className = 'overlay-win';
      o.innerHTML = '<h2>' + (success ? '全部通关！' : '游戏结束') + '</h2>' +
                    '<p>得分 ' + score + ' · 最高 ' + BP.best('breakout') + '</p>' +
                    '<button class="btn" id="againBrk" type="button">再来一局</button>';
      wrap.appendChild(o);
      o.querySelector('#againBrk').addEventListener('click', reset, false);
      draw();
    }
    function movePaddle(e) {
      var t = e.touches ? e.touches[0] : e;
      var rect = cv.getBoundingClientRect();
      var x = t.clientX - rect.left;
      paddle.x = x - paddle.w / 2;
      if (paddle.x < 0) { paddle.x = 0; }
      if (paddle.x > W - paddle.w) { paddle.x = W - paddle.w; }
      if (e.cancelable) { e.preventDefault(); }
    }
    function onTouchStart(e) { movePaddle(e); }

    cv.addEventListener('touchstart', onTouchStart, false);
    cv.addEventListener('touchmove', movePaddle, false);
    cv.addEventListener('mousemove', movePaddle, false);
    unbinds.push(function () {
      cv.removeEventListener('touchstart', onTouchStart, false);
      cv.removeEventListener('touchmove', movePaddle, false);
      cv.removeEventListener('mousemove', movePaddle, false);
    });

    pauseBtn.addEventListener('click', function () {
      if (dead || won) { return; }
      paused = !paused;
      pauseBtn.innerHTML = paused ? '继续' : '暂停';
      if (!paused) { raf = window.requestAnimationFrame(frame); }
    }, false);
    stage.querySelector('#rBrk').addEventListener('click', reset, false);

    reset();

    return function () {
      stopped = true;
      if (raf) { window.cancelAnimationFrame(raf); }
      var i;
      for (i = 0; i < unbinds.length; i++) { unbinds[i](); }
    };
  });
})(window);
