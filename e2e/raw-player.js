// A minimal Minecraft client that only joins and stays for a moment. It works with new versions of Minecraft
// long before mineflayer supports them, because it only needs the few packets of the login.
// The server must have online-mode=false and network-compression-threshold=-1.
import { once } from 'node:events'
import { connect } from 'node:net'

import { eventually } from './server.js'

// The numbers of the packets in the phases before the game
const STATUS = 0
const HELLO = 0
const LOGIN_FINISHED = 2
const LOGIN_ACKNOWLEDGED = 3
const CLIENT_INFORMATION = 0
const CONFIG_DISCONNECT = 2
const FINISH_CONFIGURATION = 3
const KEEP_ALIVE = 4
const PING = 5
const KNOWN_PACKS = 7

function varInt (value) {
  const bytes = []
  do {
    bytes.push((value & 0x7f) | (value > 0x7f ? 0x80 : 0))
    value >>>= 7
  } while (value)
  return Buffer.from(bytes)
}

function readVarInt (buffer, offset = 0) {
  let value = 0
  for (let i = 0; offset + i < buffer.length; i++) {
    value |= (buffer[offset + i] & 0x7f) << (7 * i)
    if (buffer[offset + i] < 0x80) return { value, end: offset + i + 1 }
  }
  return null
}

const string = text => Buffer.concat([varInt(Buffer.byteLength(text)), Buffer.from(text)])
const short = value => Buffer.from([value >> 8, value & 0xff])

// Every server has this data pack. Mods can add others.
const CORE_PACK = Buffer.concat([string('minecraft'), string('core')])

class Connection {
  packets = []

  static async open (port, protocol, nextPhase) {
    const connection = new Connection()
    connection.socket = connect(port, '127.0.0.1')
    let data = Buffer.alloc(0)
    connection.socket.on('data', chunk => {
      data = Buffer.concat([data, chunk])
      for (let length = readVarInt(data); length && data.length >= length.end + length.value; length = readVarInt(data)) {
        const packet = data.subarray(length.end, length.end + length.value)
        data = data.subarray(length.end + length.value)
        const id = readVarInt(packet)
        connection.receive(id.value, packet.subarray(id.end))
      }
    })
    connection.socket.on('error', () => {}) // The server closes it when it stops
    await once(connection.socket, 'connect')
    connection.send(0, varInt(protocol), string('127.0.0.1'), short(port), varInt(nextPhase))
    return connection
  }

  receive (id, content) {
    this.packets.push({ id, content })
  }

  send (id, ...parts) {
    const packet = Buffer.concat([varInt(id), ...parts])
    this.socket.write(Buffer.concat([varInt(packet.length), packet]))
  }
}

/** Asks a server for the number of its protocol, like the server list */
async function getProtocol (port) {
  const connection = await Connection.open(port, 0, 1)
  connection.send(STATUS)
  const { content } = await eventually('the status of the server', () => connection.packets[0])
  connection.socket.destroy()
  return JSON.parse(content.subarray(readVarInt(content).end)).version.protocol
}

/** Joins a server and returns a function to leave it */
export async function joinRaw (port, username) {
  const connection = await Connection.open(port, await getProtocol(port), 2)
  let phase = 'login'
  let reason = null
  connection.receive = (id, content) => {
    if (phase === 'login') {
      if (id !== LOGIN_FINISHED) {
        reason = `Unexpected packet ${id} during the login: ${content}`
        return
      }
      connection.send(LOGIN_ACKNOWLEDGED)
      phase = 'configuration'
      // Language, view distance, chat, colors, skin parts, main hand, text filter, player list, particles
      connection.send(CLIENT_INFORMATION, string('en_us'), Buffer.from([2, 0, 1, 0x7f, 1, 0, 1, 0]))
    } else if (phase === 'configuration') {
      if (id === FINISH_CONFIGURATION) {
        connection.send(FINISH_CONFIGURATION)
        phase = 'game'
      } else if (id === KEEP_ALIVE || id === PING) {
        connection.send(id, content)
      } else if (id === CONFIG_DISCONNECT) {
        reason = `Disconnected: ${content}`
      } else if (id > KNOWN_PACKS && content.includes(CORE_PACK)) {
        // The server asks which data packs the client has. Without any, it sends everything.
        connection.send(KNOWN_PACKS, varInt(0))
      }
    }
  }
  connection.send(HELLO, string(username), Buffer.alloc(16))
  await eventually(`${username} to join`, () => {
    if (reason) throw new Error(reason)
    return phase === 'game'
  }, 60_000)
  return () => connection.socket.end()
}
