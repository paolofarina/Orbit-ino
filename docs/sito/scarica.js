// "Scarica l'app" downloads the newest APK straight away. Its name changes with every version, so
// GitHub is asked which one it is; until it answers, or if it doesn't, the links open the download page.
lingua.ready
  .then(() => fetch('https://api.github.com/repos/paolofarina/Orbit-ino/releases/latest'))
  .then(answer => answer.ok ? answer.json() : Promise.reject(new Error('GitHub: ' + answer.status)))
  .then(release => {
    const apk = release.assets.find(file => file.name.endsWith('.apk'))
    if (apk) for (const link of document.querySelectorAll('a[data-apk]')) link.href = apk.browser_download_url
  })
  .catch(e => console.warn('Newest version not found: the links open the download page', e))
