/* Try-it keyboard, Singlish typing, clipboard chips, themes and the live release info. */
(function () {
  "use strict";

  /* ---------- Singlish to Sinhala, the same rules as app/src/main/java/com/novakeys/app/Sinhala.kt ---------- */
  var HAL = "\u0DCA", ZWJ = "\u200D";
  var CONS = { chh: "ඡ", thh: "ථ", dhh: "ධ", zdh: "ඳ",
    kh: "ඛ", gh: "ඝ", ch: "ච", th: "ත", dh: "ද", ph: "ඵ", bh: "භ", sh: "ශ",
    Sh: "ෂ", zg: "ඟ", zj: "ඦ", zd: "ඬ", zk: "ඤ", zh: "ඥ",
    k: "ක", g: "ග", c: "ච", j: "ජ", J: "ඣ", t: "ට", T: "ඨ", d: "ඩ", D: "ඪ",
    n: "න", N: "ණ", p: "ප", b: "බ", B: "ඹ", m: "ම", y: "ය", Y: "ය", r: "ර",
    l: "ල", L: "ළ", w: "ව", v: "ව", s: "ස", S: "ෂ", h: "හ", f: "ෆ", q: "ද", z: "ස",
    K: "ක", G: "ඝ", C: "ච", P: "ඵ", M: "ම", W: "ව", V: "ව", F: "ෆ", Q: "ද", Z: "ස" };
  // Vowel: [sign after a consonant, letter on its own]
  var VOW = { aee: ["ෑ", "ඈ"], Aa: ["ෑ", "ඈ"], AA: ["ෑ", "ඈ"], aa: ["ා", "ආ"], ae: ["ැ", "ඇ"],
    A: ["ැ", "ඇ"], ai: ["ෛ", "ඓ"], au: ["ෞ", "ඖ"], ou: ["ෞ", "ඖ"], ii: ["ී", "ඊ"],
    ee: ["ේ", "ඒ"], uu: ["ූ", "ඌ"], oo: ["ෝ", "ඕ"], I: ["ී", "ඊ"], E: ["ෛ", "ඓ"],
    U: ["ු", "උ"], O: ["ො", "ඔ"],
    a: ["", "අ"], i: ["ි", "ඉ"], u: ["ු", "උ"], e: ["ෙ", "එ"], o: ["ො", "ඔ"] };
  var MARKS = { zn: "ං", x: "ං", H: "ඃ", X: "ඞ" };
  var own = Object.prototype.hasOwnProperty;

  function match(map, s, i) {
    for (var len = 3; len >= 1; len--) {
      if (i + len > s.length) continue;
      var k = s.substr(i, len);
      if (own.call(map, k)) return k;
    }
    return null;
  }

  function fromSinglish(latin) {
    var out = "", i = 0;
    function afterConsonant() {
      if (latin.startsWith("ruu", i)) { out += "ෲ"; i += 3; }
      else if (latin.startsWith("ru", i)) { out += "ෘ"; i += 2; }
      else {
        var vk = match(VOW, latin, i);
        if (vk) { out += VOW[vk][0]; i += vk.length; } else out += HAL;
      }
    }
    while (i < latin.length) {
      var mk = match(MARKS, latin, i);
      if (mk) { out += MARKS[mk]; i += mk.length; continue; }
      if (latin[i] === "R") {
        if (out.endsWith(HAL)) { out += "ර"; i++; afterConsonant(); }
        else if (latin.startsWith("Ru", i)) { out += "ඎ"; i += 2; }
        else { out += "ඍ"; i++; }
        continue;
      }
      var ck = match(CONS, latin, i);
      if (ck) {
        if ((ck === "y" || ck === "r") && out.endsWith(HAL)) out += ZWJ;
        out += CONS[ck]; i += ck.length; afterConsonant();
        continue;
      }
      var v = match(VOW, latin, i);
      if (v) { out += VOW[v][1]; i += v.length; continue; }
      out += latin[i]; i++;
    }
    return out;
  }

  // Other likely readings, for the suggestion row.
  function variants(latin) {
    var main = fromSinglish(latin), out = [];
    function add(s) { var c = fromSinglish(s); if (c !== main && out.indexOf(c) < 0) out.push(c); }
    if (latin.endsWith("a") && !latin.endsWith("aa")) add(latin + "a");
    add(latin.replace(/(?<!z)d(?!h)/g, "dh").replace(/t(?!h)/g, "th"));
    add(latin.replace(/(?<!z)dh(?!h)/g, "d").replace(/th(?!h)/g, "t"));
    add(latin.replace(/n/g, "N").replace(/l/g, "L"));
    return out;
  }
  window.LumiSinglish = fromSinglish;

  var box = document.getElementById("tryBox");
  if (!box) return;

  /* ---------- state: finished text, plus the Latin letters of the word being typed in Singlish ---------- */
  var text = "", word = "", lang = "en", shift = false, symbols = false, undo = null;
  var clips = ["call me on 0771234567"];
  var screen = document.getElementById("tryText"), strip = document.getElementById("tryStrip"),
    keysEl = document.getElementById("tryKeys"), note = document.getElementById("tryNote");

  function shown() { return text + (word ? fromSinglish(word) : ""); }
  function commit() { if (word) { text += fromSinglish(word); word = ""; } }

  // Delete one whole letter, so a Sinhala letter and its signs go together.
  function chop(s) {
    if (!s) return s;
    var parts = window.Intl && Intl.Segmenter ? Array.from(new Intl.Segmenter("si").segment(s), function (x) { return x.segment; }) : Array.from(s);
    parts.pop();
    return parts.join("");
  }

  function type(ch) {
    undo = null;
    if (lang === "si" && /^[A-Za-z]$/.test(ch)) word += ch;
    else { commit(); text += ch; }
    if (shift && /[A-Za-z]/.test(ch)) { shift = false; drawKeys(); }
    render();
  }
  function backspace() {
    undo = null;
    if (word) word = word.slice(0, -1); else text = chop(text);
    render();
  }
  function paste(s) {
    commit(); undo = text;
    text += (text && !/\s$/.test(text) ? " " : "") + s;
    render();
  }
  function addClip(s) {
    s = s.trim().slice(0, 200);
    if (!s) return;
    clips = [s].concat(clips.filter(function (c) { return c !== s; })).slice(0, 3);
  }

  /* ---------- what is on screen ---------- */
  function chip(label, fn, cls) {
    var b = document.createElement("button");
    b.type = "button"; b.className = "tchip" + (cls ? " " + cls : ""); b.textContent = label;
    b.addEventListener("click", fn);
    strip.appendChild(b);
  }
  function render() {
    screen.textContent = shown();
    screen.classList.toggle("empty", !shown());
    screen.scrollTop = screen.scrollHeight;
    strip.textContent = "";
    if (word) {
      chip(word, function () { text += word; word = ""; render(); }, "latinword");
      [fromSinglish(word)].concat(variants(word)).slice(0, 4).forEach(function (v, i) {
        chip(v, function () { text += v + " "; word = ""; render(); }, i ? "" : "main");
      });
      return;
    }
    if (undo !== null) chip("↶ Undo", function () { text = undo; undo = null; render(); }, "main");
    clips.forEach(function (c) {
      var num = c.match(/(?:\+?\d[\d -]{7,}\d)/);
      chip(c.length > 22 ? c.slice(0, 21) + "…" : c, function () { paste(c); });
      if (num && num[0] !== c) chip("☎ " + num[0], function () { paste(num[0]); });
    });
  }

  /* ---------- keys ---------- */
  var LETTERS = ["qwertyuiop", "asdfghjkl", "zxcvbnm"];
  var SYMBOLS = ["1234567890", "@#$_&-+()/", "*\"':;!?"];
  function key(label, cls, fn, aria) {
    var b = document.createElement("button");
    b.type = "button"; b.className = "tkey " + (cls || ""); b.textContent = label;
    if (aria) b.setAttribute("aria-label", aria);
    b.addEventListener("click", fn);
    return b;
  }
  function drawKeys() {
    var rows = symbols ? SYMBOLS : LETTERS;
    keysEl.textContent = "";
    rows.forEach(function (row, r) {
      var el = document.createElement("div"); el.className = "trow" + (r === 1 && !symbols ? " inset" : "");
      if (r === 2) el.appendChild(symbols ? key("=", "fn wide", function () { type("="); })
        : key("⇧", "fn wide" + (shift ? " on" : ""), function () { shift = !shift; drawKeys(); }, "Shift"));
      row.split("").forEach(function (c) {
        var ch = shift && !symbols ? c.toUpperCase() : c;
        var b = key(ch, "", function () { type(ch); });
        // In Singlish mode each key shows the Sinhala letter it gives.
        if (lang === "si" && !symbols) {
          var s = document.createElement("small");
          s.textContent = CONS[ch] || (VOW[ch] && VOW[ch][1]) || MARKS[ch] || "";
          b.appendChild(s);
        }
        el.appendChild(b);
      });
      if (r === 2) el.appendChild(key("⌫", "fn wide", backspace, "Delete"));
      keysEl.appendChild(el);
    });
    var bottom = document.createElement("div"); bottom.className = "trow";
    bottom.appendChild(key(symbols ? "ABC" : "?123", "fn wide", function () { symbols = !symbols; drawKeys(); }));
    bottom.appendChild(key(",", "fn", function () { type(","); }));
    bottom.appendChild(key(lang === "si" ? "සිං" : "EN", "fn", function () { setLang(lang === "si" ? "en" : "si"); }, "Switch language"));
    bottom.appendChild(key(lang === "si" ? "සිංහල" : "English", "space", function () { type(" "); }, "Space"));
    bottom.appendChild(key(".", "fn", function () { type("."); }));
    bottom.appendChild(key("↵", "enter wide", function () { type("\n"); }, "Enter"));
    keysEl.appendChild(bottom);
  }

  var langButtons = Array.prototype.slice.call(document.querySelectorAll("[data-lang]"));
  function setLang(l) {
    commit(); lang = l;
    langButtons.forEach(function (b) { b.classList.toggle("on", b.dataset.lang === l); });
    note.textContent = l === "si"
      ? "Type the sound in English letters: kohomadha → කොහොමද. Shift gives the other letters (N ණ, L ළ)."
      : "Tap the keys or use your own keyboard. Switch to සිංහල to type Singlish.";
    drawKeys(); render();
  }
  langButtons.forEach(function (b) { b.addEventListener("click", function () { setLang(b.dataset.lang); }); });

  var themeButtons = Array.prototype.slice.call(document.querySelectorAll("[data-theme]"));
  themeButtons.forEach(function (b) {
    b.addEventListener("click", function () {
      box.dataset.skin = b.dataset.theme;
      themeButtons.forEach(function (x) { x.classList.toggle("on", x === b); });
    });
  });

  // A real keyboard works while the box has focus.
  box.addEventListener("keydown", function (e) {
    if (e.ctrlKey || e.metaKey || e.altKey) return;
    if (e.target.tagName === "BUTTON" && (e.key === "Enter" || e.key === " ")) return;   // let the focused button press
    if (e.key === "Backspace") backspace();
    else if (e.key === "Enter") type("\n");
    else if (e.key.length === 1) type(e.key);
    else return;
    e.preventDefault();
  });
  box.addEventListener("paste", function (e) {
    var s = (e.clipboardData || window.clipboardData).getData("text");
    e.preventDefault(); addClip(s); paste(s.slice(0, 500));
  });

  document.getElementById("tryCopy").addEventListener("click", function () {
    var s = shown(), b = this;
    if (!s.trim()) return;
    addClip(s); render();
    function done(msg) { b.textContent = msg; setTimeout(function () { b.textContent = "Copy"; }, 1600); }
    if (navigator.clipboard) navigator.clipboard.writeText(s).then(function () { done("Copied"); }, function () { done("Added to chips"); });
    else done("Added to chips");
  });
  document.getElementById("tryClear").addEventListener("click", function () { undo = shown() || null; text = ""; word = ""; render(); });

  // The floating 3D keyboard steps aside while this section is on screen, so there is only one keyboard.
  var stage = document.getElementById("stage");
  new IntersectionObserver(function (es) { stage.classList.toggle("away", es[0].intersectionRatio > 0.3); document.body.classList.toggle("typing", es[0].intersectionRatio > 0.3); },
    { threshold: [0, 0.3, 0.6] }).observe(document.getElementById("try"));

  setLang("en");
})();

/* ---------- newest release: version, size and a direct APK link (the page's own text stays if this fails) ---------- */
(function () {
  "use strict";
  if (!window.fetch) return;
  fetch("https://api.github.com/repos/damsarachethiyaa-dev/lumi-keys/releases/latest")
    .then(function (r) { if (!r.ok) throw 0; return r.json(); })
    .then(function (rel) {
      var apk = (rel.assets || []).filter(function (a) { return /\.apk$/i.test(a.name); })[0];
      if (!apk) return;
      var v = rel.tag_name.replace(/^v/, ""), kb = Math.round(apk.size / 1000);
      document.querySelectorAll("a[data-apk]").forEach(function (a) { a.href = apk.browser_download_url; });
      document.querySelectorAll("[data-version]").forEach(function (e) { e.textContent = v; });
      document.querySelectorAll("[data-size]").forEach(function (e) { e.textContent = kb + " KB"; });
    })
    .catch(function () {});
})();
