/* New in 1.1.0: press effects (Effects.kt), letter styles (LetterStyle.kt) and languages (Language.kt), moved to the page. */
(function () {
'use strict'
var $ = function (s, r) { return (r || document).querySelector(s) }, $$ = function (s, r) { return [].slice.call((r || document).querySelectorAll(s)) }
var root = document.documentElement, calm = matchMedia('(prefers-reduced-motion: reduce)'), TAU = Math.PI * 2
function make(tag, text, cls) { var e = document.createElement(tag); if (text) e.textContent = text; if (cls) e.className = cls; if (tag === 'button') e.type = 'button'; return e }
function r(a, b) { return a + Math.random() * (b - a) }

// ---- Press effects
// kinds: 0 off, 1 bubbles, 2 sparkles, 3 spirals, 4 own picture, 5 oil, 6 confetti
var MOVES = ['Off', 'Squish', 'Bounce', 'Jelly', 'Wave'], KINDS = [[0, 'Off'], [5, 'Oil'], [1, 'Bubbles'], [2, 'Sparkles'], [3, 'Spirals'], [6, 'Confetti'], [4, 'Your picture']], kind = 5, own = null, sprites = {}, layers = []
function colours() {
  var h = getComputedStyle(root).getPropertyValue('--accent').trim(), n = [1, 3, 5].map(function (i) { return parseInt(h.substr(i, 2), 16) / 255 })
  var hi = Math.max.apply(0, n), lo = Math.min.apply(0, n), d = hi - lo || 1, hue = hi === n[0] ? (n[1] - n[2]) / d : hi === n[1] ? 2 + (n[2] - n[0]) / d : 4 + (n[0] - n[1]) / d
  hue = (hue * 60 + 360) % 360
  return [0, 38, -34].map(function (o) { return 'hsl(' + (hue + o + 360) % 360 + ' ' + (root.dataset.dark === '' ? '95% 76%' : '78% 42%') + ')' })
}
function sprite(k, colour) {
  var c = document.createElement('canvas'), n = 90, m = n / 2, g = c.getContext('2d'); c.width = c.height = n
  function glow(x, y, rad, a) { var q = g.createRadialGradient(x, y, 0, x, y, rad); q.addColorStop(0, 'rgba(255,255,255,' + a + ')'); q.addColorStop(1, 'rgba(255,255,255,0)'); g.fillStyle = q; g.beginPath(); g.arc(x, y, rad, 0, TAU); g.fill() }
  g.fillStyle = colour
  if (k === 1) {
    [[1, .12], [.97, .1], [.93, .16], [.89, .16]].forEach(function (q) { g.globalAlpha = q[1]; g.beginPath(); g.arc(m, m, m * .94 * q[0], 0, TAU); g.fill() })
    var q = g.createRadialGradient(m, m, m * .55, m, m, m * .93); q.addColorStop(0, 'rgba(0,0,0,0)'); q.addColorStop(1, colour); g.globalAlpha = .75; g.fillStyle = q; g.beginPath(); g.arc(m, m, m * .93, 0, TAU); g.fill()
    g.globalAlpha = 1; glow(m * .68, m * .58, m * .34, .95); glow(m * 1.34, m * 1.42, m * .23, .5)
  } else if (k === 2) {
    var star = function (R) { g.beginPath(); g.moveTo(m, m - R); for (var i = 1; i < 5; i++) { var a = i * Math.PI / 2 - Math.PI / 2, w = a - Math.PI / 4; g.quadraticCurveTo(m + Math.cos(w) * R * .13, m + Math.sin(w) * R * .13, m + Math.cos(a) * R, m + Math.sin(a) * R) } g.fill() }
    star(m * .97); g.fillStyle = 'rgba(255,255,255,.92)'; star(m * .56)
  } else for (var i = 0; i <= 150; i++) { var t = i / 150, a = t * TAU * 2.1, R = m * (.06 + .76 * t); g.beginPath(); g.arc(m + Math.cos(a) * R, m + Math.sin(a) * R, m * (.035 + .08 * Math.sin(Math.PI * Math.min(1, t * 1.08))), 0, TAU); g.fill() }
  return c
}
/** The app's oil film, painted once and then turned against itself. */
function film(shift) {
  function hash(x, y) { var a = Math.sin(x * 127.1 + y * 311.7 + shift) * 43758.5453; return a - Math.floor(a) }
  function noise(x, y) { var i = Math.floor(x), j = Math.floor(y), u = x - i, v = y - j; u = u * u * (3 - 2 * u); v = v * v * (3 - 2 * v); var a = hash(i, j), b = hash(i, j + 1); a += (hash(i + 1, j) - a) * u; b += (hash(i + 1, j + 1) - b) * u; return a + (b - a) * v }
  var n = 200, c = document.createElement('canvas'), g = c.getContext('2d'), im = g.createImageData(n, n), o = im.data; c.width = c.height = n; im = g.createImageData(n, n); o = im.data
  for (var y = 0, k = 0; y < n; y++) for (var x = 0; x < n; x++, k += 4) {
    var p = x * 2 / n - 1, q = y * 2 / n - 1, d = Math.hypot(p, q); if (d > 1) continue
    var w = noise(p * 2.1 + 7, q * 2.1 + 3), z = noise(p * 2.1 + 12, q * 2.1 + 9), f = noise(p * 2.8 + w * 2.6 + 4, q * 2.8 + z * 2.6 + 1), rim = .98 - .34 * noise(p / (d || 1) * 1.35 + 20, q / (d || 1) * 1.35 + 20)
    var m = Math.min(1, Math.max(0, (rim - d) / .28)), t = f * 1.9 + w * .9 + d * .8, light = Math.max(0, noise(p * 4 + z * 3 + 30, q * 4 + w * 3) - .62) * 200
    for (var i = 0; i < 3; i++) o[k + i] = ([.56, .47, .6][i] + [.42, .33, .38][i] * Math.cos(TAU * (t * [.92, 1, 1.1][i] + [0, .17, .42][i]))) * 255 + light
    o[k + 3] = m * m * (3 - 2 * m) * 190
  }
  g.putImageData(im, 0, 0); return c
}
var films = null, PAPER = ['#ff5a7a', '#ffc83d', '#39c6a4', '#4c8dff', '#a66bff'].map(function (h) { var c = document.createElement('canvas'), g = c.getContext('2d'); c.width = 24; c.height = 40; g.fillStyle = h; g.beginPath(); g.roundRect ? g.roundRect(0, 0, 24, 40, 5) : g.rect(0, 0, 24, 40); g.fill(); g.fillStyle = 'rgba(255,255,255,.27)'; g.fillRect(0, 0, 24, 18); return c })
function pictures() {
  if (kind === 5) return films = films || [film(1), film(40), film(90)]
  if (kind === 6) return PAPER
  if (kind === 4) return own ? [own] : []
  return colours().map(function (c) { var key = kind + c; return sprites[key] = sprites[key] || sprite(kind, c) })
}
/** A canvas over [host] that pieces fly across. With [keys] it is for oil: it lies under [before] and stays on those keys. */
function layer(host, keys, before) {
  var c = make('canvas', '', 'fx'); c.setAttribute('aria-hidden', 'true'); host.insertBefore(c, before || null); if (before) c.style.zIndex = 0
  var glass = null
  function outline() { var h = host.getBoundingClientRect(), e = before ? 2 : 0, one = keys[0].getBoundingClientRect().width; glass = new Path2D(); keys.forEach(function (k) { var q = k.getBoundingClientRect(), rad = Math.max(0, Math.min(q.height / 2 - e, before ? one * .36 : parseFloat(getComputedStyle(k).borderRadius) || 12)), x = q.left - h.left + e, y = q.top - h.top + e, w = Math.max(1, q.width - 2 * e), t = Math.max(1, q.height - 2 * e); if (glass.roundRect) glass.roundRect(x, y, w, t, rad); else glass.rect(x, y, w, t) }) }
  var g = c.getContext('2d'), bits = [], on = 0, last = 0, W = 0, H = 0
  function size() { var d = Math.min(2, devicePixelRatio || 1); W = c.clientWidth; H = c.clientHeight; if (c.width !== Math.round(W * d) || c.height !== Math.round(H * d)) { c.width = Math.round(W * d); c.height = Math.round(H * d) } g.setTransform(d, 0, 0, d, 0, 0) }
  function step(now) {
    var dt = Math.min(.04, (now - last) / 1000 || .016); last = now; g.clearRect(0, 0, W, H); g.save(); if (glass) g.clip(glass)
    bits = bits.filter(function (b) {
      b.age += dt; var t = b.age / b.life, s = b.size, al = 1; if (t >= 1) return false
      b.a += b.spin * dt
      if (b.move === 4) {
        var out = 1 - Math.pow(1 - Math.min(1, t * 1.9), 3), dry = t < .55 ? 1 : (1 - t) / .45, R = b.size * (.25 + .75 * out); dry = dry * dry * (3 - 2 * dry)
        for (var h = 0; h < 2; h++) { g.save(); g.globalAlpha = dry * (before ? .86 : .72) * (h ? .5 : .8) * Math.min(1, b.age * 16); g.translate(b.x, b.y); g.rotate(h ? -b.a * 1.3 + 2 : b.a); g.scale(R / 100 * (h ? .84 : 1), R / 100 * (h ? .9 : .94)); if (h) g.globalCompositeOperation = 'overlay'; g.drawImage(h ? b.im2 : b.im, -100, -100); g.restore() }
        return true
      }
      var flip = 1
      if (b.move === 3) { b.vx = b.vx * Math.exp(-1.5 * dt) + Math.sin(b.age * 8 + b.n) * 110 * dt; b.vy = b.vy * Math.exp(-1.1 * dt) + 420 * dt; b.x += b.vx * dt; b.y += b.vy * dt; al = Math.min(1, (1 - t) * 3.5); flip = .12 + .88 * Math.abs(Math.cos(b.age * 9 + b.n)) } else
      if (b.move === 0) { b.x += (b.vx + Math.sin(b.age * 7 + b.n) * 24) * dt; b.y += b.vy * dt; s *= Math.min(1, .35 + t * 3.2) * (t > .86 ? 1 + (t - .86) * 3 : 1); al = t > .86 ? (1 - t) / .14 : 1 }
      else if (b.move === 1) { var d = Math.exp(-3.2 * dt); b.vx *= d; b.vy = b.vy * d + 230 * dt; b.x += b.vx * dt; b.y += b.vy * dt; s *= Math.min(1, t * 7) * (1 - t * t) * (.78 + .22 * Math.sin(b.age * 26 + b.n)); al = Math.min(1, (1 - t) * 2.4) }
      else { if (b.vy) { var o = 1 - Math.pow(1 - t, 2.2), q = b.vx + o * 5.4; b.x = b.hx + Math.cos(q) * b.vy * o; b.y = b.hy + Math.sin(q) * b.vy * o * .82; s *= Math.min(1, t * 6) * (1 - t * .55) } else s *= .3 + .95 * (1 - (1 - t) * (1 - t)); al = t < .45 ? 1 : (1 - t) / .55 }
      var f = s / Math.max(b.im.width, b.im.height)
      g.save(); g.globalAlpha = Math.max(0, al); g.translate(b.x, b.y); g.rotate(b.a); g.scale(f * flip, f); g.drawImage(b.im, -b.im.width / 2, -b.im.height / 2); g.restore()
      return true
    }); g.restore()
    if (bits.length) on = requestAnimationFrame(step); else { on = 0; g.clearRect(0, 0, W, H) }
  }
  return { burst: function (x, y, few) {
    var p = pictures(); if (!kind || !p.length || calm.matches) return
    var move = kind === 5 ? 4 : kind === 6 ? 3 : kind === 1 ? 0 : kind === 2 || kind === 4 ? 1 : 2, n = few || move === 4 ? 1 : move === 1 ? 9 : move === 3 ? 10 : 6, turn = r(0, TAU), z = Math.min(1.5, Math.max(1, innerWidth / 900))
    for (var i = 0; i < n; i++) {
      var b = { im: p[Math.floor(Math.random() * p.length)], age: 0, move: move, hx: x, hy: y, x: x, y: y, n: i * 2 }
      if (move === 4) { b.im2 = p[(p.indexOf(b.im) + 1) % 3]; b.size = (few ? 60 : 120) * z; b.life = 1.5; b.a = r(0, 6); b.spin = r(.35, .7) * (Math.random() < .5 ? -1 : 1) }
      else if (move === 3) { b.vx = r(-130, 130) * z; b.vy = r(-320, -150) * z; b.size = r(9, 17) * z; b.life = r(.8, 1.35); b.a = r(0, 6); b.spin = r(-6, 6) }
      else if (move === 0) { b.x += r(-18, 18); b.y += r(-9, 9); b.vx = r(-18, 18); b.vy = r(-150, -65) * z; b.size = r(9, 25) * z; b.life = r(.65, 1.15); b.a = 0; b.spin = 0 }
      else if (move === 1) { var a = turn + TAU * (i + r(-.3, .3)) / n, v = r(85, 210) * z; b.vx = Math.cos(a) * v; b.vy = Math.sin(a) * v - 50; b.size = r(10, kind === 4 ? 30 : 23) * z; b.life = r(.45, .85); b.a = r(0, 1.5); b.spin = r(-4, 4) }
      else { var big = !i && !few; b.vx = turn + TAU * i / n; b.vy = big ? 0 : r(42, 72) * z; b.size = (big ? 56 : r(11, 20)) * z; b.life = big ? .62 : r(.6, .95); b.a = r(0, 6); b.spin = big ? -9 : -7 }
      bits.push(b)
    }
    if (keys && !few) outline()
    if (bits.length > 220) bits.splice(0, bits.length - 220)
    size(); if (!on) { last = performance.now(); on = requestAnimationFrame(step) }
  } }
}
var board = $('.hero .board'), hero = layer($('.hero')), heroOil = layer($('.hero'), $$('.hero .key'), $('.hero .bar'))
window.pressed = function (e, x, y, few) { var h = $('.hero').getBoundingClientRect(), b = e.getBoundingClientRect(); (kind === 5 ? heroOil : hero).burst(few ? x : b.left + b.width / 2 - h.left, few ? y : b.top + b.height / 2 - h.top, few) }

var pad = $('.popkeys'), padFx = layer(pad), padOil = layer(pad, $$('button', pad))
$$('button', pad).forEach(function (b) {
  function go() { var p = pad.getBoundingClientRect(), q = b.getBoundingClientRect(); b.classList.add('on'); waves(b); (kind === 5 ? padOil : padFx).burst(q.left + q.width / 2 - p.left, q.top + q.height / 2 - p.top); setTimeout(function () { b.classList.remove('on') }, 120) }
  b.addEventListener('pointerdown', go); b.addEventListener('click', function (e) { if (e.detail === 0) go() }); b.go = go
})
/** Wave: the neighbours rise one after the other. */
function waves(b) {
  if (root.dataset.move !== 'wave' || calm.matches) return
  var all = $$('button', pad), a = b.getBoundingClientRect()
  all.forEach(function (o) { var q = o.getBoundingClientRect(), far = Math.hypot(q.left - a.left, q.top - a.top) / a.width; setTimeout(function () { o.classList.add('hop'); setTimeout(function () { o.classList.remove('hop') }, 130) }, far * 62) })
}
function show() { if (calm.matches) return; $$('button', pad).slice(0, 4).forEach(function (b, i) { setTimeout(b.go, 60 + i * 170) }) }
function chips(host, names, now, tap) {
  names.forEach(function (n, i) { var b = make('button', n); b.setAttribute('aria-pressed', i === now); b.addEventListener('click', function () { if (tap(i, b) === false) return; $$('button', host).forEach(function (o) { o.setAttribute('aria-pressed', o === b) }) }); host.appendChild(b) })
}
function movement(i) { root.dataset.move = MOVES[i].toLowerCase() }
movement(1)
chips($('#moves'), MOVES, 1, function (i) { movement(i); show() })
var file = $('#mine')
chips($('#kinds'), KINDS.map(function (k) { return k[1] }), 1, function (i) { if (KINDS[i][0] === 4) { file.click(); return false } kind = KINDS[i][0]; show() })
file.addEventListener('change', function () {
  var f = file.files[0]; if (!f) return
  var im = new Image(); im.onload = function () {
    var c = document.createElement('canvas'), s = Math.min(1, 128 / Math.max(im.width, im.height)); c.width = Math.max(1, im.width * s); c.height = Math.max(1, im.height * s); c.getContext('2d').drawImage(im, 0, 0, c.width, c.height)
    own = c; kind = 4; URL.revokeObjectURL(im.src); $$('#kinds button').forEach(function (b, i) { b.setAttribute('aria-pressed', KINDS[i][0] === 4) }); show()
  }
  im.onerror = function () { say('That file is not a picture') }
  im.src = URL.createObjectURL(f); file.value = ''
})

// ---- Letters
var SMALL = 'ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡxʏᴢ', HOLES = { C: 0x2102, H: 0x210D, N: 0x2115, P: 0x2119, Q: 0x211A, R: 0x211D, Z: 0x2124 }
var STYLES = [['Script', 0x1D4D0, 0x1D4EA], ['Bold', 0x1D5D4, 0x1D5EE, 0x1D7EC], ['Gothic', 0x1D56C, 0x1D586], ['Outline', 0x1D538, 0x1D552, 0x1D7D8], ['Bubbles', 0x24B6, 0x24D0, 'b'], ['Small caps'], ['Italic', 0x1D608, 0x1D622], ['Typewriter', 0x1D670, 0x1D68A, 0x1D7F6],
 ['Dark bubbles', 0x1F150, 0x1F150, 'd'], ['Squares', 0x1F130, 0x1F130], ['Dark squares', 0x1F170, 0x1F170], ['Wide', 0xFF21, 0xFF41, 0xFF10], ['Serif', 0x1D400, 0x1D41A, 0x1D7CE], ['Slanted', 0x1D468, 0x1D482, 0x1D7CE], ['Underline', '\u0332'], ['Strike', '\u0336']]
function write(s, t) {
  var mark = typeof t[1] === 'string' ? t[1] : ''
  return Array.from(s).map(function (c) {
    if (mark) return c === '\n' ? c : c + mark
    var at = c.charCodeAt(0), u = c >= 'A' && c <= 'Z', l = c >= 'a' && c <= 'z', d = c >= '0' && c <= '9'
    if (c.length > 1) return c
    if (t[0] === 'Small caps') return l ? SMALL[at - 97] : c
    if (t[0] === 'Outline' && HOLES[c]) at = HOLES[c]
    else if (u) at = t[1] + at - 65; else if (l) at = t[2] + at - 97
    else if (d && t[3] === 'b') at = c === '0' ? 0x24EA : 0x2460 + at - 49
    else if (d && t[3] === 'd') at = c === '0' ? 0x24FF : 0x2776 + at - 49
    else if (d && t[3]) at = t[3] + at - 48
    return String.fromCodePoint(at)
  }).join('')
}
var input = $('#say'), list = $('.styles'), told = $('#told'), quiet = 0
function say(s) { told.textContent = s; clearTimeout(quiet); quiet = setTimeout(function () { told.textContent = '' }, 2600) }
STYLES.forEach(function (t) {
  var b = make('button'), a = make('span', '', 'as'), n = make('span', t[0], 'dim small'); a.setAttribute('aria-hidden', 'true'); b.setAttribute('aria-label', 'Copy in ' + t[0]); b.appendChild(a); b.appendChild(n); list.appendChild(b)
  b.fill = function () { a.textContent = write(input.value || 'Hello friend', t) }; b.fill()
  b.addEventListener('click', function () {
    var s = a.textContent
    ;(navigator.clipboard ? navigator.clipboard.writeText(s) : Promise.reject()).then(function () { say('Copied in ' + t[0] + '. Paste it anywhere.') }, function () { prompt('Copy this', s) })
  })
})
input.addEventListener('input', function () { $$('button', list).forEach(function (b) { b.fill() }) })

// ---- Languages
var LANGS = window.LANGUAGES || [], lang = LANGS[1] || LANGS[0], shift = false, galaxy = true, text = '', demo = $('.lang-board'), out = $('.lang-text')
var ICON = { shift: 'M12 3.4 19.6 11.4H15.7V19H8.3V11.4H4.4z', del: 'M9 6.2h11v11.6H9L3.8 12zM12.6 9.6l4.8 4.8m0-4.8-4.8 4.8', enter: 'M19.5 5v9.6h-15m4-4-4 4 4 4', globe: 'M12 3a9 9 0 1 0 0 18 9 9 0 0 0 0-18zM3 12h18M12 3c-3 2.6-3.5 5.5-3.5 9s.5 6.4 3.5 9c3-2.6 3.5-5.5 3.5-9s-.5-6.4-3.5-9z',
 smile: 'M12 3.4a8.6 8.6 0 1 0 0 17.2 8.6 8.6 0 0 0 0-17.2zM8 14c1 1.7 2.4 2.5 4 2.5s3-.8 4-2.5M9 9.4v.8M15 9.4v.8', gear: 'M4 8h9M18 8h2M4 16h2M11 16h9M15.5 5.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5zM8.5 13.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5z', clip: 'M6 5h12v16H6zM9 3h6v4H9zM9 12h6M9 16h6', aa: 'M3.5 18.5 8.6 5.5l5.1 13M5.3 14h6.6M20.6 12v6.5M17.6 12.5a2.9 2.9 0 1 0 0 5.8 2.9 2.9 0 0 0 0-5.8z', mic: 'M12 3.5a2.5 2.5 0 0 0-2.5 2.5v5a2.5 2.5 0 0 0 5 0V6A2.5 2.5 0 0 0 12 3.5zM6 11a6 6 0 0 0 12 0M12 17v3.5M9 20.5h6', star: 'M10 4.5 11.8 10.2 17.5 12l-5.7 1.8L10 19.5l-1.8-5.7L2.5 12l5.7-1.8zM18.5 3.4v4.2M16.4 5.5h4.2' }
function icon(n) { return '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="' + ICON[n] + '"/></svg>' }
function shown(c) { return c === '\u200c' ? '‹|›' : /[\u064b-\u0652\u0670]/.test(c) ? 'ـ' + c : c }
function second(c) { if (lang.layer) { for (var i = 0; i < 3; i++) { var n = lang.rows[i].indexOf(c); if (n >= 0) { var d = (lang.layer[i] || '')[n]; return d && d !== '.' ? d : c } } return c } return lang.cased ? c.toLocaleUpperCase(lang.code === 'tr' ? 'tr' : 'en') : c }
function key(label, grow, tap, cls, says) { var b = make('button', '', 'lk ' + (cls || '')); if (ICON[label]) b.innerHTML = icon(label); else b.textContent = label; b.style.flexGrow = grow; if (says) b.setAttribute('aria-label', says); b.addEventListener('click', tap); return b }
function add(c) { return function () { text = (text + c).slice(-60); if (shift) { shift = false; build() } else write2() } }
function write2() { out.textContent = text || lang.name; out.dir = lang.rtl ? 'rtl' : 'ltr'; out.lang = lang.code }
function row(kids, cls) { var d = make('div', '', 'lrow ' + (cls || '')); kids.forEach(function (k) { if (k) d.appendChild(k) }); demo.appendChild(d) }
function gap(n) { var s = make('span'); s.style.flexGrow = n; s.style.flexBasis = 0; return s }
function build() {
  demo.textContent = ''; demo.classList.toggle('galaxy', galaxy)
  row((galaxy ? ['gear', 'smile', 'clip', 'aa', 'star', 'mic'] : ['gear', 'aa', 'clip', 'mic', 'star', 'globe']).map(function (n) { var s = make('span', '', 'tool'); s.innerHTML = icon(n); return s }), 'ltools')
  if (galaxy) row('1234567890'.split('').map(function (d) { return key(d, 1, add(d)) }))
  var wide = Math.max(10, lang.rows[0].length, lang.rows[1].length), has = lang.cased || lang.layer
  lang.rows.forEach(function (line, i) {
    var kids = Array.from(line).map(function (c) { var s = shift ? second(c) : c; return key(shown(s), 1, add(s)) }), side = (wide - line.length) / 2
    if (i < 2) { if (side) { kids.unshift(gap(side)); kids.push(gap(side)) } }
    else { side = Math.max(1.3, Math.min(1.6, side)); if (has) kids.unshift(key('shift', side, function () { shift = !shift; build() }, 'fn' + (shift ? ' lit' : ''), 'Shift')); kids.push(key('del', side, function () { text = Array.from(text).slice(0, -1).join(''); write2() }, 'fn', 'Delete')) }
    row(kids)
  })
  var turn = function (by) { return function () { pick(LANGS[(LANGS.indexOf(lang) + by + LANGS.length) % LANGS.length]) } }
  row(galaxy ? [key('!#1', 1.35, function () {}, 'fn'), key('globe', 1, turn(1), 'fn', 'Next language'), key(lang.comma, 1, add(lang.comma)), key(lang.name, 4.15, add(' '), 'sp', 'Space'), key(lang.stop, 1, add(lang.stop)), key('enter', 1.5, function () { text = ''; write2() }, 'fn', 'Return')]
    : [key('123', 1.35, function () {}, 'fn'), key('smile', 1.15, add('😊'), 'fn', 'Emoji'), key('globe', 1, turn(1), 'fn', 'Next language'), key(lang.name, 4.3, add(' '), 'sp', 'Space'), key('enter', 2.2, function () { text = ''; write2() }, 'go2', 'Return')])
  write2()
}
function pick(l) { lang = l; text = ''; shift = false; $$('#langs button').forEach(function (b, i) { b.setAttribute('aria-pressed', LANGS[i] === l) }); build() }
if (LANGS.length) {
  chips($('#langs'), LANGS.map(function (l) { return l.name }), 1, function (i) { pick(LANGS[i]) })
  $$('#langs button').forEach(function (b, i) { b.lang = LANGS[i].code; b.title = LANGS[i].en })
  chips($('#layouts'), ['AppyBoard', 'Galaxy Style'], 1, function (i) { galaxy = i === 1; build() })
  build()
}
})()
