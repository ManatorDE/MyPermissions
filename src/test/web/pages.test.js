// Tests the web interface in a real browser, with the example data of WebPreview.
// Start it first with "mvn test-compile exec:exec". Environment:
//   URL        the address of the preview, http://localhost:8080 by default
//   CHROMIUM   the path of an installed Chromium, otherwise the one of Playwright is used
import assert from 'node:assert/strict'
import { after, before, beforeEach, afterEach, describe, test } from 'node:test'

import { AxeBuilder } from '@axe-core/playwright'
import { chromium } from 'playwright'

const { URL: url = 'http://localhost:8080', CHROMIUM: executablePath } = process.env
const PAGES = ['/', '/groups', '/groups/Admin', '/create-group', '/players', '/players/Alex', '/manage', '/groups/Missing']

let browser
let session
let context
let page
let problems

async function openContext (options) {
  context = await browser.newContext({ baseURL: url, storageState: session, ...options })
  // No test should depend on the server with the heads
  await context.route('https://cravatar.eu/**', route => route.abort())
  page = await context.newPage()
  page.setDefaultTimeout(10_000)
  problems = []
  page.on('pageerror', error => problems.push(String(error)))
  page.on('console', message => {
    const expected = message.location().url.includes('cravatar.eu') || message.location().url.endsWith('/Missing')
    if (['error', 'warning'].includes(message.type()) && !expected) problems.push(message.text())
  })
}

/**
 * Reports problems for people with disabilities, for example weak contrast or a missing label.
 * The name tags have the colors of the game, and the name of the group stands next to them.
 */
async function checkAccessibility (path) {
  const { violations } = await new AxeBuilder({ page }).exclude('name-tag').analyze()
  const found = violations.flatMap(({ id, nodes }) => nodes.map(node => `${path}: ${id} at ${node.target}`))
  assert.deepEqual(found, [])
}

before(async () => {
  browser = await chromium.launch({ executablePath })
  await openContext()
  await page.goto('/login')
  await page.fill('#username', 'admin')
  await page.fill('#password', 'preview')
  await page.click('main button')
  await page.waitForURL('/')
  session = await context.storageState()
  await context.close()
})

after(() => browser?.close())

beforeEach(() => openContext())

afterEach(async () => {
  await context.close()
  assert.deepEqual(problems, [])
})

describe('all pages', () => {
  for (const colorScheme of ['light', 'dark']) {
    test(`are accessible with the ${colorScheme} theme`, async () => {
      await page.emulateMedia({ colorScheme })
      for (const path of PAGES) {
        await page.goto(path)
        await checkAccessibility(path)
      }
    })
  }

  test('fit on a phone', async () => {
    await page.setViewportSize({ width: 360, height: 740 })
    for (const path of PAGES) {
      await page.goto(path)
      const overflow = await page.evaluate(() => document.documentElement.scrollWidth - innerWidth)
      assert.ok(overflow <= 0, `${path} is ${overflow} pixels too wide`)
    }
  })
})

test('the login page is accessible', async () => {
  await context.clearCookies()
  await page.goto('/login')
  await checkAccessibility('/login')
})

test('the chosen theme is kept', async () => {
  await page.goto('/')
  const background = () => page.evaluate(() => getComputedStyle(document.body).backgroundColor)
  const light = await background()

  await page.click('#theme-toggle')
  const dark = await background()
  await page.goto('/groups')

  assert.notEqual(dark, light)
  assert.equal(await background(), dark)
})

test('groups are sorted by rank and can be searched', async () => {
  await page.goto('/groups')
  const names = () => page.locator('.row-name:visible').allTextContents()
  assert.deepEqual((await names()).filter(name => ['Admin', 'Moderator', 'Builder', 'Player'].includes(name)),
    ['Admin', 'Moderator', 'Builder', 'Player'])

  await page.fill('[data-filter]', 'MOD')

  assert.deepEqual(await names(), ['Moderator'])
})

test('name tags have the colors of the game', async () => {
  await page.goto('/groups/Admin')
  const parts = await page.locator('h1 + name-tag span').evaluateAll(spans =>
    spans.map(span => [span.textContent, getComputedStyle(span).color, span.className]))

  assert.deepEqual(parts, [
    ['[Admin]', 'rgb(255, 85, 85)', 'bold'],
    ['Player', 'rgb(255, 255, 255)', ''],
    ['*', 'rgb(255, 170, 0)', '']
  ])
})

test('creating and deleting a group is confirmed with a notice', async () => {
  await page.goto('/create-group')
  await page.fill('#new-group-name', 'Temporary')
  await page.click('main button')
  assert.equal(await page.textContent('.notice.success'), 'Group Temporary created.')
  await checkAccessibility('a page with a notice')

  page.once('dialog', dialog => dialog.dismiss())
  await page.click('button.danger')
  assert.equal(new URL(page.url()).pathname, '/groups/Temporary')

  page.once('dialog', dialog => dialog.accept())
  await page.click('button.danger')
  assert.equal(await page.textContent('.notice.success'), 'Group Temporary deleted.')
})

test('a wrong password shows why the login failed', async () => {
  await context.clearCookies()
  await page.goto('/login')
  await page.fill('#username', 'admin')
  await page.fill('#password', 'wrong')
  await page.click('main button')

  assert.match(await page.textContent('[role=alert]'), /password is wrong/)
  await checkAccessibility('/login')
})
