/**
 * 이벤터스(event-us.kr) 수집 — 사이트 검색이 쓰는 검색 엔진 API.
 *
 * POST https://api.event-us.kr/api/v1/engine/search
 *   필터: 공개·진행 중, 무료(payway=false), 온라인(event_system_type=online|hybrid), 신청 마감 전
 * 결과에 강의 시작·종료(start_date·close_date)와 신청 마감(register_due_date)이 들어 있다.
 */
import { fetchWithTimeout } from '../lib/http.mjs';
import { buildKeywordRegex, isShortLecture } from '../events.mjs';

const API = 'https://api.event-us.kr/api/v1/engine/search';
const raw = (r, k) => r[k]?.raw ?? null;
const iso = (v) => (v ? new Date(v).toISOString() : null);

export async function searchEventus(page, size = 50, now = new Date()) {
  const body = {
    query: '',
    page: { current: page, size },
    filters: {
      all: [
        { state: 'Start' },
        { disclosure_status: 'open' },
        { is_ignore: 'false' },
        { payway: 'false' },
        { event_system_type: ['online', 'hybrid'] },
        { register_due_date: { from: now.toISOString().replace(/\.\d+Z$/, '+00:00') } },
      ],
    },
    sort: [],
  };
  const res = await fetchWithTimeout(API, {
    method: 'POST',
    headers: { 'content-type': 'application/json', origin: 'https://event-us.kr', referer: 'https://event-us.kr/search' },
    body: JSON.stringify(body),
  });
  if (!res.ok) throw new Error(`eventus search → HTTP ${res.status}`);
  return res.json();
}

/** 검색 결과 한 건 → 강의 레코드(필터 통과 못 하면 null). */
export function toEvent(r, config, itRe = buildKeywordRegex(config.itKeywords)) {
  const type = raw(r, 'event_type');
  const category = raw(r, 'category');
  const title = String(raw(r, 'title') || '').trim();
  const tags = Array.isArray(raw(r, 'tags')) ? raw(r, 'tags') : [];
  if (!config.eventus.eventTypes.includes(type)) return null;
  const isItCategory = config.eventus.categories.includes(category);
  if (!isItCategory && !(itRe && itRe.test(`${title} ${tags.join(' ')}`))) return null;
  if (config.excludeTitle && new RegExp(config.excludeTitle, 'i').test(title)) return null;
  const lectureStart = iso(raw(r, 'start_date'));
  const lectureEnd = iso(raw(r, 'close_date'));
  if (!isShortLecture(lectureStart, lectureEnd)) return null;
  const id = raw(r, 'id');
  return {
    source: 'eventus',
    title,
    url: `https://event-us.kr/${raw(r, 'subdomain')}/event/${id}`,
    host: raw(r, 'app_title') || '',
    tags: ['온라인', '무료', type, category, ...tags.slice(0, 5)].filter(Boolean),
    dateKind: '일시',
    dateText: '',
    start: lectureStart,
    end: lectureEnd,
    lectureStart,
    lectureEnd,
    registerDue: iso(raw(r, 'register_due_date')),
    externalApply: raw(r, 'reception_type') === 'external',
    matched: true,
  };
}

export async function collectEventus(config, { maxPages = 6 } = {}) {
  const itRe = buildKeywordRegex(config.itKeywords);
  const out = [];
  let total = 0;
  for (let page = 1; page <= maxPages; page++) {
    const j = await searchEventus(page);
    total = j.meta?.page?.total_results ?? total;
    for (const r of j.results || []) {
      const ev = toEvent(r, config, itRe);
      if (ev) out.push(ev);
    }
    if (page >= (j.meta?.page?.total_pages ?? 0)) break;
  }
  return { events: out, scanned: total };
}
