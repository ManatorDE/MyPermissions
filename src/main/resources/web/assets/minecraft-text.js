// Reads the color codes of Minecraft, for example "§c[Admin]§r"

export const COLORS = {
  0: '#000000', 1: '#0000aa', 2: '#00aa00', 3: '#00aaaa', 4: '#aa0000', 5: '#aa00aa', 6: '#ffaa00', 7: '#aaaaaa',
  8: '#555555', 9: '#5555ff', a: '#55ff55', b: '#55ffff', c: '#ff5555', d: '#ff55ff', e: '#ffff55', f: '#ffffff'
}

const FORMATS = { k: 'obfuscated', l: 'bold', m: 'strikethrough', n: 'underline', o: 'italic' }
const CODE = /[§&](?:x((?:[§&][0-9a-f]){6})|([0-9a-fk-or]))/gi

/**
 * Splits a text into parts of the same style
 * @param {string} text the text with § or & codes
 * @returns {{text: string, color: string, formats: string[]}[]}
 */
export function parse (text) {
  const parts = []
  let color = COLORS.f
  let formats = []
  let start = 0

  const add = end => {
    if (end > start) parts.push({ text: text.slice(start, end), color, formats })
  }
  for (const match of text.matchAll(CODE)) {
    add(match.index)
    start = match.index + match[0].length
    const code = match[2]?.toLowerCase()
    if (match[1]) {
      color = `#${match[1].replace(/[§&]/g, '').toLowerCase()}`
      formats = []
    } else if (code in FORMATS) {
      formats = [...formats, FORMATS[code]]
    } else {
      // A color also ends all formats, like in the game
      color = COLORS[code] ?? COLORS.f
      formats = []
    }
  }
  add(text.length)
  return parts
}
