'use strict';

/**
 * G1 item/NBT decode corpus.
 *
 * Starts a fresh Paper server with AegisPacketShield and a test-only latency
 * probe, connects real protocol clients, then sends two hostile-item waves:
 *   1. predecode_bytes: large custom_data list bombs over the raw cap
 *   2. structural_nbt_depth: small deep-NBT bombs under the raw cap
 *
 * The probe measures scheduling overshoot of Paper's listener event loop. Run
 * once per runtime/mode combination and aggregate the JSON outputs with
 * benchmarks/g1/summarize.js.
 */

const fs = require('fs');
const path = require('path');
const os = require('os');
const crypto = require('crypto');
const { spawn } = require('child_process');
const { createRequire } = require('module');

const args = {};
for (const raw of process.argv.slice(2)) {
  const match = /^--([^=]+)=(.*)$/.exec(raw);
  if (match) args[match[1]] = match[2];
}
for (const key of ['paper', 'aegis', 'aegis-config', 'probe', 'client-dir', 'java', 'runtime', 'mode', 'port', 'out']) {
  if (!args[key]) throw new Error(`Missing --${key}=...`);
}
const runtime = args.runtime;
const mode = args.mode;
if (!['native', 'compat'].includes(runtime)) throw new Error('runtime must be native or compat');
if (!['guard-on', 'guard-off'].includes(mode)) throw new Error('mode must be guard-on or guard-off');
const guardEnabled = mode === 'guard-on';
const port = Number(args.port);
const predecodeClients = Number(args['predecode-clients'] || 24);
const structuralClients = Number(args['structural-clients'] || 12);
const base = path.join(os.tmpdir(), 'aps-g1-bench');
const runName = args.name || `${runtime}-${mode}`;
const serverDir = path.join(base, runName);
const pluginDir = path.join(serverDir, 'plugins', 'AegisPacketShield');
const logPath = path.join(serverDir, 'logs', 'latest.log');
const consolePath = path.join(serverDir, 'server.console.out');
const configPath = path.join(pluginDir, 'config.yml');
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
const requireFromClient = createRequire(path.join(args['client-dir'], 'package.json'));
const mc = requireFromClient('minecraft-protocol');
const mcData = requireFromClient('minecraft-data')('1.21.1');
const stoneId = mcData.itemsByName.stone.id;

let child = null;
let exitCode = null;
let clients = [];

function sha256(file) {
  return crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex');
}
function readLog() {
  try { return fs.readFileSync(logPath, 'utf8'); } catch { return ''; }
}
async function waitFor(fn, timeoutMs, label) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    try {
      const value = await fn();
      if (value) return value;
    } catch {}
    await sleep(100);
  }
  const tail = readLog().split(/\r?\n/).slice(-35).join('\n');
  throw new Error(`Timed out waiting for ${label}\nLOG TAIL:\n${tail}`);
}
async function waitForLog(predicate, timeoutMs, label) {
  return waitFor(() => {
    const text = readLog();
    return predicate(text) ? text : null;
  }, timeoutMs, label);
}
function patchConfig(text) {
  let result = text;
  const runtimeMode = runtime === 'compat' ? 'packetevents' : 'native';
  result = result.replace(/^runtime-mode: auto$/m, `runtime-mode: ${runtimeMode}`);
  result = result.replace(/^  whitelist: \[\]$/m, '  whitelist:\n    - "127.0.0.1"');
  const start = result.indexOf('  item-guard:\n');
  const end = result.indexOf('\nalerts:\n', start);
  if (start < 0 || end < 0) throw new Error('item-guard section not found in bundled config');
  let block = result.slice(start, end);
  block = block.replace(/^    enabled: true$/m, `    enabled: ${guardEnabled ? 'true' : 'false'}`);
  block = block.replace(/^    item-decoding-policy: structural$/m, '    item-decoding-policy: structural');
  block = block.replace(/^    max-nbt-depth: 64$/m, '    max-nbt-depth: 4');
  block = block.replace(/^    max-item-packet-bytes: 65536$/m, '    max-item-packet-bytes: 1024');
  if (!block.includes(`enabled: ${guardEnabled ? 'true' : 'false'}`)
      || !block.includes('max-item-packet-bytes: 1024')
      || !block.includes('max-nbt-depth: 4')) {
    throw new Error('Failed to patch G1 benchmark config');
  }
  return result.slice(0, start) + block + result.slice(end);
}

