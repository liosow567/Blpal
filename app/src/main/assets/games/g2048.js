/* 2048 - 纯 ES5 */
(function (window) {
  'use strict';
  window.BP.register('2048', function (stage, BP) {
    var grid = [], score = 0, over = false, unbinds = [];

    stage.innerHTML =
      '<div class="panel">' +
        '<div class="score-row">' +
          '<div class="score-box"><span>分数</span><b id="s2048">0</b></div>' +
          '<div class="score-box"><span>最高</span><b id="b2048">' + BP.best('2048') + '</b></div>' +
        '</div>' +
        '<div id="board" class="board2048"></div>' +
        '<div class="dpads">' +
          '<button class="dpad" data-d="left" type="button">‹</button>' +
          '<button class="dpad" data-d="up" type="button">︿</button>' +
          '<button class="dpad" data-d="down" type="button">﹀</button>' +
          '<button class="dpad" data-d="right" type="button">›</button>' +
        '</div>' +
        '<div class="btn-row"><button class="btn gray" id="r2048" type="button">重新开始</button></div>' +
        '<div class="tip">在棋盘上滑动，或用下方方向键合并相同数字</div>' +
      '</div>';

    var board = stage.querySelector('#board');
    var sEl = stage.querySelector('#s2048');
    var bEl = stage.querySelector('#b2048');

    function emptyCells() {
      var out = [], r, c;
      for (r = 0; r < 4; r++) { for (c = 0; c < 4; c++) { if (grid[r][c] === 0) { out.push([r, c]); } } }
      return out;
    }
    function addRandom() {
      var cells = emptyCells();
      if (!cells.length) { return; }
      var p = cells[BP.util.rand(0, cells.length - 1)];
      grid[p[0]][p[1]] = (Math.random() < 0.9) ? 2 : 4;
    }
    function squash(line) {
      var arr = [], i;
      for (i = 0; i < line.length; i++) { if (line[i] !== 0) { arr.push(line[i]); } }
      var out = [];
      i = 0;
      while (i < arr.length) {
        if (i + 1 < arr.length && arr[i] === arr[i + 1]) {
          out.push(arr[i] * 2); score += arr[i] * 2; i += 2;
        } else { out.push(arr[i]); i++; }
      }
      while (out.length < 4) { out.push(0); }
      return out;
    }
    function render() {
      var html = '', r, c, v, cls;
      for (r = 0; r < 4; r++) {
        html += '<div class="cell-row">';
        for (c = 0; c < 4; c++) {
          v = grid[r][c];
          cls = v ? 'v' + v : '';
          if (v > 2048) { cls = 'big'; }
          html += '<div class="cell ' + cls + '">' + (v ? v : '') + '</div>';
        }
        html += '</div>';
      }
      if (over) {
        html += '<div class="overlay-win"><h2>游戏结束</h2><p>本局得分 ' + score + '</p>' +
                '<button class="btn" id="again2048" type="button">再来一局</button></div>';
      }
      board.innerHTML = html;
      var cells = board.querySelectorAll('.cell');
      if (cells.length) {
        var w = cells[0].offsetWidth;
        for (r = 0; r < cells.length; r++) {
          cells[r].style.height = w + 'px';
          cells[r].style.fontSize = Math.round(w * 0.36) + 'px';
        }
      }
      sEl.innerHTML = '' + score;
      bEl.innerHTML = '' + BP.best('2048');
      if (over) {
        stage.querySelector('#again2048').addEventListener('click', restart, false);
      }
    }
    function canMove() {
      var r, c;
      for (r = 0; r < 4; r++) { for (c = 0; c < 4; c++) { if (grid[r][c] === 0) { return true; } } }
      for (r = 0; r < 4; r++) {
        for (c = 0; c < 4; c++) {
          if (c < 3 && grid[r][c] === grid[r][c + 1]) { return true; }
          if (r < 3 && grid[r][c] === grid[r + 1][c]) { return true; }
        }
      }
      return false;
    }
    function move(dir) {
      if (over) { return; }
      var before = JSON.stringify(grid), r, c, line, res;
      if (dir === 'left' || dir === 'right') {
        for (r = 0; r < 4; r++) {
          line = grid[r].slice(0);
          if (dir === 'right') { line.reverse(); }
          res = squash(line);
          if (dir === 'right') { res.reverse(); }
          grid[r] = res;
        }
      } else {
        for (c = 0; c < 4; c++) {
          line = [];
          for (r = 0; r < 4; r++) { line.push(grid[r][c]); }
          if (dir === 'down') { line.reverse(); }
          res = squash(line);
          if (dir === 'down') { res.reverse(); }
          for (r = 0; r < 4; r++) { grid[r][c] = res[r]; }
        }
      }
      if (JSON.stringify(grid) === before) { return; }
      addRandom();
      BP.setBest('2048', score);
      if (!canMove()) { over = true; }
      render();
    }
    function restart() {
      grid = [[0,0,0,0],[0,0,0,0],[0,0,0,0],[0,0,0,0]];
      score = 0; over = false;
      addRandom(); addRandom();
      render();
    }

    unbinds.push(BP.swipe(board, function (d) { move(d); }));
    var dpads = stage.querySelector('.dpads');
    function onDpad(e) {
      var n = e.target;
      while (n && n !== dpads) {
        if (n.getAttribute && n.getAttribute('data-d')) { move(n.getAttribute('data-d')); return; }
        n = n.parentNode;
      }
    }
    dpads.addEventListener('click', onDpad, false);
    unbinds.push(function () { dpads.removeEventListener('click', onDpad, false); });

    function onKey(e) {
      var map = { 37: 'left', 38: 'up', 39: 'right', 40: 'down' };
      if (map[e.keyCode]) { e.preventDefault(); move(map[e.keyCode]); }
    }
    window.document.addEventListener('keydown', onKey, false);
    unbinds.push(function () { window.document.removeEventListener('keydown', onKey, false); });

    stage.querySelector('#r2048').addEventListener('click', restart, false);
    restart();

    return function () {
      var i;
      for (i = 0; i < unbinds.length; i++) { unbinds[i](); }
    };
  });
})(window);
