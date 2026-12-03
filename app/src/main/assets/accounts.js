// Asks YouTube Music, from inside its own signed-in page, which accounts this sign-in can use.
// The site's own "Switch account" entry is followed first, exactly as the page would send it; the
// other spellings of the same question come after. It stops at the first answer that names an
// account. What is left in window.__voidAccounts is JSON: {"tries":[{"how","status","body"}]}.
(function () {
  window.__voidAccounts = null;
  var tries = [];
  function done() { window.__voidAccounts = JSON.stringify({ tries: tries }); }
  function named(text) { return typeof text === "string" && text.indexOf('"accountItem') >= 0; }

  (async function () {
    var cfg = window.ytcfg && typeof window.ytcfg.get === "function" ? function (k) { return window.ytcfg.get(k); } : function () { return undefined; };
    var origin = location.origin;
    var base = cfg("INNERTUBE_CONTEXT") || { client: { clientName: "WEB_REMIX", clientVersion: cfg("INNERTUBE_CLIENT_VERSION") || "1.20250101.01.00", hl: document.documentElement.lang || "en" } };
    var delegate = cfg("DELEGATED_SESSION_ID");
    var session = cfg("USER_SESSION_ID");

    function cookie(name) {
      var hit = document.cookie.match(new RegExp("(?:^|;\\s*)" + name + "=([^;]+)"));
      return hit ? hit[1] : null;
    }
    async function sha1(text) {
      var digest = await window.crypto.subtle.digest("SHA-1", new TextEncoder().encode(text));
      return Array.prototype.map.call(new Uint8Array(digest), function (b) { return ("0" + b.toString(16)).slice(-2); }).join("");
    }
    // The signature the site puts on its requests: one per cookie it holds, tied to the session when there is one.
    async function signature(tied) {
      if (!(window.crypto && window.crypto.subtle)) return null;
      var time = Math.floor(Date.now() / 1000);
      var parts = [];
      var kinds = [["SAPISIDHASH", cookie("SAPISID") || cookie("__Secure-3PAPISID")]];
      if (tied) kinds.push(["SAPISID1PHASH", cookie("__Secure-1PAPISID")], ["SAPISID3PHASH", cookie("__Secure-3PAPISID")]);
      for (var i = 0; i < kinds.length; i++) {
        var key = kinds[i][1];
        if (!key) continue;
        var hex = await sha1((tied && session ? session + " " : "") + time + " " + key + " " + origin);
        parts.push(kinds[i][0] + " " + time + "_" + hex + (tied && session ? "_u" : ""));
      }
      return parts.length ? parts.join(" ") : null;
    }
    async function headers(asPage) {
      var h = { "Content-Type": "application/json", "X-Origin": origin, "X-Goog-AuthUser": String(cfg("SESSION_INDEX") || 0) };
      var sign = await signature(asPage);
      if (sign) h["Authorization"] = sign;
      if (asPage) {
        if (cfg("VISITOR_DATA")) h["X-Goog-Visitor-Id"] = cfg("VISITOR_DATA");
        if (cfg("INNERTUBE_CONTEXT_CLIENT_NAME")) h["X-Youtube-Client-Name"] = String(cfg("INNERTUBE_CONTEXT_CLIENT_NAME"));
        if (cfg("INNERTUBE_CLIENT_VERSION")) h["X-Youtube-Client-Version"] = cfg("INNERTUBE_CLIENT_VERSION");
        h["X-Youtube-Bootstrap-Logged-In"] = "true";
        if (delegate) h["X-Goog-PageId"] = delegate;
      }
      return h;
    }
    function context(asPage, tracking) {
      var c = JSON.parse(JSON.stringify(base));
      if (!asPage && c.user) delete c.user.onBehalfOfUser;
      if (tracking) c.clickTracking = { clickTrackingParams: tracking };
      return c;
    }
    async function post(path, body, asPage) {
      var reply = await fetch("/youtubei/v1/" + path + "?prettyPrint=false", {
        method: "POST", credentials: "include", headers: await headers(asPage), body: JSON.stringify(body),
      });
      return { status: reply.status, body: await reply.text() };
    }
    async function attempt(how, run) {
      var got;
      try { got = await run(); } catch (e) { got = { status: 0, body: String(e) }; }
      tries.push({ how: how, status: got.status, body: String(got.body || "").slice(0, 300000) });
      return got.status === 200 && named(got.body);
    }
    // The "Switch account" entry of the site's own menu: the thing that asks for the accounts list.
    function entry(node) {
      if (!node || typeof node !== "object") return null;
      if (Array.isArray(node)) {
        for (var i = 0; i < node.length; i++) { var a = entry(node[i]); if (a) return a; }
        return null;
      }
      for (var key in node) {
        if (/^getAccount(Switcher|sList)\w*Endpoint$/.test(key) && node[key] && typeof node[key] === "object") {
          return { data: node[key], tracking: node.clickTrackingParams || null };
        }
      }
      for (var k in node) { var b = entry(node[k]); if (b) return b; }
      return null;
    }

    var asked = {};
    async function list(how, data, asPage, tracking) {
      var mark = (asPage ? "p" : "o") + JSON.stringify(data);
      if (asked[mark]) return false;
      asked[mark] = true;
      var body = Object.assign({}, data, { context: context(asPage, tracking) });
      return attempt(how, function () { return post("account/accounts_list", body, asPage); });
    }

    var switcher = { requestType: "ACCOUNTS_LIST_REQUEST_TYPE_CHANNEL_SWITCHER", callCircumstance: "SWITCHING_USERS_FULL" };
    var found = null;
    try {
      var menu = await post("account/account_menu", { context: context(true) }, true);
      if (menu.status === 200) found = entry(JSON.parse(menu.body));
      if (!found) tries.push({ how: "menu", status: menu.status, body: String(menu.body || "").slice(0, 300000) });
    } catch (e) { tries.push({ how: "menu", status: 0, body: String(e) }); }

    if (found && await list("menu entry", found.data, true, found.tracking)) return;
    if (await list("page", { hack: true }, true)) return;
    if (await list("page switcher", switcher, true)) return;
    if (await list("owner", { hack: true }, false)) return;
    if (await list("owner switcher", switcher, false)) return;
    await attempt("old address", async function () {
      var reply = await fetch("/getAccountSwitcherEndpoint", { credentials: "include" });
      var text = await reply.text();
      return { status: reply.status, body: text.replace(/^\)\]\}'\s*/, "") };
    });
  })().catch(function (e) { tries.push({ how: "script", status: 0, body: String(e) }); }).then(done, done);
})();
