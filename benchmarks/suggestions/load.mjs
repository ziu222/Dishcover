// Load test for GET /matching/suggestions. No dependencies; needs Node 20.11+.
//   node --env-file=docker-setup/.env benchmarks/suggestions/load.mjs before
// Options: --concurrency=10 --seconds=20 --runs=3 --warmup=10
import crypto from 'node:crypto';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

const label = process.argv[2];
if (!label || label.startsWith('--')) throw new Error('Usage: load.mjs <label> [--concurrency=10] ...');
const option = (name, fallback) => {
  const arg = process.argv.find((a) => a.startsWith(`--${name}=`));
  return arg ? Number(arg.split('=')[1]) : fallback;
};
const concurrency = option('concurrency', 10);
const seconds = option('seconds', 20);
const runs = option('runs', 3);
const warmup = option('warmup', 10);
const url = 'http://localhost:8084/matching/suggestions?topN=20';

const secret = process.env.JWT_SECRET;
if (!secret) throw new Error('JWT_SECRET is not set');
const encode = (value) => Buffer.from(JSON.stringify(value)).toString('base64url');
const now = Math.floor(Date.now() / 1000);
const unsigned = `${encode({ alg: 'HS256', typ: 'JWT' })}.${encode({
  sub: '900001', email: 'benchmark@example.test', plan: 'FREE', role: 'USER', iat: now, exp: now + 7200,
})}`;
const token = `${unsigned}.${crypto.createHmac('sha256', secret).update(unsigned).digest('base64url')}`;
const headers = { Authorization: `Bearer ${token}` };

async function load(duration) {
  const latencies = [];
  let errors = 0;
  const started = performance.now();
  const end = started + duration * 1000;
  await Promise.all(Array.from({ length: concurrency }, async () => {
    while (performance.now() < end) {
      const t = performance.now();
      try {
        const res = await fetch(url, { headers });
        await res.arrayBuffer();
        if (res.ok) latencies.push(performance.now() - t);
        else errors++;
      } catch {
        errors++;
      }
    }
  }));
  const elapsed = (performance.now() - started) / 1000;
  latencies.sort((a, b) => a - b);
  const at = (p) => Number(latencies[Math.max(0, Math.ceil(latencies.length * p) - 1)]?.toFixed(1));
  return { requests: latencies.length, errors, rps: Number((latencies.length / elapsed).toFixed(1)), p50: at(0.5), p95: at(0.95), p99: at(0.99) };
}

// The answer itself is saved too, so a change that is fast but wrong shows up in a diff.
const sample = await fetch(url, { headers });
if (!sample.ok) throw new Error(`Got ${sample.status}: ${await sample.text()}`);
const answer = await sample.json();
if (!answer.length) throw new Error('No suggestions returned, is the seed data loaded?');

await load(warmup);
const results = [];
for (let i = 0; i < runs; i++) {
  results.push(await load(seconds));
  console.log(`run ${i + 1}`, JSON.stringify(results[i]));
}

const dir = path.join(import.meta.dirname, 'results');
fs.mkdirSync(dir, { recursive: true });
fs.writeFileSync(path.join(dir, `${label}-c${concurrency}.json`), JSON.stringify({
  date: new Date().toISOString(), url, concurrency, seconds, warmup,
  machine: { cpu: os.cpus()[0].model, threads: os.cpus().length, ramGB: Math.round(os.totalmem() / 2 ** 30), node: process.version },
  results,
}, null, 2) + '\n');
fs.writeFileSync(path.join(dir, `${label}-answer.json`), JSON.stringify(answer, null, 2) + '\n');
