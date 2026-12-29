// Tests the finished mod on a real Fabric, Forge or NeoForge server, with a player without mods and another mod that asks for permissions.
// Environment:
//   SERVER_TYPE      fabric, forge or neoforge
//   SERVER_JAR       the launcher of a Fabric server, or the JAR in the folder of an installed Forge server that ends with -shim.jar.
//                    For NeoForge, it is unix_args.txt in libraries/net/neoforged/neoforge/<version> of an installed server.
//   MOD_JAR          the built mod
//   TEST_MOD_JAR     the built test mod. For Fabric, it is fabric/build/libs/testmod.jar or for Minecraft 1.21
//                    fabric-1.21.1/build/libs/testmod-1.21.jar. For Forge and NeoForge, every module has its own build/libs/testmod.jar.
//   FABRIC_API_JAR   only for Fabric: the Fabric API for the version of the server
//   LEGACY_API_JAR   only for Fabric: fabric-permissions-api, which some mods use instead of the API of Fabric. Without it, its
//                    test is skipped. Minecraft 1.21 always needs it, because there is no other API.
//   PLAYER_VERSION   the Minecraft version for the player. Without it, a simple player joins that can't type anything.
//   DATABASE         the address of an empty MariaDB or MySQL database, for example localhost:3306/test, with
//                    DATABASE_USER and DATABASE_PASSWORD. Without it, the test with a database is skipped.
import assert from 'node:assert/strict'
import { mkdir } from 'node:fs/promises'
import { resolve } from 'node:path'
import { after, before, describe, test } from 'node:test'

import mineflayer from 'mineflayer'

import { joinRaw } from './raw-player.js'
import { eventually, FabricServer, ForgeServer, NeoForgeServer, WEB_PASSWORD, WEB_USER } from './server.js'

const { SERVER_TYPE, SERVER_JAR, FABRIC_API_JAR, MOD_JAR, TEST_MOD_JAR, LEGACY_API_JAR, PLAYER_VERSION, DATABASE, DATABASE_USER, DATABASE_PASSWORD } = process.env
const Server = { fabric: FabricServer, forge: ForgeServer, neoforge: NeoForgeServer }[SERVER_TYPE]
assert.ok(Server, 'SERVER_TYPE has to be fabric, forge or neoforge')
assert.ok(SERVER_JAR && MOD_JAR && TEST_MOD_JAR, 'SERVER_JAR, MOD_JAR and TEST_MOD_JAR have to be set')
assert.ok(SERVER_TYPE !== 'fabric' || FABRIC_API_JAR, 'FABRIC_API_JAR has to be set')

const results = resolve('results')
// NeoForge comes from Forge and has the same API for permissions
const forge = SERVER_TYPE !== 'fabric'
const onlyLegacy = TEST_MOD_JAR.endsWith('testmod-1.21.jar')
// Only the newer API of Fabric has other names
const HOME = forge || onlyLegacy ? 'testmod.command.home' : 'testmod:command/home'
// Forge and NeoForge don't tell mods if a permission isn't set, they get the default of the test mod
const NOT_SET = forge ? 'FALSE' : 'DEFAULT'
const withBothApis = { skip: LEGACY_API_JAR && !onlyLegacy ? false : 'there is only one API' }
const withChat = { skip: PLAYER_VERSION ? false : 'the player does not support this Minecraft version yet' }

let server
let steve

/** NeoForge sometimes disconnects players without mods when they join quickly, also without any mods: two threads
 *  change neoforge:vanilla_filter at the same time. This can be removed after NeoForge fixed it. */
function hasFilterProblem (lines) {
  return lines.some(line => /(NoSuchElement|IllegalArgument)Exception: .*neoforge:vanilla_filter/.test(line))
}

async function join (attempts = 5) {
  const start = server.lines.length
  const failed = () => hasFilterProblem(server.lines.slice(start))
  if (!PLAYER_VERSION) {
    steve = { quit: await joinRaw(server.port, 'Steve') }
  } else {
    steve = mineflayer.createBot({ host: '127.0.0.1', port: server.port, username: 'Steve', auth: 'offline', version: PLAYER_VERSION })
    steve.received = []
    steve.on('messagestr', message => {
      steve.received.push(message)
      server.lines.push(`[player] received: ${message}`)
    })
    steve.on('error', error => server.lines.push(`[player] ${error}`))
    steve.on('kicked', reason => server.lines.push(`[player] kicked: ${JSON.stringify(reason)}`))
    await eventually('Steve to join', () => steve.entity || failed(), 60_000)
  }
  await eventually('the join message', () => server.lines.slice(start).some(line => line.includes('joined the game')) || failed())
  if (attempts > 1 && failed()) {
    steve.quit()
    await join(attempts - 1)
  }
}

