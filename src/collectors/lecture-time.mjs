/**
 * 행사 페이지에서 실제 강의 일시를 읽는다(Dev-Event 는 대개 '접수' 기간만 알려 준다).
 *
 * 1) JSON-LD Event 의 startDate/endDate (이벤터스·온오프믹스 등 대부분의 행사 플랫폼)
 * 2) 본문에서 '일시/일정/행사일' 뒤에 오는 날짜·시각 (보수적으로: 신청 마감 이후 날짜만 인정)
 */
import { fetchText } from '../lib/http.mjs';
import { logError, sleep } from '../lib/util.mjs';
import { lectureOf } from '../events.mjs';

const kst = (y, mo, d, hh = 0, mm = 0) => new Date(Date.UTC(y, mo - 1, d, hh - 9, mm)).toISOString();

export function fromJsonLd(html) {
  for (const m of String(html).matchAll(/<script[^>]*application\/ld\+json[^>]*>([\s\S]*?)<\/script>/gi)) {
    try {
      const data = JSON.parse(m[1].trim());
      const items = [data, ...(data['@graph'] || [])].flat();
      const ev = items.find((x) => /Event$/.test([x?.['@type']].flat().join(' ')) && x.startDate);
      if (ev) {
        return {
          lectureStart: new Date(ev.startDate).toISOString(),
          lectureEnd: ev.endDate ? new Date(ev.endDate).toISOString() : null,
        };
      }
    } catch { /* 다음 블록 */ }
  }
  return null;
}

/** 본문 텍스트에서 '일시: 2026.12.08(화) 14:00 ~ 16:00' 같은 표기를 찾는다. */
export function fromText(html, { notBefore, year }) {
  const text = String(html)
    .replace(/<script[\s\S]*?<\/script>|<style[\s\S]*?<\/style>/gi, ' ')
    .replace(/<[^>]+>/g, ' ')
    .replace(/&nbsp;/g, ' ')
    .replace(/\s+/g, ' ');
  const re = /(?:일시|일정|행사일|웨비나\s*일시|교육\s*일시|날짜|DATE)\s*[:：|]?\s*(?:(\d{4})\s*[.\-년/]\s*)?(\d{1,2})\s*[.\-월/]\s*(\d{1,2})\s*일?\s*(?:\([^)]{1,3}\))?\s*(?:(오전|오후|AM|PM)\s*)?(\d{1,2})?(?::(\d{2})|시)?(?:\s*[~\-–]\s*(?:(오전|오후)\s*)?(\d{1,2})(?::(\d{2})|시))?/gi;
  for (const m of text.matchAll(re)) {
    const y = Number(m[1] || year);
    const mo = Number(m[2]);
    const d = Number(m[3]);
    if (!(mo >= 1 && mo <= 12 && d >= 1 && d <= 31)) continue;
    let hh = m[5] !== undefined ? Number(m[5]) : null;
    if (hh !== null && /오후|PM/i.test(m[4] || '') && hh < 12) hh += 12;
    const mm = Number(m[6] || 0);
    const start = kst(y, mo, d, hh ?? 0, hh === null ? 0 : mm);
    // 마감 전날 이전 날짜는 강의일이 아니다(접수 시작일·게시일 등).
    if (notBefore && Date.parse(start) < Date.parse(notBefore) - 86400e3) continue;
    let end = null;
    if (hh !== null && m[8] !== undefined) {
      let eh = Number(m[8]);
      if (/오후/.test(m[7] || m[4] || '') && eh < 12) eh += 12;
      end = kst(y, mo, d, eh, Number(m[9] || 0));
    }
    return { lectureStart: start, lectureEnd: end, timeKnown: hh !== null };
  }
  return null;
}

export async function lookupLectureTime(ev) {
  const { text } = await fetchText(ev.url, { timeoutMs: 15000 });
  const year = Number((ev.registerDue || ev.end || new Date().toISOString()).slice(0, 4));
  return fromJsonLd(text) || fromText(text, { notBefore: ev.registerDue || (ev.dateKind === '접수' ? ev.end : null), year });
}

/** 강의 일시를 모르는 진행 중 강의의 페이지를 읽어 채운다. 한 번 시도한 것은 다시 읽지 않는다. */
export async function enrichLectureTimes(store, config, budget = 30) {
  if (!config.lectureTimeLookup) return { tried: 0, found: 0 };
  const now = Date.now();
  const targets = Object.values(store.events)
    .filter((e) => e.matched && !lectureOf(e) && !e.lectureLookupAt && (!e.end || Date.parse(e.end) >= now - 86400e3))
    .slice(0, budget);
  let found = 0;
  for (const e of targets) {
    try {
      const r = await lookupLectureTime(e);
      if (r?.lectureStart) {
        e.lectureStart = r.lectureStart;
        if (r.lectureEnd) e.lectureEnd = r.lectureEnd;
        if (r.timeKnown === false) e.lectureTimeUnknown = true;
        found++;
      }
    } catch (err) {
      logError(`lecture-time:${e.id}`, err.message);
    }
    e.lectureLookupAt = new Date().toISOString();
    store.save();
    await sleep(300);
  }
  return { tried: targets.length, found };
}
