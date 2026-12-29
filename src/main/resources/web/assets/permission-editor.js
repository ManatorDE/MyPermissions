const MAX_SUGGESTIONS = 50
const STATES = { allow: 'Allow', deny: 'Deny' }

/** Creates an element: create('button', { type: 'button' }, 'Save') */
function create (tag, properties = {}, ...children) {
  const element = Object.assign(document.createElement(tag), properties)
  element.append(...children)
  return element
}

const lines = field => field.value.split('\n').map(line => line.trim()).filter(Boolean)

/**
 * Turns two text fields with allowed and denied permissions into one list. The text fields stay in
 * the form and are what gets sent, so everything also works without this script.
 */
class PermissionEditor extends HTMLElement {
  /** The state of each permission: allow, deny or null if it was just removed */
  #states = new Map()
  /** All permissions of the server with their descriptions */
  #known = new Map()
  #saved = ''
  /** When permissions end that are only given for some time: { allow: { 'a.b': 'until ...' }, deny: {} } */
  #ends = {}

  connectedCallback () {
    const [allowed, denied] = this.querySelectorAll('textarea')
    this.fields = { allow: allowed, deny: denied }
    this.textFields = [...this.children]
    this.#ends = JSON.parse(this.getAttribute('ends') ?? '{}')

    this.search = create('input', { type: 'search', id: 'permission-search', autocomplete: 'off', spellcheck: false, placeholder: 'essentials.home' })
    this.list = create('div', { className: 'permission-list' })
    this.changes = create('p', { className: 'hint', role: 'status' })
    this.toggle = create('button', { type: 'button', className: 'quiet' })
    this.visual = create('div', { className: 'permission-visual' },
      create('div', { className: 'field' }, create('label', { htmlFor: this.search.id }, 'Search or add a permission'), this.search),
      this.list)
    this.append(this.visual, this.toggle, this.changes)

    this.search.addEventListener('input', () => this.#draw())
    this.search.addEventListener('keydown', event => {
      if (event.key !== 'Enter') return
      // Enter must not send the form
      event.preventDefault()
      const name = this.search.value.trim()
      if (this.#isPermission(name)) {
        this.#set(name, 'allow')
        this.search.value = ''
        this.#draw()
      }
    })
    this.toggle.addEventListener('click', () => this.#showText(this.visual.hidden === false))
    this.addEventListener('input', () => this.#countChanges())
    this.closest('form').addEventListener('submit', () => { this.#saved = this.#text() })
    addEventListener('beforeunload', event => {
      if (this.#text() !== this.#saved) event.preventDefault()
    })

    this.#read()
    this.#write()
    this.#saved = this.#text()
    this.#countChanges()
    this.#showText(false)
    this.#loadKnown()
  }

  async #loadKnown () {
    try {
      const response = await fetch(this.getAttribute('source'))
      if (response.ok && !response.redirected) this.#known = new Map(Object.entries(await response.json()))
      this.#draw()
    } catch {
      // Without the suggestions, permissions can still be typed
    }
  }

  #showText (visible) {
    for (const field of this.textFields) field.hidden = !visible
    this.visual.hidden = visible
    this.toggle.textContent = visible ? 'Edit as list' : 'Edit as text'
    if (!visible) {
      this.#read()
      this.#draw()
    }
  }

  #read () {
    this.#states.clear()
    for (const name of lines(this.fields.allow)) this.#states.set(name, 'allow')
    // A denied permission is stronger
    for (const name of lines(this.fields.deny)) this.#states.set(name, 'deny')
  }

  #write () {
    for (const [state, field] of Object.entries(this.fields)) {
      field.value = [...this.#states].filter(entry => entry[1] === state).map(entry => entry[0]).join('\n')
    }
    this.#countChanges()
  }

  #text () {
    return JSON.stringify([lines(this.fields.allow), lines(this.fields.deny)].map(names => names.sort()))
  }

  #countChanges () {
    const [oldAllowed, oldDenied] = JSON.parse(this.#saved || '[[],[]]')
    const [allowed, denied] = JSON.parse(this.#text())
    const changed = new Set([[oldAllowed, allowed], [oldDenied, denied]]
      .flatMap(([before, after]) => [...new Set(before).symmetricDifference(new Set(after))])).size
    this.changes.textContent = changed === 0 ? '' : `${changed} unsaved ${changed === 1 ? 'change' : 'changes'}`
  }

  #isPermission (name) {
    return name !== '' && !/\s/.test(name)
  }

  #set (name, state) {
    this.#states.set(name, state)
    this.#write()
  }

  #draw () {
    const text = this.search.value.trim()
    const matches = name => name.toLowerCase().includes(text.toLowerCase())
    const names = [...this.#states.keys()].filter(matches)
    if (text) {
      const suggestions = [...this.#known.keys()].filter(name => !this.#states.has(name) && matches(name))
      names.push(...suggestions.slice(0, MAX_SUGGESTIONS))
      if (this.#isPermission(text) && !names.includes(text)) names.push(text)
    }

    // The first part is usually the plugin
    const plugins = Object.groupBy(names.sort(), name => name.split('.')[0])
    this.list.replaceChildren(...Object.entries(plugins).map(([plugin, entries]) =>
      create('section', {}, create('h3', {}, plugin), create('ul', {}, ...entries.map(name => this.#row(name))))))
    if (names.length === 0) {
      this.list.append(create('p', { className: 'empty' }, 'No permissions yet. Search for one of the server or type any other.'))
    }
  }

  #row (name) {
    const buttons = Object.entries(STATES).map(([state, label]) => {
      const button = create('button', { type: 'button', className: state, ariaLabel: `${label} ${name}` }, label)
      button.addEventListener('click', () => {
        // The same click again removes it, like in the menu of the game
        this.#set(name, this.#states.get(name) === state ? null : state)
        update()
      })
      return button
    })
    const end = create('p', { className: 'hint' })
    const update = () => {
      const current = this.#states.get(name)
      for (const button of buttons) button.ariaPressed = String(button.classList.contains(current))
      end.textContent = this.#ends[current]?.[name] ?? ''
    }
    update()

    const description = this.#known.get(name)
    return create('li', {},
      create('div', {}, create('code', {}, ...name.split(/(?<=\.)/).flatMap(part => [part, create('wbr')])), ...(description ? [create('p', { className: 'hint' }, description)] : []), end),
      create('div', { className: 'states' }, ...buttons))
  }
}

customElements.define('permission-editor', PermissionEditor)
