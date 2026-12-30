// Updates a real Paper server from an older version of the plugin and checks that nothing gets lost.
// Environment:
//   SERVER_JAR       the Paper server
//   OLD_PLUGIN_JAR   the older version, from 1.3.7 on
//   PLUGIN_JAR       the built plugin
//   PLAYER_VERSION   the Minecraft version for the players
//   VIA_PROXY_JAR    ViaProxy, only needed if the server has a newer Minecraft version than PLAYER_VERSION
//   DATABASE         the address of an empty MariaDB or MySQL database, for example localhost:3306/test, with
//                    DATABASE_USER and DATABASE_PASSWORD. The older version saves everything there, so it has to be
//                    2.0.0 or newer. Without it, everything is in files.
import assert from 'node:assert/strict'
import { copyFile, mkdir, readdir } from 'node:fs/promises'
import { join as path, resolve } from 'node:path'
import { after, before, test } from 'node:test'

import { join, type } from './player.js'
import { eventually, PaperServer, WEB_PASSWORD, WEB_USER } from './server.js'

const { SERVER_JAR, OLD_PLUGIN_JAR, PLUGIN_JAR, PLAYER_VERSION, VIA_PROXY_JAR, DATABASE, DATABASE_USER, DATABASE_PASSWORD } = process.env
assert.ok(SERVER_JAR && OLD_PLUGIN_JAR && PLUGIN_JAR && PLAYER_VERSION,
  'SERVER_JAR, OLD_PLUGIN_JAR, PLUGIN_JAR and PLAYER_VERSION have to be set')