async function leave () {
  const start = server.lines.length
  steve.quit()
  await eventually('Steve to leave', () => server.lines.slice(start).some(line => line.includes('left the game')))
}

/** Lets the test mod ask for its permission until it gets the expected answer */
async function permission (answer) {
  await eventually(`the permission to be ${answer}`, async () => {
    await server.command('testcheck Steve', `${HOME} of Steve: `)
    return server.lines.findLast(line => line.includes(`${HOME} of Steve: `)).endsWith(answer)
  })
}

/** Types a command as the player and waits for the first of the given answers. Returns the one that came. */
async function type (command, ...answers) {
  const start = steve.received.length
  steve.chat(command)
  return eventually(`an answer to "${command}"`, () => answers.find(answer => steve.received.slice(start).some(text => text.includes(answer))))
}

const UNKNOWN = 'Unknown or incomplete command'
// Mods for Forge check the permission when somebody uses the command
const BLOCKED = forge ? 'You are not allowed to do that' : UNKNOWN

before(async () => {
  await mkdir(results, { recursive: true })
  const mods = [FABRIC_API_JAR, MOD_JAR, TEST_MOD_JAR, LEGACY_API_JAR].filter(Boolean).map(jar => resolve(jar))
  server = await Server.create(resolve(SERVER_JAR), mods)
  await server.start()
})

after(async () => {
  steve?.quit()
  await server?.stop().catch(error => server.lines.push(String(error)))
  await server?.saveLog(resolve(results, 'server.log'))
})

describe('commands', () => {
  test('the console can use them', async () => {
    await server.command('mp help', '/excludefromdefault - ')
    await server.command('group create Player', 'The group Player was created!')
    await server.command('group setdefault Player', 'was set as default group!')
    await server.command('group create Admin', 'The group Admin was created!')
    await server.command('group setprefix Admin &c[Admin]', 'was set to [Admin]')
    await server.command('group setrank Admin 10', 'to 10!')

    assert.match(await server.file('config/mypermissions/groups/Admin/data.yml'), /Prefix: \u00a7c\[Admin\]/)
  })

  test('RCON gets the answers', async () => {
    assert.match(await server.rcon('group getdefault'), /The default group is: Player/)
  })
})