const nbtString = value => ({ type: 'string', value });
const nbtCompound = value => ({ type: 'compound', name: '', value });
const emptySlot = () => ({ itemCount: 0 });
function slot(components = []) {
  return {
    itemCount: 1,
    itemId: stoneId,
    addedComponentCount: components.length,
    removedComponentCount: 0,
    components,
    removeComponents: []
  };
}
function predecodeSlot() {
  const values = Array.from({ length: 5000 }, () => 'v');
  const data = nbtCompound({
    big: { type: 'list', value: { type: 'string', value: values } }
  });
  return slot([{ type: 'custom_data', data }]);
}
function structuralSlot() {
  let nested = { leaf: nbtString('x') };
  for (let i = 0; i < 5; i++) {
    nested = { [`child${i}`]: nbtCompound(nested) };
  }
  const root = nbtCompound(nested);
  for (let i = 0; i < 40; i++) {
    root.value[`s${i}`] = nbtString('v');
  }
  return slot([{ type: 'custom_data', data: root }]);
}
function clickPacket(item) {
  return {
    windowId: 0, stateId: 0, slot: 0, mouseButton: 0, mode: 0,
    changedSlots: [{ location: 0, item }], cursorItem: emptySlot()
  };
}
function wavePacket(wave, index) {
  const item = wave === 'predecode' ? predecodeSlot() : structuralSlot();
  const useCreative = wave === 'predecode'
    ? index % 2 === 0
    : index % 3 === 0;
  return useCreative
    ? ['set_creative_slot', { slot: 36, item }]
    : ['window_click', clickPacket(item)];
}
function packetSize(packetName, params) {
  const serializer = mc.createSerializer({ state: 'play', version: '1.21.1', isServer: false });
  let bytes = 0;
  let failure = null;
  serializer.on('data', chunk => { bytes += chunk.length; });
  serializer.on('error', error => { failure = error; });
  serializer.write({ name: packetName, params });
  if (failure) throw failure;
  if (bytes <= 0) throw new Error(`Could not measure packet size for ${packetName}`);
  return bytes;
}

async function startServer() {
  fs.rmSync(serverDir, { recursive: true, force: true });
  fs.mkdirSync(pluginDir, { recursive: true });
  fs.writeFileSync(path.join(serverDir, 'eula.txt'), 'eula=true\n');
  fs.writeFileSync(path.join(serverDir, 'server.properties'), [
    'online-mode=false',
    'server-ip=127.0.0.1',
    `server-port=${port}`,
    'level-type=minecraft\\:flat',
    'level-name=world',
    'spawn-protection=0',
    'gamemode=creative',
    'difficulty=peaceful',
    'view-distance=2',
    'simulation-distance=2',
    'spawn-monsters=false',
    'spawn-animals=false',
    'spawn-npcs=false',
    'max-players=40',
    'motd=G1 corpus'
  ].join('\n') + '\n');
  const rawConfig = fs.readFileSync(args['aegis-config'], 'utf8');
  fs.writeFileSync(configPath, patchConfig(rawConfig));
  fs.copyFileSync(args.aegis, path.join(serverDir, 'plugins', 'AegisPacketShield.jar'));
  fs.copyFileSync(args.probe, path.join(serverDir, 'plugins', 'G1LatencyProbe.jar'));
  if (runtime === 'compat' && args['packetevents-jar']) {
    fs.copyFileSync(args['packetevents-jar'], path.join(serverDir, 'plugins', 'packetevents-spigot.jar'));
  }
  const out = fs.openSync(consolePath, 'w');
  child = spawn(args.java, ['-Xms1G', '-Xmx2G', '-jar', args.paper, '--nogui'], {
    cwd: serverDir, stdio: ['pipe', out, out]
  });
  child.on('exit', code => { exitCode = code; });
  await waitForLog(text => text.includes('Done (') && text.includes('G1LatencyProbe ready'),
    120000, 'server startup and probe load');
  const text = readLog();
  const expectedRuntime = runtime === 'native'
    ? 'initialized the native Netty runtime'
    : 'initialized the PacketEvents compatibility runtime';
  if (!text.includes(expectedRuntime)) {
    throw new Error(`Expected runtime message missing: ${expectedRuntime}`);
  }
}
async function waitForConsole(pattern, label, timeout = 8000, from = 0) {
  return waitFor(() => {
    const slice = readLog().slice(from);
    const match = pattern.exec(slice);
    return match ? match : null;
  }, timeout, label);
}
async function consoleCommand(command) {
  const start = readLog().length;
  child.stdin.write(`${command}\n`);
  return start;
}
async function runWave(wave, clientCount, expectedCheck, packetBytes) {
  const prefix = wave === 'predecode' ? 'P' : 'S';
  const names = Array.from({ length: clientCount }, (_, i) => `${prefix}G${i}`);
  const connected = names.map(name => connectClient(name));
  const settled = await Promise.allSettled(connected);
  const failures = settled.filter(result => result.status === 'rejected');
  if (failures.length > 0) {
    throw new Error(`${wave} failed to connect ${failures.length} clients: ${failures[0].reason}`);
  }
  const waveClients = settled.map(result => result.value);
  clients = waveClients;
  await sleep(1200);

  const startConsole = readLog().length;
  child.stdin.write(`g1probe start ${wave}\n`);
  await waitForConsole(/G1PROBE_START label=/, `${wave} probe start`, 30000, startConsole);
  const startedAt = Date.now();
  for (let i = 0; i < waveClients.length; i++) {
    const [packetName, params] = wavePacket(wave, i);
    waveClients[i].write(packetName, params);
  }
  // Allow every packet to be decoded/rejected and the event loop to settle.
  await sleep(1800);
  const stopStart = readLog().length;
  child.stdin.write('g1probe stop\n');
  const resultMatch = await waitForConsole(/G1PROBE_RESULT (\{[^\r\n]+\})/, `${wave} probe result`, 15000, stopStart);
  const latency = JSON.parse(resultMatch[1]);
  const elapsedMs = Date.now() - startedAt;
  const between = readLog().slice(startConsole);
  let kicked = 0;
  let expected = 0;
  for (const name of names) {
    const protectedKick = new RegExp(`${name} lost connection: Connection closed by the server's protection\\.`).test(between);
    if (protectedKick) kicked++;
    const hasCheck = between.includes(name) && between.includes(expectedCheck);
    if (protectedKick && hasCheck) expected++;
  }
  await closeAllClients();
  return {
    wave,
    packetBytes,
    clients: clientCount,
    expectedCheck,
    kicked,
    kickedWithExpectedCheck: expected,
    elapsedMs,
    latency
  };
}
async function closeAllClients() {
  for (const client of clients) {
    try { client.end(); } catch {}
  }
  clients = [];
  await sleep(500);
}
function connectClient(name) {
  return new Promise((resolve, reject) => {
    const instance = mc.createClient({
      host: '127.0.0.1', port, username: name, version: '1.21.1', auth: 'offline'
    });
    const errors = [];
    instance.on('error', error => errors.push(error.message || String(error)));
    let settled = false;
    const timer = setTimeout(() => {
      if (!settled) {
        settled = true;
        try { instance.end(); } catch {}
        reject(new Error(`join timeout ${name}: ${errors.join('; ')}`));
      }
    }, 25000);
    instance.once('playerJoin', () => {
      waitForLog(text => text.includes(`${name} joined the game`), 15000, `${name} join log`)
        .then(() => sleep(300))
        .then(() => {
          if (settled) return;
          settled = true;
          clearTimeout(timer);
          instance.__errors = errors;
          resolve(instance);
        })
        .catch(error => {
          if (settled) return;
          settled = true;
          clearTimeout(timer);
          try { instance.end(); } catch {}
          reject(error);
        });
    });
    instance.once('end', () => {
      if (!settled) {
        settled = true;
        clearTimeout(timer);
        reject(new Error(`ended before join ${name}: ${errors.join('; ')}`));
      }
    });
  });
}

