'use strict';

/*
 * Reproducible comparative benchmark for AegisPacketShield.
 *
 * It runs fresh, isolated Paper servers for each label/scenario/round, drives
 * protocol-shaped load from this machine, and records server JVM CPU, tick
 * duration, TPS, heap and load outcomes in JSON + Markdown. The official LPX
 * AntiPacketExploit jar is never downloaded or bundled; pass a licensed copy
 * with --lpx-jar to include that label.
 */

const fs = require('fs');
const path = require('path');
const os = require('os');
const net = require('net');
const crypto = require('crypto');
const { spawn, spawnSync, execFileSync } = require('child_process');
const legacyMc = require('minecraft-protocol');
let activeMc = legacyMc;
let activeMcVersion = '1.21.11';
let activeProtocolPackage = 'minecraft-protocol';
let activeProtocolVersion = require('minecraft-protocol/package.json').version;
let activeMovePacket = 'position';

const REPO_ROOT = path.resolve(__dirname, '..');
const DEFAULTS = {
  scenarios: 'legit_load,packet_flood,mass_disconnect,handshake_flood',
  labels: 'vanilla,aegis',
  work: path.join(__dirname, 'work'),
  out: path.join(__dirname, 'results', 'latest'),
  probe: path.join(__dirname, 'probe', 'BenchmarkProbe.jar'),
  java: 'java',
  rounds: 3,
  xms: '1G',
  xmx: '2G',
  portBase: 26000,
  mcVersion: '1.21.11',
};

const SCENARIOS = {
  legit_load: {
    title: 'Legitimate mixed load',
    clients: 8,
    moveIntervalMs: 50,
    moveBatch: 1,
    warmupMs: 2000,
    measureMs: 10000,
  },
  packet_flood: {
    title: 'Packet rate abuse',
    clients: 8,
    moveIntervalMs: 10,
    moveBatch: 5,
    warmupMs: 1000,
    floodMs: 4000,
  },
  mass_disconnect: {
    title: 'Mass disconnect control',
    clients: 8,
    warmupMs: 1000,
    settleMs: 1200,
  },
  handshake_flood: {
    title: 'Raw handshake flood',
    attempts: 2000,
    concurrency: 200,
    graceMs: 150,
    holdMs: 1000,
  },
};

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

function selectProtocolVersion(version) {
  activeMcVersion = version;
  if (version.startsWith('26.')) {
    activeProtocolPackage = '@wp2508/minecraft-protocol';
    const moduleRoot = path.join(__dirname, 'protocol-26', 'node_modules', '@wp2508', 'minecraft-protocol');
    if (!fs.existsSync(path.join(moduleRoot, 'package.json'))) {
      throw new Error('26.x benchmark client is missing; run "npm ci" in benchmarks/protocol-26');
    }
    activeMc = require(moduleRoot);
    activeProtocolVersion = require(path.join(moduleRoot, 'package.json')).version;
  } else {
    activeProtocolPackage = 'minecraft-protocol';
    activeMc = legacyMc;
    activeProtocolVersion = require('minecraft-protocol/package.json').version;
  }
}

function parseArgs(argv) {
  const out = {};
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (!arg.startsWith('--')) continue;
    const eq = arg.indexOf('=');
    if (eq > 0) {
      out[arg.slice(2, eq)] = arg.slice(eq + 1);
    } else if (i + 1 < argv.length && !argv[i + 1].startsWith('--')) {
      out[arg.slice(2)] = argv[++i];
    } else {
      out[arg.slice(2)] = 'true';
    }
  }
  return out;
}

function escapeRegex(value) {
  return String(value).replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

function sha256File(file) {
  const hash = crypto.createHash('sha256');
  const fd = fs.openSync(file, 'r');
  const buffer = Buffer.allocUnsafe(1024 * 1024);
  try {
    let read;
    while ((read = fs.readSync(fd, buffer, 0, buffer.length, null)) > 0) {
      hash.update(buffer.subarray(0, read));
    }
  } finally {
    fs.closeSync(fd);
  }
  return hash.digest('hex');
}

function fileMeta(file) {
  const stat = fs.statSync(file);
  return { file: path.basename(file), size: stat.size, sha256: sha256File(file) };
}

function git(args) {
  try {
    return execFileSync('git', args, { cwd: REPO_ROOT, encoding: 'utf8' }).trim();
  } catch (error) {
    return null;
  }
}

function javaVersionOf(java) {
  try {
    const result = spawnSync(java, ['-version'], { encoding: 'utf8', timeout: 15000 });
    return String(result.stderr || result.stdout || '').split(/\r?\n/).filter(Boolean).slice(0, 3).join(' | ');
  } catch (error) {
    return 'unavailable: ' + error.message;
  }
}

function parseKv(line, marker) {
  const index = line.indexOf(marker);
  if (index < 0) return null;
  const values = {};
  for (const token of line.slice(index + marker.length).trim().split(/\s+/)) {
    const eq = token.indexOf('=');
    if (eq <= 0) continue;
    const key = token.slice(0, eq);
    const raw = token.slice(eq + 1);
    const number = Number(raw);
    values[key] = raw !== '' && Number.isFinite(number) ? number : raw;
  }
  return values;
}

function parseGcLog(file) {
  if (!fs.existsSync(file)) return { available: false, pause_count: 0, pause_total_ms: 0, pause_max_ms: 0, full_pause_count: 0 };
  const lines = fs.readFileSync(file, 'utf8').split(/\r?\n/);
  let count = 0;
  let total = 0;
  let max = 0;
  let full = 0;
  for (const line of lines) {
    if (!line.includes('Pause')) continue;
    const match = /(\d+(?:[.,]\d+)?)ms\s*$/.exec(line);
    if (!match) continue;
    const value = Number(match[1].replace(',', '.'));
    if (!Number.isFinite(value)) continue;
    count++;
    total += value;
    if (value > max) max = value;
    if (line.includes('Pause Full')) full++;
  }
  return { available: true, pause_count: count, pause_total_ms: total, pause_max_ms: max, full_pause_count: full };
}

function median(values) {
  const sorted = values.filter((value) => typeof value === 'number' && Number.isFinite(value)).sort((a, b) => a - b);
  if (sorted.length === 0) return null;
  const middle = Math.floor(sorted.length / 2);
  return sorted.length % 2 === 0 ? (sorted[middle - 1] + sorted[middle]) / 2 : sorted[middle];
}

function metricSummary(values) {
  const numbers = values.filter((value) => typeof value === 'number' && Number.isFinite(value));
  if (numbers.length === 0) return null;
  return {
    median: median(numbers),
    min: Math.min(...numbers),
    max: Math.max(...numbers),
    count: numbers.length,
  };
}

function getPath(object, dotted) {
  let current = object;
  for (const part of dotted.split('.')) {
    if (current == null) return undefined;
    current = current[part];
  }
  return current;
}

function fmt(value, digits = 2) {
  if (value == null || !Number.isFinite(value)) return 'n/a';
  return Number(value).toFixed(digits);
}

function flattenReason(reason) {
  const parts = [];
  const visited = new Set();
  const walk = (value, depth) => {
    if (value == null || depth > 10) return;
    if (typeof value === 'string') {
      parts.push(value);
      let parsed = null;
      try { parsed = JSON.parse(value); } catch (ignored) { /* plain text */ }
      if (parsed && typeof parsed === 'object') walk(parsed, depth + 1);
      return;
    }
    if (typeof value !== 'object') return;
    if (visited.has(value)) return;
    visited.add(value);
    if (typeof value.text === 'string') parts.push(value.text);
    if (typeof value.translate === 'string') parts.push(value.translate);
    if (value.with !== undefined) walk(value.with, depth + 1);
    if (value.value !== undefined) walk(value.value, depth + 1);
    if (value.extra !== undefined) walk(value.extra, depth + 1);
    for (const [key, child] of Object.entries(value)) {
      if (['type', 'with', 'value', 'extra'].includes(key)) continue;
      if (key === 'text' || key === 'translate') {
        if (typeof child !== 'string') walk(child, depth + 1);
        continue;
      }
      walk(child, depth + 1);
    }
  };
  walk(reason, 0);
  return parts.join(' ').replace(/\s+/g, ' ').trim() || JSON.stringify(reason);
}

async function waitFor(server, pattern, fromPos = 0, timeoutMs = 30000) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    if (server.exited) {
      throw new Error('server exited before matching ' + pattern + ' (code=' + server.exitCode + ')');
    }
    const text = server.log.slice(fromPos);
    const match = pattern.exec(text);
    if (match) {
      const line = text.split(/\r?\n/).find((entry) => pattern.test(entry)) || match[0];
      return { index: fromPos + match.index, match: match[0], line };
    }
    await sleep(50);
  }
  return null;
}

