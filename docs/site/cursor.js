/* Cursor effects, the same set as on the Appy Music website. Falling notes became falling letters. */
(() => {
'use strict'
const $ = (s, r = document) => r.querySelector(s), $$ = (s, r = document) => [...r.querySelectorAll(s)], root = document.documentElement
const fine = matchMedia('(hover:hover) and (pointer:fine)').matches
if (matchMedia('(prefers-reduced-motion:reduce)').matches) return
const store = { get: k => { try { return localStorage.getItem(k) } catch { return null } }, set: (k, v) => { try { localStorage.setItem(k, v) } catch {} } }
const clamp = (v, a, b) => Math.min(b, Math.max(a, v)), mouse = { x: -999, y: -999, at: 0 }
const C = { accent: '#0b73a5', ink: '#10141c' }, tint = () => { const s = getComputedStyle(root); const h = s.getPropertyValue('--accent').trim(); C.day = h; C.late = '#' + [1, 3, 5].map(i => Math.round(parseInt(h.substr(i, 2), 16) * .52 + 122).toString(16).padStart(2, '0')).join(''); C.accent = night ? C.late : C.day; C.ink = s.getPropertyValue('--ink').trim() }
let night = false
tint(); new MutationObserver(tint).observe(root, { attributes: true, attributeFilter: ['style', 'data-dark'] })
const ink = () => night ? '#f3f6fb' : C.ink
function fit(c, max) {
  const d = Math.min(devicePixelRatio || 1, max), w = c.clientWidth, h = c.clientHeight
  if (c.width !== Math.round(w * d) || c.height !== Math.round(h * d)) { c.width = Math.round(w * d); c.height = Math.round(h * d) }
  const g = c.getContext('2d'); g.setTransform(d, 0, 0, d, 0, 0); return [g, w, h]
}
function whileSeen(el, fn) {
  let on = false, last = 0
  const loop = t => { if (!on) return; fn(Math.min(.05, (t - last) / 1000)); last = t; requestAnimationFrame(loop) }
  new IntersectionObserver(([e]) => { if (e.isIntersecting && !on) { on = true; last = performance.now(); requestAnimationFrame(loop) } else if (!e.isIntersecting) on = false }).observe(el)
}

// A dot field that swells and a grid of keys that light up
if (fine) $$('.field').forEach(c => {
  const lit = c.dataset.field === 'grid', step = lit ? 46 : 34, cells = new Map(); let amp = 0
  whileSeen(c, dt => {
    const [g, w, h] = fit(c, 1), r = c.getBoundingClientRect(), mx = mouse.x - r.x, my = mouse.y - r.y
    g.clearRect(0, 0, w, h)
    if (lit) {
      if (mx > 0 && my > 0 && mx < w && my < h) cells.set(Math.floor(mx / step) + ',' + Math.floor(my / step), 1)
      g.fillStyle = C.accent
      for (const [k, v] of cells) { const [x, y] = k.split(','); g.globalAlpha = v * .5; g.beginPath(); g.roundRect(x * step + 2, y * step + 2, step - 4, step - 4, 12); g.fill(); v < .03 ? cells.delete(k) : cells.set(k, v - dt * 1.1) }
    } else {
      amp += ((performance.now() - mouse.at < 900 ? 1 : .35) - amp) * dt * 4
      for (let y = step / 2; y < h; y += step) for (let x = step / 2; x < w; x += step) {
        const d = Math.hypot(x - mx, y - my), k = d < 210 ? (1 - d / 210) ** 2 * amp : 0
        g.globalAlpha = .1 + k * .7; g.fillStyle = k > .04 ? C.late : '#f3f6fb'; g.beginPath(); g.arc(x, y, 1.2 + k * 11, 0, 7); g.fill()
      }
    }
    g.globalAlpha = 1
  })
})

const MODES = { ribbon: 'Ribbon', pixels: 'Pixels', bubbles: 'Bubbles', letters: 'Letters', word: 'Word tail', snake: 'Snake', band: 'Rubber band', off: 'Off' }
let mode = store.get('appyboard-cursor'); if (!MODES[mode] || !fine) mode = 'ribbon'
const cv = $('#trail'), blob = $('#blob'), dot = $('i', blob), lab = $('b', blob), WORD = [...'appyboard'], ABC = 'qwertyuiopasdfghjklzxcvbnm'
let pts = [], parts = [], run = false, last = 0, bx = 0, by = 0, first = true, chain = [], ball = { x: 0, y: 0, vx: 0, vy: 0 }, acc = 0
const chips = $('.pick .chips')
if (fine) for (const [k, v] of Object.entries(MODES)) {
  const b = document.createElement('button'); b.type = 'button'; b.textContent = v; b.setAttribute('aria-pressed', k === mode)
  b.onclick = () => { mode = k; pts = []; parts = []; chain = []; store.set('appyboard-cursor', k); $$('button', chips).forEach(o => o.setAttribute('aria-pressed', o === b)) }
  chips.append(b)
} else $('.pick').hidden = true
const along = dist => { let left = dist; for (let i = pts.length - 1; i > 0; i--) { const a = pts[i], b = pts[i - 1], d = Math.hypot(a.x - b.x, a.y - b.y); if (d >= left && d) return { x: a.x + (b.x - a.x) * left / d, y: a.y + (b.y - a.y) * left / d }; left -= d } return null }
const draw = {
  ribbon(g, now) {
    pts = pts.filter(p => now - p.t < 380); if (pts.length < 3) return
    const L = [], R = []
    for (let i = 1; i < pts.length; i++) { const a = pts[i - 1], b = pts[i], d = Math.hypot(b.x - a.x, b.y - a.y) || 1, k = (i / pts.length) ** 1.4 * 9, nx = -(b.y - a.y) / d * k, ny = (b.x - a.x) / d * k; L.push([b.x + nx, b.y + ny]); R.unshift([b.x - nx, b.y - ny]) }
    g.fillStyle = C.accent; g.beginPath(); [...L, ...R].forEach(([x, y], i) => i ? g.lineTo(x, y) : g.moveTo(x, y)); g.closePath(); g.fill()
  },
  word(g, now) {
    g.font = '750 20px Onest'; g.textAlign = 'center'; g.textBaseline = 'middle'
    if (now - mouse.at > 700) pts.splice(0, 2)
    const tail = along(90), flip = tail && tail.x < mouse.x, N = WORD.length
    WORD.forEach((c, i) => { const p = along(26 + (flip ? N - 1 - i : i) * 17); if (p) { g.fillStyle = i < 4 ? C.accent : ink(); g.fillText(c, p.x, p.y) } })
    if (pts.length > 90) pts.splice(0, pts.length - 90)
  },
  snake(g, now) {
    if (!chain.length) chain = Array.from({ length: 13 }, () => ({ x: mouse.x, y: mouse.y }))
    let p = mouse; chain.forEach((c, i) => { const f = i ? .42 : .34; c.x += (p.x - c.x) * f; c.y += (p.y - c.y) * f; p = c })
    const k = clamp(1 - (now - mouse.at - 500) / 400, 0, 1)
    chain.forEach((c, i) => { g.fillStyle = i % 2 ? ink() : C.accent; g.beginPath(); g.arc(c.x, c.y, (10 - i * .65) * k, 0, 7); g.fill() })
  },
  band(g, now, dt) {
    if (first) return; ball.vx += ((mouse.x - ball.x) * 130 - ball.vx * 9) * dt; ball.vy += ((mouse.y - ball.y) * 130 + 2600 - ball.vy * 9) * dt; ball.x += ball.vx * dt; ball.y += ball.vy * dt
    const d = Math.hypot(ball.x - mouse.x, ball.y - mouse.y); g.strokeStyle = ink(); g.lineCap = 'round'; g.lineWidth = clamp(9 - d / 40, 3, 8)
    g.beginPath(); g.moveTo(mouse.x, mouse.y); g.lineTo(ball.x, ball.y); g.stroke(); g.fillStyle = C.accent; g.beginPath(); g.arc(ball.x, ball.y, 12, 0, 7); g.fill()
  }
}
const spawn = (x, y) => {
  if (mode === 'pixels') { const s = 16, X = Math.floor(x / s) * s, Y = Math.floor(y / s) * s; if (!parts.some(p => p.k === 'px' && p.x === X && p.y === Y && p.l > .6)) parts.push({ k: 'px', x: X, y: Y, l: 1, s }) }
  if (mode === 'bubbles') parts.push({ k: 'bub', x, y, vx: (Math.random() - .5) * 60, vy: -40 - Math.random() * 70, l: 1, s: 3 + Math.random() * 11 })
  if (mode === 'letters') parts.push({ k: 'abc', x, y, vx: (Math.random() - .5) * 120, vy: -120 - Math.random() * 80, l: 1, s: 17 + Math.random() * 17, r: (Math.random() - .5) * 1.2, a: ABC[Math.random() * 26 | 0] })
}
const part = (g, p, dt) => {
  p.l -= dt * (p.k === 'burst' ? 2.2 : 1.35); if (p.l <= 0) return
  if (p.vx !== undefined) { p.x += p.vx * dt; p.y += p.vy * dt; if (p.k === 'abc') p.vy += 330 * dt }
  g.fillStyle = p.c ? ink() : C.accent; g.globalAlpha = Math.min(1, p.l * 1.6)
  if (p.k === 'px') g.fillRect(p.x + 1, p.y + 1, p.s - 2, p.s - 2)
  if (p.k === 'bub') { g.beginPath(); g.arc(p.x, p.y, p.s * Math.min(1, (1 - p.l) * 6), 0, 7); g.fill() }
  if (p.k === 'abc') { g.save(); g.translate(p.x, p.y); g.rotate(p.r * (1 - p.l)); g.beginPath(); g.roundRect(-p.s * .62, -p.s * .72, p.s * 1.24, p.s * 1.44, p.s * .36); g.fill(); g.fillStyle = '#fff'; g.font = `650 ${p.s}px Onest`; g.textAlign = 'center'; g.textBaseline = 'middle'; g.fillText(p.a, 0, 0); g.restore() }
  if (p.k === 'burst') { const e = 1 - p.l ** 3; g.save(); g.translate(p.x, p.y); g.rotate(p.a); g.fillRect(14 + e * 34, -2.5, 16 * p.l, 5); g.restore() }
  g.globalAlpha = 1
}
const frame = t => {
  const dt = Math.min(.04, (t - last) / 1000) || .016, now = performance.now(), [g, w, h] = fit(cv, 1.5); last = t; g.clearRect(0, 0, w, h)
  if (draw[mode]) draw[mode](g, now, dt); parts = parts.filter(p => p.l > 0).slice(-160); parts.forEach(p => part(g, p, dt))
  const ox = bx, oy = by; bx += (mouse.x - bx) * .3; by += (mouse.y - by) * .3; const sx = bx - ox, sy = by - oy
  const v = Math.min(Math.hypot(sx, sy) / 26, .8), flat = blob.classList.contains('lab') || blob.classList.contains('inv')
  blob.style.transform = `translate(${bx}px,${by}px)`; dot.style.transform = flat ? '' : `rotate(${Math.atan2(sy, sx)}rad) scale(${1 + v},${1 - v * .55})`
  if (now - mouse.at < 1600 || parts.length) requestAnimationFrame(frame); else { run = false; g.clearRect(0, 0, w, h); dot.style.transform = '' }
}
const wake = () => { if (!run) { run = true; last = performance.now(); requestAnimationFrame(frame) } }
const over = t => {
  const at = s => t && t.closest ? t.closest(s) : null, el = at('[data-label]'), inv = !el && at('[data-invert]'), tap = !el && at('a,button')
  night = !!at('.private') || root.hasAttribute('data-dark'); C.accent = night ? C.late : C.day
  if (el) lab.textContent = el.dataset.label
  blob.classList.toggle('lab', !!el); blob.classList.toggle('inv', !!inv); blob.classList.toggle('tap', !!tap)
}
addEventListener('pointermove', e => {
  const finger = e.pointerType !== 'mouse'
  if (finger && !(e.target.closest && e.target.closest('.board'))) return
  const now = performance.now()
  if (first || now - mouse.at > 1600) { if (first) { bx = ball.x = e.clientX; by = ball.y = e.clientY; first = false } pts = [] }
  else { acc += Math.hypot(e.clientX - mouse.x, e.clientY - mouse.y); if (acc > (mode === 'pixels' ? 8 : 26)) { acc = 0; spawn(e.clientX, e.clientY) } }
  mouse.x = e.clientX; mouse.y = e.clientY; mouse.at = now; pts.push({ x: mouse.x, y: mouse.y, t: now }); if (pts.length > 120) pts.shift()
  if (!finger) { over(document.elementFromPoint(e.clientX, e.clientY)); blob.style.opacity = 1 }
  wake()
}, { passive: true })
if (!fine) return addEventListener('pointerdown', () => { pts = [] }, { passive: true })

let sc = 0; addEventListener('scroll', () => { cancelAnimationFrame(sc); sc = requestAnimationFrame(() => { if (!first) over(document.elementFromPoint(mouse.x, mouse.y)) }) }, { passive: true })
root.addEventListener('mouseleave', () => { blob.style.opacity = 0; pts = [] })
addEventListener('pointerdown', e => { if (e.pointerType !== 'mouse' || mode === 'off') return; mouse.at = performance.now(); for (let i = 0; i < 12; i++) parts.push({ k: 'burst', x: e.clientX, y: e.clientY, a: i * Math.PI / 6, l: 1, c: i % 2 }); wake() }, { passive: true })

// Buttons fill from where the cursor comes in and lean towards it
$$('.btn,.last a').forEach(b => {
  b.addEventListener('pointerenter', e => { const r = b.getBoundingClientRect(); b.style.setProperty('--x', e.clientX - r.x + 'px'); b.style.setProperty('--y', e.clientY - r.y + 'px') })
  b.addEventListener('pointermove', e => { const r = b.getBoundingClientRect(), wide = Math.min(1, 200 / r.width); b.style.translate = `${(e.clientX - r.x - r.width / 2) * .22 * wide}px ${(e.clientY - r.y - r.height / 2) * .3}px`; b.classList.remove('back') })
  b.addEventListener('pointerleave', () => { b.classList.add('back'); b.style.translate = '' })
})
// Letters of a heading rise near the cursor
$$('[data-letters]').forEach(h => {
  h.setAttribute('aria-label', h.textContent)
  h.innerHTML = h.textContent.split(' ').map(w => `<span class="w" aria-hidden="true">${[...w].map(c => `<span class="l">${c}</span>`).join('')}</span>`).join(' ')
  const ls = $$('.l', h); let pos = null
  h.addEventListener('pointerenter', () => { h.classList.remove('back'); pos = ls.map(l => { const r = l.getBoundingClientRect(); return [r.x + r.width / 2, r.y + r.height / 2 + scrollY] }) })
  h.addEventListener('pointermove', e => pos && ls.forEach((l, i) => { const k = Math.max(0, 1 - Math.hypot(e.clientX - pos[i][0], (e.clientY + scrollY - pos[i][1]) * 1.3) / 130); l.style.transform = `translateY(${-k * 20}px)`; l.style.color = k > .35 ? 'var(--glow)' : '' }))
  h.addEventListener('pointerleave', () => { h.classList.add('back'); ls.forEach(l => { l.style.transform = ''; l.style.color = '' }) })
})
})()
