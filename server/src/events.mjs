/**
 * 여러 출처(Dev-Event·이벤터스·온오프믹스)의 강의를 한 모양으로 다루는 공용 도우미.
 *
 * 강의 레코드의 날짜 필드:
 *   lectureStart / lectureEnd  실제 강의 일시(알 때만)
 *   registerDue                신청 마감(알 때만)
 *   start / end                출처가 준 원래 기간(Dev-Event 는 '접수' 기간일 수 있음)
 */
import { shortHash } from './lib/util.mjs';

/** 출처마다 표기가 달라('…+09:00'·'…Z') 문자열 비교가 틀어지지 않게 UTC ISO 로 맞춘다. */
const iso = (t) => {
  if (!t) return null;
  const ms = Date.parse(t);
  return Number.isNaN(ms) ? null : new Date(ms).toISOString();
};

/** 신청 마감 시각. 모르면 강의 시작, 그것도 모르면 원래 기간의 끝. */
export function deadlineOf(e) {
  return iso(e.registerDue || (e.dateKind === '접수' ? e.end : null) || e.lectureStart || e.start || e.end);
}

/** 강의 시작 시각(모르면 null). */
export function lectureOf(e) {
  return iso(e.lectureStart || (e.dateKind === '일시' ? e.start : null));
}

export function lectureEndOf(e) {
  return iso(e.lectureEnd || (e.dateKind === '일시' ? e.end : null));
}

/** 이 시각까지는 '진행 중'으로 본다: 강의 종료·마감·원래 기간 끝 중 가장 늦은 것. */
export function activeUntil(e) {
  const times = [lectureEndOf(e), deadlineOf(e), e.end].filter(Boolean).map((t) => Date.parse(t));
  return times.length ? Math.max(...times) : Infinity;
}

/** 제목 비교용 정규화: 괄호 머리말·공백·문장부호 제거, 소문자. */
export function normTitle(title) {
  return String(title || '')
    .toLowerCase()
    .replace(/&#0?39;|&amp;/g, '')
    .replace(/[\s\p{P}\p{S}]+/gu, '');
}

/** 앞머리 [주최]·(무료) 같은 괄호 구간을 떼고 정규화. */
export function coreTitle(title) {
  return normTitle(String(title || '').replace(/^(\s*[\[(【<][^\])】>]{0,30}[\])】>]\s*)+/, ''));
}

/** 두 제목이 같은 행사로 보이는지: 핵심 제목의 앞 14자가 같거나 한쪽이 다른 쪽을 포함. */
function similarTitle(a, b) {
  const x = coreTitle(a);
  const y = coreTitle(b);
  if (x.length < 8 || y.length < 8) return false;
  const n = Math.min(14, x.length, y.length);
  return x.slice(0, n) === y.slice(0, n) || x.includes(y) || y.includes(x);
}

/** 출처가 달라도 같은 행사를 가리키는 키. 이벤터스·온오프믹스는 번호, 그 밖은 정규화한 URL. */
export function canonicalKey(url) {
  try {
    const u = new URL(url);
    const host = u.hostname.replace(/^www\./, '');
    const eu = host.endsWith('event-us.kr') && u.pathname.match(/\/event\/(\d+)/);
    if (eu) return `eventus:${eu[1]}`;
    const oo = host === 'onoffmix.com' && u.pathname.match(/\/event\/(\d+)/);
    if (oo) return `onoffmix:${oo[1]}`;
    return `url:${host}${u.pathname.replace(/\/+$/, '')}`;
  } catch {
    return `url:${url}`;
  }
}

/** 강의 시간이 이 길이를 넘으면 웨비나가 아니라 장기 과정·상시 모집으로 본다. */
const MAX_LECTURE_MS = 12 * 3600e3;

export function isShortLecture(start, end) {
  if (!start || !end) return true;
  return Date.parse(end) - Date.parse(start) <= MAX_LECTURE_MS;
}

/** IT 분야 키워드 정규식. 짧은 영문 약어는 단어 경계로 감싸 오탐(예: 'it' 이 든 영단어)을 막는다. */
export function buildKeywordRegex(list) {
  const parts = list.map((k) => {
    const esc = k.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
    return /^[A-Za-z0-9]{1,4}$/.test(k) ? `(?<![A-Za-z])${esc}(?![A-Za-z])` : esc;
  });
  return parts.length ? new RegExp(parts.join('|'), 'i') : null;
}