function sendCommand(server, command) {
  try {
    server.proc.stdin.write(command + '\n');
  } catch (error) {
    server.stdinErrors++;
  }
}

function writeText(file, text) {
  fs.writeFileSync(file, text, 'utf8');
}

function removeRunDir(runDir) {
  if (!fs.existsSync(runDir)) return;
  for (const name of ['cache', 'versions', 'libraries']) {
    const linked = path.join(runDir, name);
    try {
      if (fs.lstatSync(linked).isSymbolicLink()) {
        fs.unlinkSync(linked);
      }
    } catch (ignored) {
      // Not a link or already absent.
    }
  }
  fs.rmSync(runDir, { recursive: true, force: true });
}

async function getFreePort() {
  return new Promise((resolve, reject) => {
    const probe = net.createServer();
    probe.once('error', reject);
    probe.listen(0, '127.0.0.1', () => {
      const port = probe.address().port;
      probe.close(() => resolve(port));
    });
  });
}

function paperTemplateReady(templateDir) {
  try {
    if (!fs.existsSync(path.join(templateDir, '.ready'))) return false;
    const cache = fs.readdirSync(path.join(templateDir, 'cache'));
    if (!cache.some((name) => name.startsWith('mojang_') && name.endsWith('.jar'))) return false;
    const versionDirs = fs.readdirSync(path.join(templateDir, 'versions'));
    for (const dir of versionDirs) {
      const files = fs.readdirSync(path.join(templateDir, 'versions', dir));
      if (files.some((name) => name.startsWith('paper-') && name.endsWith('.jar'))) return true;
    }
  } catch (ignored) {
    // incomplete template
  }
  return false;
}

async function ensurePaperTemplate(opts) {
  const templateDir = path.join(opts.work, '_paper_template');
  if (paperTemplateReady(templateDir)) return templateDir;
  removeRunDir(templateDir);
  fs.mkdirSync(templateDir, { recursive: true });
  writeText(path.join(templateDir, 'eula.txt'), 'eula=true\n');
  const port = await getFreePort();
  writeText(path.join(templateDir, 'server.properties'), [
    'online-mode=false',
    'server-ip=127.0.0.1',
    'server-port=' + port,
    'max-players=20',
    'view-distance=2',
    'simulation-distance=2',
    'enable-status=false',
    'enable-query=false',
    'enable-rcon=false',
    'allow-nether=false',
    'spawn-monsters=false',
    'spawn-animals=false',
    'spawn-npcs=false',
    'generate-structures=false',
    'level-type=minecraft:flat',
    'level-name=world',
    'pause-when-empty-seconds=0',
  ].join('\n') + '\n');
  console.log('[bench] preparing one-time Paper runtime template (Paperclip cache, download/patch) in ' + templateDir);
  const logPath = path.join(templateDir, 'template.log');
  const logStream = fs.createWriteStream(logPath);
  const proc = spawn(opts.java, ['-Xms' + opts.xms, '-Xmx' + opts.xmx, '-jar', opts.paper, 'nogui'], {
    cwd: templateDir, stdio: ['pipe', 'pipe', 'pipe'], windowsHide: true,
  });
  let log = '';
  let exited = false;
  const exitPromise = new Promise((resolve) => proc.once('exit', (code, signal) => {
    exited = true;
    resolve({ code, signal });
  }));
  proc.stdin.on('error', () => { /* process may close stdin while patching */ });
  const append = (chunk) => {
    const text = chunk.toString('utf8');
    log += text;
    logStream.write(text);
  };
  proc.stdout.on('data', append);
  proc.stderr.on('data', append);
  const deadline = Date.now() + 240000;
  while (Date.now() < deadline && !exited && !/Done \([0-9.]+s\)! For help, type "help"/.test(log)) {
    await sleep(100);
  }
  if (exited || !/Done \([0-9.]+s\)! For help, type "help"/.test(log)) {
    try { proc.kill(); } catch (ignored) { /* gone */ }
    logStream.end();
    throw new Error('Paper runtime template failed to start: ' + tail(log, 20));
  }
  try { proc.stdin.write('stop\n'); } catch (ignored) { /* closing */ }
  await Promise.race([exitPromise, sleep(30000)]);
  if (!exited) {
    try { proc.kill(); } catch (ignored) { /* gone */ }
    await Promise.race([exitPromise, sleep(5000)]);
  }
  logStream.end();
  if (!paperTemplateReady(templateDir)) {
    writeText(path.join(templateDir, '.ready'), 'ok\n');
  }
  if (!paperTemplateReady(templateDir)) {
    throw new Error('Paper runtime template is incomplete after startup: ' + tail(log, 20));
  }
  return templateDir;
}

function prepareRunDir(runDir, label, port, opts) {
  removeRunDir(runDir);
  fs.mkdirSync(path.join(runDir, 'plugins'), { recursive: true });
  for (const name of ['cache', 'versions', 'libraries']) {
    const source = path.join(opts.templateDir, name);
    const target = path.join(runDir, name);
    if (!fs.existsSync(source)) continue;
    try {
      fs.symlinkSync(source, target, process.platform === 'win32' ? 'junction' : 'dir');
    } catch (error) {
      fs.cpSync(source, target, { recursive: true });
    }
  }
  writeText(path.join(runDir, 'eula.txt'), 'eula=true\n');
  const properties = [
    'online-mode=false',
    'enforce-secure-profile=false',
    'server-ip=127.0.0.1',
    'server-port=' + port,
    'max-players=100',
    'view-distance=2',
    'simulation-distance=2',
    'network-compression-threshold=256',
    'enable-status=false',
    'enable-query=false',
    'enable-rcon=false',
    'white-list=false',
    'enforce-whitelist=false',
    'allow-nether=false',
    'spawn-protection=0',
    'spawn-monsters=false',
    'spawn-animals=false',
    'spawn-npcs=false',
    'generate-structures=false',
    'level-type=minecraft:flat',
    'level-name=world',
    'pause-when-empty-seconds=0',
    'motd=AegisPacketShield benchmark',
  ];
  writeText(path.join(runDir, 'server.properties'), properties.join('\n') + '\n');
  writeText(path.join(runDir, 'bukkit.yml'), 'settings:\n  connection-throttle: -1\n');
  fs.copyFileSync(opts.probe, path.join(runDir, 'plugins', 'BenchmarkProbe.jar'));
  if (label === 'aegis') {
    fs.copyFileSync(opts.aegis, path.join(runDir, 'plugins', path.basename(opts.aegis)));
  } else if (label === 'lpx') {
    fs.copyFileSync(opts.lpxJar, path.join(runDir, 'plugins', path.basename(opts.lpxJar)));
    if (opts.lpxConfig) {
      fs.cpSync(opts.lpxConfig, runDir, { recursive: true });
    }
  } else if (label !== 'vanilla') {
    throw new Error('unknown label ' + label);
  }
}

