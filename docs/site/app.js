/* The page's keyboard: the app's backdrops and iOS 26 key optics (Glass.kt, Optics.kt), moved to WebGL. */
(function () {
'use strict'
var $ = function (s, r) { return (r || document).querySelector(s) }, $$ = function (s, r) { return [].slice.call((r || document).querySelectorAll(s)) }
var root = document.documentElement, calm = matchMedia('(prefers-reduced-motion: reduce)')

// ---- Photos: name, file, whether it is dark, then the page's colours (light page, light panel, dark page, dark panel, accent)
var SCENES = [['Lake', 'lake', 0, 'bbd7dd', 'e2f0f3', '0e1b1d', '16292d', '157084'],
 ['Mirror', 'mirror', 0, 'bbcbdd', 'e2eaf3', '0e151d', '16202d', '154884'],
 ['Coast', 'coast', 0, 'bbd9dd', 'e2f1f3', '0e1b1d', '162a2d', '157684'],
 ['Forest', 'forest', 1, 'c8ddbb', 'e9f3e2', '141d0e', '1e2d16', '3f8415'],
 ['Aurora', 'aurora', 1, 'bbddcd', 'e2f3eb', '0e1d16', '162d22', '15844f'],
 ['Ember', 'ember', 1, 'ddc6bb', 'f3e8e2', '1d130e', '2d1d16', '843a15'],
 ['Tulips', 'tulips', 0, 'ddbbc9', 'f3e2e9', '1d0e14', '2d161f', '841544']]
var soundKey = $('#sound'), lightKey = $('#light'), sceneKey = $('#scene'), back = $('.photo')
var scene = matchMedia('(prefers-color-scheme: dark)').matches ? 4 : 0, dark = false, turn = 1, night = 0, tex = {}, now = null, before = null, accent = [0, 0, 0]
function rgb(h) { return [0, 2, 4].map(function (i) { return parseInt(h.substr(i, 2), 16) / 255 }) }
function paint(keep) {
  var s = SCENES[scene], st = root.style; if (!keep) dark = !!s[2]
  if (dark) root.dataset.dark = ''; else delete root.dataset.dark
  st.setProperty('--page', '#' + s[dark ? 5 : 3]); st.setProperty('--hi', '#' + s[dark ? 6 : 4]); st.setProperty('--accent', '#' + s[7]); accent = rgb(s[7])
  $$('.sw button').forEach(function (b, i) { b.setAttribute('aria-pressed', i === scene) })
  lightKey.textContent = dark ? 'Light' : 'Dark'; $('meta[name=theme-color]').content = '#' + s[dark ? 5 : 3]
  photo(scene); wake()
}
function photo(i) {
  var url = 'site/photos/' + SCENES[i][1] + '.webp'
  if (tex[i]) return tex[i].ready && use(i)
  var im = new Image(); tex[i] = { im: im }
  im.onload = function () { tex[i].ready = true; if (scene === i) use(i) }; im.onerror = function () { delete tex[i] }; im.src = url
}
function use(i) {
  back.style.backgroundImage = 'url(site/photos/' + SCENES[i][1] + '.webp)'
  if (now === tex[i]) return
  if (glass && !tex[i].sharp) { tex[i].sharp = upload(tex[i].im); var c = document.createElement('canvas'), g = c.getContext('2d'); c.width = 72; c.height = 48; g.filter = 'blur(1px)'; g.drawImage(tex[i].im, 0, 0, 72, 48); tex[i].soft = upload(c) }
  before = now || tex[i]; now = tex[i]; turn = calm.matches || before === now ? 1 : 0; root.classList.add('seen'); wake()
}

// ---- Glass
var canvas = $('.hero canvas'), hero = $('.hero'), keys = [$('.enter')].concat($$('.key:not(.enter)')), gl = canvas.getContext('webgl', { antialias: false, alpha: false, powerPreference: 'low-power' })
var MAX = 32, press = keys.map(function () { return { v: 0, to: 0, s: 0 } }), rects = new Float32Array(MAX * 4), lift = new Float32Array(MAX), U = {}, frame = 0, seen = true, last = 0
var FRAG = `precision highp float;
uniform vec2 size;uniform float dpr;uniform sampler2D a,as,b,bs;uniform vec2 ra,rb,view;uniform float turn,scroll;uniform vec3 accent;uniform vec4 k[${MAX}];uniform float up[${MAX}];uniform float dp,radius,night;uniform vec2 drift;
vec2 cover(vec2 p,vec2 r){vec2 v=vec2(p.x,p.y-scroll)/view-.5;return clamp(v*r*.94+.5+drift*.4,0.,1.);}
vec3 veil(vec3 q,vec2 p){float h=1.-smoothstep(size.y*.42,size.y*.7,p.y);return mix(q,night>.5?vec3(.03,.04,.06):vec3(.96,.975,.99),(night>.5?.16:.10)+h*(night>.5?.34:.5));}
vec3 scene(vec2 p){vec2 u=cover(p,ra),v=cover(p,rb);return veil(mix(texture2D(a,u).rgb,texture2D(b,v).rgb,turn),p);}
vec3 soft(vec2 p){vec2 u=cover(p,ra),v=cover(p,rb);return veil(mix(texture2D(as,u).rgb,texture2D(bs,v).rgb,turn),p);}
vec3 shape(vec2 d,vec2 b,float r){vec2 a=abs(d),q=a-(b-r);float o=length(max(q,0.))+min(max(q.x,q.y),0.)-r;vec2 n=(q.x>0.&&q.y>0.)?normalize(q):(q.x>q.y?vec2(1.,0.):vec2(0.,1.));return vec3(o,n*sign(d+1e-4));}
float ease(float t){return t*t*(3.-2.*t);}
float edge(vec3 s){float f=abs(dot(s.yz,normalize(vec2(-.5,-.86))));float d=(s.x/dp+.1)/.95;return exp(-d*d)*(.08+.92*f*f*f);}
void main(){vec2 p=vec2(gl_FragCoord.x,size.y*dpr-gl_FragCoord.y)/dpr;vec3 col=scene(p);float near=1e5,shade=0.,rise=0.;vec4 key=vec4(0.);float idx=-1.;
 for(int i=0;i<${MAX};i++){vec4 q=k[i];if(q.z<=0.)continue;float s=shape(p-q.xy,q.zw,radius).x;
  float t=shape(p-q.xy-vec2(0.,1.6*dp),q.zw,radius).x;shade=max(shade,exp(-max(t,0.)*max(t,0.)/(9.*dp*dp)));
  if(s<near){near=s;key=q;rise=up[i];idx=float(i);}}
 vec3 bare=col;col*=1.-shade*(night>.5?.34:.17);
 if(near<1.){vec2 d=p-key.xy;vec3 s=shape(d,key.zw,radius);float t=-s.x/dp,rim=min(11.,min(key.z,key.w)/dp-1.),power=(.75+.5*rise)*dp;vec3 seenc=vec3(0.),lit=vec3(0.),sum=vec3(0.);
  vec2 o=d/key.zw;vec2 a=normalize(s.yz*.75+normalize(o+1e-4)*.25);float risen=ease(pow(clamp(t/2.4,0.,1.),1.2));
  float far=t<rim?(-10.+13.6*risen)*(1.-ease(clamp((t-3.)/(rim-3.),0.,1.)))*power*1.35:0.;float meets=clamp((risen-.92)/.08,0.,1.);
  for(int i=0;i<9;i++){float w=float(i)/8.;vec3 m=vec3(exp(-pow((w-.88)/.24,2.))+.2*exp(-pow((w-.03)/.1,2.)),exp(-pow((w-.5)/.22,2.)),exp(-pow((w-.14)/.22,2.)));
   float b=far*(1.+(.5-w)*.95);vec2 at=p+a*b;seenc+=scene(at)*m;lit+=edge(shape(at-key.xy,key.zw,radius))*m;sum+=m;}
  seenc/=sum;lit/=sum;float l=dot(seenc,vec3(.2126,.7152,.0722));seenc=l+(seenc-l)*1.12;
  seenc=mix(seenc,soft(p),smoothstep(2.,rim,t)*.86);if(night<.5)seenc=mix(seenc,vec3(1.),.34);if(idx<.5)seenc=mix(seenc,accent,.88);
  seenc+=(night>.5?.055:.07)+rise*(night>.5?.14:.2);seenc+=lit*meets*(night>.5?.62:.75);
  seenc=mix(seenc,vec3(1.),edge(s)*(night>.5?.62:.9));
  col=mix(col,seenc,clamp(.5-near*dpr,0.,1.));}
 col+=(fract(sin(dot(gl_FragCoord.xy,vec2(12.9898,78.233)))*43758.5453)-.5)/255.;
 gl_FragColor=vec4(col,1.);}`
function start() {
  if (!gl) return false
  var make = function (type, src) { var s = gl.createShader(type); gl.shaderSource(s, src); gl.compileShader(s); if (!gl.getShaderParameter(s, gl.COMPILE_STATUS)) { console.warn(gl.getShaderInfoLog(s)); return null } return s }
  var v = make(gl.VERTEX_SHADER, 'attribute vec2 p;void main(){gl_Position=vec4(p,0.,1.);}'), f = make(gl.FRAGMENT_SHADER, FRAG)
  if (!v || !f) return false
  var g = gl.createProgram(); gl.attachShader(g, v); gl.attachShader(g, f); gl.linkProgram(g)
  if (!gl.getProgramParameter(g, gl.LINK_STATUS)) return false
  gl.useProgram(g); gl.bindBuffer(gl.ARRAY_BUFFER, gl.createBuffer()); gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 3, -1, -1, 3]), gl.STATIC_DRAW)
  gl.enableVertexAttribArray(0); gl.bindAttribLocation(g, 0, 'p'); gl.vertexAttribPointer(gl.getAttribLocation(g, 'p'), 2, gl.FLOAT, false, 0, 0)
  'size dpr k up dp radius night drift a as b bs ra rb view turn scroll accent'.split(' ').forEach(function (n) { U[n] = gl.getUniformLocation(g, n) })
  ;['a', 'as', 'b', 'bs'].forEach(function (n, i) { gl.uniform1i(U[n], i) })
  return true
}
function upload(im) { var t = gl.createTexture(); gl.activeTexture(gl.TEXTURE7); gl.bindTexture(gl.TEXTURE_2D, t); gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGB, gl.RGB, gl.UNSIGNED_BYTE, im); [gl.TEXTURE_WRAP_S, gl.TEXTURE_WRAP_T].forEach(function (w) { gl.texParameteri(gl.TEXTURE_2D, w, gl.CLAMP_TO_EDGE) }); gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR); return t }
var glass = start(), W = 0, H = 0, ratio = 1, unit = 1, mouse = [0, 0], drift = [0, 0]
if (!glass) { root.classList.add('nogl'); canvas.hidden = true }
function measure() {
  var h = hero.getBoundingClientRect(); W = h.width; H = h.height; ratio = Math.min(devicePixelRatio || 1, W * H > 9e5 ? 1.5 : 2)
  canvas.width = Math.round(W * ratio); canvas.height = Math.round(H * ratio)
  // offset sizes, so that a key that is being pressed does not disturb them
  keys.forEach(function (e, i) { var x = 0, y = 0, n = e; while (n && n !== hero) { x += n.offsetLeft; y += n.offsetTop; n = n.offsetParent } rects.set([x + e.offsetWidth / 2, y + e.offsetHeight / 2, e.offsetWidth / 2, e.offsetHeight / 2], i * 4) })
  unit = Math.max(1, Math.min(2.1, keys[1].offsetWidth / 36)); wake()
}
function draw(t) {
  frame = 0; if (!glass || !seen || !now) return
  var dt = Math.min(.04, (t - last) / 1000 || .016), busy = false; last = t
  press.forEach(function (p, i) {
    p.s += ((p.to - p.v) * 620 - p.s * (root.dataset.move && root.dataset.move !== 'off' ? root.dataset.move === 'jelly' ? 9 : 15 : 34)) * dt; p.v += p.s * dt
    if (Math.abs(p.to - p.v) > .002 || Math.abs(p.s) > .02) busy = true; else { p.v = p.to; p.s = 0 }
    lift[i] = p.v
  })
  if (turn < 1) { turn = Math.min(1, turn + dt * 1.8); busy = true }
  if (!calm.matches) for (var i = 0; i < 2; i++) { var d = mouse[i] - drift[i]; if (Math.abs(d) > .0006) { drift[i] += d * Math.min(1, dt * 4); busy = true } }
  var moved = new Float32Array(rects)
  for (i = 0; i < keys.length; i++) { var v = lift[i], m = root.dataset.move, wide = m === 'jelly' ? 1 + v * .16 : m === 'wave' ? 1 + v * .06 : m === 'squish' ? 1 + v * .09 : m === 'bounce' ? 1 - v * .16 : 1 + v * .1, tall = m === 'squish' || m === 'jelly' ? 1 - v * .23 : wide
    moved[i * 4 + 1] += m === 'wave' ? -v * 7 : m === 'squish' ? v * rects[i * 4 + 3] * .2 : m === 'bounce' ? Math.min(0, v) * 14 : -v * 3; moved[i * 4 + 2] *= wide; moved[i * 4 + 3] *= tall }
  gl.viewport(0, 0, canvas.width, canvas.height)
  gl.uniform2f(U.size, W, H); gl.uniform1f(U.dpr, ratio); gl.uniform3fv(U.accent, accent); gl.uniform4fv(U.k, moved); gl.uniform1fv(U.up, lift)
  gl.uniform1f(U.dp, unit); gl.uniform1f(U.radius, Math.min(13 * unit, keys[1].offsetHeight / 2 - 2)); gl.uniform1f(U.night, dark ? 1 : 0)
  var vw = back.clientWidth, vh = back.clientHeight, fits = function (t) { var r = t.im.width / t.im.height, v = vw / vh; return r > v ? [v / r, 1] : [1, r / v] }
  gl.uniform2f(U.view, vw, vh); gl.uniform2fv(U.ra, fits(before)); gl.uniform2fv(U.rb, fits(now)); gl.uniform1f(U.turn, turn * turn * (3 - 2 * turn)); gl.uniform1f(U.scroll, scrollY)
  ;[before.sharp, before.soft, now.sharp, now.soft].forEach(function (t, i) { gl.activeTexture(gl.TEXTURE0 + i); gl.bindTexture(gl.TEXTURE_2D, t) })
  gl.uniform2f(U.drift, drift[0], drift[1])
  gl.drawArrays(gl.TRIANGLES, 0, 3)
  if (busy) wake()
}
function wake() { if (glass && !frame && seen) frame = requestAnimationFrame(draw) }
canvas.addEventListener('webglcontextlost', function () { glass = false; canvas.hidden = true; root.classList.add('nogl') })

