/**
 * 온오프믹스(onoffmix.com) 수집 — 사이트 검색이 쓰는 목록 API.
 *
 * GET https://onoffmix.com/event/main/asd?search_val=<검색어>&search_type=evt_title&isFree=Y&order=recent&page=N
 *   → { code: '<li>…</li>' HTML 조각, total_cnt }
 * 목록에는 장소·강의 일시가 있다. 신청 마감은 목록에 없어 상세 페이지에서 읽는다(새로 찾은 것만).
 */
import { fetchText, fetchWithTimeout } from '../lib/http.mjs';
import { buildKeywordRegex, isShortLecture } from '../events.mjs';
import { logError, sleep } from '../lib/util.mjs';

const BASE = 'https://onoffmix.com';

const decode = (s) => String(s || '')
  .replace(/&#0?39;/g, "'").replace(/&quot;/g, '"').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&amp;/g, '&')
  .trim();

const kst = (y, mo, d, hh, mm) => new Date(Date.UTC(y, mo - 1, d, hh - 9, mm)).toISOString();

/** '2026.12.16 (수) 14:00 ~ 15:30' / '2026.12.14 (월) 13:00 ~ 2026.12.16 (수) 16:30' → {start,end}. */
export function parseOnoffmixDate(text) {
  const m = String(text).match(/(\d{4})\.(\d{1,2})\.(\d{1,2})\s*\([^)]*\)\s*(\d{1,2}):(\d{2})(?:\s*~\s*(?:(\d{4})\.(\d{1,2})\.(\d{1,2})\s*\([^)]*\)\s*)?(\d{1,2}):(\d{2}))?/);
  if (!m) return { start: null, end: null };
  const [, y, mo, d, hh, mm, y2, mo2, d2, hh2, mm2] = m.map((v) => (v === undefined ? undefined : Number(v)));
  const start = kst(y, mo, d, hh, mm);
  const end = hh2 !== undefined ? kst(y2 ?? y, mo2 ?? mo, d2 ?? d, hh2, mm2) : null;
  return { start, end };
}

/** 목록 HTML 조각 → 항목들. */
export function parseOnoffmixList(html) {
  return String(html).split('<li>').slice(1).map((li) => {
    const no = li.match(/href='\/event\/(\d+)'/)?.[1];
    if (!no) return null; // 광고 카드
    const title = decode(li.match(/<h5 class='title[^']*' title='([^']*)'/)?.[1]);
    const dateText = decode(li.match(/list_date_place'>[\s\S]*?class='date'>([^<]*)/)?.[1]);
    const place = decode(li.match(/class='place'>([^<]*)/)?.[1]);
    const free = /payment_type free/.test(li);
    const category = decode(li.match(/class='category_type'>([^<]*)/)?.[1]);
    const tags = [...li.matchAll(/class="tag"[^>]*>#([^<]+)</g)].map((m) => decode(m[1]));
    return { no, title, dateText, place, free, category, tags, ...parseOnoffmixDate(dateText) };
  }).filter(Boolean);
}

/** 상세 페이지 → { lectureStart, lectureEnd, registerDue, host }. */
export function parseOnoffmixDetail(html) {
  const out = {};
  for (const m of String(html).matchAll(/<script[^>]*application\/ld\+json[^>]*>([\s\S]*?)<\/script>/g)) {
    try {
      const items = [JSON.parse(m[1])].flat();
      const ev = items.find((x) => /Event/.test(x['@type'] || ''));
      if (ev?.startDate) {
        out.lectureStart = new Date(ev.startDate).toISOString();
        if (ev.endDate) out.lectureEnd = new Date(ev.endDate).toISOString();
        const org = [ev.organizer].flat()[0];
        if (org?.name) out.host = decode(org.name);
      }
    } catch { /* JSON-LD 가 깨진 경우 무시 */ }
  }
  const due = String(html).match(/(\d{4})\.(\d{1,2})\.(\d{1,2})\s*\([^)]*\)\s*(\d{1,2}):(\d{2})\s*까지\s*신청가능/);
  if (due) out.registerDue = kst(...due.slice(1, 6).map(Number));
  return out;
}

const ONLINE_HINT = /온라인|웨비나|webinar|zoom|줌|라이브|live|유튜브|youtube/i;

/** 목록 항목이 '무료 온라인 IT 강의'인지. */
export function isWanted(item, config, itRe) {
  if (!item.free || !item.start) return false;
  const online = item.place === '온라인' || (/장소없음|미정/.test(item.place) && ONLINE_HINT.test(item.title));
  if (!online) return false;
  if (!/강연|세미나|교육|워크숍|컨퍼런스|포럼|기타/.test(item.category)) return false;
  if (!(itRe && itRe.test(`${item.title} ${item.tags.join(' ')}`))) return false;
  if (config.excludeTitle && new RegExp(config.excludeTitle, 'i').test(item.title)) return false;
  return isShortLecture(item.start, item.end);
}

export async function collectOnoffmix(config, now = Date.now()) {
  const itRe = buildKeywordRegex(config.itKeywords);
  const found = new Map();
  let scanned = 0;
  for (const kw of config.onoffmix.keywords) {
    for (let page = 1; page <= config.onoffmix.maxPages; page++) {
      const url = `${BASE}/event/main/asd?search_val=${encodeURIComponent(kw)}&search_type=evt_title&isFree=Y&order=recent&page=${page}`;
      let j;
      try {
        const res = await fetchWithTimeout(url, { headers: { 'x-requested-with': 'XMLHttpRequest', referer: `${BASE}/event/main` } });
        if (!res.ok) throw new Error(`HTTP ${res.status}`);
        j = await res.json();
      } catch (err) {
        logError(`onoffmix:${kw}`, err.message);
        break;
      }
      const items = parseOnoffmixList(j.code || '');
      scanned += items.length;
      for (const it of items) {
        if ((it.end ? Date.parse(it.end) : Date.parse(it.start)) < now) continue;
        if (isWanted(it, config, itRe)) found.set(it.no, it);
      }
      if (items.length < 20) break;
      await sleep(400);
    }
  }
  const events = [...found.values()].map((it) => ({
    source: 'onoffmix',
    title: it.title,
    url: `${BASE}/event/${it.no}`,
    host: '',
    tags: ['온라인', '무료', it.category, ...it.tags.slice(0, 5)].filter(Boolean),
    dateKind: '일시',
    dateText: it.dateText,
    start: it.start,
    end: it.end,
    lectureStart: it.start,
    lectureEnd: it.end,
    registerDue: null,
    matched: true,
  }));
  return { events, scanned };
}

/** 상세 페이지에서 신청 마감·주최를 채운다(새로 저장된 온오프믹스 항목만 부른다). */
export async function enrichOnoffmix(ev) {
  try {
    const { text } = await fetchText(ev.url);
    Object.assign(ev, Object.fromEntries(Object.entries(parseOnoffmixDetail(text)).filter(([k, v]) => v && (!ev[k] || k === 'registerDue'))));
  } catch (err) {
    logError(`onoffmix:detail:${ev.url}`, err.message);
  }
  return ev;
}