async function startServer(runDir, port, opts) {
  prepareRunDir(runDir, opts.label, port, opts);
  const startedAt = Date.now();
  const logPath = path.join(runDir, 'benchmark-server.log');
  const logStream = fs.createWriteStream(logPath);
  const proc = spawn(opts.java, [
    '-Xms' + opts.xms, '-Xmx' + opts.xmx,
    '-Xlog:gc:file=gc.log:time,uptime,level,tags',
    '-jar', opts.paper, 'nogui',
  ], {
    cwd: runDir,
    stdio: ['pipe', 'pipe', 'pipe'],
    windowsHide: true,
  });
  const server = {
    proc,
    log: '',
    logStream,
    logPath,
    stdoutBytes: 0,
    stdinErrors: 0,
    exited: false,
    exitCode: null,
    exitSignal: null,
    exitPromise: null,
    startupMs: null,
    probeEnableLine: null,
  };
  server.exitPromise = new Promise((resolve) => {
    proc.once('exit', (code, signal) => {
      server.exited = true;
      server.exitCode = code;
      server.exitSignal = signal;
      resolve({ code, signal });
    });
  });
  proc.stdin.on('error', () => { server.stdinErrors++; });
  const append = (chunk) => {
    const text = chunk.toString('utf8');
    server.stdoutBytes += chunk.length;
    server.log += text;
    logStream.write(text);
  };
  proc.stdout.on('data', append);
  proc.stderr.on('data', append);
  try {
    const done = await waitFor(server, /Done \([0-9.]+s\)! For help, type "help"/, 0, 180000);
    if (!done) throw new Error('server did not finish startup: ' + tail(server.log));
    server.startupMs = Date.now() - startedAt;
    const probe = await waitFor(server, /\[BenchmarkProbe\] enable /, 0, 15000);
    if (!probe) throw new Error('BenchmarkProbe did not enable: ' + tail(server.log));
    server.probeEnableLine = probe.line;
    await sleep(1000);
    return server;
  } catch (error) {
    try { proc.kill(); } catch (ignored) { /* already gone */ }
    try { logStream.end(); } catch (ignored) { /* closing */ }
    throw error;
  }
}

function tail(text, max = 14) {
  return text.split(/\r?\n/).filter((line) => line.trim()).slice(-max).join(' | ');
}

async function stopServer(server) {
  if (!server) return null;
  let stopped = null;
  if (!server.exited) {
    sendCommand(server, 'stop');
    stopped = await Promise.race([server.exitPromise, sleep(30000).then(() => null)]);
    if (!stopped) {
      try { server.proc.kill(); } catch (ignored) { /* already gone */ }
      stopped = await Promise.race([server.exitPromise, sleep(5000).then(() => null)]);
    }
  } else {
    stopped = { code: server.exitCode, signal: server.exitSignal };
  }
  try { server.logStream.end(); } catch (ignored) { /* closing */ }
  return stopped;
}

async function probeStart(server, label) {
  const from = server.log.length;
  sendCommand(server, 'benchprobe start ' + label);
  const hit = await waitFor(server, new RegExp('\\[BenchmarkProbe\\] started label=' + escapeRegex(label)), from, 5000);
  return Boolean(hit);
}

async function probeStop(server, label) {
  const from = server.log.length;
  sendCommand(server, 'benchprobe stop ' + label);
  const hit = await waitFor(server,
    new RegExp('\\[BenchmarkProbe\\] result label=' + escapeRegex(label) + ' '), from, 10000);
  return hit ? parseKv(hit.line, '[BenchmarkProbe] result ') : null;
}

async function probeOnline(server) {
  const from = server.log.length;
  sendCommand(server, 'benchprobe snapshot');
  const hit = await waitFor(server, /\[BenchmarkProbe\] snapshot /, from, 3000);
  return hit ? parseKv(hit.line, '[BenchmarkProbe] snapshot ') : null;
}

async function waitOnline(server, expected, timeoutMs = 10000) {
  const deadline = Date.now() + timeoutMs;
  let last = null;
  while (Date.now() < deadline) {
    const snapshot = await probeOnline(server);
    if (snapshot) {
      last = snapshot.online;
      if (last >= expected) return last;
    }
    await sleep(150);
  }
  return last == null ? 0 : last;
}

function launchClient(name, localAddress, port) {
  const state = {
    name, localAddress, login: false, ended: false, error: '', kickReason: '', client: null,
  };
  const client = activeMc.createClient({
    host: '127.0.0.1',
    port,
    username: name,
    version: activeMcVersion,
    auth: 'offline',
    hideErrors: true,
    connect(c) {
      const socket = net.connect({ host: '127.0.0.1', port, localAddress });
      socket.once('connect', () => {
        c.setSocket(socket);
        c.emit('connect');
      });
      socket.once('error', (error) => {
        state.error = String(error && error.message ? error.message : error);
        try { c.emit('error', error); } catch (ignored) { /* no listener yet */ }
      });
    },
  });
  state.client = client;
  client.on('login', () => { state.login = true; });
  client.on('end', (reason) => {
    state.ended = true;
    if (!state.kickReason) state.kickReason = flattenReason(reason);
  });
  client.on('error', (error) => {
    state.error = String(error && error.message ? error.message : error);
  });
  for (const event of ['disconnect', 'kick_disconnect']) {
    client.on(event, (data) => {
      if (data && data.reason !== undefined) state.kickReason = flattenReason(data.reason);
    });
  }
  return state;
}

async function closeClients(states) {
  for (const state of states) {
    if (!state.ended) {
      try { state.client.end('benchmark complete'); } catch (ignored) { /* already closing */ }
    }
  }
  await sleep(250);
  for (const state of states) {
    try {
      if (state.client.socket && !state.client.socket.destroyed) state.client.socket.destroy();
    } catch (ignored) { /* closed */ }
  }
}

async function joinClients(server, port, scenario, count) {
  const network = scenario === 'packet_flood' ? '127.20.0.'
    : scenario === 'mass_disconnect' ? '127.40.0.' : '127.10.0.';
  const prefix = scenario === 'packet_flood' ? 'Flood'
    : scenario === 'mass_disconnect' ? 'Leave' : 'Bench';
  const started = Date.now();
  const states = [];
  for (let i = 0; i < count; i++) {
    const name = prefix + String(i + 1).padStart(2, '0');
    states.push(launchClient(name, network + (i + 1), port));
  }
  const joinDeadline = Date.now() + 15000;
  while (Date.now() < joinDeadline) {
    if (states.every((state) => state.login || state.ended || state.error)) break;
    await sleep(80);
  }
  const online = await waitOnline(server, count, 10000);
  return {
    states,
    online: online || 0,
    joinMs: Date.now() - started,
    failures: states
      .filter((state) => state.error || (state.ended && !state.login))
      .map((state) => ({ name: state.name, error: state.error, kick: state.kickReason, ended: state.ended })),
  };
}

function startMovementSender(states, intervalMs, batchSize) {
  let timer = null;
  let active = true;
  let attempts = 0;
  let written = 0;
  let errors = 0;
  const sendOne = (state) => {
    if (!active || state.ended || state.error || !state.login) return;
    attempts++;
    try {
      if (activeMovePacket === 'look') {
        state.client.write('look', {
          yaw: (attempts * 0.5) % 360,
          pitch: 0,
          flags: { onGround: true, hasHorizontalCollision: false },
        });
      } else {
        state.client.write('position', {
          x: 0.5, y: -60.0, z: 0.5,
          flags: { onGround: true, hasHorizontalCollision: false },
        });
      }
      written++;
    } catch (error) {
      errors++;
    }
  };
  const tick = () => {
    if (!active) return;
    for (let batch = 0; batch < batchSize; batch++) {
      for (const state of states) sendOne(state);
    }
  };
  timer = setInterval(tick, intervalMs);
  return {
    stop() {
      active = false;
      if (timer) clearInterval(timer);
      timer = null;
      return { attempts, written, errors };
    },
  };
}

