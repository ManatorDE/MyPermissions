const DELAY = 150

/** Suggests values of the server while typing. The server gets the text and answers with a JSON array. */
export function addSuggestions (input) {
  const list = document.createElement('datalist')
  list.id = `${input.id}-suggestions`
  input.after(list)
  input.setAttribute('list', list.id)

  let timer
  let latest = 0
  const update = async () => {
    const request = ++latest
    try {
      const response = await fetch(`${input.dataset.suggest}?${new URLSearchParams({ q: input.value })}`)
      const names = response.ok && !response.redirected ? await response.json() : []
      // An older answer can arrive late
      if (request === latest) list.replaceChildren(...names.map(name => new Option(name, name)))
    } catch {
      // Names can still be typed
    }
  }
  input.addEventListener('focus', update, { once: true })
  input.addEventListener('input', () => {
    clearTimeout(timer)
    timer = setTimeout(update, DELAY)
  })
}