// ---- Sound: the app's own files
var SETS = [['iPhone Style', 'phone_tap'], ['Android Soft', 'android_soft'], ['Android Light', 'android_light'], ['Android Classic', 'android_classic'], ['Android Modern', 'android_modern'], ['Android Bright', 'android_bright']]
var pack = 0, sound = false, audio = null, kept = {}
function play(kind, set) {
  if (!audio) { var A = window.AudioContext || window.webkitAudioContext; if (!A) return; audio = new A() }
  audio.resume()
  var name = SETS[set === undefined ? pack : set][1] + '-' + kind
  kept[name] = kept[name] || fetch('site/sounds/' + name + '.mp3').then(function (r) { return r.arrayBuffer() }).then(function (b) { return new Promise(function (y, n) { audio.decodeAudioData(b, y, n) }) })
  kept[name].then(function (b) { var s = audio.createBufferSource(); s.buffer = b; s.connect(audio.destination); s.start() }).catch(function () { delete kept[name] })
}
$$('.pads button').forEach(function (b, i) { b.addEventListener('click', function () {
  pack = i; sound = true; tools()
  ;['key1', 'key1', 'key1', 'space'].forEach(function (k, n) { setTimeout(function () { play(k, i); b.classList.add('on'); setTimeout(function () { b.classList.remove('on') }, 70) }, n * 125) })
}) })

