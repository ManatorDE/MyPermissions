// Tests the web interface in a real browser, with the example data of WebPreview.
// Start it first with "mvn test-compile exec:exec". Environment:
//   URL        the address of the preview, http://localhost:8080 by default
//   CHROMIUM   the path of an installed Chromium, otherwise the one of Playwright is used
import assert from 'node:assert/strict'
import { after, before, beforeEach, afterEach, describe, test } from 'node:test'

import { AxeBuilder } from '@axe-core/playwright'
import { chromium } from 'playwright'

const { URL: url = 'http://localhost:8080', CHROMIUM: executablePath } = process.env
const PAGES = ['/', '/groups', '/groups/Admin', '/groups/Builder', '/create-group', '/players', '/players?q=guest&page=2', '/players/Alex', '/players/Notch_Fan', '/manage', '/groups/Missing']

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
  const parts = await page.locator('.preview name-tag span').evaluateAll(spans =>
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

describe('the permission editor', () => {
  const button = (state, name) => page.getByRole('button', { name: `${state} ${name}`, exact: true })
  const pressed = locator => locator.getAttribute('aria-pressed')
  const save = () => page.click('text=Save permissions')

  test('allows, denies and removes permissions', async () => {
    await page.goto('/groups/Builder')
    assert.equal(await pressed(button('Allow', 'worldedit.wand')), 'true')
    assert.equal(await pressed(button('Deny', 'worldedit.region.delete')), 'true')

    assert.equal(await page.textContent('permission-editor [role=status]'), '')

    await button('Deny', 'worldedit.wand').click()
    await button('Allow', 'worldedit.region.set').click()
    assert.equal(await page.textContent('permission-editor [role=status]'), '2 unsaved changes')
    await save()

    assert.equal(await page.textContent('.notice.success'), 'Permissions saved.')
    assert.equal(await pressed(button('Deny', 'worldedit.wand')), 'true')
    assert.equal(await pressed(button('Allow', 'worldedit.wand')), 'false')
    assert.equal(await button('Allow', 'worldedit.region.set').count(), 0)
  })

  test('suggests permissions of the server and accepts any other', async () => {
    await page.goto('/groups/Player')
    await page.fill('#permission-search', 'mypermissions.adm')
    await button('Allow', 'mypermissions.admin').click()
    await page.fill('#permission-search', 'some.other')
    await page.press('#permission-search', 'Enter')
    await checkAccessibility('the permission editor')
    await save()

    assert.equal(await pressed(button('Allow', 'mypermissions.admin')), 'true')
    assert.equal(await pressed(button('Allow', 'some.other')), 'true')
  })

  test('can be used as text', async () => {
    await page.goto('/players/Steve')
    await page.click('text=Edit as text')
    await page.fill('#allowed', 'a.b\nc.d')
    await page.fill('#denied', 'c.d')
    await page.click('text=Edit as list')
    assert.equal(await pressed(button('Deny', 'c.d')), 'true')
    await save()

    assert.equal(await pressed(button('Allow', 'a.b')), 'true')
  })

  test('works without JavaScript', async () => {
    await context.close()
    await openContext({ javaScriptEnabled: false })
    await page.goto('/groups/Moderator')
    await page.fill('#allowed', 'x.y')
    await save()

    assert.equal((await page.inputValue('#allowed')).trim(), 'x.y')
  })
})

test('the prefix is previewed while typing', async () => {
  await page.goto('/groups/Moderator')
  await page.fill('#group-prefix', 'VIP ')
  await page.press('#group-prefix', 'Home')
  await page.locator('summary').first().click()
  await page.getByRole('button', { name: 'Gold, Prefix' }).click()

  assert.equal(await page.inputValue('#group-prefix'), '&6VIP ')
  const prefix = page.locator('.preview name-tag span').first()
  assert.equal(await prefix.textContent(), 'VIP ')
  assert.equal(await prefix.evaluate(span => getComputedStyle(span).color), 'rgb(255, 170, 0)')
})

test('an empty prefix shows the inherited one', async () => {
  await page.goto('/groups/Vip')
  const prefix = page.locator('.preview name-tag')
  assert.equal(await prefix.textContent(), 'Builder:Player')

  await page.fill('#group-prefix', '&6VIP ')
  assert.equal(await prefix.textContent(), 'VIP Player')
  await page.fill('#group-prefix', '')
  assert.equal(await prefix.textContent(), 'Builder:Player')
})

test('the parent of a group can be changed', async () => {
  await page.goto('/groups/Admin')
  await page.selectOption('#parent', 'Moderator')
  await page.click('text=Save inheritance')

  assert.equal(await page.textContent('.notice.success'), 'Admin now inherits from Moderator.')
  assert.deepEqual(await page.locator('.panel', { hasText: 'Save inheritance' }).locator('.row-name').allTextContents(),
    ['Moderator', 'Builder', 'Player'])

  await page.selectOption('#parent', '')
  await page.click('text=Save inheritance')
  assert.equal(await page.textContent('.notice.success'), 'Admin no longer inherits from another group.')
})

test('temporary groups and permissions show their end', async () => {
  await page.goto('/players/Notch_Fan')
  assert.match(await page.locator('li', { hasText: 'Vip' }).first().textContent(), /until .* left/)
  const entry = name => page.locator('.permission-list li', { hasText: name })
  assert.match(await entry('essentials.fly').textContent(), /until .* left/)
  assert.doesNotMatch(await entry('essentials.hat').textContent(), /until/)

  await page.getByRole('button', { name: 'Deny essentials.fly' }).click()
  assert.doesNotMatch(await entry('essentials.fly').textContent(), /until/)
  await page.getByRole('button', { name: 'Allow essentials.fly' }).click()
  assert.match(await entry('essentials.fly').textContent(), /until .* left/)

  await page.locator('#permission').pressSequentially('mypermissions.adm')
  await page.waitForFunction(() => document.querySelector('#permission-suggestions')?.options[0]?.value === 'mypermissions.admin')
  await page.fill('#permission', 'temporary.test')
  await page.selectOption('#effect', 'deny')
  await page.fill('#permission-duration', '1d12h')
  await page.click('text="Add permission"')
  assert.match(await page.textContent('.notice.success'), /^temporary\.test is now denied for Notch_Fan \(until .* left\)\.$/)
  assert.match(await entry('temporary.test').textContent(), /until .* left/)
})

test('players are added to a group and removed again', async () => {
  await page.goto('/groups/Moderator')
  await page.locator('#player-name').pressSequentially('hero')
  await page.waitForFunction(() => document.querySelector('datalist')?.options[0]?.value === 'Herobrine')
  await page.fill('#player-name', 'Herobrine')
  await page.click('text=Add player')
  assert.equal(await page.textContent('.notice.success'), 'Herobrine is now in the group Moderator.')

  await page.goto('/players/Herobrine')
  assert.equal(await page.locator('.preview name-tag').textContent(), '[Mod]Herobrine')
  await page.getByRole('button', { name: 'Remove Moderator' }).click()
  assert.equal(await page.textContent('.notice.success'), 'Herobrine is no longer in the group Moderator.')
})

test('long lists of players have pages and a search', async () => {
  await page.goto('/players')
  assert.equal(await page.locator('.rows > li').count(), 50)
  await page.click('text=Next')
  assert.equal(await page.textContent('.pager span'), 'Page 2 of 3')

  await page.selectOption('#group', 'Admin')
  await page.click('main button')
  await page.waitForURL(/group=Admin/)
  assert.deepEqual(await page.locator('.row-name').allTextContents(), ['Steve'])
})

test('the name color is previewed', async () => {
  await page.goto('/players/Alex')
  await page.selectOption('#name-color', 'd')

  const name = page.locator('.preview name-tag span', { hasText: 'Alex' })
  assert.equal(await name.evaluate(span => getComputedStyle(span).color), 'rgb(255, 85, 255)')
})
