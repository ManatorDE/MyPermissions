import { COLORS } from './minecraft-text.js'

const NAMES = {
  0: 'Black', 1: 'Dark blue', 2: 'Dark green', 3: 'Dark aqua', 4: 'Dark red', 5: 'Dark purple', 6: 'Gold', 7: 'Gray',
  8: 'Dark gray', 9: 'Blue', a: 'Green', b: 'Aqua', c: 'Red', d: 'Light purple', e: 'Yellow', f: 'White',
  l: 'Bold', o: 'Italic', n: 'Underline', m: 'Strikethrough', r: 'Reset'
}

/** Adds buttons below a text field that insert a color or format where the cursor is */
export function addColorPicker (input) {
  const buttons = Object.entries(NAMES).map(([code, name]) => {
    const button = document.createElement('button')
    button.type = 'button'
    button.title = `${name} (&${code})`
    button.ariaLabel = `${name}, ${input.labels[0].textContent}`
    if (code in COLORS) {
      button.style.background = COLORS[code]
    } else {
      button.textContent = name
    }
    button.addEventListener('click', () => {
      input.setRangeText(`&${code}`, input.selectionStart, input.selectionEnd, 'end')
      input.dispatchEvent(new Event('input', { bubbles: true }))
      input.focus()
    })
    return button
  })

  const picker = document.createElement('details')
  picker.className = 'color-picker'
  const summary = document.createElement('summary')
  summary.textContent = 'Colors and formats'
  const content = document.createElement('div')
  content.append(...buttons)
  picker.append(summary, content)
  input.after(picker)
}
