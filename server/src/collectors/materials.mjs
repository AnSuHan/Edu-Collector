/**
 * 발표자료 수집.
 *
 * 1) 다시보기 세션(유튜브 영상)의 설명란에서 발표자료 링크를 찾는다.
 * 2) 끝난 행사(Dev-Event) 페이지에서 발표자료 링크를 찾는다(행사 종료 2일 뒤 한 번).
 *
 * 찾은 링크는 내려받을 수 있으면 서버에 저장하고(PDF·PPT 등), 아니면 링크만 기록한다.
 *  - 직접 파일(.pdf .ppt .pptx .key)       → 그대로 내려받기
 *  - Speaker Deck                          → 페이지에서 PDF 주소를 찾아 내려받기
 *  - Google Slides                         → /export/pdf 로 내려받기(공개 문서만)
 *  - Google Drive 파일                      → uc?export=download 로 시도
 *  - SlideShare 등                          → 로그인이 필요해 링크만
 */
import { createWriteStream, existsSync, statSync, unlinkSync } from 'node:fs';
import { join } from 'node:path';
import { fetchText, fetchWithTimeout } from '../lib/http.mjs';
import { log, logError, shortHash, sleep } from '../lib/util.mjs';

const FILE_EXT_RE = /\.(pdf|pptx?|key)(?:[?#]|$)/i;
const URL_RE = /https?:\/\/[^\s"'<>()\]\\]+/g;

/** URL 하나를 발표자료로 분류한다. 아니면 null. strict=true 면 PDF 는 이름에 단서가 있을 때만. */
export function classifyLink(rawUrl, { strict = false } = {}) {
  let url;
  try {
    url = new URL(rawUrl.replace(/[.,;:!?]+$/, ''));
  } catch {
    return null;
  }
  const host = url.hostname.replace(/^www\./, '');
  const path = url.pathname;

  if (host === 'speakerdeck.com' && /^\/[^/]+\/[^/]+/.test(path)) return { url: url.href, kind: 'speakerdeck' };
  const gs = url.href.match(/docs\.google\.com\/presentation\/d\/([\w-]{20,})/);
  if (gs) return { url: `https://docs.google.com/presentation/d/${gs[1]}`, kind: 'gslides', docId: gs[1] };
  const gd = url.href.match(/drive\.google\.com\/(?:file\/d\/|open\?id=)([\w-]{20,})/);
  if (gd && !strict) return { url: `https://drive.google.com/file/d/${gd[1]}`, kind: 'gdrive', docId: gd[1] };
  if (/(^|\.)slideshare\.net$/.test(host) && path.length > 1) return { url: url.href, kind: 'slideshare' };
  if (host === 'github.com' && /\/blob\//.test(path) && FILE_EXT_RE.test(path)) {
    return { url: url.href, kind: 'file', downloadUrl: `${url.origin}${path}?raw=1` };
  }
  if (FILE_EXT_RE.test(path)) {
    const isPdf = /\.pdf$/i.test(path);
    if (strict && isPdf && !/slide|deck|present|session|발표|자료|talk/i.test(decodeURIComponent(path))) return null;
    return { url: url.href, kind: 'file' };
  }
  return null;
}

/** 텍스트(설명란·HTML)에서 발표자료 링크를 모두 찾는다(중복 제거). */
export function extractMaterialLinks(text, opts) {
  const seen = new Map();
  const unescaped = String(text).replace(/\\u0026/g, '&').replace(/&amp;/g, '&');
  for (const m of unescaped.matchAll(URL_RE)) {
    const c = classifyLink(m[0], opts);
    if (c && !seen.has(c.url)) seen.set(c.url, c);
  }
  return [...seen.values()];
}

/** 유튜브 영상 페이지에서 설명란 텍스트를 꺼낸다(API 키 불필요). */
export async function fetchYoutubeDescription(videoId) {
  const { text } = await fetchText(`https://www.youtube.com/watch?v=${videoId}&hl=ko`, {
    headers: { cookie: 'CONSENT=YES+cb; SOCS=CAI' },
  });
  const m = text.match(/"shortDescription":"((?:[^"\\]|\\.)*)"/);
  if (!m) return '';
  try {
    return JSON.parse(`"${m[1]}"`);
  } catch {
    return m[1];
  }
}

async function resolveDownloadUrl(link) {
  switch (link.kind) {
    case 'file':
      return link.downloadUrl || link.url;
    case 'gslides':
      return `https://docs.google.com/presentation/d/${link.docId}/export/pdf`;
    case 'gdrive':
      return `https://drive.google.com/uc?export=download&id=${link.docId}`;
    case 'speakerdeck': {
      const { text } = await fetchText(link.url);
      const m = text.match(/https:\/\/files\.speakerdeck\.com\/presentations\/[^"'\s<>]+?\.pdf/);
      return m ? m[0] : null;
    }
    default:
      return null;
  }
}

const EXT_BY_TYPE = {
  'application/pdf': 'pdf',
  'application/vnd.ms-powerpoint': 'ppt',
  'application/vnd.openxmlformats-officedocument.presentationml.presentation': 'pptx',
  'application/x-iwork-keynote-sffkey': 'key',
};

function filenameFrom(res, url, fallbackTitle) {
  const cd = res.headers.get('content-disposition') || '';
  const star = cd.match(/filename\*=UTF-8''([^;]+)/i);
  if (star) return decodeURIComponent(star[1]);
  const plainName = cd.match(/filename="?([^";]+)"?/i);
  if (plainName) return plainName[1];
  const last = decodeURIComponent(new URL(url).pathname.split('/').pop() || '');
  if (FILE_EXT_RE.test(last)) return last;
  return fallbackTitle;
}

function usedBytes(store) {
  return Object.values(store.materials).reduce((n, m) => n + (m.size || 0), 0);
}

/** 파일을 내려받아 materials 폴더에 저장한다. HTML 이 오면(로그인·권한 페이지) 실패로 본다. */
async function downloadTo(store, config, material, downloadUrl) {
  const maxBytes = config.materials.maxFileMb * 1024 * 1024;
  if (usedBytes(store) >= config.materials.maxTotalMb * 1024 * 1024) throw new Error('저장 용량 한도 도달');
  const res = await fetchWithTimeout(downloadUrl, { timeoutMs: 120000 });
  if (!res.ok) throw new Error(`HTTP ${res.status}`);
  const type = (res.headers.get('content-type') || '').split(';')[0].trim().toLowerCase();
  if (type.startsWith('text/html')) {
    await res.body?.cancel();
    throw new Error('파일이 아닌 HTML 응답(비공개이거나 로그인 필요)');
  }
  const declared = Number(res.headers.get('content-length') || 0);
  if (declared > maxBytes) {
    await res.body?.cancel();
    throw new Error(`파일이 너무 큼(${Math.round(declared / 1048576)}MB)`);
  }
  const name = filenameFrom(res, res.url || downloadUrl, material.title);
  const ext = (name.match(FILE_EXT_RE)?.[1] || EXT_BY_TYPE[type] || 'bin').toLowerCase();
  const file = `${material.id}.${ext}`;
  const path = join(store.materialsDir, file);
  const out = createWriteStream(path);
  let size = 0;
  try {
    const reader = res.body.getReader();
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      size += value.length;
      if (size > maxBytes) {
        await reader.cancel();
        throw new Error(`파일이 너무 큼(>${config.materials.maxFileMb}MB)`);
      }
      if (!out.write(value)) await new Promise((r) => out.once('drain', r));
    }
    await new Promise((resolve, reject) => out.end((err) => (err ? reject(err) : resolve())));
  } catch (err) {
    out.destroy();
    if (existsSync(path)) unlinkSync(path);
    throw err;
  }
  const typeByExt = Object.keys(EXT_BY_TYPE).find((t) => EXT_BY_TYPE[t] === ext);
  Object.assign(material, {
    file,
    size: statSync(path).size,
    // GitHub raw 등은 application/octet-stream 으로 내려주므로 확장자로 보정한다.
    contentType: typeByExt || type || 'application/octet-stream',
    filename: /\.[a-z0-9]{2,4}$/i.test(name) ? name : `${name}.${ext}`,
    downloadedAt: new Date().toISOString(),
    error: null,
  });
}

/**
 * 링크를 materials 에 등록(이미 있으면 출처만 추가)하고, 처음 본 것이면 내려받기를 시도한다.
 * 새로 등록된 자료를 돌려준다.
 */
async function registerLink(store, config, link, source, notify) {
  const id = shortHash(link.url);
  const existing = store.materials[id];
  if (existing) {
    if (!existing.sources.some((s) => s.key === source.key)) existing.sources.push(source);
    return null;
  }
  const material = {
    id,
    kind: link.kind,
    originUrl: link.url,
    title: source.title,
    sources: [source],
    file: null,
    size: 0,
    foundAt: new Date().toISOString(),
    // 기존 자료를 처음 훑을 때(백필) 알림 폭탄을 막기 위해, 새 행사에서 나온 것만 알린다.
    notifiedAt: notify ? null : 'silent',
    error: null,
  };
  store.materials[id] = material;
  try {
    const dl = await resolveDownloadUrl(link);
    if (dl) await downloadTo(store, config, material, dl);
  } catch (err) {
    material.error = err.message;
    log(`material ${id}: 링크만 저장 (${err.message})`);
  }
  store.save();
  return material;
}

/** 다시보기 세션 설명란 스캔. 새 행사(부트스트랩 이후 등장) 세션을 먼저 본다. */
async function scanSessions(store, config, budget) {
  const queue = [];
  for (const r of Object.values(store.replays)) {
    const isNew = r.notifiedAt && r.notifiedAt !== 'silent';
    for (const s of r.sessions || []) {
      if (s.videoId && !s.materialsScannedAt) queue.push({ r, s, isNew });
    }
  }
  queue.sort((a, b) => Number(b.isNew) - Number(a.isNew) || b.r.year - a.r.year || (b.r.firstSeen > a.r.firstSeen ? 1 : -1));
  const found = [];
  let scanned = 0;
  for (const { r, s, isNew } of queue.slice(0, budget)) {
    try {
      const desc = await fetchYoutubeDescription(s.videoId);
      for (const link of extractMaterialLinks(desc)) {
        const source = { key: `session:${s.videoId}`, type: 'session', replay: r.slug, event: r.title, title: s.title, videoUrl: s.url };
        const m = await registerLink(store, config, link, { ...source }, isNew);
        if (m) found.push(m);
      }
      s.materialsScannedAt = new Date().toISOString();
      scanned++;
    } catch (err) {
      logError(`materials:yt:${s.videoId}`, err.message);
      if (/HTTP 429/.test(err.message)) break; // 유튜브가 막으면 다음 회차로 미룬다
    }
    store.save();
    await sleep(config.materials.requestDelayMs);
  }
  return { scanned, found, remaining: Math.max(0, queue.length - scanned) };
}

/** 끝난 지 2일 넘은 행사 페이지 스캔(한 번만). */
async function scanEventPages(store, config, budget) {
  const cutoff = Date.now() - 2 * 86400e3;
  const queue = Object.values(store.events)
    .filter((e) => e.matched && !e.materialsScannedAt && e.dateKind === '일시' && e.end && Date.parse(e.end) < cutoff)
    .slice(0, budget);
  const found = [];
  for (const e of queue) {
    try {
      const { text } = await fetchText(e.url);
      for (const link of extractMaterialLinks(text, { strict: true })) {
        const source = { key: `event:${e.id}`, type: 'event', eventId: e.id, event: e.title, title: e.title, pageUrl: e.url };
        const m = await registerLink(store, config, link, source, e.notifiedAt !== 'silent');
        if (m) found.push(m);
      }
    } catch (err) {
      logError(`materials:event:${e.id}`, err.message);
    }
    e.materialsScannedAt = new Date().toISOString();
    store.save();
    await sleep(500);
  }
  return { scanned: queue.length, found };
}

export async function collectMaterials(store, config) {
  if (!config.materials.enabled) return { found: [], scanned: 0 };
  const ev = await scanEventPages(store, config, 20);
  const ss = await scanSessions(store, config, config.materials.scanPerRun);
  return { found: [...ev.found, ...ss.found], scanned: ev.scanned + ss.scanned, remainingSessions: ss.remaining };
}
