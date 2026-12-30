// Starts real Paper, Fabric, Forge and NeoForge servers and Velocity proxies with the plugin in a temporary folder and talks to their console.
// Players can also join servers with a newer Minecraft version than the players have, see VersionTranslator.
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import { appendFile, copyFile, mkdir, mkdtemp, readFile, symlink, writeFile } from 'node:fs/promises'
import { connect, createServer } from 'node:net'
import { tmpdir } from 'node:os'
import { basename, dirname, join } from 'node:path'
import { setTimeout as sleep } from 'node:timers/promises'

export const WEB_USER = 'e2e'
export const WEB_PASSWORD = 'e2e-password'
const RCON_PASSWORD = 'e2e-rcon'

async function freePort () {
  const socket = createServer().listen(0, '127.0.0.1')
  await once(socket, 'listening')
  const { port } = socket.address()
  socket.close()
  await once(socket, 'close')
  return port
}

/** Whether something accepts connections on the port */
async function isOpen (port) {
  const socket = connect(port, '127.0.0.1')
  try {
    await once(socket, 'connect')
    return true
  } catch {
    return false
  } finally {
    socket.destroy()
  }
}

/** Repeats a check until it returns something truthy */
export async function eventually (description, check, timeout = 15_000) {
  const end = Date.now() + timeout
  while (Date.now() < end) {
    const result = await check()
    if (result) return result
    await sleep(100)
  }
  throw new Error(`Timed out waiting for: ${description}`)
}

/** Packs a message for RCON: length, id, type, text and two zero bytes */
function rconPacket (type, text) {
  const packet = Buffer.alloc(14 + Buffer.byteLength(text))
  packet.writeInt32LE(packet.length - 4, 0)
  packet.writeInt32LE(1, 4)
  packet.writeInt32LE(type, 8)
  packet.write(text, 12)
  return packet
}

/** What a server and a proxy have in common */
class MinecraftProcess {
  lines = []
  /** The line that says that everything is ready */
  ready = /Done \([\d.,]+s\)!/

  constructor (jar, folder, port) {
    Object.assign(this, { jar, folder, port })
  }

  /** Where players join */
  get playerPort () {
    return (this.translator ?? this).port
  }

  /** Lets players join with an older Minecraft version than the one of the server */
  async startTranslator (viaProxyJar) {
    this.translator = await VersionTranslator.create(viaProxyJar, this)
    await this.translator.start()
  }

  /** What Java has to start */
  get launch () {
    return ['-jar', this.jar]
  }

  async start () {
    const start = this.lines.length
    this.process = spawn('java', ['-Dterminal.jline=false', '-Dterminal.ansi=false', ...this.javaOptions, ...this.launch, ...this.options],
      { cwd: this.folder, stdio: ['pipe', 'pipe', 'pipe'] })
    this.exit = once(this.process, 'exit')
    for (const stream of [this.process.stdout, this.process.stderr]) {
      let rest = ''
      stream.setEncoding('utf8').on('data', data => {
        const parts = (rest + data).split(/\r?\n/)
        rest = parts.pop()
        this.lines.push(...parts.map(line => line.replace(/\x1b\[[\d;]*m|\u00a7./g, '')))
      })
    }
    await eventually('the server to start', () => {
      if (this.process.exitCode !== null) throw new Error(`The server stopped:\n${this.lines.slice(-60).join('\n')}`)
      return this.lines.slice(start).some(line => this.ready.test(line))
    }, 240_000)
  }

  /** Runs a console command and waits for the expected answer */
  async command (command, answer) {
    const start = this.lines.length
    this.process.stdin.write(`${command}\n`)
    if (answer) {
      await eventually(`"${answer}" after "${command}"`, () => this.lines.slice(start).some(line => line.includes(answer)))
    }
  }

  async stop () {
    if (!this.process || this.process.exitCode !== null) return
    this.process.stdin.write(`${this.stopCommand}\n`)
    const stopped = await Promise.race([this.exit.then(() => true), sleep(60_000, false, { ref: false })])
    if (!stopped) {
      this.process.kill('SIGKILL')
      throw new Error('The server did not stop')
    }
  }

  file (path) {
    return readFile(join(this.folder, path), 'utf8')
  }

  /** All lines that point to an error in the plugin */
  problems () {
    return this.lines.filter(line => /de\.manator\.mypermissions|(Could not (load|pass event)|Error occurred while (en|dis)abling|Unhandled exception).*MyPermissions|(Couldn't pass|Can't (load|create)).*mypermissions|Could not start web interface|mypermissions\.(\w+\.)?mixins/i.test(line))
  }

  /** Stops everything and saves the logs with the given name in the folder */
  async finish (folder, name) {
    await this.translator?.finish(folder, `${name}-translator`)
    await this.stop().catch(error => this.lines.push(String(error)))
    await appendFile(join(folder, `${name}.log`), this.lines.join('\n') + '\n')
  }
}

/** What all servers have in common, no matter if they use plugins or mods */
class MinecraftServer extends MinecraftProcess {
  javaOptions = ['-Xmx1500M']
  options = ['--nogui']
  stopCommand = 'stop'