(async () => {
  const started = new Date().toISOString();
  try {
    await startServer();
    const predecodeBytes = packetSize('set_creative_slot', { slot: 36, item: predecodeSlot() });
    const structuralBytes = packetSize('set_creative_slot', { slot: 36, item: structuralSlot() });
    if (predecodeBytes <= 1024 || predecodeBytes >= 524288) {
      throw new Error(`predecode bomb size out of range: ${predecodeBytes}`);
    }
    if (structuralBytes <= 0 || structuralBytes > 1024) {
      throw new Error(`structural bomb must stay under raw cap: ${structuralBytes}`);
    }
    const predecode = await runWave('predecode', predecodeClients, 'item-packet-bytes', predecodeBytes);
    const structural = await runWave('structural', structuralClients, 'item-nbt-depth', structuralBytes);
    child.stdin.write('stop\n');
    await waitFor(() => exitCode !== null, 30000, 'server stop');
    const result = {
      schema: 1,
      createdAt: started,
      runtime,
      mode,
      guardEnabled,
      server: {
        paperSha256: sha256(args.paper),
        aegisSha256: sha256(args.aegis),
        probeSha256: sha256(args.probe),
        packetEventsSha256: args['packetevents-jar'] ? sha256(args['packetevents-jar']) : null,
        java: args.java
      },
      config: {
        itemGuardEnabled: guardEnabled,
        policy: 'structural',
        maxItemPacketBytes: 1024,
        maxNbtDepth: 4
      },
      waves: [predecode, structural],
      exitCode
    };
    fs.mkdirSync(path.dirname(args.out), { recursive: true });
    fs.writeFileSync(args.out, JSON.stringify(result, null, 2) + '\n');
    console.log(`SUMMARY ${runtime}/${mode}: predecode p99=${predecode.latency.p99_us}us max=${predecode.latency.max_us}us, structural p99=${structural.latency.p99_us}us max=${structural.latency.max_us}us, exit=${exitCode}`);
    if (exitCode !== 0) process.exitCode = 1;
  } catch (error) {
    console.error(`SUITE_FATAL ${runtime}/${mode}: ${error.stack || error}`);
    process.exitCode = 1;
  } finally {
    if (exitCode === null && child) {
      try { child.stdin.write('stop\n'); } catch {}
      await sleep(2000);
      if (exitCode === null) { try { child.kill(); } catch {} }
    }
    await closeAllClients();
  }
})();
