/** API·텔레그램 명령어가 같이 쓰는 조회 로직. */
import { kstDate } from './lib/util.mjs';
import { activeUntil, deadlineOf, lectureOf } from './events.mjs';

const norm = (s) => String(s || '').toLowerCase();
const has = (hay, q) => norm(hay).includes(norm(q));

/**
 * 행사 목록.
 * status: open(아직 안 끝남, 기본) | past | all
 * scope:  matched(무료·온라인 필터 통과, 기본) | all
 * source: dev-event | eventus | onoffmix (생략 시 전체)
 */
export function listEvents(store, { status = 'open', scope = 'matched', q, tag, source, now = Date.now() } = {}) {
  return Object.values(store.events)
    .filter((e) => scope === 'all' || e.matched)
    .filter((e) => {
      const until = activeUntil(e);
      if (status === 'open') return until >= now;
      if (status === 'past') return until < now;
      return true;
    })
    .filter((e) => !source || (e.sources || [e.source || 'dev-event']).includes(source))
    .filter((e) => !q || has(e.title, q) || has(e.host, q))
    .filter((e) => !tag || e.tags.some((t) => t === tag || t.startsWith(`${tag}(`)))
    .sort((a, b) => (status === 'past' ? keyDate(b).localeCompare(keyDate(a)) : keyDate(a).localeCompare(keyDate(b))));
}

/** 정렬 기준일: 신청 마감(모르면 강의 시작). */
const keyDate = (e) => deadlineOf(e) || '';

/** 오늘 열리는 강의 / 내일 열리는 강의 / 오늘 신청 마감. */
export function dayAgenda(store, now = new Date()) {
  const today = kstDate(now);
  const tomorrow = kstDate(new Date(now.getTime() + 86400e3));
  const open = listEvents(store, { status: 'open', now: now.getTime() });
  const dayOf = (iso) => (iso ? kstDate(new Date(iso)) : null);
  const byLecture = (a, b) => (lectureOf(a) || '').localeCompare(lectureOf(b) || '');
  return {
    today: open.filter((e) => dayOf(lectureOf(e)) === today).sort(byLecture),
    tomorrow: open.filter((e) => dayOf(lectureOf(e)) === tomorrow).sort(byLecture),
    closing: open.filter((e) => dayOf(deadlineOf(e)) === today && Date.parse(deadlineOf(e)) >= now.getTime())
      .sort((a, b) => deadlineOf(a).localeCompare(deadlineOf(b))),
  };
}

/** 신청 대기열: 상태가 status 인, 아직 마감 전인 강의(마감 빠른 순). */
export function listRegistrations(store, { status = 'pending', now = Date.now() } = {}) {
  return Object.values(store.events)
    .filter((e) => e.reg && (status === 'all' || e.reg.status === status))
    .filter((e) => status !== 'pending' || Date.parse(deadlineOf(e) || 0) >= now)
    .sort((a, b) => keyDate(a).localeCompare(keyDate(b)));
}

export function listReplays(store, { year, q, tag } = {}) {
  return Object.values(store.replays)
    .filter((r) => !year || r.year === Number(year))
    .filter((r) => !q || has(r.title, q) || has(r.host, q) || r.tags.some((t) => has(t, q)))
    .filter((r) => !tag || r.tags.includes(tag))
    .sort((a, b) => b.year - a.year || (b.firstSeen || '').localeCompare(a.firstSeen || ''));
}

/** 받아 둔 세션 전체에서 제목·발표자·행사명으로 검색. */
export function searchSessions(store, q) {
  const hits = [];
  for (const r of listReplays(store)) {
    for (const s of r.sessions || []) {
      if (has(s.title, q) || has(s.speakers, q) || has(r.title, q)) hits.push({ r, s });
    }
  }
  return hits;
}

export function listMaterials(store, { q, downloadable } = {}) {
  return Object.values(store.materials)
    .filter((m) => !downloadable || m.file)
    .filter((m) => !q || m.sources.some((s) => has(s.title, q) || has(s.event, q)))
    .sort((a, b) => b.foundAt.localeCompare(a.foundAt));
}