function runHandshakeFlood(port, cfg) {
  return new Promise((resolve) => {
    const started = Date.now();
    const outcomes = new Array(cfg.attempts);
    const sockets = new Set();
    let next = 0;
    let poolCompletionMs = null;

    const attempt = (index) => new Promise((resolveAttempt) => {
      const high = Math.floor(index / 250);
      const low = (index % 250) + 1;
      const localAddress = '127.30.' + high + '.' + low;
      const socket = net.connect({ host: '127.0.0.1', port, localAddress });
      sockets.add(socket);
      let connected = false;
      let settled = false;
      let graceTimer = null;
      let timeoutTimer = null;

      const finish = (outcome) => {
        if (settled) return;
        settled = true;
        clearTimeout(graceTimer);
        clearTimeout(timeoutTimer);
        outcomes[index] = outcome;
        resolveAttempt(outcome);
      };

      timeoutTimer = setTimeout(() => {
        if (settled) return;
        try { socket.destroy(); } catch (ignored) { /* gone */ }
        finish({ connected, open_at_grace: false, early_closed: connected, error: 'timeout', timeout: true });
      }, 4000);

      socket.once('connect', () => {
        connected = true;
        graceTimer = setTimeout(() => {
          if (settled) return;
          const open = !socket.destroyed && socket.readyState === 'open';
          if (open) {
            setTimeout(() => {
              try { socket.destroy(); } catch (ignored) { /* gone */ }
            }, cfg.holdMs);
          } else {
            try { socket.destroy(); } catch (ignored) { /* gone */ }
          }
          finish({ connected: true, open_at_grace: open, early_closed: !open, error: null, timeout: false });
        }, cfg.graceMs);
      });

      socket.once('error', (error) => {
        sockets.delete(socket);
        if (settled) return;
        const code = String(error && error.code ? error.code : (error && error.message ? error.message : error));
        finish({ connected, open_at_grace: false, early_closed: connected, error: code, timeout: false });
      });

      socket.once('close', () => {
        sockets.delete(socket);
        if (settled) return;
        finish({ connected, open_at_grace: false, early_closed: connected, error: null, timeout: false });
      });
    });

    const workers = Array.from({ length: cfg.concurrency }, async () => {
      while (true) {
        const index = next++;
        if (index >= cfg.attempts) return;
        await attempt(index);
      }
    });

    Promise.all(workers).then(async () => {
      poolCompletionMs = Date.now() - started;
      const deadline = Date.now() + cfg.holdMs + cfg.graceMs + 3000;
      while (sockets.size > 0 && Date.now() < deadline) await sleep(50);
      for (const socket of sockets) {
        try { socket.destroy(); } catch (ignored) { /* gone */ }
      }
      sockets.clear();
      const counts = {
        attempts: cfg.attempts,
        connect_events: 0,
        open_at_grace: 0,
        early_closed: 0,
        connect_errors: 0,
        timeouts: 0,
      };
      for (const outcome of outcomes) {
        if (!outcome) continue;
        if (outcome.connected) counts.connect_events++;
        if (outcome.open_at_grace) counts.open_at_grace++;
        if (outcome.early_closed) counts.early_closed++;
        if (outcome.timeout) counts.timeouts++;
        if (!outcome.connected && outcome.error) counts.connect_errors++;
      }
      counts.attempt_completion_ms = poolCompletionMs;
      counts.flood_elapsed_ms = Date.now() - started;
      resolve(counts);
    }).catch((error) => {
      for (const socket of sockets) {
        try { socket.destroy(); } catch (ignored) { /* gone */ }
      }
      resolve({ error: String(error && error.stack ? error.stack : error), attempts: cfg.attempts });
    });
  });
}

async function runLegitLoad(server, port, cfg, probeLabel) {
  const joined = await joinClients(server, port, 'legit_load', cfg.clients);
  const warm = startMovementSender(joined.states, cfg.moveIntervalMs, cfg.moveBatch);
  await sleep(cfg.warmupMs);
  const warmStats = warm.stop();
  await sleep(200);
  if (!(await probeStart(server, probeLabel))) throw new Error('probe start failed (legit load)');
  const sender = startMovementSender(joined.states, cfg.moveIntervalMs, cfg.moveBatch);
  const measureStarted = Date.now();
  await sleep(cfg.measureMs);
  const loadStats = sender.stop();
  const measuredMs = Date.now() - measureStarted;
  await sleep(250);
  const serverMetrics = await probeStop(server, probeLabel);
  if (!serverMetrics) throw new Error('probe stop failed (legit load): ' + tail(server.log));
  const disconnected = joined.states.filter((state) => state.ended || state.error);
  const reason = (state) => state.kickReason || state.error || 'socketClosed';
  const load = {
    clients_requested: cfg.clients,
    clients_joined: joined.online,
    join_ms: joined.joinMs,
    join_failures: joined.failures,
    warmup_packets_written: warmStats.written,
    warmup_packets_attempted: warmStats.attempts,
    target_rate_per_client: Math.round(1000 / cfg.moveIntervalMs * cfg.moveBatch),
    duration_ms: measuredMs,
    packets_attempted: loadStats.attempts,
    packets_written: loadStats.written,
    write_errors: loadStats.errors,
    clients_disconnected: disconnected.length,
    disconnect_reasons: disconnected.map(reason).slice(0, 8),
  };
  await closeClients(joined.states);
  return { load, server: serverMetrics };
}

async function runPacketFlood(server, port, cfg, probeLabel) {
  // Warm the first-kick / disconnect path on a throwaway client so the measured
  // window is not dominated by one-off JVM class loading and JIT compilation.
  const warmClient = launchClient('FloodWarmup', '127.20.0.99', port);
  await waitOnline(server, 1, 8000);
  const guardWarmup = startMovementSender([warmClient], 10, 5);
  await sleep(500);
  guardWarmup.stop();
  await sleep(500);
  await closeClients([warmClient]);
  await waitOnline(server, 0, 3000);
  await sleep(200);

  const joined = await joinClients(server, port, 'packet_flood', cfg.clients);
  const warm = startMovementSender(joined.states, 50, 1);
  await sleep(cfg.warmupMs);
  const warmStats = warm.stop();
  await sleep(150);
  if (!(await probeStart(server, probeLabel))) throw new Error('probe start failed (packet flood)');
  const sender = startMovementSender(joined.states, cfg.moveIntervalMs, cfg.moveBatch);
  const floodStarted = Date.now();
  await sleep(cfg.floodMs);
  const loadStats = sender.stop();
  const measuredMs = Date.now() - floodStarted;
  await sleep(300);
  const serverMetrics = await probeStop(server, probeLabel);
  if (!serverMetrics) throw new Error('probe stop failed (packet flood): ' + tail(server.log));
  const disconnected = joined.states.filter((state) => state.ended || state.error);
  const reason = (state) => state.kickReason || state.error || 'socketClosed';
  const load = {
    clients_requested: cfg.clients,
    clients_joined: joined.online,
    join_ms: joined.joinMs,
    join_failures: joined.failures,
    warmup_packets_written: warmStats.written,
    target_rate_per_client: Math.round(1000 / cfg.moveIntervalMs * cfg.moveBatch),
    duration_ms: measuredMs,
    packets_attempted: loadStats.attempts,
    packets_written: loadStats.written,
    write_errors: loadStats.errors,
    clients_disconnected: disconnected.length,
    disconnect_reasons: disconnected.map(reason).slice(0, 8),
  };
  await closeClients(joined.states);
  return { load, server: serverMetrics };
}

