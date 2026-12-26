const base = (process.argv[2] ?? 'http://localhost:8080').replace(/\/$/, '');
const wsBase = base.replace(/^http:/, 'ws:').replace(/^https:/, 'wss:');
const clientCount = 50;
const reconnectCount = 10;
const durationMs = Number(process.env.LOADTEST_DURATION_MS ?? 30000);
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms));
const latest = async () => {
  const response = await fetch(`${base}/api/matches/demo`);
  if (!response.ok) throw new Error(`scorecard request failed: ${response.status}`);
  return (await response.json()).lastSeq;
};
const startSeq = await latest();
const high = Array(clientCount).fill(startSeq);
const latencies = [];
let gaps = 0;
let duplicates = 0;
let connected = 0;
let reconnects = 0;
const sockets = Array(clientCount);

function open(id, since, isReconnect = false) {
  return new Promise(resolve => {
    const ws = new WebSocket(`${wsBase}/ws?matchId=demo&since=${since}`);
    sockets[id] = ws;
    let settled = false;
    ws.onopen = () => {
      if (!settled) { settled = true; if (isReconnect) reconnects++; else connected++; resolve(true); }
    };
    ws.onerror = () => { if (!settled) { settled = true; resolve(false); } };
    ws.onmessage = event => {
      let ball;
      try { ball = JSON.parse(event.data); } catch { return; }
      if (ball.type !== 'ball') return;
      if (ball.seq <= high[id]) { duplicates++; return; }
      if (ball.seq > high[id] + 1) gaps += ball.seq - high[id] - 1;
      high[id] = ball.seq;
      const createdAt = Date.parse(ball.createdAt);
      if (Number.isFinite(createdAt)) latencies.push(Math.max(0, Date.now() - createdAt));
    };
  });
}

await Promise.all(Array.from({ length: clientCount }, (_, id) => open(id, startSeq)));
await sleep(2500);
for (let id = 0; id < reconnectCount; id++) sockets[id]?.close(1000, 'load test drop');
await sleep(750);
await Promise.all(Array.from({ length: reconnectCount }, (_, id) => open(id, high[id], true)));
await sleep(durationMs);
await latest();
await sleep(1000);
const endSeq = await latest();
await sleep(3000);
for (let id = 0; id < clientCount; id++) {
  if (high[id] < endSeq) gaps += endSeq - high[id];
  sockets[id]?.close();
}
const ordered = latencies.sort((a, b) => a - b);
const percentile = p => ordered.length ? ordered[Math.ceil(ordered.length * p) - 1] : 0;
console.log(`base URL: ${base}`);
console.log(`clients connected: ${connected}/${clientCount}`);
console.log(`clients reconnected after drop: ${reconnects}/${reconnectCount}`);
console.log(`balls generated: ${Math.max(0, endSeq - startSeq)}`);
console.log(`gaps: ${gaps}`);
console.log(`duplicates: ${duplicates}`);
console.log(`latency samples: ${ordered.length}; p50: ${percentile(.50)} ms; p95: ${percentile(.95)} ms; max: ${ordered.at(-1) ?? 0} ms`);
if (connected !== clientCount || reconnects !== reconnectCount || gaps !== 0 || duplicates !== 0) process.exitCode = 1;