const results = resolve('results')
const SEED = /Seed: \[/
const BLOCKED = /unknown (or incomplete )?command|permission/i

let server
let steve
let alex
let kai
let oldFiles

/** Reads all groups, players and settings: the lines of each file by its path */
async function readFiles () {
  const folder = path(server.folder, server.dataFolder)
  const files = (await readdir(folder, { recursive: true })).filter(file => file.endsWith('.yml'))
  return Object.fromEntries(await Promise.all(files.map(async file =>
    [file, (await server.file(path(server.dataFolder, file))).split(/\r?\n/).filter(Boolean)])))
}

async function joinAll () {
  steve = await join('Steve', server, PLAYER_VERSION)
  alex = await join('Alex', server, PLAYER_VERSION)
  kai = await join('Kai', server, PLAYER_VERSION)
}

async function restart () {
  for (const player of [steve, alex, kai]) player.quit()
  await server.stop()
  await server.start()
}

async function isOperator (name) {
  return (await server.operators()).includes(name)
}

before(async () => {
  await mkdir(results, { recursive: true })
  server = await PaperServer.create(resolve(SERVER_JAR), resolve(OLD_PLUGIN_JAR))
  await server.start()
  if (VIA_PROXY_JAR) await server.startTranslator(resolve(VIA_PROXY_JAR))
})

after(async () => {
  for (const player of [steve, alex, kai]) player?.end()
  await server?.finish(results, 'server')
})

test('a server uses the older version', async () => {
  await server.command('group create Player', 'The group Player was created!')
  await server.command('group setdefault Player', 'was set as default group!')
  await server.command('group create Admin', 'The group Admin was created!')
  await server.command('group setprefix Admin &c[Admin]', 'was set to [Admin]')
  await server.command('group setsuffix Admin &7*', 'was set to *')
  await server.command('group setrank Admin 10', 'to 10!')
  await server.command('group add Admin mypermissions.admin', 'was added to the group Admin!')
  await server.command('group add Admin minecraft.command.seed', 'was added to the group Admin!')
  await server.command('group create Guest', 'The group Guest was created!')
  await server.command('group setrank Guest 1', 'to 1!')
  await server.command('group negate Guest minecraft.command.seed', 'was added to the group Guest!')
  await server.command('group create Staff', 'The group Staff was created!')
  await server.command('group setop Staff true', 'was opped!')

  await joinAll()
  await server.command('group addplayer Steve Admin', 'Added Steve to the group Admin!')
  await server.command('group addplayer Steve Guest', 'Added Steve to the group Guest!')
  await server.command('permissions add Steve own.allowed', 'was given to the player')
  await server.command('permissions negate Steve own.negated', 'was negated')
  await server.command('op Alex', 'Alex a server operator')
  await server.command('group addplayer Kai Staff', 'Added Kai to the group Staff!')
  await server.command('excludefromdefault Kai true', 'was excluded from the default group!')
  await server.command('group removeplayer Kai Player', 'Removed Kai from the group Player!')

  await eventually('Kai to be an operator', () => isOperator('Kai'))
  await eventually('Steve to change the color', async () => {
    steve.chat('/mp setnamecolor Steve &6')
    return /NameColor: GOLD/.test(await server.file('plugins/MyPermissions/players/Steve/config.yml'))
  })
  await eventually('the prefix', () => steve.teamMap.Steve?.prefix?.toString() === '[Admin]')
  // The groups of Steve disagree. In versions before 2.0.0, the last one decides.
  assert.equal(await type(steve, '/seed', SEED, BLOCKED), BLOCKED)

  if (DATABASE) {
    const [host, name] = DATABASE.split('/')
    await server.changeConfig({ 'Database-Host': host, 'Database-Name': name, 'Database-User': DATABASE_USER, 'Database-Password': DATABASE_PASSWORD })
    await server.command('mp rl', 'Plugin was reloaded!')
    await server.command('mp migrate database', 'Restart the server now')
    await restart()
    await joinAll()
    // Only in the database
    await server.command('group setprefix Admin &c[Database]', 'was set to [Database]')
  }
})

test('the update keeps all files and lines', async () => {
  for (const player of [steve, alex, kai]) player.quit()
  await server.stop()
  oldFiles = await readFiles()
  assert.ok(oldFiles['groups/Admin/data.yml'] && oldFiles['players/Steve/groups.yml'], 'the older version has to create these files')

  await copyFile(resolve(PLUGIN_JAR), path(server.folder, 'plugins/MyPermissions.jar'))
  await server.start()

  const newFiles = await readFiles()
  for (const [file, lines] of Object.entries(oldFiles)) {
    assert.deepEqual(lines.filter(line => !newFiles[file]?.includes(line)), [], `${file} lost these lines`)
  }
})

test('groups keep their settings', async () => {
  await server.command('group getprefix Admin', DATABASE ? 'is: [Database]' : 'is: [Admin]')
  await server.command('group getsuffix Admin', 'is: *')
  await server.command('group getdefault', 'The default group is: Player')
  await server.command('group getplayers Admin', '-Steve')
  await server.command('group getplayers Staff', '-Kai')
})

test('players keep their groups, permissions and prefix', async () => {
  await joinAll()
  await eventually('the prefix', () => steve.teamMap.Steve?.prefix?.toString() === (DATABASE ? '[Database]' : '[Admin]'))
  await eventually('Steve to use a command', async () => await type(steve, '/group getdefault', /default group is/, BLOCKED) !== BLOCKED)
  await server.command('mp check Steve own.allowed', 'has the permission own.allowed')
  await server.command('mp check Steve own.negated', "doesn't have the permission own.negated")

  const groups = await server.rcon('group getgroups Kai')
  assert.match(groups, /-Staff/)
  assert.doesNotMatch(groups, /-Player/)
})

test('players keep OP and still lose it with the group', async () => {
  assert.ok(await isOperator('Alex'))
  assert.ok(await isOperator('Kai'))
  assert.ok(!await isOperator('Steve'))

  await server.command('group removeplayer Kai Staff', 'Removed Kai from the group Staff!')
  await eventually('Kai to lose OP', async () => !await isOperator('Kai'))
  await server.command('group addplayer Alex Staff', 'Added Alex to the group Staff!')
  await server.command('group removeplayer Alex Staff', 'Removed Alex from the group Staff!')
  await server.command('mp rl', 'was reloaded!')
  assert.ok(await isOperator('Alex'))
})

test('the login of the web interface stays', async () => {
  const answer = await fetch(`${server.webUrl}/login`, {
    method: 'POST', redirect: 'manual', body: new URLSearchParams({ username: WEB_USER, password: WEB_PASSWORD })
  })
  assert.equal(answer.headers.get('location'), '/')
})

test('permissions only change with /mp migrate', async () => {
  assert.equal(await type(steve, '/seed', SEED, BLOCKED), BLOCKED)
  await server.command('mp migrate', 'Steve: gets minecraft.command.seed')
  assert.equal(await type(steve, '/seed', SEED, BLOCKED), BLOCKED)

  await server.command('mp migrate confirm', 'The migration is finished.')
  await eventually('Steve to use /seed', async () => await type(steve, '/seed', SEED, BLOCKED) === SEED)
})

test('everything still applies after a restart', async () => {
  await restart()
  await joinAll()

  await eventually('Steve to use /seed', async () => await type(steve, '/seed', SEED, BLOCKED) === SEED)
  await server.command('group getplayers Admin', '-Steve')
  assert.ok(await isOperator('Alex'))
  assert.ok(!await isOperator('Kai'))

  for (const player of [steve, alex, kai]) player.quit()
  await server.stop()
  assert.deepEqual(server.problems(), [])
})
