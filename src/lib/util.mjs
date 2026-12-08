import { createHash } from 'node:crypto';

export const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

export const shortHash = (s) => createHash('sha1').update(String(s)).digest('hex').slice(0, 12);

export function log(...args) {
  console.log(new Date().toISOString(), ...args);
}

export function logError(context, err) {
  console.error(new Date().toISOString(), `[${context}]`, err?.stack || err);
}

export function escapeHtml(s) {
  return String(s ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

/** KST 기준 YYYY-MM-DD. */
export function kstDate(date = new Date()) {
  return new Date(date.getTime() + 9 * 3600e3).toISOString().slice(0, 10);
}

/** KST 기준 시(0~23). */
export function kstHour(date = new Date()) {
  return new Date(date.getTime() + 9 * 3600e3).getUTCHours();
}

/** ISO 문자열 → 'MM.DD(요일) HH:mm' (KST). */
export function formatKst(iso, withTime = true) {
  if (!iso) return '';
  const d = new Date(new Date(iso).getTime() + 9 * 3600e3);
  const pad = (n) => String(n).padStart(2, '0');
  const dow = '일월화수목금토'[d.getUTCDay()];
  const base = `${pad(d.getUTCMonth() + 1)}.${pad(d.getUTCDate())}(${dow})`;
  return withTime ? `${base} ${pad(d.getUTCHours())}:${pad(d.getUTCMinutes())}` : base;
}

/** 동시 실행 개수를 제한한 map. */
export async function mapLimit(items, limit, fn) {
  const results = new Array(items.length);
  let next = 0;
  async function worker() {
    while (next < items.length) {
      const i = next++;
      results[i] = await fn(items[i], i);
    }
  }
  await Promise.all(Array.from({ length: Math.min(limit, items.length) }, worker));
  return results;
}