async function runMassDisconnect(server, port, cfg, probeLabel) {
  // Exercise one normal join/quit first so class loading from a single player
  // disconnect does not masquerade as mass-disconnect cleanup cost.
  const warmClient = launchClient('LeaveWarmup', '127.40.0.99', port);
  await waitOnline(server, 1, 8000);
  await sleep(200);
  await closeClients([warmClient]);
  await waitOnline(server, 0, 3000);
  await sleep(200);

  const joined = await joinClients(server, port, 'mass_disconnect', cfg.clients);
  const warm = startMovementSender(joined.states, 50, 1);
  await sleep(cfg.warmupMs);
  const warmStats = warm.stop();
  await sleep(150);
  if (!(await probeStart(server, probeLabel))) throw new Error('probe start failed (mass disconnect)');
  const measureStarted = Date.now();
  await closeClients(joined.states);
  await sleep(cfg.settleMs);
  const serverMetrics = await probeStop(server, probeLabel);
  if (!serverMetrics) throw new Error('probe stop failed (mass disconnect): ' + tail(server.log));
  const disconnected = joined.states.filter((state) => state.ended || state.error);
  const load = {
    clients_requested: cfg.clients,
    clients_joined: joined.online,
    join_ms: joined.joinMs,
    join_failures: joined.failures,
    warmup_packets_written: warmStats.written,
    duration_ms: Date.now() - measureStarted,
    clients_disconnected: disconnected.length,
    disconnect_reasons: disconnected.map((state) => state.kickReason || state.error || 'socketClosed').slice(0, 8),
  };
  return { load, server: serverMetrics };
}

async function runHandshakeScenario(server, port, cfg, probeLabel) {
  if (!(await probeStart(server, probeLabel))) throw new Error('probe start failed (handshake flood)');
  const load = await runHandshakeFlood(port, cfg);
  await sleep(300);
  const serverMetrics = await probeStop(server, probeLabel);
  if (!serverMetrics) throw new Error('probe stop failed (handshake flood): ' + tail(server.log));
  return { load, server: serverMetrics };
}

async function runOne(opts, label, scenario, round, port, runDir) {
  const probeLabel = scenario + '_r' + round;
  const run = {
    label, scenario, round, port, ok: false, started_at: new Date().toISOString(), startup_ms: null,
    server_plugins: null, probe_enable_line: null, server: null, load: null, error: null, warnings: [],
  };
  let server = null;
  try {
    server = await startServer(runDir, port, { ...opts, label, labelForRun: label });
    run.startup_ms = server.startupMs;
    run.server_plugins = (server.probeEnableLine.match(/plugins=(.*)$/) || [])[1] || null;
    run.probe_enable_line = server.probeEnableLine;
    let outcome;
    if (scenario === 'legit_load') {
      outcome = await runLegitLoad(server, port, SCENARIOS.legit_load, probeLabel);
    } else if (scenario === 'packet_flood') {
      outcome = await runPacketFlood(server, port, SCENARIOS.packet_flood, probeLabel);
    } else if (scenario === 'mass_disconnect') {
      outcome = await runMassDisconnect(server, port, SCENARIOS.mass_disconnect, probeLabel);
    } else if (scenario === 'handshake_flood') {
      outcome = await runHandshakeScenario(server, port, SCENARIOS.handshake_flood, probeLabel);
    } else {
      throw new Error('unknown scenario ' + scenario);
    }
    run.load = outcome.load;
    run.server = outcome.server;
    run.ok = Boolean(run.server);
    if (label === 'aegis' && scenario !== 'handshake_flood' && run.load && run.load.clients_joined < SCENARIOS[scenario].clients) {
      run.warnings.push('only ' + run.load.clients_joined + '/' + SCENARIOS[scenario].clients + ' clients joined');
    }
  } catch (error) {
    run.error = String(error && error.stack ? error.stack : error);
    run.server_log_tail = server ? tail(server.log, 20) : null;
  } finally {
    if (server) {
      const stopped = await stopServer(server);
      run.server_exit = stopped;
      run.gc = parseGcLog(path.join(runDir, 'gc.log'));
    }
  }
  if (run.error) run.ok = false;
  run.finished_at = new Date().toISOString();
  return run;
}

function aggregate(runs, labels, scenarios) {
  const result = {};
  for (const label of labels) {
    result[label] = {};
    for (const scenario of scenarios) {
      const selected = runs.filter((run) => run.label === label && run.scenario === scenario && run.ok);
      const metrics = {};
      const metricNames = new Set();
      for (const run of selected) {
        const sources = {
          'load.clients_joined': run.load && run.load.clients_joined,
          'load.join_ms': run.load && run.load.join_ms,
          'load.packets_attempted': run.load && run.load.packets_attempted,
          'load.packets_written': run.load && run.load.packets_written,
          'load.write_errors': run.load && run.load.write_errors,
          'load.clients_disconnected': run.load && run.load.clients_disconnected,
          'load.duration_ms': run.load && run.load.duration_ms,
          'load.attempts': run.load && run.load.attempts,
          'load.connect_events': run.load && run.load.connect_events,
          'load.open_at_grace': run.load && run.load.open_at_grace,
          'load.early_closed': run.load && run.load.early_closed,
          'load.connect_errors': run.load && run.load.connect_errors,
          'load.timeouts': run.load && run.load.timeouts,
          'load.attempt_completion_ms': run.load && run.load.attempt_completion_ms,
          'load.flood_elapsed_ms': run.load && run.load.flood_elapsed_ms,
          'server.tick_count': run.server && run.server.tick_count,
          'server.tick_avg_ms': run.server && run.server.tick_avg_ms,
          'server.tick_p95_ms': run.server && run.server.tick_p95_ms,
          'server.tick_p99_ms': run.server && run.server.tick_p99_ms,
          'server.tick_max_ms': run.server && run.server.tick_max_ms,
          'server.tick_overruns': run.server && run.server.tick_overruns,
          'server.tps1': run.server && run.server.tps1,
          'server.avg_tick_ms': run.server && run.server.avg_tick_ms,
          'server.cpu_percent_one_core': run.server && run.server.cpu_percent_one_core,
          'server.cpu_used_ms': run.server && run.server.cpu_used_ms,
          'server.heap_used_start_mb': run.server && run.server.heap_used_start_mb,
          'server.heap_used_end_mb': run.server && run.server.heap_used_end_mb,
          'server.heap_used_delta_mb': run.server && run.server.heap_used_delta_mb,
          'server.online': run.server && run.server.online,
          'gc.pause_count': run.gc && run.gc.pause_count,
          'gc.pause_total_ms': run.gc && run.gc.pause_total_ms,
          'gc.pause_max_ms': run.gc && run.gc.pause_max_ms,
          'gc.full_pause_count': run.gc && run.gc.full_pause_count,
        };
        for (const [name, value] of Object.entries(sources)) {
          if (typeof value === 'number' && Number.isFinite(value)) {
            metricNames.add(name);
            if (!metrics[name]) metrics[name] = [];
            metrics[name].push(value);
          }
        }
      }
      const summarized = {};
      for (const name of metricNames) summarized[name] = metricSummary(metrics[name]);
      result[label][scenario] = { ok_runs: selected.length, metrics: summarized };
    }
  }
  return result;
}

function valueFor(aggregateResult, label, scenario, metric, digits) {
  const entry = aggregateResult[label] && aggregateResult[label][scenario] && aggregateResult[label][scenario].metrics[metric];
  if (!entry) return 'n/a';
  return fmt(entry.median, digits) + ' [' + fmt(entry.min, digits) + '–' + fmt(entry.max, digits) + ']';
}

