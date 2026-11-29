/* BiliPai Games - 入口与路由（纯 ES5） */
(function (window, document) {
  'use strict';

  function renderHome() {
    var BP = window.BP;
    var box = document.getElementById('cardList');
    var html = '';
    var i, g, best;
    for (i = 0; i < BP.list.length; i++) {
      g = BP.list[i];
      best = BP.best(g.id);
      html += '<div class="card" data-id="' + g.id + '">' +
                '<div class="card-in">' +
                  (best > 0 ? '<span class="best-tag">最高 ' + best + '</span>' : '') +
                  '<div class="ico ' + g.cls + '">' + g.ico + '</div>' +
                  '<h3>' + g.name + '</h3>' +
                  '<p>' + g.desc + '</p>' +
                '</div>' +
              '</div>';
    }
    box.innerHTML = html;
    document.getElementById('statGames').innerHTML = '' + BP.list.length;
    document.getElementById('statPlays').innerHTML = '' + BP.plays();
  }

  function refreshStats() {
    document.getElementById('statPlays').innerHTML = '' + window.BP.plays();
  }

  function route() {
    var h = window.location.hash || '';
    if (h.indexOf('#g/') === 0) {
      window.BP.start(h.substring(3));
      refreshStats();
    } else {
      window.BP.home();
      renderHome();
    }
  }

  function init() {
    var cards = document.getElementById('cardList');
    cards.addEventListener('click', function (e) {
      var node = e.target;
      while (node && node !== cards) {
        if (node.className && (' ' + node.className + ' ').indexOf(' card ') >= 0) {
          var id = node.getAttribute('data-id');
          if (id) { window.location.hash = '#g/' + id; }
          return;
        }
        node = node.parentNode;
      }
    }, false);

    document.getElementById('btnBack').addEventListener('click', function () {
      window.location.hash = '#home';
    }, false);

    window.addEventListener('hashchange', route, false);
    renderHome();
    route();
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init, false);
  } else {
    init();
  }
})(window, document);
