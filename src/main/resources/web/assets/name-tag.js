import { parse } from './minecraft-text.js'

/**
 * Shows the name of a player like the game does:
 * <name-tag prefix="§c[Admin] " player="Steve" color="b" suffix=""></name-tag>
 */
class NameTag extends HTMLElement {
  static observedAttributes = ['prefix', 'player', 'color', 'suffix']

  connectedCallback () {
    this.draw()
  }

  attributeChangedCallback () {
    if (this.isConnected) this.draw()
  }

  draw () {
    const [prefix, player, color, suffix] = NameTag.observedAttributes.map(name => this.getAttribute(name) ?? '')
    const parts = [...parse(prefix), ...parse(`§${color || 'f'}${player}`), ...parse(suffix)]
    this.replaceChildren(...parts.map(part => {
      const span = document.createElement('span')
      span.textContent = part.text
      span.style.color = part.color
      span.classList.add(...part.formats)
      return span
    }))
  }
}

customElements.define('name-tag', NameTag)
