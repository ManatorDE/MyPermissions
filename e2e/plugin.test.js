// Tests the finished plugin on a real Paper or Folia server, with a real player and a real browser.
// Environment:
//   SERVER_JAR   the Paper or Folia server
//   SERVER_TYPE   folia for a Folia server. Without it, the server is expected to be Paper.
//   PLUGIN_JAR   the built plugin
//   DATABASE     the address of an empty MariaDB or MySQL database, for example localhost:3306/test, with
//                DATABASE_USER and DATABASE_PASSWORD. Without it, the tests with a database are skipped.
//   PLAYER_VERSION   the Minecraft version for the player. Without it, all tests with a player are skipped.
import assert from 'node:assert/strict'
import { mkdir } from 'node:fs/promises'
import { resolve } from 'node:path'
import { after, before, describe, test } from 'node:test'

import mineflayer from 'mineflayer'
import { chromium } from 'playwright'

import { eventually, PaperServer, WEB_PASSWORD, WEB_USER } from './server.js'

const { SERVER_JAR, SERVER_TYPE, PLUGIN_JAR, PLAYER_VERSION, DATABASE, DATABASE_USER, DATABASE_PASSWORD } = process.env
assert.ok(SERVER_JAR && PLUGIN_JAR, 'SERVER_JAR and PLUGIN_JAR have to be set')

const results = resolve('results')
const withPlayer = { skip: PLAYER_VERSION ? false : 'the player does not support this Minecraft version yet' }

let server
let browser
const players = []

async function join (username) {
  const bot = mineflayer.createBot({ host: '127.0.0.1', port: server.port, username, auth: 'offline', version: PLAYER_VERSION })
  players.push(bot)
  bot.on('error', error => server.lines.push(`[player ${username}] ${error}`))
  bot.on('kicked', reason => server.lines.push(`[player ${username}] kicked: ${JSON.stringify(reason)}`))
  await eventually(`${username} to join`, () => bot.entity, 60_000)
  return bot
}

async function leave (bot) {
  bot.quit()
  await eventually(`${bot.username} to leave`, () => server.lines.some(line => line.includes(`${bot.username} left the game`)))
}

/** Checks what others see in front of the name. Folia has no teams for plugins, so there it is only in the player list. */
function hasPrefix (bot, prefix) {
  return SERVER_TYPE === 'folia'
    ? bot.players.Steve?.displayName?.toString().startsWith(prefix)
    : bot.teamMap.Steve?.prefix?.toString() === prefix
}

/** Sends the form with the given action and waits for the next page */
async function submit (page, action) {
  await Promise.all([page.waitForEvent('load'), page.click(`form[action="${action}"] button[type=submit]`)])
}

before(async () => {
  await mkdir(results, { recursive: true })
  server = await PaperServer.create(resolve(SERVER_JAR), resolve(PLUGIN_JAR))
  await server.start()
  browser = await chromium.launch()
})

after(async () => {
  for (const bot of players) bot.end()
  await browser?.close()
  await server?.stop().catch(error => server.lines.push(String(error)))
  await server?.saveLog(resolve(results, 'server.log'))
})

describe('console', () => {
  test('the plugin is enabled', async () => {
    await server.command('mp help', '/excludefromdefault - ')
  })

  test('groups are created and saved', async () => {
    await server.command('group create Player', 'The group Player was created!')
    await server.command('group setdefault Player', 'was set as default group!')
    await server.command('group create Admin', 'The group Admin was created!')
    await server.command('group setprefix Admin &c[Admin]', 'was set to [Admin]')
    await server.command('group setrank Admin 10', 'to 10!')
    await server.command('group add Admin mypermissions.admin', 'was added to the group Admin!')

    assert.match(await server.file('plugins/MyPermissions/groups/Admin/data.yml'), /Prefix: \u00a7c\[Admin\]/)
    assert.equal((await server.file('plugins/MyPermissions/groups/Admin/permissions.yml')).trim(), 'mypermissions.admin')
  })
})

describe('RCON', () => {
  test('runs the commands and gets their answers', async () => {
    assert.match(await server.rcon('group getdefault'), /The default group is: Player/)
    assert.match(await server.rcon('group create Rcon'), /The group Rcon was created!/)
    await server.command('group delete Rcon', 'The group Rcon was deleted!')
  })
})

