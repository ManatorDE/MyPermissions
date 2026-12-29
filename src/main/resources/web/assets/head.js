// Runs before the page is drawn, so the chosen theme doesn't flicker
const savedTheme = localStorage.getItem('theme')
if (savedTheme) document.documentElement.dataset.theme = savedTheme

// Without a connection to the server with the heads, the slot stays empty
addEventListener('error', ({ target }) => {
  if (target instanceof HTMLImageElement && target.matches('.avatar')) {
    const slot = document.createElement('span')
    slot.className = 'avatar'
    target.replaceWith(slot)
  }
}, true)