function rowsForScenario(scenario) {
  if (scenario === 'legit_load') {
    return [
      ['Clients online at stop', 'server.online', 0],
      ['Clients disconnected', 'load.clients_disconnected', 0],
      ['Join time (ms)', 'load.join_ms', 0],
      ['Movement packets written', 'load.packets_written', 0],
      ['Write errors', 'load.write_errors', 0],
      ['Tick average (ms)', 'server.tick_avg_ms', 3],
      ['Tick p95 (ms)', 'server.tick_p95_ms', 3],
      ['Tick p99 (ms)', 'server.tick_p99_ms', 3],
      ['Tick max (ms)', 'server.tick_max_ms', 3],
      ['Ticks over 50 ms', 'server.tick_overruns', 0],
      ['Server TPS (1m)', 'server.tps1', 3],
      ['Server CPU (% of one core)', 'server.cpu_percent_one_core', 1],
      ['GC pauses', 'gc.pause_count', 0],
      ['Max GC pause (ms)', 'gc.pause_max_ms', 1],
      ['Heap delta (MiB)', 'server.heap_used_delta_mb', 1],
      ['Heap used at stop (MiB)', 'server.heap_used_end_mb', 1],
    ];
  }
  if (scenario === 'packet_flood') {
    return [
      ['Clients online at stop', 'server.online', 0],
      ['Clients disconnected', 'load.clients_disconnected', 0],
      ['Packets written during flood', 'load.packets_written', 0],
      ['Write errors', 'load.write_errors', 0],
      ['Tick average (ms)', 'server.tick_avg_ms', 3],
      ['Tick p95 (ms)', 'server.tick_p95_ms', 3],
      ['Tick p99 (ms)', 'server.tick_p99_ms', 3],
      ['Tick max (ms)', 'server.tick_max_ms', 3],
      ['Ticks over 50 ms', 'server.tick_overruns', 0],
      ['Server TPS (1m)', 'server.tps1', 3],
      ['Server CPU (% of one core)', 'server.cpu_percent_one_core', 1],
      ['GC pauses', 'gc.pause_count', 0],
      ['Max GC pause (ms)', 'gc.pause_max_ms', 1],
      ['Heap delta (MiB)', 'server.heap_used_delta_mb', 1],
    ];
  }
  if (scenario === 'mass_disconnect') {
    return [
      ['Clients joined', 'load.clients_joined', 0],
      ['Clients disconnected', 'load.clients_disconnected', 0],
      ['Join time (ms)', 'load.join_ms', 0],
      ['Measured window (ms)', 'load.duration_ms', 0],
      ['Tick average (ms)', 'server.tick_avg_ms', 3],
      ['Tick p95 (ms)', 'server.tick_p95_ms', 3],
      ['Tick p99 (ms)', 'server.tick_p99_ms', 3],
      ['Tick max (ms)', 'server.tick_max_ms', 3],
      ['Ticks over 50 ms', 'server.tick_overruns', 0],
      ['Server TPS (1m)', 'server.tps1', 3],
      ['Server CPU (% of one core)', 'server.cpu_percent_one_core', 1],
      ['GC pauses', 'gc.pause_count', 0],
      ['Max GC pause (ms)', 'gc.pause_max_ms', 1],
      ['Heap delta (MiB)', 'server.heap_used_delta_mb', 1],
    ];
  }
  return [
    ['Connection attempts', 'load.attempts', 0],
    ['TCP connect events', 'load.connect_events', 0],
    ['Still open after grace period', 'load.open_at_grace', 0],
    ['Closed before grace period', 'load.early_closed', 0],
    ['Connect errors', 'load.connect_errors', 0],
    ['Attempt timeouts', 'load.timeouts', 0],
    ['Attempt completion (ms)', 'load.attempt_completion_ms', 0],
    ['Tick average (ms)', 'server.tick_avg_ms', 3],
    ['Tick p95 (ms)', 'server.tick_p95_ms', 3],
    ['Tick max (ms)', 'server.tick_max_ms', 3],
    ['Ticks over 50 ms', 'server.tick_overruns', 0],
    ['Server TPS (1m)', 'server.tps1', 3],
    ['Server CPU (% of one core)', 'server.cpu_percent_one_core', 1],
    ['GC pauses', 'gc.pause_count', 0],
    ['Max GC pause (ms)', 'gc.pause_max_ms', 1],
    ['Heap delta (MiB)', 'server.heap_used_delta_mb', 1],
  ];
}

function scenarioDescription(scenario, cfg) {
  if (scenario === 'legit_load') {
    return 'Fresh server; ' + cfg.clients + ' offline protocol clients join from distinct loopback addresses (127.10.0.x).'
      + ' After a ' + cfg.warmupMs + ' ms warm-up, ' + activeMovePacket + ' packets are sent at ' + Math.round(1000 / cfg.moveIntervalMs * cfg.moveBatch)
      + '/s per client for ' + cfg.measureMs + ' ms while the server probe records tick duration, TPS, JVM CPU and heap.';
  }
  if (scenario === 'packet_flood') {
    return 'Fresh server; ' + cfg.clients + ' clients join from 127.20.0.x, then send ' + activeMovePacket + ' packets at '
      + Math.round(1000 / cfg.moveIntervalMs * cfg.moveBatch) + '/s per client for ' + cfg.floodMs
      + ' ms. The scenario measures whether the server sheds abusive senders while keeping tick/CPU cost bounded.';
  }
  if (scenario === 'mass_disconnect') {
    return 'Control scenario: fresh server; ' + cfg.clients + ' clients join from 127.40.0.x, then all disconnect together'
      + ' without any violation. This isolates Paper\'s mass-disconnect cleanup cost (shared by every server/plugin setup)'
      + ' from a guard\'s packet inspection cost.';
  }
  return 'Fresh server; ' + cfg.attempts + ' raw TCP connection attempts from distinct loopback sources (127.30.x.y),'
    + ' concurrency ' + cfg.concurrency + ', no Minecraft handshake. A connection is counted as still open if it survives'
    + ' a ' + cfg.graceMs + ' ms grace period; sockets are held for ' + cfg.holdMs + ' ms.';
}