/**
 * 다른 출처에서 이미 저장한 같은 행사를 찾는다.
 * 1) 같은 canonicalKey  2) 제목이 같고 강의 날짜(또는 마감 날짜)가 같은 것.
 */
export function findDuplicate(store, ev) {
  const key = canonicalKey(ev.url);
  const title = normTitle(ev.title);
  const day = (e) => (lectureOf(e) || deadlineOf(e) || '').slice(0, 10);
  const lec = lectureOf(ev);
  for (const e of Object.values(store.events)) {
    if (e.id === ev.id) continue;
    if ((e.canonicalKey || canonicalKey(e.url)) === key) return e;
    if (title.length >= 8 && normTitle(e.title) === title && (!day(ev) || !day(e) || day(e) === day(ev))) return e;
    // 강의 시작 시각이 같고 제목이 비슷하면 같은 행사(다른 플랫폼에 중복 게시된 경우)
    const elec = lectureOf(e);
    if (lec && elec && Date.parse(lec) === Date.parse(elec) && similarTitle(e.title, ev.title)) return e;
  }
  return null;
}

/**
 * 출처 수집기가 만든 강의를 저장한다. 같은 행사가 이미 있으면 빈 정보만 채우고(강의 일시·마감 등)
 * 출처를 추가한다. 새로 저장한 경우 레코드를, 아니면 null 을 돌려준다.
 */
export function upsertEvent(store, ev, now = new Date().toISOString()) {
  const id = ev.id || `${ev.source}-${shortHash(canonicalKey(ev.url))}`;
  const existing = store.events[id] || findDuplicate(store, { ...ev, id });
  if (existing) {
    for (const k of ['lectureStart', 'lectureEnd', 'registerDue', 'host']) {
      if (!existing[k] && ev[k]) existing[k] = ev[k];
    }
    existing.sources = [...new Set([...(existing.sources || [existing.source || 'dev-event']), ev.source])];
    if ((existing.source || 'dev-event') === ev.source) {
      // 같은 출처의 갱신: 비어 있는 값으로 페이지에서 읽어 둔 강의 일시 등을 지우지 않는다.
      const patch = Object.fromEntries(Object.entries(ev).filter(([, v]) => v !== null && v !== undefined && v !== ''));
      Object.assign(existing, patch, { id: existing.id, matched: ev.matched, updatedAt: now });
    }
    return null;
  }
  const rec = {
    ...ev,
    id,
    canonicalKey: canonicalKey(ev.url),
    sources: [ev.source],
    firstSeen: now,
    updatedAt: now,
    notifiedAt: null,
    materialsScannedAt: null,
    reg: null,
  };
  store.events[id] = rec;
  return rec;
}

/**
 * 저장된 강의 가운데 같은 행사를 하나로 합친다(먼저 본 것을 남긴다).
 * 강의 일시가 나중에 채워지면(페이지 읽기) 그때서야 중복이 드러나므로 수집 끝에 한 번 돌린다.
 */
export function mergeDuplicates(store) {
  const kept = { events: {} };
  let merged = 0;
  const ordered = Object.values(store.events).sort((a, b) => String(a.firstSeen).localeCompare(String(b.firstSeen)));
  for (const e of ordered) {
    const dup = findDuplicate(kept, e);
    if (!dup) { kept.events[e.id] = e; continue; }
    for (const k of ['lectureStart', 'lectureEnd', 'registerDue', 'host']) if (!dup[k] && e[k]) dup[k] = e[k];
    dup.sources = [...new Set([...(dup.sources || [dup.source || 'dev-event']), ...(e.sources || [e.source || 'dev-event'])])].filter(Boolean);
    dup.matched = dup.matched || e.matched;
    if (e.reg && (!dup.reg || (dup.reg.status === 'pending' && e.reg.status !== 'pending'))) dup.reg = e.reg;
    if (!dup.notifiedAt && e.notifiedAt) dup.notifiedAt = e.notifiedAt;
    delete store.events[e.id];
    merged++;
  }
  return merged;
}
