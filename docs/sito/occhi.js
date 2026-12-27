// The guide's eyes: a small copy of the app's holographic eyes (EyeDrawing.kt), and what they do
// when you tap them or pick a phrase. Its words go through lingua.js. Nothing here talks to Gemini: the replies are examples.
lingua.ready.then(() => {
const { t } = lingua
const still = matchMedia('(prefers-reduced-motion: reduce)').matches
const REST = { open: 1, wide: 1, arch: 0, lookX: 0, lookY: 0, light: 1, bob: 0, zoom: 1, wink: 0 }

class Eyes {
  constructor(box) {
    this.box = box
    this.canvas = box.querySelector('canvas')
    this.g = this.canvas.getContext('2d')
    this.now = { ...REST }
    this.goal = { ...REST }
    this.extra = ''        // what else is drawn: ring, weather, bars, z
    this.extraShown = 0
    this.blinkAt = 2
    this.time = 0
    this.follow = true
    this.seen = true
    new ResizeObserver(() => this.size()).observe(box)
    new IntersectionObserver(([e]) => { this.seen = e.isIntersecting; if (this.seen) this.start() }).observe(box)
    this.size()
    this.start()
  }

  size() {
    const r = this.box.getBoundingClientRect(), d = Math.min(devicePixelRatio || 1, 2)
    this.w = r.width; this.h = r.height
    this.canvas.width = r.width * d; this.canvas.height = r.height * d
    this.g.setTransform(d, 0, 0, d, 0, 0)
    this.draw()
  }

  // A look, and optionally something drawn with it
  show(goal, extra = '') {
    this.goal = { ...REST, ...goal }
    if (extra !== this.extra) { this.extra = extra; this.extraShown = 0; this.extraFrom = this.time }
    if (still) { this.now = { ...this.goal }; this.extraShown = 1; this.draw() }
  }

  start() {
    if (still || this.running) return
    this.running = true
    let last = performance.now()
    const frame = t => {
      if (!this.seen || document.hidden) { this.running = false; return }
      const dt = Math.min((t - last) / 1000, 0.05); last = t
      this.time += dt
      for (const k in this.now) this.now[k] += (this.goal[k] - this.now[k]) * (1 - Math.exp(-dt * 9))
      this.extraShown = Math.min(1, this.extraShown + dt * 2.5)
      this.draw()
      requestAnimationFrame(frame)
    }
    requestAnimationFrame(frame)
  }

  draw() {
    const { g, w, h, now, time } = this
    if (!w || !h) return
    g.clearRect(0, 0, w, h)
    const d = Math.min(h * 0.54, w * 0.27) * now.zoom
    const gap = d * 1.42, line = d * 0.17
    let blink = 1
    if (now.open > 0.6 && time > this.blinkAt) {
      const p = (time - this.blinkAt) / 0.22
      if (p > 1) this.blinkAt = time + 2.5 + Math.random() * 4
      else blink = Math.abs(p * 2 - 1)
    }
    const x = w / 2 + now.lookX * w * 0.07
    const y = h * 0.48 + now.lookY * h * 0.06 + Math.sin(time * 6.5) * now.bob * d * 0.05
    for (const side of [-1, 1]) {
      const lid = side === 1 ? 1 - now.wink : 1
      this.eye({
        x: x + side * gap / 2, y,
        w: d * now.wide * (1 + side * now.lookX * 0.04),
        h: Math.max(d * now.wide * now.open * blink * lid, d * 0.05)
      }, line, side)
    }
    this.extras(x, y, d, gap, line)
  }

  ring(e, color, width, alpha, dx = 0, dy = 0, grow = 0) {
    const { g } = this
    g.globalAlpha = Math.min(1, Math.max(0, alpha))
    g.strokeStyle = color
    g.lineWidth = width
    g.lineCap = 'round'
    // A happy or sleeping eye is only the top of the ring
    const half = Math.PI * (1 - 0.56 * this.now.arch)
    g.beginPath()
    g.ellipse(e.x + dx, e.y + dy, Math.max(e.w / 2 + grow, 1), Math.max(e.h / 2 + grow, 1), 0, -Math.PI / 2 - half, -Math.PI / 2 + half)
    g.stroke()
  }

  eye(e, line, side) {
    const { g, time, now } = this, light = now.light
    g.globalCompositeOperation = 'lighter'
    for (const [size, alpha] of [[3, 0.018], [2.6, 0.022], [2.2, 0.03], [1.8, 0.04], [1.45, 0.05]]) {
      this.ring(e, '#cffbff', line * size, alpha * light)
    }
    const drift = line * (0.13 + 0.05 * Math.sin(time * 2.3 + side)), a = time * 1.6 + side * 1.1
    const dx = Math.cos(a) * drift, dy = Math.sin(a * 0.7) * drift
    this.ring(e, '#00f0ff', line * 0.9, 0.95 * light, dx, dy)
    this.ring(e, '#ff2bd6', line * 0.9, 0.95 * light, -dx, -dy)
    this.ring(e, '#fff', line * 0.72, light)
    g.globalCompositeOperation = 'source-over'
    if (g.createConicGradient) {
      const sheen = g.createConicGradient(time * 0.5 * side, e.x, e.y)
      ;['#ffd1f4', '#d1e8ff', '#d6fff0', '#fff4cf', '#e4d4ff', '#ffd1f4'].forEach((c, i) => sheen.addColorStop(i / 5, c))
      this.ring(e, sheen, line * 0.72, 0.5 * light)
    }
    g.globalAlpha = 1
  }

  extras(x, y, d, gap, line) {
    const { g, time, extra } = this, show = this.extraShown, since = time - (this.extraFrom || 0)
    if (!extra) return
    g.save()
    g.globalAlpha = show
    if (extra === 'ring') {
      const left = still ? 0.8 : 1 - (since % 12) / 12, r = d / 2 + line * 1.5
      g.lineCap = 'round'
      g.lineWidth = Math.max(2, line * 0.18)
      g.strokeStyle = '#ffffff22'
      g.beginPath(); g.arc(x + gap / 2, y, r, 0, 7); g.stroke()
      g.strokeStyle = '#7be495'
      g.beginPath(); g.arc(x + gap / 2, y, r, -Math.PI / 2, -Math.PI / 2 + Math.PI * 2 * left); g.stroke()
    }
    if (extra === 'weather') {
      const sx = x - gap / 2, r = d * 0.13
      g.strokeStyle = g.fillStyle = '#ffc857'
      g.lineWidth = Math.max(2, d * 0.03); g.lineCap = 'round'
      g.beginPath(); g.arc(sx, y, r, 0, 7); g.fill()
      for (let i = 0; i < 8; i++) {
        const a = i * Math.PI / 4 + time * 0.3
        g.beginPath(); g.moveTo(sx + Math.cos(a) * r * 1.45, y + Math.sin(a) * r * 1.45)
        g.lineTo(sx + Math.cos(a) * r * 1.9, y + Math.sin(a) * r * 1.9); g.stroke()
      }
      g.textAlign = 'center'; g.textBaseline = 'middle'
      g.fillStyle = '#fff'; g.font = `600 ${d * 0.27}px Outfit, sans-serif`
      g.fillText('18°', x + gap / 2 + d * 0.02, y + d * 0.01)
    }
    if (extra === 'bars') {
      const s = Math.max(3, this.w * 0.009)
      g.fillStyle = '#5ce1ff'
      for (let i = 0; i < 4; i++) {
        const tall = this.h * (0.035 + 0.05 * Math.abs(Math.sin(time * (4 + i * 1.3) + i)))
        g.fillRect(this.w * 0.93 - (3 - i) * s * 1.7, this.h * 0.16 - tall, s, tall)
      }
    }
    if (extra === 'z') {
      g.fillStyle = '#cffbff'; g.textAlign = 'center'
      for (let i = 0; i < 3; i++) {
        const p = still ? 0.25 + i * 0.25 : (time * 0.22 + i / 3) % 1
        g.globalAlpha = show * Math.sin(p * Math.PI) * 0.8
        g.font = `600 ${d * (0.12 + 0.1 * p)}px Outfit, sans-serif`
        g.fillText('z', x + gap * 0.95 + p * d * 0.3 + Math.sin(p * 5) * 4, y - p * d * 0.75)
      }
    }
    g.restore()
  }
}

const ASLEEP = { open: 0.22, arch: 1, light: 0.5, lookY: 0.5 }

// ---- The big eyes at the top: they watch the pointer and answer the app's three gestures ----
{
  const box = document.getElementById('face'), eyes = new Eyes(box), say = box.querySelector('.say')
  let state = 'idle', back = 0
  const set = (next, words) => {
    state = next; say.textContent = t(words)
    if (next === 'idle') eyes.show({}); else if (next === 'talk') eyes.show({ wide: 1.1, light: 1.1, lookY: -0.1 })
    else if (next === 'sleep') eyes.show(ASLEEP, 'z')
  }
  const tap = () => {
    if (state === 'idle') set('talk', 'Ti ascolto… (un altro tocco e smetto)')
    else set('idle', state === 'sleep' ? 'Eccomi!' : 'Conversazione chiusa')
  }
  const double = () => state === 'sleep' ? set('idle', 'Eccomi!') : set('sleep', 'Dorme. Un doppio tocco lo sveglia')
  const hold = () => {
    clearTimeout(back)
    set('idle', 'Sul telefono ora si aprono le impostazioni')
    eyes.show({ arch: 1, open: 0.8 })
    back = setTimeout(() => state === 'idle' && eyes.show({}), 1800)
  }
  const does = { tap, double, hold }
  document.querySelectorAll('[data-g]').forEach(b => b.addEventListener('click', () => does[b.dataset.g]()))

  // Tell a tap from a double tap and a long press, as the app does
  let pressed = 0, held = false, one = 0
  box.addEventListener('pointerdown', e => {
    if (e.button) return
    held = false
    pressed = setTimeout(() => { held = true; hold() }, 550)
  })
  for (const end of ['pointerleave', 'pointercancel']) box.addEventListener(end, () => clearTimeout(pressed))
  box.addEventListener('contextmenu', e => e.preventDefault())
  box.addEventListener('click', () => {
    clearTimeout(pressed)
    if (held) return
    if (one) { clearTimeout(one); one = 0; double() } else one = setTimeout(() => { one = 0; tap() }, 260)
  })
  addEventListener('pointermove', e => {
    if (state === 'sleep' || still) return
    const r = box.getBoundingClientRect()
    eyes.goal.lookX = Math.max(-1, Math.min(1, (e.clientX - r.left - r.width / 2) / (r.width / 2)))
    eyes.goal.lookY = Math.max(-1, Math.min(1, (e.clientY - r.top - r.height / 2) / (r.height / 2)))
  }, { passive: true })
}

// ---- The phone that acts out the phrases ----
{
  const eyes = new Eyes(document.getElementById('demo')), reply = document.querySelector('.reply')
  // phrase, how the eyes look, what's drawn with them, an example of the reply, what happens
  const GROUPS = [
    ['Ogni giorno', [
      ['Timer di 5 minuti', { light: 1.05 }, 'ring', '«Fatto, cinque minuti.»', "Un anello si consuma attorno all'occhio. Suona anche a schermo spento."],
      ['Che tempo fa domani?', { zoom: 1.2 }, 'weather', '«Domani sole, massima 18 gradi.»', 'Un occhio mostra il cielo, l\'altro la temperatura.'],
      ['Svegliami alle 7', { arch: 1, open: 0.8 }, '', '«Sveglia impostata per le sette.»', 'La trovi in Impostazioni → Sveglie e timer.'],
      ['Chi ha vinto ieri?', { lookX: 0.6, lookY: -0.8, open: 0.8 }, '', '«Fammi controllare…»', 'Cerca sul web prima di rispondere.']
    ]],
    ['Musica e casa', [
      ['Metti un po\' di jazz', { bob: 1, arch: 0.8, open: 0.85 }, 'bars', '«Ecco un po\' di jazz.»', 'Radio e suoni non richiedono un account. Usa anche le tue app, come Spotify.'],
      ['Ferma la musica', {}, '', '«Fatto.»', 'Il volume si abbassa da solo mentre parlate.'],
      ['Più piano', { open: 0.75 }, '', '«Così va meglio?»', 'Abbassa il volume.']
    ]],
    ['Per conoscervi', [
      ['Ricordati che mi piace il tè', { arch: 1, open: 0.8 }, '', '«Me lo segno.»', 'I ricordi restano sul telefono. Li correggi in Privacy e memoria.'],
      ['Cosa vedi?', { wide: 1.18, light: 1.1 }, '', '«Una tazza blu, mi sembra.»', 'Scatta una sola foto, quando lo chiedi.'],
      ['Sii più ironico', { wink: 0.94 }, '', '«Io? Sempre serissimo.»', 'Cambia anche se gli chiedi di parlare più lentamente o in modo più breve.']
    ]],
    ['Per farlo smettere', [
      ['Basta così', {}, '', '«A dopo!»', 'Chiude la conversazione. Si chiude anche da sola dopo un po\' di silenzio.'],
      ['Buonanotte', ASLEEP, 'z', '«Buonanotte.»', 'Microfono spento. Si sveglia quando ti rivede.'],
      ['Modalità privacy', { ...ASLEEP, light: 0.22 }, '', '«Va bene, chiudo gli occhi.»', 'Fotocamera e microfono spenti fino al doppio tocco.']
    ]]
  ]
  const list = document.getElementById('list')
  const pick = (button, [, look, extra, says, what]) => {
    list.querySelectorAll('button').forEach(b => b.setAttribute('aria-pressed', b === button))
    eyes.show(look, extra)
    const small = document.createElement('small')
    small.textContent = t(what)
    reply.replaceChildren(t(says), small)
  }
  for (const [title, phrases] of GROUPS) {
    const group = document.createElement('div'), h = document.createElement('h3'), chips = document.createElement('div')
    group.className = 'group'; chips.className = 'chips'; h.textContent = t(title)
    for (const p of phrases) {
      const b = document.createElement('button')
      b.type = 'button'; b.textContent = t(p[0]); b.setAttribute('aria-pressed', false)
      b.addEventListener('click', () => pick(b, p))
      chips.append(b)
    }
    group.append(h, chips); list.append(group)
  }
  pick(list.querySelector('button'), GROUPS[0][1][0])
}
})
