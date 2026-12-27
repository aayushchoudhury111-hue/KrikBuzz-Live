const base = (process.argv[2] ?? 'http://localhost:8080').replace(/\/$/, '');
const wsBase = base.replace(/^http:/, 'ws:').replace(/^https:/, 'wss:');
const clientCount = 50;
const reconnectCount = 10;
const durationMs = Number(process.env.LOADTEST_DURATION_MS ?? 30000);
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));

async function get(path) {
  const response = await fetch(base + path, {
    cache: 'no-store', signal: AbortSignal.timeout(20000)
  });
  if (!response.ok) throw new Error(`${path}: HTTP ${response.status}`);
  return response;
}

async function latest() {
  const seq = (await (await get('/api/matches/demo')).json()).lastSeq;
  if (!Number.isSafeInteger(seq) || seq < 0) throw new Error('Invalid lastSeq');
  return seq;
}

// HTTP Date has one-second resolution. Each probe bounds the offset between
// the server and client clocks, assuming Date was generated during the request.
// The Date header may come from a proxy whose clock differs from the app clock.
async function estimateClock() {
  const probes = [];
  for (let i = 0; i < 9; i++) {
    const before = Date.now();
    const response = await get(`/api/health?clockProbe=${before}-${i}`);
    const after = Date.now();
    const date = Date.parse(response.headers.get('date'));
    await response.body?.cancel();
    if (Number.isFinite(date)) {
      probes.push({ low: date - after, high: date + 1000 - before, rtt: after - before });
    }
    await sleep(125);
  }
  if (!probes.length) throw new Error('No HTTP Date header available for clock correction');
  let low = Math.max(...probes.map(p => p.low));
  let high = Math.min(...probes.map(p => p.high));
  if (low >= high) {
    // Inconsistent bounds can indicate cached Date headers or different proxies.
    const best = probes.reduce((a, b) => a.rtt < b.rtt ? a : b);
    ({ low, high } = best);
    console.warn('Clock probes disagree; using the lowest-RTT probe.');
  }
  return { offset: Math.round((low + high) / 2), uncertainty: Math.ceil((high - low) / 2) };
}

const sockets = Array(clientCount);
const high = Array(clientCount);
const live = [];
const replay = [];
const expectedClose = new WeakSet();
let gaps = 0, duplicates = 0, connected = 0, reconnects = 0;
let unexpectedCloses = 0, invalidTimestamps = 0, negativeSamples = 0;
let clock, startSeq, endSeq = Infinity;

function open(id, since, existingAtConnect, isReconnect = false) {
  return new Promise(resolve => {
    const ws = new WebSocket(`${wsBase}/ws?matchId=demo&since=${since}`);
    sockets[id] = ws;
    let openedAt = Infinity;
    let settled = false;
    const finish = ok => {
      if (settled) return;
      settled = true;
      clearTimeout(timer);
      resolve(ok);
    };
    const timer = setTimeout(() => {
      closeSocket(ws, 'connection timeout');
      finish(false);
    }, 20000);
    ws.onopen = () => {
      openedAt = Date.now() + clock.offset;
      if (isReconnect) reconnects++; else connected++;
      finish(true);
    };
    ws.onerror = () => finish(false);
    ws.onclose = () => {
      if (openedAt !== Infinity && !expectedClose.has(ws)) unexpectedCloses++;
      finish(false);
    };
    ws.onmessage = event => {
      if (sockets[id] !== ws) return;
      let ball;
      try { ball = JSON.parse(event.data); } catch { return; }
      if (ball.type !== 'ball') return;
      if (!Number.isSafeInteger(ball.seq)) { gaps++; return; }
      if (ball.seq > endSeq) return;
      if (ball.seq <= high[id]) { duplicates++; return; }
      if (ball.seq > high[id] + 1) gaps += ball.seq - high[id] - 1;
      high[id] = ball.seq;
      const createdAt = Date.parse(ball.createdAt);
      if (!Number.isFinite(createdAt)) { invalidTimestamps++; return; }
      const corrected = Date.now() + clock.offset - createdAt;
      if (corrected < 0) negativeSamples++;
      const sample = { seq: ball.seq, client: id, ms: Math.max(0, corrected) };
      // The pre-connect watermark covers stored balls. The timestamp also
      // catches balls created during the handshake. Initial catch-up is replay.
      if (ball.seq <= existingAtConnect || createdAt <= openedAt) replay.push(sample);
      else live.push(sample);
    };
  });
}

