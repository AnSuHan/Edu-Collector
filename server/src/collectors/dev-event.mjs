/**
 * 다가오는 행사 수집 — brave-people/Dev-Event README.
 *
 * 형식:
 *   ## `26년 12월`
 *   - __[제목](URL)__
 *     - 분류: `온라인`, `무료`, `세미나`, `AI`
 *     - 주최: 메가존소프트
 *     - 일시: 12. 05(토) 13:00 ~ 12. 05(토) 15:00     (또는 접수: …)
 *
 * 섹션의 연·월은 마감 월이고 날짜에는 연도가 없다. 날짜 월이 섹션 월과 6개월 넘게
 * 차이 나면 연도가 넘어간 것으로 본다(예: 27년 01월 섹션의 12. 02 → 2026-12-02).
 */
import { fetchText } from '../lib/http.mjs';
import { shortHash } from '../lib/util.mjs';
import { upsertEvent } from '../events.mjs';

const SECTION_RE = /^##\s+`(\d{2})년\s*(\d{1,2})월`/;
const ITEM_RE = /^-\s+__\[(.+)\]\((\S+?)\)__\s*$/;
const FIELD_RE = /^\s+-\s+([^:]+):\s*(.*)$/;
const DATE_RE = /(\d{1,2})\.\s*(\d{1,2})\s*(?:\([^)]*\))?(?:\s*(\d{1,2}):(\d{2}))?/g;

function yearFor(sectionYear, sectionMonth, month) {
  const diff = month - sectionMonth;
  if (diff > 6) return sectionYear - 1;
  if (diff < -6) return sectionYear + 1;
  return sectionYear;
}

function kstIso(y, mo, d, hh, mm) {
  const p = (n) => String(n).padStart(2, '0');
  return `${y}-${p(mo)}-${p(d)}T${p(hh)}:${p(mm)}:00+09:00`;
}

/** '12. 05(토) 13:00 ~ 12. 05(토) 15:00' → { start, end } (ISO, KST). */
export function parseDateRange(text, sectionYear, sectionMonth) {
  const parts = [...String(text).matchAll(DATE_RE)];
  if (!parts.length) return { start: null, end: null };
  const toIso = (m, isEnd) => {
    const mo = Number(m[1]);
    const d = Number(m[2]);
    const hasTime = m[3] !== undefined;
    const hh = hasTime ? Number(m[3]) : isEnd ? 23 : 0;
    const mm = hasTime ? Number(m[4]) : isEnd ? 59 : 0;
    return kstIso(yearFor(sectionYear, sectionMonth, mo), mo, d, hh, mm);
  };
  const start = toIso(parts[0], false);
  const end = parts[1] ? toIso(parts[1], true) : toIso(parts[0], true);
  return { start, end };
}

export function parseDevEvent(markdown) {
  const events = [];
  let section = null;
  let current = null;
  for (const line of markdown.split(/\r?\n/)) {
    const sec = line.match(SECTION_RE);
    if (sec) {
      section = { year: 2000 + Number(sec[1]), month: Number(sec[2]) };
      current = null;
      continue;
    }
    if (line.startsWith('## ')) {
      section = null; // '지난 행사 기록' 등 다른 섹션
      current = null;
      continue;
    }
    if (!section) continue;

    const item = line.match(ITEM_RE);
    if (item) {
      current = {
        title: item[1].trim(),
        url: item[2].trim(),
        tags: [],
        host: '',
        dateKind: null,
        dateText: '',
        start: null,
        end: null,
        section: `${section.year}-${String(section.month).padStart(2, '0')}`,
      };
      current.id = shortHash(current.url);
      events.push(current);
      continue;
    }
    const field = current && line.match(FIELD_RE);
    if (!field) continue;
    const [, key, value] = field;
    if (key.trim() === '분류') {
      current.tags = [...value.matchAll(/`([^`]+)`/g)].map((m) => m[1].trim());
    } else if (key.trim() === '주최') {
      current.host = value.trim();
    } else if (key.trim() === '일시' || key.trim() === '접수') {
      current.dateKind = key.trim();
      current.dateText = value.trim();
      Object.assign(current, parseDateRange(value, section.year, section.month));
    }
  }
  return events;
}

const hasTag = (tags, wanted) => tags.some((t) => t === wanted || t.startsWith(`${wanted}(`));

export function matchesFilter(event, { requireTags, excludeTags, typeTags = [], excludeTitle = '' }) {
  if (!requireTags.every((t) => hasTag(event.tags, t))) return false;
  if (excludeTags.some((t) => hasTag(event.tags, t))) return false;
  if (typeTags.length && !typeTags.some((t) => hasTag(event.tags, t))) return false;
  if (excludeTitle && new RegExp(excludeTitle, 'i').test(event.title)) return false;
  return true;
}

/** Dev-Event 항목 → 공용 강의 레코드 필드. '접수' 항목은 기간 끝이 신청 마감이다. */
export function toEventRecord(ev, config) {
  return {
    ...ev,
    source: 'dev-event',
    registerDue: ev.dateKind === '접수' ? ev.end : null,
    lectureStart: ev.dateKind === '일시' ? ev.start : null,
    lectureEnd: ev.dateKind === '일시' ? ev.end : null,
    matched: matchesFilter(ev, config),
  };
}

/**
 * README 를 받아 store.events 에 반영한다. 새로 생긴 일치 행사 목록을 돌려준다.
 * 사라진 행사는 지우지 않는다(지난 행사 조회·발표자료 탐색에 쓴다).
 * 다른 출처(이벤터스 등)에 같은 행사가 이미 있으면 새로 만들지 않고 합친다.
 */
export async function collectDevEvents(store, config) {
  const { notModified, text } = await fetchText(config.sources.devEventReadme, { etags: store.meta.etags });
  const isDevEvent = (ev) => (ev.source || 'dev-event') === 'dev-event';
  if (notModified) {
    // 원본은 그대로여도 필터 설정이 바뀌었을 수 있으니 저장된 행사를 다시 판정한다.
    // (새로 일치하게 된 기존 행사는 알리지 않는다 — 알림은 새 행사만.)
    for (const ev of Object.values(store.events)) if (isDevEvent(ev)) ev.matched = matchesFilter(ev, config);
    store.save();
    return { added: [], parsed: 0, notModified: true };
  }
  const parsed = parseDevEvent(text);
  const now = new Date().toISOString();
  const added = [];
  for (const ev of parsed) {
    const rec = upsertEvent(store, toEventRecord(ev, config), now);
    if (rec?.matched) added.push(rec);
  }
  store.save();
  return { added, parsed: parsed.length, notModified: false };
}
