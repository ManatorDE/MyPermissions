// Starts a real Paper server with the plugin in a temporary folder and talks to its console.
import { spawn } from 'node:child_process'
import { once } from 'node:events'
import { appendFile, copyFile, mkdir, mkdtemp, readFile, writeFile } from 'node:fs/promises'
import { connect, createServer } from 'node:net'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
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

export class PaperServer {
  lines = []

  /** Creates the folder of the server. Running it accepts the Minecraft EULA. */
  static async create (serverJar, pluginJar) {
    const server = new PaperServer()
    server.jar = serverJar
    server.folder = await mkdtemp(join(tmpdir(), 'mypermissions-e2e-'))
    server.port = await freePort()
    server.webPort = await freePort()
    server.rconPort = await freePort()
    server.webUrl = `http://127.0.0.1:${server.webPort}`

    await mkdir(join(server.folder, 'plugins/MyPermissions'), { recursive: true })
    await mkdir(join(server.folder, 'plugins/bStats'), { recursive: true })
    await copyFile(pluginJar, join(server.folder, 'plugins/MyPermissions.jar'))
    await writeFile(join(server.folder, 'eula.txt'), 'eula=true\n')
    // Test servers must not show up in the statistics of the plugin
    await writeFile(join(server.folder, 'plugins/bStats/config.yml'), 'enabled: false\nserverUuid: 00000000-0000-0000-0000-000000000000\n')
    await writeFile(join(server.folder, 'plugins/MyPermissions/config.yml'), [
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

  async start () {
    const start = this.lines.length
    this.process = spawn('java', ['-Xmx1500M', '-Dterminal.jline=false', '-Dterminal.ansi=false', '-jar', this.jar, '--nogui'],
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
      return this.lines.slice(start).some(line => /Done \([\d.,]+s\)!/.test(line))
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

  async stop () {
    if (!this.process || this.process.exitCode !== null) return
    this.process.stdin.write('stop\n')
    const stopped = await Promise.race([this.exit.then(() => true), sleep(60_000, false, { ref: false })])
    if (!stopped) {
      this.process.kill('SIGKILL')
      throw new Error('The server did not stop')
    }
  }

  file (path) {
    return readFile(join(this.folder, path), 'utf8')
  }

  /** Changes settings in the config.yml of the plugin */
  async changeConfig (settings) {
    const path = 'plugins/MyPermissions/config.yml'
    const lines = (await this.file(path)).split(/\r?\n/).filter(line => line && !(line.split(':')[0] in settings))
    lines.push(...Object.entries(settings).map(([key, value]) => `${key}: ${value}`), '')
    await writeFile(join(this.folder, path), lines.join('\n'))
  }

  async operators () {
    // The file is empty for a moment while the server writes it
    const content = await eventually('ops.json', () => this.file('ops.json'))
    return JSON.parse(content).map(operator => operator.name)
  }

  /** All lines that point to an error in the plugin */
  problems () {
    return this.lines.filter(line => /de\.manator\.mypermissions|(Could not (load|pass event)|Error occurred while (en|dis)abling|Unhandled exception).*MyPermissions|Could not start web interface/i.test(line))
  }

  async saveLog (file) {
    await appendFile(file, this.lines.join('\n') + '\n')
  }
}