describe('player', withPlayer, () => {
  let steve

  before(async () => {
    if (PLAYER_VERSION) steve = await join('Steve')
  })

  test('joins the default group', async () => {
    await server.command('group getplayers Player', '-Steve')
  })

  test('can only use commands with the permission', async () => {
    steve.chat('/group create Forbidden')
    // The next command is handled later, so its result shows that the first one had its chance
    await server.command('group addplayer Steve Admin', 'Added Steve to the group Admin!')
    await eventually('Steve to use the command', async () => {
      steve.chat('/group create Allowed')
      return server.file('plugins/MyPermissions/groups/Allowed/data.yml').catch(() => false)
    })

    await assert.rejects(server.file('plugins/MyPermissions/groups/Forbidden/data.yml'))
  })

  test('sees the prefix of the group', async () => {
    await eventually('the prefix', () => hasPrefix(steve, '[Admin]'))
    steve.chat('hello')
    await eventually('the prefix in the chat', () => server.lines.some(line => /<\[Admin\] ?Steve> hello/.test(line)))
  })

  test('changes the group in the menu', async () => {
    const data = () => server.file('plugins/MyPermissions/groups/Admin/data.yml')
    const click = async (name, button) => {
      const item = await eventually(`the item ${name}`, () =>
        steve.currentWindow?.containerItems().find(item => JSON.stringify(item.customName ?? '').includes(name)))
      await steve.clickWindow(item.slot, button, 0)
    }

    steve.chat('/group config Admin')
    await click('Rank', 0)
    await eventually('the higher rank', async () => /Rank: 11/.test(await data()))
    await click('Rank', 1)
    await eventually('the old rank', async () => /Rank: 10/.test(await data()))

    await click('Prefix', 0)
    await eventually('the menu to close', () => !steve.currentWindow)
    steve.chat('"&c[Boss] "')
    await eventually('the new prefix', () => hasPrefix(steve, '[Boss] '))
    assert.ok(!server.lines.some(line => line.includes('<') && line.includes('[Boss]')), 'the text must not appear in the chat')
    await eventually('the menu to open again', () => steve.currentWindow)
    steve.closeWindow(steve.currentWindow)

    await server.command('group setprefix Admin &c[Admin]', 'was set to [Admin]')
  })

  test('gets OP through the group and loses it with the group', async () => {
    await server.command('group setop Admin true', 'was opped!')
    await eventually('Steve to be an operator', async () => (await server.operators()).includes('Steve'))

    await server.command('group removeplayer Steve Admin', 'Removed Steve from the group Admin!')
    await eventually('Steve to lose OP', async () => !(await server.operators()).includes('Steve'))
  })

  test('keeps OP that was given with /op', async () => {
    await server.command('op Steve', 'Steve a server operator')
    await server.command('group addplayer Steve Admin', 'Added Steve')
    await server.command('group removeplayer Steve Admin', 'Removed Steve')
    await leave(steve)

    steve = await join('Steve')

    assert.ok((await server.operators()).includes('Steve'))
    await server.command('deop Steve', 'no longer a server operator')
  })
})

describe('web interface', () => {
  let page

  before(async () => {
    page = await browser.newPage()
    page.setDefaultTimeout(15_000)
  })

  after(async () => {
    await page.screenshot({ path: resolve(results, 'web-interface.png'), fullPage: true })
    await page.close()
  })

  test('needs a login', async () => {
    await page.goto(`${server.webUrl}/groups`)
    assert.equal(new URL(page.url()).pathname, '/login')

    await page.fill('#username', WEB_USER)
    await page.fill('#password', 'wrong')
    await submit(page, '/login')
    assert.equal(new URL(page.url()).pathname, '/login')

    await page.fill('#username', WEB_USER)
    await page.fill('#password', WEB_PASSWORD)
    await submit(page, '/login')
    assert.equal(new URL(page.url()).pathname, '/')
  })

  test('creates and changes a group', async () => {
    await page.goto(`${server.webUrl}/create-group`)
    await page.fill('#new-group-name', 'Web')
    await submit(page, '/create-group')

    await page.goto(`${server.webUrl}/groups/Web`)
    await page.fill('#group-prefix', '[Web] ')
    await page.fill('#group-rank', '9')
    await submit(page, '/groups/Web/settings')

    for (const permission of ['a.b', 'c.d']) {
      await page.fill('#permission-search', permission)
      await page.press('#permission-search', 'Enter')
    }
    await submit(page, '/groups/Web/permissions')

    await page.goto(`${server.webUrl}/groups/Web`)
    assert.equal(await page.inputValue('#group-prefix'), '[Web] ')
    assert.equal(await page.inputValue('#group-rank'), '9')
    await server.command('group getprefix Web', 'is: [Web]')
    assert.deepEqual((await server.file('plugins/MyPermissions/groups/Web/permissions.yml')).trim().split(/\r?\n/), ['a.b', 'c.d'])
  })

  test('adds an online player to a group', withPlayer, async () => {
    const steve = players.at(-1)
    await page.goto(`${server.webUrl}/groups/Web`)
    await page.fill('#player-name', 'Steve')
    await submit(page, '/groups/Web/add-player')

    await eventually('the new prefix in the game', () => hasPrefix(steve, '[Web] '))
  })
})

describe('restart', () => {
  test('keeps groups and players', async () => {
    await server.stop()
    await server.start()

    await server.command('group getprefix Admin', 'is: [Admin]')
    await server.command('group getprefix Web', 'is: [Web]')
    if (PLAYER_VERSION) await server.command('group getgroups Steve', '-Web')
    assert.equal((await fetch(`${server.webUrl}/groups`, { redirect: 'manual' })).status, 303)
  })

  test('moves to a database', { skip: DATABASE ? false : 'DATABASE is not set' }, async () => {
    const [host, name] = DATABASE.split('/')
    await server.changeConfig({ 'Database-Host': host, 'Database-Name': name, 'Database-User': DATABASE_USER, 'Database-Password': DATABASE_PASSWORD })
    await server.command('mp rl', 'Plugin was reloaded!')
    await server.command('mp migrate database', 'Restart the server now')
    assert.match(await server.file('plugins/MyPermissions/config.yml'), /^Storage: database$/m)
    await server.stop()
    await server.start()

    await server.command('group getprefix Admin', 'is: [Admin]')
    if (PLAYER_VERSION) {
      await server.command('group getgroups Steve', '-Web')
      const steve = await join('Steve')
      await eventually('the prefix from the database', () => hasPrefix(steve, '[Web] '))
    }
    await server.command('group setprefix Web [Database]', 'was set to [Database]')
    await server.stop()
    await server.start()
    await server.command('group getprefix Web', 'is: [Database]')
    assert.match(await server.file('plugins/MyPermissions/groups/Web/data.yml'), /Prefix: \[Web\]/)
  })

  test('the plugin caused no errors', async () => {
    await server.stop()

    assert.deepEqual(server.problems(), [])
  })
})