// ---- Words: corrections, suggestions and swiping, small versions of what the app does
var WORDS = window.WORDS || [], RANK = {}, FIX = { dont: "don't", cant: "can't", wont: "won't", im: "I'm", ive: "I've", its: 'its', i: 'I' }
WORDS.forEach(function (w, i) { RANK[w] = i })
function apart(a, b) { // one slip: a missing, extra, wrong or swapped letter
  if (Math.abs(a.length - b.length) > 1 || a === b) return false
  var i = 0; while (i < a.length && a[i] === b[i]) i++
  var x = a.slice(i), y = b.slice(i)
  return x.slice(1) === y.slice(1) || x === y.slice(1) || x.slice(1) === y || (x[0] === y[1] && x[1] === y[0] && x.slice(2) === y.slice(2))
}
function better(w) { var l = w.toLowerCase(); if (FIX[l]) return FIX[l]; if (l.length < 3 || l in RANK) return null; for (var i = 0; i < WORDS.length; i++) if (apart(l, WORDS[i])) return WORDS[i]; return null }
function guesses(w) {
  var l = w.toLowerCase(), out = []; if (!l) return out
  var f = better(l); if (f) out.push(f)
  for (var i = 0; i < WORDS.length && out.length < 3; i++) if (WORDS[i].indexOf(l) === 0 && WORDS[i] !== l && out.indexOf(WORDS[i]) < 0) out.push(WORDS[i])
  return out
}
function like(word, old) { return old && old[0] !== old[0].toLowerCase() ? word[0].toUpperCase() + word.slice(1) : word }

