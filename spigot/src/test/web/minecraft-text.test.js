import assert from 'node:assert/strict'
import { readFile } from 'node:fs/promises'
import { test } from 'node:test'

// The plugin has no package.json that marks its scripts as modules
const source = await readFile(new URL('../../main/resources/web/assets/minecraft-text.js', import.meta.url), 'utf8')
const { parse } = await import(`data:text/javascript,${encodeURIComponent(source)}`)

const white = '#ffffff'

test('text without codes is white', () => {
  assert.deepEqual(parse('Steve'), [{ text: 'Steve', color: white, formats: [] }])
  assert.deepEqual(parse(''), [])
})

test('§ and & start a code in upper and lower case', () => {
  assert.deepEqual(parse('§cRed&AGreen').map(part => part.color), ['#ff5555', '#55ff55'])
})

test('formats add up until the next color or reset', () => {
  assert.deepEqual(parse('&c&lA&oB&9C&lD&rE'), [
    { text: 'A', color: '#ff5555', formats: ['bold'] },
    { text: 'B', color: '#ff5555', formats: ['bold', 'italic'] },
    { text: 'C', color: '#5555ff', formats: [] },
    { text: 'D', color: '#5555ff', formats: ['bold'] },
    { text: 'E', color: white, formats: [] }
  ])
})

test('hex colors are read', () => {
  assert.deepEqual(parse('&x&F&f&8&0&0&0VIP'), [{ text: 'VIP', color: '#ff8000', formats: [] }])
})

test('other uses of & stay text', () => {
  assert.deepEqual(parse('A & B&z&'), [{ text: 'A & B&z&', color: white, formats: [] }])
})
