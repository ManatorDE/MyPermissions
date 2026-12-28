// Tests the finished plugin on a real Velocity proxy, with a real Paper server behind it and a real player.
// Environment:
//   PROXY_JAR        the Velocity proxy
//   SERVER_JAR       the Paper server behind it
//   VELOCITY_PLUGIN_JAR   the built plugin for the proxy
//   PLUGIN_JAR       the built plugin for the server
//   PLAYER_VERSION   the Minecraft version for the player
import assert from 'node:assert/strict'
import { mkdir } from 'node:fs/promises'
import { resolve } from 'node:path'
import { after, before, test } from 'node:test'

import mineflayer from 'mineflayer'

import { eventually, PaperServer, VelocityProxy } from './server.js'

const { PROXY_JAR, SERVER_JAR, VELOCITY_PLUGIN_JAR, PLUGIN_JAR, PLAYER_VERSION } = process.env
assert.ok(PROXY_JAR && SERVER_JAR && VELOCITY_PLUGIN_JAR && PLUGIN_JAR && PLAYER_VERSION,
  'PROXY_JAR, SERVER_JAR, VELOCITY_PLUGIN_JAR, PLUGIN_JAR and PLAYER_VERSION have to be set')

const results = resolve('results')
// The server answers the first one, the proxy the second one if the command has arguments
const UNKNOWN = /unknown (or incomplete )?command|incorrect argument/i
const GLIST = /connected to the proxy/i
const SERVER = /connected to lobby/i

let server
let proxy
let steve

async function join (username) {
  const bot = mineflayer.createBot({ host: '127.0.0.1', port: proxy.port, username, auth: 'offline', version: PLAYER_VERSION })
  bot.received = []
  bot.on('messagestr', message => {
    bot.received.push(message)
    proxy.lines.push(`[player ${username}] received: ${message}`)
  })
  bot.on('error', error => proxy.lines.push(`[player ${username}] ${error}`))
  bot.on('kicked', reason => proxy.lines.push(`[player ${username}] kicked: ${JSON.stringify(reason)}`))
  await eventually(`${username} to join`, () => bot.entity, 60_000)
  return bot
}

/** Types a command as the player and waits for the first of the given answers. Returns the one that came. */
async function type (command, ...answers) {
  const start = steve.received.length
  steve.chat(command)
  const texts = () => steve.received.slice(start)
  return eventually(`an answer to "${command}"`, () => answers.find(answer => texts().some(text => answer.test(text))))
    .catch(error => { throw new Error(`${error.message}. It was: ${JSON.stringify(texts())}`) })
}

before(async () => {
  await mkdir(results, { recursive: true })
  server = await PaperServer.create(resolve(SERVER_JAR), resolve(PLUGIN_JAR))
  proxy = await VelocityProxy.create(resolve(PROXY_JAR), resolve(VELOCITY_PLUGIN_JAR), server)
  await server.start()
  await proxy.start()
  steve = await join('Steve')
})

after(async () => {
  steve?.end()
  for (const [name, process] of Object.entries({ proxy, server })) {
    await process?.stop().catch(error => process.lines.push(String(error)))
    await process?.saveLog(resolve(results, `${name}.log`))
  }
})

test('the commands have their own name', async () => {
  await proxy.command('mpv help', '/mpv excludefromdefault')
  await proxy.command('mpv group create', '/mpv group create')
})

test('a permission allows a command of the proxy', async () => {
  // Velocity passes commands without permission to the server, which doesn't know this one
  assert.equal(await type('/glist', GLIST, UNKNOWN), UNKNOWN)

  await proxy.command('mpv group create Admin', 'The group Admin was created!')
  await proxy.command('mpv group add Admin velocity.command.glist', 'was added to the group Admin!')
  await proxy.command('mpv group addplayer Steve Admin', 'Added Steve to the group Admin!')

  await eventually('Steve to use /glist', async () => await type('/glist', GLIST, UNKNOWN) === GLIST)
})

test('a negated permission blocks a command of the proxy', async () => {
  assert.equal(await type('/server', SERVER, UNKNOWN), SERVER)

  await proxy.command('mpv permissions negate Steve velocity.command.server', 'velocity.command.server')

  await eventually('/server to be blocked', async () => await type('/server', SERVER, UNKNOWN) === UNKNOWN)
})

test('players can use /mpv with the permission', async () => {
  assert.equal(await type('/mpv group getdefault', /default group/i, UNKNOWN), UNKNOWN)

  await proxy.command('mpv permissions add Steve mypermissions.admin', 'mypermissions.admin')

  await eventually('Steve to use /mpv', async () => await type('/mpv group getdefault', /default group/i, UNKNOWN) !== UNKNOWN)
})

test('the commands of the server behind it still work', async () => {
  await server.command('permissions add Steve mypermissions.admin', 'mypermissions.admin')

  await eventually('Steve to use /group', async () => {
    steve.chat('/group create Lobby')
    return server.file('plugins/MyPermissions/groups/Lobby/data.yml').catch(() => false)
  })

  await assert.rejects(proxy.file('plugins/mypermissions/groups/Lobby/data.yml'))
})

test('OP in a group is reported', async () => {
  await proxy.command('mpv group setop Admin true', 'A proxy has no OP')
})

test('everything still applies after a restart', async () => {
  steve.quit()
  await proxy.stop()
  await proxy.start()
  steve = await join('Steve')

  assert.equal(await type('/glist', GLIST, UNKNOWN), GLIST)
  assert.equal(await type('/server', SERVER, UNKNOWN), UNKNOWN)
})

test('the plugin caused no errors', async () => {
  steve.quit()
  await proxy.stop()
  await server.stop()

  // Messages of the plugin have to be in the log of Velocity, not just in the console
  assert.match(await proxy.file('logs/latest.log'), /MyPermissions.*A proxy has no OP/)
  assert.deepEqual([...proxy.problems(), ...server.problems()], [])
})
