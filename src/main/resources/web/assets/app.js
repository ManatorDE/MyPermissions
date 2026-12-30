import { addColorPicker } from './color-picker.js'
import './name-tag.js'
import './permission-editor.js'
import { addSuggestions } from './suggest.js'

const root = document.documentElement

/** Switches between light and dark. Without a choice, the page follows the system. */
function setUpTheme (button) {
  const isDark = () => root.dataset.theme
    ? root.dataset.theme === 'dark'
    : matchMedia('(prefers-color-scheme: dark)').matches
  const update = () => { button.textContent = isDark() ? 'Light theme' : 'Dark theme' }

  button.addEventListener('click', () => {
    root.dataset.theme = isDark() ? 'light' : 'dark'
    localStorage.setItem('theme', root.dataset.theme)
    update()
  })
  update()
  button.hidden = false
}

/** Hides all rows of the page that don't contain the text */
function setUpFilter (input) {
  const rows = document.querySelectorAll('[data-search]')
  input.addEventListener('input', () => {
    const text = input.value.trim().toLowerCase()
    for (const row of rows) row.hidden = !row.dataset.search.toLowerCase().includes(text)
  })
  input.hidden = rows.length === 0
}

/** Shows a changed prefix, suffix or name color immediately */
function setUpPreview (input) {
  input.addEventListener('input', () => {
    // A prefix of spaces is deleted when saving. Then the group shows the inherited one, which is the placeholder.
    const shown = input.value.trim() ? input.value : input.placeholder ?? ''
    document.querySelector('.preview name-tag').setAttribute(input.dataset.preview, shown)
  })
  if (input.type === 'text') addColorPicker(input)
}

setUpTheme(document.getElementById('theme-toggle'))
document.querySelectorAll('[data-filter]').forEach(setUpFilter)
document.querySelectorAll('[data-preview]').forEach(setUpPreview)
document.querySelectorAll('[data-suggest]').forEach(addSuggestions)

document.addEventListener('submit', event => {
  const question = event.target.dataset.confirm
  if (question && !confirm(question)) event.preventDefault()
})