  /** The Minecraft version, known as soon as the server runs */
  get version () {
    return this.lines.join('\n').match(/Starting minecraft server version (\S+)/)[1]
  }

  /** Creates the folder with the settings of the server and MyPermissions. Running it accepts the Minecraft EULA. */
  static async createFolder (serverJar) {
    const server = new this(serverJar, await mkdtemp(join(tmpdir(), 'mypermissions-e2e-')), await freePort())
    server.webPort = await freePort()
    server.rconPort = await freePort()
    server.webUrl = `http://127.0.0.1:${server.webPort}`

    await mkdir(join(server.folder, server.dataFolder), { recursive: true })
    await writeFile(join(server.folder, 'eula.txt'), 'eula=true\n')
    await writeFile(join(server.folder, server.dataFolder, 'config.yml'), [
      `Web-Username: ${WEB_USER}`,
      `Web-Password: ${WEB_PASSWORD}`,
      `Webserver-Port: ${server.webPort}`,
      'Webserver-Enabled: true',
      ''
    ].join('\n'))
    await writeFile(join(server.folder, 'server.properties'), [
      'server-ip=127.0.0.1',
      `server-port=${server.port}`,
      'online-mode=false',
      'white-list=false',
      'enable-rcon=true',
      `rcon.port=${server.rconPort}`,
      `rcon.password=${RCON_PASSWORD}`,
      'enforce-secure-profile=false',
      'level-type=minecraft\\:flat',
      'generate-structures=false',
      'spawn-monsters=false',
      'gamemode=creative',
      'view-distance=2',
      'simulation-distance=2',
      // An empty server would pause, and the plugin updates players in the next tick
      'pause-when-empty-seconds=-1',
      ''
    ].join('\n'))
    return server
  }

  /** Runs a command over RCON and returns the answer without colors */
  async rcon (command) {
    const socket = connect(this.rconPort, '127.0.0.1')
    let data = Buffer.alloc(0)
    socket.on('data', chunk => { data = Buffer.concat([data, chunk]) })
    const answer = async () => {
      await eventually('the RCON answer', () => {
        if (socket.errored) throw socket.errored
        return data.length >= 4 && data.length >= data.readInt32LE(0) + 4
      })
      const end = data.readInt32LE(0) + 4
      const packet = { id: data.readInt32LE(4), text: data.toString('utf8', 12, end - 2) }
      data = data.subarray(end)
      return packet
    }
    try {
      await once(socket, 'connect')
      socket.write(rconPacket(3, RCON_PASSWORD))
      if ((await answer()).id === -1) throw new Error('The server refused the RCON password')
      socket.write(rconPacket(2, command))
      return (await answer()).text.replace(/\u00a7./g, '')
    } finally {
      socket.destroy()
    }
  }

  /** Changes settings in the config.yml of the plugin */
  async changeConfig (settings) {
    const path = `${this.dataFolder}/config.yml`
    const lines = (await this.file(path)).split(/\r?\n/).filter(line => line && !(line.split(':')[0] in settings))
    lines.push(...Object.entries(settings).map(([key, value]) => `${key}: ${value}`), '')
    await writeFile(join(this.folder, path), lines.join('\n'))
  }

  async operators () {
    // The file is empty for a moment while the server writes it
    const content = await eventually('ops.json', () => this.file('ops.json'))
    return JSON.parse(content).map(operator => operator.name)
  }
}

export class PaperServer extends MinecraftServer {
  dataFolder = 'plugins/MyPermissions'