describe('player without mods', () => {
  before(() => join())

  test('joins the default group', async () => {
    await server.command('group getplayers Player', '-Steve')
  })

  test('other mods decide themselves about permissions that are not set', async () => {
    await permission(NOT_SET)
  })

  test('other mods get permissions of the group and of the player', async () => {
    await server.command('group addplayer Steve Admin', 'Added Steve to the group Admin!')
    await server.command('group add Admin testmod.command.home', 'was added to the group Admin!')
    await permission('TRUE')

    await server.command(`permissions negate Steve ${HOME}`, HOME)
    await permission('FALSE')
    await server.command('mp check Steve testmod.command.home', "doesn't have the permission")
    await server.command(`permissions removenegation Steve ${HOME}`, HOME)
    await permission('TRUE')
  })

  test('mods with the older API get permissions, too', withBothApis, async () => {
    await server.command('testcheck Steve', 'testmod.legacy of Steve: DEFAULT')
    await server.command('group add Admin testmod.legacy', 'was added to the group Admin!')
    await eventually('the permission', async () => {
      await server.command('testcheck Steve', 'testmod.legacy of Steve: ')
      return server.lines.findLast(line => line.includes('testmod.legacy of Steve: ')).endsWith('TRUE')
    })
  })

  test('commands of other mods need the permission', withChat, async () => {
    assert.equal(await type('/testhome', 'Welcome home', BLOCKED), 'Welcome home')
    assert.equal(await type('/testspawn', 'Welcome to the spawn', BLOCKED), 'Welcome to the spawn')
    await server.command('permissions negate Steve testmod.command.spawn', 'testmod.command.spawn')
    await eventually('/testspawn to be blocked', async () => await type('/testspawn', 'Welcome to the spawn', BLOCKED) === BLOCKED)
  })

  test('can only use the commands of MyPermissions with the permission', withChat, async () => {
    assert.equal(await type('/group getdefault', 'The default group is', UNKNOWN), UNKNOWN)
    await server.command('group add Admin mypermissions.admin', 'was added to the group Admin!')
    await eventually('Steve to use the command', async () => await type('/group getdefault', 'The default group is', UNKNOWN) !== UNKNOWN)

    assert.deepEqual((await steve.tabComplete('/group removeplayer Steve A')).map(match => match.match), ['Admin'])
  })

  test('has the prefix of the group', async () => {
    await server.command('team list Admin', 'Steve')
  })

  test('is shown with the prefix', withChat, async () => {
    await eventually('the prefix above the head', () => steve.teamMap.Steve?.prefix?.toString() === '[Admin]')
    await eventually('the prefix in the player list', () => steve.players.Steve?.displayName?.toString().startsWith('[Admin]'))
    steve.chat('hello')
    await eventually('the prefix in the chat', () => server.lines.some(line => /<\[Admin\] ?Steve> hello/.test(line)))
  })

  test('gets OP through the group and loses it with the group', async () => {
    await server.command('group setop Admin true', 'was opped!')
    await eventually('Steve to be an operator', async () => (await server.operators()).includes('Steve'))
    await server.command('group setop Admin false', 'Admin')
    await eventually('Steve to lose OP', async () => !(await server.operators()).includes('Steve'))
  })

  test('keeps OP that was given with /op', async () => {
    await server.command('op Steve', 'Steve a server operator')
    await server.command('mp rl', 'was reloaded!')
    await leave()
    await join()

    assert.ok((await server.operators()).includes('Steve'))
    assert.match(await server.file('config/mypermissions/players/Steve/config.yml'), /ManualOp: true/)
    await server.command('deop Steve', 'no longer a server operator')
    await eventually('the mark to disappear', async () => /ManualOp: false/.test(await server.file('config/mypermissions/players/Steve/config.yml')))
  })
})

describe('offline', () => {
  before(leave)

  test('other mods can ask for players who are offline', async () => {
    await server.command('testcheck Steve', `${HOME} of Steve: TRUE`)
    if (!withBothApis.skip) await server.command('testcheck Steve', 'testmod.legacy of Steve: TRUE')
  })

  test('the world keeps no team', async () => {
    await server.command('team list Admin', 'There are no members on team')
  })
})

describe('web interface', () => {
  test('shows the groups after the login', async () => {
    const login = await fetch(`${server.webUrl}/login`)
    assert.equal(login.status, 200)
    assert.equal((await fetch(`${server.webUrl}/groups`, { redirect: 'manual' })).status, 303)

    const answer = await fetch(`${server.webUrl}/login`, {
      method: 'POST', redirect: 'manual', body: new URLSearchParams({ username: WEB_USER, password: WEB_PASSWORD })
    })
    const cookie = answer.headers.getSetCookie().map(value => value.split(';')[0]).join('; ')
    assert.match(await (await fetch(`${server.webUrl}/groups`, { headers: { cookie } })).text(), /Admin/)
  })
})

describe('restart', () => {
  test('keeps groups and players', async () => {
    await server.stop()
    await server.start()

    await server.command('group getprefix Admin', 'is: [Admin]')
    await join()
    await permission('TRUE')
  })

  test('moves to a database', { skip: DATABASE ? false : 'DATABASE is not set' }, async () => {
    const [host, name] = DATABASE.split('/')
    await leave()
    await server.changeConfig({ 'Database-Host': host, 'Database-Name': name, 'Database-User': DATABASE_USER, 'Database-Password': DATABASE_PASSWORD })
    await server.command('mp rl', 'was reloaded!')
    await server.command('mp migrate database', 'Restart the server now')
    await server.stop()
    await server.start()

    await server.command('group getprefix Admin', 'is: [Admin]')
    await join()
    await permission('TRUE')
  })

  test('the mod caused no errors', async () => {
    await leave()
    await server.stop()

    // Messages of the mod have to be in the log of the server, not just in the console
    assert.match(await server.file('logs/latest.log'), /\[MyPermissions\] Loaded groups!/)
    assert.deepEqual(server.problems(), [])
  })
})
