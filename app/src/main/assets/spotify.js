// Runs inside Spotify's own web player, in the signed-in page the user opened in the app. It only
// listens: what the player itself loads and shows (the library's playlists, a playlist's songs) is
// noted in window.__void, and the page is scrolled so the player loads the rest. It makes no
// request of its own and never sees the password.
(function () {
  if (window.__void || !/(^|\.)open\.spotify\.com$/.test(location.hostname)) return;
  var store = {
    lists: {},      // playlist id -> { id, name, owner, image, count }
    order: [],      // playlist ids in the order the library gave them
    libraryTotal: -1,
    tracks: {},     // playlist id -> { position: song }
    totals: {},     // playlist id -> number of songs
    me: false,      // the player loaded something that only a signed-in session gets
    heard: 0,       // replies looked at
    kinds: {},      // which kinds of replies came by, for the report when nothing is found
  };
  window.__void = store;

  function text(v) { return typeof v === "string" ? v : ""; }
  function idOf(uri, kind) {
    var m = new RegExp("^spotify:" + kind + ":([A-Za-z0-9]+)$").exec(text(uri));
    return m ? m[1] : null;
  }
  function picture(o) {
    try {
      var a = (o.images && (o.images.items || o.images)) || (o.coverArt && [o.coverArt]) || (o.image && [o.image]) || [];
      for (var i = 0; i < a.length; i++) {
        var s = a[i] && (a[i].sources || [a[i]]);
        for (var j = 0; s && j < s.length; j++) if (s[j] && text(s[j].url)) return s[j].url;
      }
    } catch (e) {}
    return "";
  }
  function addList(id, name, owner, image, count) {
    if (!id) return;
    var had = store.lists[id];
    if (!had) { had = store.lists[id] = { id: id, name: "", owner: "", image: "", count: -1 }; }
    if (name) had.name = name;
    if (owner) had.owner = owner;
    if (image) had.image = image;
    if (typeof count === "number" && count >= 0) had.count = count;
  }
  function inLibrary(id) { if (id && store.order.indexOf(id) < 0) store.order.push(id); }

  function ownerOf(o) {
    var w = o.ownerV2 || o.owner || {};
    w = w.data || w;
    return text(w.name) || text(w.displayName) || text(w.display_name);
  }

  // A song, in any of the shapes the player's replies use.
  function song(o) {
    if (!o || typeof o !== "object") return null;
    var uri = text(o.uri) || text(o._uri);
    var id = idOf(uri, "track");
    if (!id || !text(o.name)) return null;
    var artists = [];
    var a = o.artists || o.firstArtist || {};
    a = a.items || a;
    if (Array.isArray(a)) for (var i = 0; i < a.length; i++) {
      var n = a[i] && ((a[i].profile && a[i].profile.name) || a[i].name);
      if (text(n)) artists.push(n);
    }
    var album = o.albumOfTrack || o.album || {};
    var d = o.trackDuration || o.duration || {};
    var ms = typeof d === "number" ? d : (d.totalMilliseconds || o.duration_ms || 0);
    return { id: id, name: o.name, artists: artists, album: text(album.name), ms: ms, image: picture(album) };
  }
  // A row of a list: the song sits in a wrapper, which sometimes is what carries its address.
  function unwrap(w) {
    if (!w || typeof w !== "object") return null;
    var d = w.data && typeof w.data === "object" ? w.data : w;
    if (d !== w && !d.uri && !d._uri && (w._uri || w.uri)) { d = Object.assign({}, d); d.uri = w._uri || w.uri; }
    return song(d);
  }
  function entry(e) {
    if (!e || typeof e !== "object") return null;
    return unwrap(e.itemV2) || unwrap(e.track) || unwrap(e.item) || song(e);
  }
  function keep(list, items, offset, total) {
    if (!list || !Array.isArray(items)) return;
    var into = store.tracks[list] || (store.tracks[list] = {});
    for (var i = 0; i < items.length; i++) {
      var s = entry(items[i]);
      if (s) into[offset + i] = s;
    }
    if (typeof total === "number" && total >= 0) store.totals[list] = total;
  }

  // Every playlist found anywhere under the library part of a reply.
  function library(node, depth) {
    if (!node || typeof node !== "object" || depth > 12) return;
    if (Array.isArray(node)) { for (var i = 0; i < node.length; i++) library(node[i], depth + 1); return; }
    var uri = text(node.uri) || text(node._uri);
    var id = idOf(uri, "playlist");
    if (id && text(node.name)) {
      addList(id, node.name, ownerOf(node), picture(node), undefined);
      inLibrary(id);
      return;
    }
    if (uri === "spotify:collection:tracks" || node.__typename === "PseudoPlaylist") {
      addList("liked", text(node.name), "", picture(node), typeof node.count === "number" ? node.count : undefined);
      inLibrary("liked");
      return;
    }
    for (var k in node) if (Object.prototype.hasOwnProperty.call(node, k)) library(node[k], depth + 1);
  }

  function take(url, sent, body) {
    var json;
    try { json = JSON.parse(body); } catch (e) { return; }
    if (!json || typeof json !== "object") return;
    store.heard++;
    var asked = {};
    try {
      var q = /[?&]variables=([^&]+)/.exec(url);
      if (q) asked = JSON.parse(decodeURIComponent(q[1]));
      else if (sent) { var b = JSON.parse(sent); asked = b.variables || b; }
    } catch (e) {}
    var offset = typeof asked.offset === "number" ? asked.offset : 0;
    var data = json.data;
    if (!data || typeof data !== "object") return;
    for (var kind in data) store.kinds[kind] = (store.kinds[kind] || 0) + 1;
    var me = data.me;
    if (me && typeof me === "object") {
      store.me = true;
      for (var key in me) {
        var part = me[key];
        if (!part || typeof part !== "object") continue;
        store.kinds["me." + key] = (store.kinds["me." + key] || 0) + 1;
        if (/^library/i.test(key)) {
          // The liked songs come as the library's "tracks"; everything else under it is the list of playlists.
          var liked = part.tracks;
          if (liked && Array.isArray(liked.items)) {
            var at = liked.pagingInfo && typeof liked.pagingInfo.offset === "number" ? liked.pagingInfo.offset : offset;
            keep("liked", liked.items, at, liked.totalCount);
            addList("liked", "", "", "", liked.totalCount);
          } else {
            if (!asked.folderUri && typeof part.totalCount === "number") store.libraryTotal = part.totalCount;
            library(part, 0);
          }
        }
      }
    }
    var p = data.playlistV2 || data.playlist;
    if (p && typeof p === "object") {
      var id = idOf(p.uri, "playlist") || idOf(asked.uri, "playlist");
      var content = p.content || p.tracks || {};
      if (id) {
        addList(id, text(p.name), ownerOf(p), picture(p), content.totalCount);
        var from = content.pagingInfo && typeof content.pagingInfo.offset === "number" ? content.pagingInfo.offset : offset;
        keep(id, content.items, from, content.totalCount);
      }
    }
  }

  // Listening in on the player's own requests.
  var realFetch = window.fetch;
  if (typeof realFetch === "function") {
    window.fetch = function (input, init) {
      var reply = realFetch.apply(this, arguments);
      try {
        var url = typeof input === "string" ? input : (input && input.url) || String(input);
        if (/pathfinder|spclient|api\.spotify\.com/.test(url)) {
          var sent = init && typeof init.body === "string" ? init.body : "";
          reply.then(function (r) {
            try { r.clone().text().then(function (t) { take(url, sent, t); }, function () {}); } catch (e) {}
          }, function () {});
        }
      } catch (e) {}
      return reply;
    };
  }
  try {
    var open = XMLHttpRequest.prototype.open, send = XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.open = function (method, url) { this.__voidUrl = String(url); return open.apply(this, arguments); };
    XMLHttpRequest.prototype.send = function (body) {
      var x = this, url = x.__voidUrl || "";
      if (/pathfinder|spclient|api\.spotify\.com/.test(url)) {
        x.addEventListener("load", function () {
          try {
            var t = x.responseType === "" || x.responseType === "text" ? x.responseText : (x.responseType === "json" ? JSON.stringify(x.response) : "");
            if (t) take(url, typeof body === "string" ? body : "", t);
          } catch (e) {}
        });
      }
      return send.apply(this, arguments);
    };
  } catch (e) {}

  // What is on the page itself, for when the replies were not understood.
  function minutes(t) {
    var m = /^(\d+):(\d\d)(?::(\d\d))?$/.exec(t.trim());
    if (!m) return 0;
    return m[3] ? ((+m[1]) * 3600 + (+m[2]) * 60 + (+m[3])) * 1000 : ((+m[1]) * 60 + (+m[2])) * 1000;
  }
  function pageList() {
    var m = /\/playlist\/([A-Za-z0-9]+)/.exec(location.pathname);
    if (m) return m[1];
    return /\/collection\/tracks/.test(location.pathname) ? "liked" : null;
  }
  function look() {
    var i, nodes = document.querySelectorAll('[aria-labelledby*="spotify:playlist:"], [id^="listrow-title-spotify:playlist:"]');
    for (i = 0; i < nodes.length; i++) {
      var m = /spotify:playlist:([A-Za-z0-9]+)/.exec(nodes[i].getAttribute("aria-labelledby") || nodes[i].id || "");
      if (!m) continue;
      var title = document.getElementById("listrow-title-spotify:playlist:" + m[1]);
      var img = nodes[i].querySelector ? nodes[i].querySelector("img") : null;
      if (title && title.textContent) { addList(m[1], title.textContent.trim(), "", img ? img.src : "", undefined); inLibrary(m[1]); }
    }
    if (document.querySelector('[aria-labelledby*="spotify:collection:tracks"], [id^="listrow-title-spotify:collection:tracks"]')) {
      var liked = document.getElementById("listrow-title-spotify:collection:tracks");
      addList("liked", liked && liked.textContent ? liked.textContent.trim() : "", "", "", undefined);
      inLibrary("liked");
    }
    var list = pageList();
    if (!list) return;
    var grid = document.querySelector('[data-testid="playlist-tracklist"], [data-testid="track-list"]');
    var count = grid ? parseInt(grid.getAttribute("aria-rowcount") || "", 10) : NaN;
    if (!isNaN(count) && count > 0 && store.totals[list] === undefined) store.totals[list] = count - 1;
    var rows = document.querySelectorAll('[data-testid="tracklist-row"]');
    var into = store.tracks[list] || (store.tracks[list] = {});
    for (i = 0; i < rows.length; i++) {
      var row = rows[i];
      var holder = row.closest("[aria-rowindex]");
      var index = holder ? parseInt(holder.getAttribute("aria-rowindex"), 10) - 2 : NaN;
      var link = row.querySelector('a[href*="/track/"]');
      var id = link ? (/\/track\/([A-Za-z0-9]+)/.exec(link.getAttribute("href")) || [])[1] : null;
      if (isNaN(index) || index < 0 || !id || into[index]) continue;
      var artists = [], a = row.querySelectorAll('a[href*="/artist/"]');
      for (var j = 0; j < a.length; j++) if (a[j].textContent) artists.push(a[j].textContent.trim());
      var album = row.querySelector('a[href*="/album/"]');
      var ms = 0, cells = row.querySelectorAll("div, span");
      for (var c = cells.length - 1; c >= 0 && !ms; c--) if (cells[c].children.length === 0) ms = minutes(cells[c].textContent || "");
      var cover = row.querySelector("img");
      into[index] = { id: id, name: (link.textContent || "").trim(), artists: artists, album: album ? (album.textContent || "").trim() : "", ms: ms, image: cover ? cover.src : "" };
    }
  }

  function scroller(el) {
    for (var n = el; n && n !== document.documentElement; n = n.parentElement) {
      var s = getComputedStyle(n);
      if (/(auto|scroll)/.test(s.overflowY) && n.scrollHeight > n.clientHeight + 4) return n;
    }
    return null;
  }
  function advance(el) {
    var s = scroller(el);
    if (!s) return true;
    var before = s.scrollTop;
    s.scrollTop = before + Math.max(200, s.clientHeight * 0.85);
    return s.scrollTop <= before + 1;
  }

  // Called by the app a few times a second: note what is on the page, move it on, and say how far things are.
  store.step = function (what) {
    var end = false;
    try {
      look();
      if (what === "library") {
        var rows = document.querySelectorAll('[aria-labelledby*="spotify:playlist:"], [id^="listrow-title-spotify:"]');
        end = rows.length ? advance(rows[rows.length - 1]) : true;
      } else if (what === "tracks") {
        var songs = document.querySelectorAll('[data-testid="tracklist-row"]');
        end = songs.length ? advance(songs[songs.length - 1]) : false;
      }
    } catch (e) {}
    var list = pageList();
    var got = list && store.tracks[list] ? Object.keys(store.tracks[list]).length : 0;
    return JSON.stringify({
      path: location.pathname, me: store.me, signedIn: !!document.querySelector('[data-testid="user-widget-link"], [data-testid="user-widget-avatar"]'),
      wall: !!document.querySelector('[data-testid="login-button"]'),
      lists: store.order.length, libraryTotal: store.libraryTotal, list: list, got: got,
      total: list && store.totals[list] !== undefined ? store.totals[list] : -1, end: end, heard: store.heard,
      kinds: Object.keys(store.kinds).join(","),
    });
  };
  store.library = function () {
    var out = [];
    for (var i = 0; i < store.order.length; i++) if (store.lists[store.order[i]]) out.push(store.lists[store.order[i]]);
    return JSON.stringify(out);
  };
  store.songs = function (list) {
    var from = store.tracks[list] || {}, keys = Object.keys(from).map(Number).sort(function (a, b) { return a - b; }), out = [];
    for (var i = 0; i < keys.length; i++) out.push(from[keys[i]]);
    return JSON.stringify({ list: store.lists[list] || { id: list, name: "", owner: "", image: "", count: -1 }, total: store.totals[list] === undefined ? -1 : store.totals[list], songs: out });
  };
})();
