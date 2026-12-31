// A simulated player for the tests. A second quit() keeps Node.js running for 30 more seconds, that is why the scripts in
// package.json use --test-force-exit.
import mineflayer from 'mineflayer'

import { eventually } from './server.js'

/** Lets a player join a server or a proxy, without waiting for it. What the player notices is added to the log of the server. */
export function createPlayer (username, server, version) {
  const player = mineflayer.createBot({ host: '127.0.0.1', port: server.playerPort, username, auth: 'offline', version })
  player.received = []
  player.on('messagestr', message => {
    player.received.push(message)
    server.lines.push(`[player ${username}] received: ${message}`)
  })
  player.on('error', error => server.lines.push(`[player ${username}] ${error}`))
  player.on('kicked', reason => server.lines.push(`[player ${username}] kicked: ${JSON.stringify(reason)}`))
  return player
}

/** Lets a player join a server or a proxy */
export async function join (username, server, version) {
  const player = createPlayer(username, server, version)
  await eventually(`${username} to join`, () => player.entity, 60_000).catch(error => {
    const lines = [...server.lines.slice(-20), ...(server.translator?.lines.slice(-20) ?? [])]
    throw new Error(`${error.message}. The last lines are:\n${lines.join('\n')}`)
  })
  return player
}

/** Types a command as the player and waits for the first of the given answers. Returns the one that came. */
export async function type (player, command, ...answers) {
  const start = player.received.length
  player.chat(command)
  const texts = () => player.received.slice(start)
  return eventually(`an answer to "${command}"`, () => answers.find(answer => texts().some(text => answer.test(text))))
    .catch(error => { throw new Error(`${error.message}. It was: ${JSON.stringify(texts())}`) })
}