function buildReport(metadata, opts, runs, aggregateResult, scenarios, labels) {
  const lines = [];
  const runnerLink = path.relative(opts.out, path.join(__dirname, 'run-benchmark.js')).replace(/\\/g, '/');
  const probeLink = path.relative(opts.out, path.join(__dirname, 'probe', 'BenchmarkProbe.jar')).replace(/\\/g, '/');
  lines.push('# AegisPacketShield comparative benchmark');
  lines.push('');
  lines.push('Generated: **' + metadata.generatedAt + '**');
  lines.push('');
  lines.push('This report is generated by [`benchmarks/run-benchmark.js`](' + runnerLink + ') from the JSON in `results.json`.');
  lines.push('Every run starts a fresh Paper server directory; load is generated on the same machine over loopback.');
  lines.push('Results are specific to this host and are intended for relative comparison within this report, not as universal throughput ratings.');
  lines.push('');
  lines.push('## Comparator status');
  lines.push('');
  const hasLpx = runs.some((run) => run.label === 'lpx');
  if (hasLpx) {
    lines.push('- **LPX AntiPacketExploit**: included using a licensed jar supplied by the operator (SHA-256 recorded in `results.json`).');
    lines.push('  The jar is neither redistributed nor downloaded by this repository.');
    lines.push('- **Vanilla Paper**: Paper with only the benchmark probe plugin.');
    lines.push('- **AegisPacketShield**: ' + (metadata.aegisVersion || 'see plugin line') + ', bundled default config.');
  } else {
    lines.push('- **LPX AntiPacketExploit was not run in this report.** LPX is a paid resource distributed on BuiltByBit');
    lines.push('  (<https://builtbybit.com/resources/lpx-antipacketexploit.15709/>). The benchmark never downloads,');
    lines.push('  decompiles or redistributes it. Supply a legally licensed jar with `--lpx-jar` to add the LPX column.');
    lines.push('- **Vanilla Paper**: Paper with only the benchmark probe plugin.');
    lines.push('- **AegisPacketShield**: ' + (metadata.aegisVersion || 'see plugin line') + ', bundled default config.');
  }
  lines.push('');
  lines.push('## Environment');
  lines.push('');
  lines.push('- Host OS: ' + metadata.os.platform + ' ' + metadata.os.release + ' (' + metadata.os.arch + ')');
  lines.push('- CPU: ' + metadata.os.cpuModel + ' × ' + metadata.os.cpuCount + ' logical processors');
  lines.push('- Host memory: ' + fmt(metadata.os.totalMemoryMb, 0) + ' MiB');
  lines.push('- Node.js: ' + metadata.node + '; JVM launcher: `' + metadata.javaVersion + '`');
  lines.push('- Git commit: `' + (metadata.gitCommit || 'unknown') + '` (dirty=' + metadata.gitDirty + ')');
  lines.push('- Minecraft server version: `' + metadata.mcVersion + '`');
  lines.push('- Movement load packet: `' + metadata.movePacket + '`');
  lines.push('- Paper jar SHA-256: `' + metadata.paper.sha256 + '`');
  lines.push('- Load client: Node.js `' + metadata.minecraftProtocolPackage + '` ' + metadata.minecraftProtocolVersion);
  lines.push('- Aegis jar SHA-256: `' + metadata.aegis.sha256 + '`');
  if (metadata.lpx) lines.push('- LPX jar SHA-256: `' + metadata.lpx.sha256 + '`');
  if (metadata.aegisVersion) lines.push('- Aegis version observed in the server: `' + metadata.aegisVersion + '`');
  lines.push('- JVM flags: `-Xms' + opts.xms + ' -Xmx' + opts.xmx + '`; rounds: ' + opts.rounds + '; scenarios: ' + scenarios.join(', '));
  lines.push('');
  lines.push('## Results');
  lines.push('');
  lines.push('Each cell is **median [min–max]** over ' + opts.rounds + ' fresh-server run(s). Values in milliseconds are per server tick duration;');
  lines.push('“ticks over 50 ms” counts ticks that missed the 20 TPS budget; CPU is process CPU time relative to one core.');
  lines.push('');
  for (const scenario of scenarios) {
    lines.push('### ' + (SCENARIOS[scenario] ? SCENARIOS[scenario].title : scenario));
    lines.push('');
    lines.push(scenarioDescription(scenario, SCENARIOS[scenario]));
    lines.push('');
    const rows = rowsForScenario(scenario);
    lines.push('| Metric | ' + labels.map((label) => label === 'aegis' ? 'Aegis' : label === 'lpx' ? 'LPX' : 'Vanilla').join(' | ') + ' |');
    lines.push('|---|' + labels.map(() => '---:').join('|') + '|');
    for (const [title, metric, digits] of rows) {
      lines.push('| ' + title + ' | ' + labels.map((label) => valueFor(aggregateResult, label, scenario, metric, digits)).join(' | ') + ' |');
    }
    lines.push('');
  }
  lines.push('## How to read this');
  lines.push('');
  lines.push('- **Legitimate mixed load** should stay close to vanilla: no client disconnects, stable tick time and low overhead.');
  lines.push('- **Packet rate abuse**: a guard should disconnect abusive clients and keep server tick/CPU bounded; vanilla should show no');
  lines.push('  disconnects and the full packet stream reaching the server.');
  lines.push('- **Mass disconnect control** isolates Paper\'s own cleanup cost when all clients leave at once. A one-off large tick');
  lines.push('  can also appear in packet-flood when kicked clients leave; compare p95/CPU and the control row rather than treating');
  lines.push('  that single spike as guard inspection cost.');
  lines.push('- **Raw handshake flood**: `early_closed` / `open_at_grace` show how many connections were stopped before the grace point;');
  lines.push('  tick/CPU measurements show the cost of the storm. Vanilla has no application-layer rejection, so it normally keeps every');
  lines.push('  accepted socket open.');
  lines.push('- Absolute values depend on CPU, host load, JIT warm-up, filesystem and Node version. Compare only within one report.');
  lines.push('- The load generator runs on the same host as the server, so its own CPU and loopback work compete with the JVM; this is');
  lines.push('  identical order-of-magnitude pressure for all labels but is not a clean two-machine benchmark.');
  lines.push('- GC pause fields are parsed from `-Xlog:gc`; a long tick is not necessarily a GC pause, and a GC pause may not align exactly');
  lines.push('  with the tick event that reports it.');
  lines.push('');
  lines.push('## Reproduction');
  lines.push('');
  lines.push('```powershell');
  lines.push('cd benchmarks');
  lines.push('npm ci');
  lines.push('node run-benchmark.js --paper <official Paper ' + metadata.mcVersion + ' jar> --aegis <AegisPacketShield jar> --mc-version ' + metadata.mcVersion + ' --rounds ' + opts.rounds + ' --out results/reproduced');
  lines.push('# Optional, with a legally licensed official LPX jar:');
  lines.push('node run-benchmark.js --paper <paper.jar> --aegis <aegis.jar> --lpx-jar <official-LPX.jar> --lpx-config <overlay-dir> --rounds ' + opts.rounds + ' --out results/reproduced-lpx');
  lines.push('```');
  lines.push('');
  lines.push('Paper jar used here: `' + metadata.paper.sha256 + '`. The exact Aegis jar used here: `' + metadata.aegis.sha256 + '`.');
  lines.push('The probe plugin is [`probe/BenchmarkProbe.jar`](' + probeLink + ') (source in `probe/src/`); it is loaded for');
  lines.push('vanilla, Aegis and LPX runs alike. For LPX, its own default config is used unless `--lpx-config` overlays files into the');
  lines.push('server directory before startup.');
  lines.push('');
  lines.push('## Raw runs');
  lines.push('');
  lines.push('Per-run values, warnings, startup time, plugin list and any failures are preserved in `results.json`.');
  lines.push('Failed runs are excluded from the median tables and counted here: ' + runs.filter((run) => !run.ok).length + ' failed of ' + runs.length + '.');
  lines.push('');
  lines.push('## Caveats');
  lines.push('');
  lines.push('- LPX AntiPacketExploit is not bundled. A direct LPX comparison requires the operator to supply a licensed official jar.');
  lines.push('- The default Aegis configuration is intentionally used; tuning it differently changes CPU overhead and rejection behavior.');
  lines.push('- Client-side load is Node.js `' + metadata.minecraftProtocolPackage + '` ' + metadata.minecraftProtocolVersion + ' in offline mode; it is not a real Minecraft client.');
  lines.push('- Movement load uses `' + metadata.movePacket + '` packets. Minecraft 26.x rejects more than one position packet per tick from the same client (including vanilla); the 26.x profile therefore uses rotation-only `look` packets, while the 1.21.x profile keeps the original `position` packets.');
  lines.push('- Paper/Folia version coverage beyond the recorded Paper jar is outside this benchmark; functional validation lives in the main README.');
  lines.push('');
  return lines.join('\n');
}