function closeSocket(ws, reason) {
  if (!ws) return;
  expectedClose.add(ws);
  try { ws.close(1000, reason); } catch { /* Already closed. */ }
}

function report(label, samples) {
  const times = samples.map(s => s.ms).sort((a, b) => a - b);
  const percentile = p => times.length ? times[Math.ceil(times.length * p) - 1] : 'n/a';
  console.log(`${label} samples: ${times.length}; p50: ${percentile(.50)} ms; p95: ${percentile(.95)} ms; max: ${times.at(-1) ?? 'n/a'} ms`);
}

try {
  if (!Number.isFinite(durationMs) || durationMs <= 0) throw new Error('Invalid LOADTEST_DURATION_MS');
  clock = await estimateClock();
  startSeq = await latest();
  high.fill(startSeq);
  await Promise.all(Array.from({ length: clientCount }, (_, id) => open(id, startSeq, startSeq)));
  await sleep(2500);
  for (let id = 0; id < reconnectCount; id++) closeSocket(sockets[id], 'load test drop');
  await sleep(750);
  const reconnectSeq = await latest();
  await Promise.all(Array.from({ length: reconnectCount }, (_, id) => open(id, high[id], reconnectSeq, true)));
  await sleep(durationMs);
  endSeq = await latest();
  await sleep(3000);
  for (let id = 0; id < clientCount; id++) {
    if (high[id] < endSeq) gaps += endSeq - high[id];
  }

  const liveSamples = live.filter(s => s.seq <= endSeq);
  const replaySamples = replay.filter(s => s.seq <= endSeq);
  const slowest = new Map();
  for (const sample of liveSamples) {
    if (!slowest.has(sample.seq) || sample.ms > slowest.get(sample.seq).ms) slowest.set(sample.seq, sample);
  }
  const overLimit = liveSamples.filter(s => s.ms > 1000).length;
  console.log(`base URL: ${base}`);
  console.log(`clock offset (server - client): ${clock.offset} ms; estimated uncertainty: ±${clock.uncertainty} ms`);
  console.log(`clients connected: ${connected}/${clientCount}`);
  console.log(`clients reconnected after drop: ${reconnects}/${reconnectCount}`);
  console.log(`balls generated: ${Math.max(0, endSeq - startSeq)}`);
  console.log(`gaps: ${gaps}; duplicates: ${duplicates}; unexpected closes: ${unexpectedCloses}`);
  report('live', liveSamples);
  report('replay', replaySamples);
  console.log(`live deliveries over 1000 ms: ${overLimit}`);
  console.log('5 slowest live balls (maximum across clients):');
  for (const s of [...slowest.values()].sort((a, b) => b.ms - a.ms).slice(0, 5)) {
    console.log(`  seq=${s.seq} ${s.ms} ms (client ${s.client})`);
  }
  if (negativeSamples) console.warn(`${negativeSamples} negative corrected samples clamped to 0 ms.`);
  if (invalidTimestamps) console.error(`invalid ball timestamps: ${invalidTimestamps}`);
  if (connected !== clientCount || reconnects !== reconnectCount || gaps || duplicates
      || unexpectedCloses || invalidTimestamps || !liveSamples.length || overLimit) {
    process.exitCode = 1;
  }
} catch (error) {
  console.error(error.message);
  process.exitCode = 1;
} finally {
  for (const ws of sockets) closeSocket(ws, 'load test complete');
}
