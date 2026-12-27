// The guide in six languages. The Italian text in index.html and occhi.js is the original, and also
// the key to look up a translation in lingue/<code>.json. Menu names in {braces} are the app's own:
// they stay in Italian until the app itself is translated, then `menu` in each file says what
// they're called there. A missing translation shows the Italian and warns in the console.
const lingua = (() => {
  const NAMES = { it: 'Italiano', en: 'English', es: 'Español', fr: 'Français', de: 'Deutsch', pt: 'Português' }
  const saved = () => { try { return localStorage.getItem('lingua') } catch { return null } }
  const wanted = [new URLSearchParams(location.search).get('lang'), saved(), ...(navigator.languages || []).map(l => l.slice(0, 2)), 'en']
  const code = wanted.find(l => l in NAMES)
  let words = {}, menu = {}

  const t = italian => {
    if (code === 'it') return italian
    const found = words[italian]
    if (!found) { console.warn('Not translated: ' + italian); return italian }
    return found.replace(/\{([^}]+)\}/g, (_, name) => menu[name] || name)
  }

  // Everything with words in it, whole paragraphs at a time
  const translatePage = () => {
    for (const e of document.querySelectorAll('nav a,h1,h2,h3,p,li,summary,.tap span')) {
      if (e.matches('.reply') || e.querySelector('h2,h3,p,ul,li') || e.parentElement.closest('p')) continue
      // Links keep their address: the translation only says <a>
      const links = [...e.querySelectorAll('a')].map(a => a.cloneNode(false).outerHTML.replace('</a>', ''))
      const text = t(e.innerHTML.trim())
      if (code !== 'it') e.innerHTML = text.replace(/<a>/g, () => links.shift() || '<a>')
    }
    document.title = t(document.title)
    document.querySelector('nav').setAttribute('aria-label', t('Sezioni'))
    document.documentElement.lang = code
  }

  const pick = document.getElementById('lingua')
  for (const [key, name] of Object.entries(NAMES)) pick.add(new Option(name, key, false, key === code))
  pick.addEventListener('change', () => {
    try { localStorage.setItem('lingua', pick.value) } catch { /* private browsing: the address is enough */ }
    const url = new URL(location.href)
    url.searchParams.set('lang', pick.value)
    location.href = url
  })

  const ready = (code === 'it' ? Promise.resolve() : fetch(`sito/lingue/${code}.json`).then(r => r.json())
    .then(file => { words = file.words; menu = file.menu }))
    .then(translatePage)
    .catch(e => console.warn('Translation not loaded', e))
    .finally(() => {
      pick.setAttribute('aria-label', t('Lingua del sito'))
      document.documentElement.classList.remove('wait')
    })
  return { t, ready }
})()