async function main() {
  const args = parseArgs(process.argv.slice(2));
  if (args.help) {
    console.log('Usage: node run-benchmark.js --paper <paper.jar> --aegis <aegis.jar> [--probe <probe.jar>]'
      + ' [--lpx-jar <official-LPX.jar>] [--lpx-config <overlay-dir>] [--java <java>] [--rounds N]'
      + ' [--mc-version 1.21.11|26.4.1] [--move-packet position|look] [--scenarios a,b,c] [--labels vanilla,aegis] [--out <dir>] [--work <dir>] [--port-base N] [--xms 1G] [--xmx 2G]');
    return;
  }
  const opts = {
    paper: path.resolve(args.paper || ''),
    aegis: path.resolve(args.aegis || ''),
    probe: path.resolve(args.probe || DEFAULTS.probe),
    lpxJar: args['lpx-jar'] ? path.resolve(args['lpx-jar']) : null,
    lpxConfig: args['lpx-config'] ? path.resolve(args['lpx-config']) : null,
    java: args.java || DEFAULTS.java,
    rounds: Math.max(1, Number(args.rounds || DEFAULTS.rounds)),
    scenarios: String(args.scenarios || DEFAULTS.scenarios).split(',').map((s) => s.trim()).filter(Boolean),
    work: path.resolve(args.work || DEFAULTS.work),
    out: path.resolve(args.out || DEFAULTS.out),
    portBase: Number(args['port-base'] || DEFAULTS.portBase),
    xms: args.xms || DEFAULTS.xms,
    xmx: args.xmx || DEFAULTS.xmx,
    mcVersion: args['mc-version'] || DEFAULTS.mcVersion,
    movePacket: args['move-packet'] || ((args['mc-version'] || DEFAULTS.mcVersion).startsWith('26.') ? 'look' : 'position'),
  };
  selectProtocolVersion(opts.mcVersion);
  if (!['position', 'look'].includes(opts.movePacket)) throw new Error('unknown --move-packet: ' + opts.movePacket);
  activeMovePacket = opts.movePacket;
  let labels = String(args.labels || DEFAULTS.labels).split(',').map((s) => s.trim()).filter(Boolean);
  if (opts.lpxJar && !labels.includes('lpx')) labels.push('lpx');
  if (labels.includes('lpx') && !opts.lpxJar) throw new Error('--lpx-jar is required for the lpx label');
  if (!args.paper || !fs.existsSync(opts.paper)) throw new Error('missing --paper jar: ' + opts.paper);
  if (!args.aegis || !fs.existsSync(opts.aegis)) throw new Error('missing --aegis jar: ' + opts.aegis);
  if (!fs.existsSync(opts.probe)) throw new Error('missing --probe jar: ' + opts.probe);
  for (const label of labels) {
    if (!['vanilla', 'aegis', 'lpx'].includes(label)) throw new Error('unknown label ' + label);
  }
  for (const scenario of opts.scenarios) {
    if (!SCENARIOS[scenario]) throw new Error('unknown scenario ' + scenario);
  }
  if (opts.lpxJar && !fs.existsSync(opts.lpxJar)) throw new Error('missing --lpx-jar: ' + opts.lpxJar);
  if (opts.lpxConfig && !fs.existsSync(opts.lpxConfig)) throw new Error('missing --lpx-config dir: ' + opts.lpxConfig);
  fs.mkdirSync(opts.work, { recursive: true });
  fs.mkdirSync(opts.out, { recursive: true });

  const metadata = {
    generatedAt: new Date().toISOString(),
    gitCommit: git(['rev-parse', 'HEAD']),
    gitDirty: (git(['status', '--porcelain']) || '') !== '',
    node: process.version,
    javaVersion: javaVersionOf(opts.java),
    os: {
      platform: os.platform(), release: os.release(), arch: os.arch(),
      cpuModel: os.cpus()[0] ? os.cpus()[0].model : 'unknown', cpuCount: os.cpus().length,
      totalMemoryMb: os.totalmem() / 1_048_576,
    },
    paper: fileMeta(opts.paper),
    aegis: fileMeta(opts.aegis),
    probe: fileMeta(opts.probe),
    mcVersion: opts.mcVersion,
    movePacket: opts.movePacket,
    minecraftProtocolPackage: activeProtocolPackage,
    minecraftProtocolVersion: activeProtocolVersion,
  };
  if (opts.lpxJar) metadata.lpx = fileMeta(opts.lpxJar);
  if (args['lpx-sha256'] && opts.lpxJar && metadata.lpx.sha256.toLowerCase() !== String(args['lpx-sha256']).toLowerCase()) {
    throw new Error('LPX SHA-256 mismatch: expected ' + args['lpx-sha256'] + ' but got ' + metadata.lpx.sha256);
  }

  const runs = [];
  let port = opts.portBase;
  console.log('[bench] metadata: ' + JSON.stringify({
    git: metadata.gitCommit, dirty: metadata.gitDirty, labels, scenarios: opts.scenarios, rounds: opts.rounds,
    paper: metadata.paper.sha256, aegis: metadata.aegis.sha256, lpx: metadata.lpx ? metadata.lpx.sha256 : null,
  }));
  opts.templateDir = await ensurePaperTemplate(opts);
  for (let round = 1; round <= opts.rounds; round++) {
    for (const label of labels) {
      for (const scenario of opts.scenarios) {
        const runId = label + '-' + scenario + '-r' + round;
        const runDir = path.join(opts.work, runId);
        console.log('[bench] START ' + runId + ' port=' + port);
        const run = await runOne(opts, label, scenario, round, port++, runDir);
        runs.push(run);
        if (!run.ok) {
          console.log('[bench] FAILED ' + runId + ': ' + (run.error || 'unknown') + (run.server_log_tail ? ' | ' + run.server_log_tail : ''));
        } else {
          const metrics = run.server || {};
          console.log('[bench] DONE ' + runId + ' tick_avg=' + fmt(metrics.tick_avg_ms, 3) + 'ms cpu=' + fmt(metrics.cpu_percent_one_core, 1)
            + '% clients_disconnected=' + (run.load && run.load.clients_disconnected != null ? run.load.clients_disconnected : 'n/a'));
        }
        writeText(path.join(opts.out, 'results.partial.json'), JSON.stringify({ metadata, opts, runs }, null, 2));
      }
    }
  }

  const pluginLines = runs.map((run) => run.server_plugins).filter(Boolean);
  const aegisLine = pluginLines.find((line) => /AegisPacketShield@/.test(line));
  if (aegisLine) {
    const match = aegisLine.match(/AegisPacketShield@([^,\s]+)/);
    if (match) metadata.aegisVersion = 'AegisPacketShield ' + match[1];
  }
  const aggregateResult = aggregate(runs, labels, opts.scenarios);
  const report = buildReport(metadata, opts, runs, aggregateResult, opts.scenarios, labels);
  writeText(path.join(opts.out, 'report.md'), report);
  const optionsForRecord = {
    ...opts,
    paper: path.basename(opts.paper),
    aegis: path.basename(opts.aegis),
    probe: path.basename(opts.probe),
    lpxJar: opts.lpxJar ? path.basename(opts.lpxJar) : null,
    lpxConfig: opts.lpxConfig ? path.basename(opts.lpxConfig) : null,
    work: path.basename(opts.work),
    out: path.basename(opts.out),
  };
  const results = { metadata, options: optionsForRecord, labels, scenarios: opts.scenarios, runs, aggregate: aggregateResult };
  writeText(path.join(opts.out, 'results.json'), JSON.stringify(results, null, 2));
  try { fs.rmSync(path.join(opts.out, 'results.partial.json'), { force: true }); } catch (ignored) { /* optional */ }
  const failed = runs.filter((run) => !run.ok);
  console.log('[bench] completed runs=' + runs.length + ' failed=' + failed.length + ' out=' + opts.out);
  console.log('[bench] report=' + path.join(opts.out, 'report.md'));
  if (failed.length) process.exitCode = 1;
}

main().catch((error) => {
  console.error('[bench] fatal: ' + (error && error.stack ? error.stack : error));
  process.exit(1);
});