var line = $('.typed span'), text = '', touched = false, bar = $('.tools'), usual = [].slice.call(bar.children), swiped = null
function show() { line.textContent = text; tools() }
function word() { return /[A-Za-z']*$/.exec(text)[0] }
function tools() {
  var g = touched ? swiped ? swiped.slice(1, 4) : guesses(word()) : []
  soundKey.textContent = sound ? 'Sound off' : 'Sound on'; soundKey.setAttribute('aria-pressed', sound)
  while (bar.firstChild) bar.removeChild(bar.firstChild)
  if (!g.length) return usual.forEach(function (b) { bar.appendChild(b) })
  g.forEach(function (w) { var b = document.createElement('button'), old = word() || (swiped && swiped[0]); b.type = 'button'; b.textContent = like(w, old); b.onclick = function () { text = text.replace(/[A-Za-z']*\s?$/, '') + b.textContent + ' '; swiped = null; hit('key1'); show() }; bar.appendChild(b) })
  var more = document.createElement('button'); more.type = 'button'; more.className = 'more'; more.setAttribute('aria-label', 'Show tools'); more.innerHTML = '<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="4" y="4" width="7" height="7" rx="2"/><rect x="13" y="4" width="7" height="7" rx="2"/><rect x="4" y="13" width="7" height="7" rx="2"/><rect x="13" y="13" width="7" height="7" rx="2"/></svg>'
  more.onclick = function () { while (bar.firstChild) bar.removeChild(bar.firstChild); usual.forEach(function (b) { bar.appendChild(b) }) }; bar.appendChild(more)
}
function hit(kind) { if (sound) play(kind) }
function type(ch) {
  swiped = null
  if (ch === '<') { text = text.slice(0, -1); hit('delete') }
  else if (ch === ' ') { var w = word(), f = w && better(w); if (f && f !== w) text = text.slice(0, -w.length) + like(f, w); if (text) text += ' '; hit('space') }
  else { if (text.length > 90) text = ''; text += !text || /[.?!]\s$/.test(text) ? ch.toUpperCase() : ch; hit('key1') }
  show()
}
function mine() { if (!touched) { touched = true; clearTimeout(demo); text = '' } }

var by = {}; keys.forEach(function (e, i) { e.dataset.i = i; if (e.dataset.k) by[e.dataset.k] = i })
function down(i, still) { press[i].to = 1; keys[i].classList.add('on'); if (!still && window.pressed) window.pressed(keys[i]); if (!still && root.dataset.move === 'wave') wave(i); wake() }
function wave(i) { keys.forEach(function (k, j) { var far = Math.hypot(rects[j * 4] - rects[i * 4], rects[j * 4 + 1] - rects[i * 4 + 1]) / (rects[by.g * 4 + 2] * 2); if (j !== i && far < 4.6) setTimeout(function () { press[j].to = Math.exp(-far * .34); wake(); setTimeout(function () { press[j].to = 0; wake() }, 110) }, far * 62) }) }
function up(i) { press[i].to = 0; keys[i].classList.remove('on'); wake() }
function tapped(i) { down(i); setTimeout(function () { up(i) }, 95) }

// A finger that stays on its key types a letter; one that travels draws a word.
function path(w) { var out = []; for (var i = 0; i < w.length; i++) { var n = by[w[i]]; if (n === undefined) return null; if (w[i] !== w[i - 1]) out.push([rects[n * 4], rects[n * 4 + 1]]) } return out }
function even(p, n) {
  var len = [0], i; for (i = 1; i < p.length; i++) len[i] = len[i - 1] + Math.hypot(p[i][0] - p[i - 1][0], p[i][1] - p[i - 1][1])
  var out = [], all = len[p.length - 1], j = 1
  for (i = 0; i < n; i++) { var at = all * i / (n - 1); while (j < p.length - 1 && len[j] < at) j++; var a = p[j - 1] || p[0], b = p[j] || a, t = len[j] > len[j - 1] ? (at - len[j - 1]) / (len[j] - len[j - 1]) : 0; out.push([a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t]) }
  return out
}
function read(trace) {
  var a = even(trace, 28), wide = rects[by.g * 4 + 2] * 2, found = []
  WORDS.forEach(function (w, i) {
    if (w.length < 2) return
    var p = path(w); if (!p || p.length < 2) return
    var s = p[0], e = p[p.length - 1]
    if (Math.hypot(s[0] - a[0][0], s[1] - a[0][1]) > wide * 1.3 || Math.hypot(e[0] - a[27][0], e[1] - a[27][1]) > wide * 1.3) return
    var b = even(p, 28), d = 0; for (var k = 0; k < 28; k++) d += Math.hypot(a[k][0] - b[k][0], a[k][1] - b[k][1])
    found.push([d / 28 / wide + Math.log(i + 10) * .022, w])
  })
  return found.sort(function (x, y) { return x[0] - y[0] }).filter(function (x) { return x[0] < 1.1 }).slice(0, 4).map(function (x) { return x[1] })
}
var board = $('.board'), finger = null
board.addEventListener('pointerdown', function (e) {
  var k = e.target.closest('.key'); if (!k || !k.dataset.k || finger || e.button) return
  e.preventDefault(); mine(); try { board.setPointerCapture(e.pointerId) } catch (x) {}
  var h = hero.getBoundingClientRect(); finger = { id: e.pointerId, i: +k.dataset.i, on: +k.dataset.i, p: [[e.clientX - h.left, e.clientY - h.top]], far: false }; down(finger.on)
  if (k.dataset.k === '<') { type('<'); finger.rep = setInterval(function () { if (finger && ++finger.n > 5) type('<') }, 70); finger.n = 0 }
})
board.addEventListener('pointermove', function (e) {
  if (!finger || e.pointerId !== finger.id) return
  var h = hero.getBoundingClientRect(), p = [e.clientX - h.left, e.clientY - h.top], wide = rects[by.g * 4 + 2] * 2
  finger.p.push(p); if (Math.hypot(p[0] - finger.p[0][0], p[1] - finger.p[0][1]) > wide * .8 && /[a-z]/.test(keys[finger.i].dataset.k)) finger.far = true
  if (!finger.far) return
  var best = -1, d = wide * .75; keys.forEach(function (k, i) { if (/^[a-z]$/.test(k.dataset.k || '')) { var q = Math.hypot(p[0] - rects[i * 4], p[1] - rects[i * 4 + 1]); if (q < d) { d = q; best = i } } })
  if (best >= 0 && best !== finger.on) { up(finger.on); finger.on = best; down(best, true) }
  if (window.pressed && finger.p.length % 5 === 0) window.pressed(keys[finger.on], p[0], p[1], true)
})
function lifted(e) {
  if (!finger || e.pointerId !== finger.id) return
  var f = finger; finger = null; up(f.on); clearInterval(f.rep); if (e.type === 'pointercancel') return
  if (f.far) { var w = read(f.p); if (w.length) { if (text && !/\s$/.test(text)) text += ' '; if (text.length > 90) text = ''; text += (!text || /[.?!]\s$/.test(text) ? w[0][0].toUpperCase() + w[0].slice(1) : w[0]) + ' '; hit('key1'); show(); swiped = w; tools(); swiped = w } }
  else if (keys[f.i].dataset.k !== '<') type(keys[f.i].dataset.k)
}
board.addEventListener('pointerup', lifted); board.addEventListener('pointercancel', lifted)
keys.forEach(function (k, i) { if (k.dataset.k) k.addEventListener('click', function (e) { if (e.detail === 0) { mine(); tapped(i); type(k.dataset.k) } }) }) // Enter, or a screen reader

addEventListener('keydown', function (e) {
  if (!seen || e.ctrlKey || e.metaKey || e.altKey || /INPUT|TEXTAREA/.test(e.target.tagName)) return
  var k = e.key === 'Backspace' ? '<' : e.key.length === 1 ? e.key.toLowerCase() : ''
  if (k === ' ' && (!text || !touched || e.target.closest('a,button'))) return
  if (by[k] === undefined || (k === '<' && !text)) return
  e.preventDefault(); mine(); tapped(by[k]); type(k)
})

// ---- Until somebody types, the keyboard shows itself
var demo = 0, SAY = ['Now the keys flow like oil', 'Try the keys, or draw a word'], turnNo = 0
function shows(n) {
  var s = SAY[turnNo % SAY.length]
  if (touched) return
  if (!seen || document.hidden) return demo = setTimeout(function () { shows(n) }, 600)
  if (n > s.length) return demo = setTimeout(function () { turnNo++; text = ''; show(); shows(0) }, 3200)
  if (n) { var i = by[s[n - 1].toLowerCase()]; if (i !== undefined) tapped(i) }
  text = s.slice(0, n); line.textContent = text; demo = setTimeout(function () { shows(n + 1) }, n ? 85 + Math.random() * 70 : 700)
}

// ---- Buttons
soundKey.addEventListener('click', function () { sound = !sound; if (sound) play('key1'); tools() })
sceneKey.addEventListener('click', function () { scene = (scene + 1) % SCENES.length; paint() })
addEventListener('scroll', wake, { passive: true })
lightKey.addEventListener('click', function () { dark = !dark; paint(true) })
var sw = $('.sw'); SCENES.forEach(function (s, i) { var b = document.createElement('button'), t = document.createElement('span'); b.type = 'button'; b.style.backgroundImage = 'url(site/photos/' + s[1] + '-small.webp)'; t.textContent = s[0]; b.appendChild(t); b.addEventListener('click', function () { scene = i; paint() }); sw.appendChild(b) })

new IntersectionObserver(function (x) { seen = x[0].isIntersecting; wake() }).observe(hero)
new ResizeObserver(measure).observe(hero); new ResizeObserver(measure).observe(board)
if (document.fonts) document.fonts.ready.then(measure)
if (matchMedia('(hover: hover)').matches) hero.addEventListener('pointermove', function (e) { mouse = [(e.clientX / W - .5) * .12, (e.clientY / H - .5) * .12]; wake() })
var films = new IntersectionObserver(function (x) { x.forEach(function (v) { if (v.isIntersecting && !calm.matches) v.target.play().catch(function () {}); else v.target.pause() }) }, { threshold: .25 })
$$('video').forEach(function (v) { films.observe(v); if (calm.matches) v.controls = true })

// ---- Instagram and other apps open links in a browser of their own, which often blocks downloads
if (/Instagram|FBAN|FBAV|FB_IAB|Snapchat|TikTok|BytedanceWebview|musical_ly|MicroMessenger|; wv\)/i.test(navigator.userAgent)) (function () {
  var d = $('dialog'), here = 'https://velqoradevs.github.io/appyboard/'
  $('#out').href = 'intent://velqoradevs.github.io/appyboard/#Intent;scheme=https;action=android.intent.action.VIEW;end'
  if (!/Android/i.test(navigator.userAgent)) $('#out').hidden = true
  $('#shut').onclick = function () { d.close() }
  $('#copy').onclick = function () { var b = this; (navigator.clipboard ? navigator.clipboard.writeText(here) : Promise.reject()).then(function () { b.textContent = 'Copied' }, function () { prompt('Copy this link', here) }) }
  document.addEventListener('click', function (e) { var a = e.target.closest && e.target.closest('a[href$=".apk"]'); if (a && d.showModal) { e.preventDefault(); d.showModal() } })
})()

measure(); paint(); tools()
if (calm.matches) { text = SAY[1]; line.textContent = text } else shows(0)
})()