  static async create (serverJar, pluginJar) {
    const server = await this.createFolder(serverJar)
    await mkdir(join(server.folder, 'plugins/bStats'), { recursive: true })
    await copyFile(pluginJar, join(server.folder, 'plugins/MyPermissions.jar'))
    // Test servers must not show up in the statistics of the plugin
    await writeFile(join(server.folder, 'plugins/bStats/config.yml'), 'enabled: false\nserverUuid: 00000000-0000-0000-0000-000000000000\n')
    return server
  }
}

/** What servers with mods have in common */
class ModServer extends MinecraftServer {
  dataFolder = 'config/mypermissions'

  /** Creates a server with the given mods */
  static async create (serverJar, modJars) {
    const server = await this.createFolder(serverJar)
    await mkdir(join(server.folder, 'mods'))
    for (const jar of modJars) await copyFile(jar, join(server.folder, 'mods', basename(jar)))
    return server
  }
}

export class FabricServer extends ModServer {}

export class ForgeServer extends ModServer {
  /** The installed server stays as it is, only the libraries are used from there */
  static async create (serverJar, modJars) {
    const server = await super.create(serverJar, modJars)
    await symlink(join(dirname(serverJar), 'libraries'), join(server.folder, 'libraries'))
    return server
  }
}

export class NeoForgeServer extends ModServer {
  /** There is no JAR, but a file with everything that Java needs. Its paths start in the folder of the server. */
  get launch () {
    return [`@${this.jar}`]
  }

  /** The installed server stays as it is, only the libraries are used from there */
  static async create (argumentsFile, modJars) {
    const server = await super.create(argumentsFile, modJars)
    await symlink(argumentsFile.slice(0, argumentsFile.lastIndexOf('/libraries/') + '/libraries'.length), join(server.folder, 'libraries'))
    return server
  }
}

export class VelocityProxy extends MinecraftProcess {
  // The tests expect English answers
  javaOptions = ['-Xmx512M', '-Duser.language=en', '-Duser.country=US']
  options = []
  stopCommand = 'shutdown'

  /** The Minecraft version that players need. The proxy itself claims to have the version of everybody who asks. */
  get version () {
    return this.server.version
  }

  /** Creates the folder of a proxy in front of a single server */
  static async create (proxyJar, pluginJar, server) {
    const proxy = new VelocityProxy(proxyJar, await mkdtemp(join(tmpdir(), 'mypermissions-velocity-')), await freePort())
    proxy.server = server

    await mkdir(join(proxy.folder, 'plugins/bStats'), { recursive: true })
    await copyFile(pluginJar, join(proxy.folder, 'plugins/MyPermissions-Velocity.jar'))
    // Test proxies must not show up in the statistics of Velocity
    await writeFile(join(proxy.folder, 'plugins/bStats/config.txt'), 'enabled=false\nserver-uuid=00000000-0000-0000-0000-000000000000\n')
    await writeFile(join(proxy.folder, 'forwarding.secret'), 'unused')
    await writeFile(join(proxy.folder, 'velocity.toml'), [
      'config-version = "2.7"',
      `bind = "127.0.0.1:${proxy.port}"`,
      'online-mode = false',
      'force-key-authentication = false',
      'player-info-forwarding-mode = "none"',
      'forwarding-secret-file = "forwarding.secret"',
      '[servers]',
      `lobby = "127.0.0.1:${server.port}"`,
      'try = ["lobby"]',
      '[forced-hosts]',
      '[advanced]',
      'login-ratelimit = 0',
      '[query]',
      'enabled = false',
      ''
    ].join('\n'))
    return proxy
  }
}

/** ViaProxy, which translates between a player and a server with a newer Minecraft version. mineflayer often needs months
 *  to support a new version, and without this proxy nobody could test the commands and the chat there until then. */
export class VersionTranslator extends MinecraftProcess {
  javaOptions = ['-Xmx512M']
  stopCommand = 'stop'
  ready = /Binding proxy server to/

  /** ViaProxy only says that it is about to open its port, so a player could still be too early */
  async start () {
    await super.start()
    await eventually('ViaProxy to accept players', () => isOpen(this.port))
  }

  static async create (jar, server) {
    const translator = new VersionTranslator(jar, await mkdtemp(join(tmpdir(), 'mypermissions-viaproxy-')), await freePort())
    translator.options = ['cli', '--bind-address', `127.0.0.1:${translator.port}`, '--backend-address', `127.0.0.1:${server.port}`,
      // In quotes, otherwise 26.4 is a number for ViaProxy
      '--backend-version', `"${server.version}"`]
    return translator
  }
}
