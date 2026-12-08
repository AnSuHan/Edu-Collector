/** 텔레그램 메시지(HTML parse_mode) 포맷터. */
import { deadlineOf, lectureEndOf, lectureOf } from '../events.mjs';
import { escapeHtml as h, formatKst } from '../lib/util.mjs';

const sizeLabel = (b) => (b >= 1048576 ? `${(b / 1048576).toFixed(1)}MB` : `${Math.max(1, Math.round(b / 1024))}KB`);

const SOURCE_LABEL = { 'dev-event': 'Dev-Event', eventus: '이벤터스', onoffmix: '온오프믹스' };
const sourceLabel = (e) => [...new Set((e.sources || [e.source]).map((s) => s || 'dev-event'))].map((s) => SOURCE_LABEL[s] || s).join('·');

export function materialLink(config, m) {
  return m.file && config.publicBaseUrl ? `${config.publicBaseUrl}/materials/${m.id}` : m.originUrl;
}

/** '12.16(수) 14:00–15:30' — 종료가 같은 날이면 시각만. */
function lectureText(e) {
  const s = lectureOf(e);
  if (!s) return '';
  if (e.lectureTimeUnknown) return formatKst(s, false);
  const end = lectureEndOf(e);
  const sameDay = end && formatKst(end, false) === formatKst(s, false);
  return `${formatKst(s)}${end ? `–${sameDay ? formatKst(end).slice(-5) : formatKst(end)}` : ''}`;
}

/** 강의·마감 한 줄. */
function whenLine(e) {
  const lec = lectureText(e);
  const due = deadlineOf(e);
  const parts = [lec ? `🗓 강의 ${h(lec)}` : '🗓 강의 일시는 페이지 참고'];
  if (due && due !== lectureOf(e)) parts.push(`⏰ 마감 ${h(formatKst(due))}`);
  return parts.join('  ');
}

function eventLine(e) {
  const tags = e.tags.filter((t) => !['무료', '온라인'].includes(t)).slice(0, 3).join(' · ');
  return `• <a href="${h(e.url)}">${h(e.title)}</a>\n   ${h(e.host || sourceLabel(e))}${tags ? ` · ${h(tags)}` : ''}\n   ${whenLine(e)}`;
}

export function newEventsMessage(events) {
  return `🆕 <b>무료 온라인 강의 ${events.length}건</b>\n\n${events.map(eventLine).join('\n\n')}`;
}

export function openEventsMessage(events, title = '📋 <b>접수 중·예정된 무료 온라인 강의</b>') {
  if (!events.length) return `${title}\n\n지금은 없습니다.`;
  return `${title} (${events.length}건)\n\n${events.map(eventLine).join('\n\n')}`;
}

// ---------------------------------------------------------------- 신청 카드

const REG_LABEL = { done: '✅ 신청 완료', skipped: '⏭ 건너뜀', pending: '📝 신청 대기' };

/** 신청 카드 본문(소유자 전용). */
export function registrationCardText(e, { isNew = false } = {}) {
  const head = `${isNew ? '🆕 ' : ''}<b>${h(e.title)}</b>`;
  const meta = `${h(e.host || '')}${e.host ? ' · ' : ''}${h(sourceLabel(e))}${e.externalApply ? ' · 외부 사이트 신청' : ''}`;
  const status = e.reg ? `\n${REG_LABEL[e.reg.status] || ''}` : '';
  return `${head}\n${meta}\n${whenLine(e)}${status}`;
}

/** 카드 버튼: 신청 페이지 열기 + 상태 변경. */
export function registrationKeyboard(e) {
  const open = [{ text: '🔗 신청 페이지', url: e.url }];
  if (e.reg?.status === 'pending' || !e.reg) {
    return { inline_keyboard: [open, [{ text: '✅ 신청 완료', callback_data: `r:d:${e.id}` }, { text: '⏭ 건너뜀', callback_data: `r:s:${e.id}` }]] };
  }
  return { inline_keyboard: [open, [{ text: '↩ 되돌리기', callback_data: `r:p:${e.id}` }]] };
}

// ---------------------------------------------------------------- 다시보기·자료

function replayLine(r) {
  const pl = r.playlists.slice(0, 3).map((p) => `<a href="${h(p.url)}">${h(p.label)}</a>`).join(' · ');
  return `• <b>${h(r.title)}</b> — ${h(r.host)}${r.date ? ` (${h(r.date)})` : ''}\n   🎥 ${pl || '링크 없음'}${r.sessionCount ? ` · 세션 ${r.sessionCount}개` : ''}`;
}

export function newReplaysMessage(replays) {
  return `🎥 <b>새 다시보기 ${replays.length}건</b>\n\n${replays.map(replayLine).join('\n\n')}`;
}

export function replayListMessage(replays) {
  if (!replays.length) return '다시보기를 찾지 못했습니다.';
  return `🎥 <b>다시보기</b>\n\n${replays.map(replayLine).join('\n\n')}`;
}

export function sessionSearchMessage(keyword, hits) {
  if (!hits.length) return `🔎 "${h(keyword)}" 세션을 찾지 못했습니다.`;
  const lines = hits.map(
    ({ r, s }) => `• <a href="${h(s.url)}">${h(s.title)}</a>\n   ${h(r.title)}${s.speakers ? ` · ${h(s.speakers)}` : ''}${s.duration ? ` · ${h(s.duration)}` : ''}`,
  );
  return `🔎 <b>"${h(keyword)}" 다시보기 세션 ${hits.length}건</b>\n\n${lines.join('\n\n')}`;
}

function materialLine(config, m) {
  const src = m.sources[0];
  const dl = m.file ? `⬇️ <a href="${h(materialLink(config, m))}">다운로드</a> (${sizeLabel(m.size)})` : `🔗 <a href="${h(m.originUrl)}">자료 보기</a>`;
  const video = src.videoUrl ? ` · <a href="${h(src.videoUrl)}">영상</a>` : '';
  return `• <b>${h(src.title)}</b>\n   ${h(src.event)}\n   ${dl}${video}`;
}

export function materialsMessage(config, materials, title = '📎 <b>새 발표자료</b>') {
  if (!materials.length) return '아직 수집된 발표자료가 없습니다.';
  return `${title} (${materials.length}건)\n\n${materials.map((m) => materialLine(config, m)).join('\n\n')}`;
}

// ---------------------------------------------------------------- 자동 신청 결과

const REG_MARK = { registered: '✅', manual: '✋', failed: '⚠️', pending: '📝', done: '✅', skipped: '⏭' };

/** 강의 시각 짧게: '12.09(수) 19:00' */
const lecShort = (e) => {
  const s = lectureOf(e);
  if (!s) return '';
  return e.lectureTimeUnknown ? formatKst(s, false) : formatKst(s);
};

function registeredLine(e) {
  const when = lecShort(e);
  const confirm = e.reg.confirmUrl ? ` · <a href="${h(e.reg.confirmUrl)}">신청 내역</a>` : '';
  return `• ${when ? `${h(when)} ` : ''}<a href="${h(e.url)}">${h(e.title)}</a>${confirm}`;
}

function manualLine(e) {
  const due = deadlineOf(e);
  const link = e.reg.applyUrl || e.url;
  return `• <a href="${h(link)}">${h(e.title)}</a>\n   ${due ? `⏰ ${h(formatKst(due))}까지 · ` : ''}${h(e.reg.reason || '직접 신청 필요')}`;
}

const LIMIT = 20;
const capped = (items, fn) => `${items.slice(0, LIMIT).map(fn).join('\n')}${items.length > LIMIT ? `\n… 외 ${items.length - LIMIT}건 (/queue)` : ''}`;

/** /queue: 신청 현황. */
export function registrationStatusMessage({ manual, registered }) {
  const parts = ['📋 <b>신청 현황</b>'];
  parts.push(registered.length ? `<b>✅ 자동 신청 완료 ${registered.length}건</b>\n${registered.map(registeredLine).join('\n')}` : '✅ 자동 신청 완료한 예정 강의가 없습니다.');
  parts.push(manual.length ? `<b>✋ 직접 신청 필요 ${manual.length}건</b>\n${manual.map(manualLine).join('\n')}` : '✋ 직접 신청이 필요한 강의가 없습니다.');
  return parts.join('\n\n');
}

// ---------------------------------------------------------------- 정리(다이제스트)

/** 짧은 강의 줄: 시각 + 제목(링크). */
function agendaLine(e, owner) {
  const mark = owner && e.reg ? `${REG_MARK[e.reg.status] || ''} ` : '';
  const lec = lectureOf(e);
  const time = lec && !e.lectureTimeUnknown ? `${formatKst(lec).slice(-5)} ` : '';
  return `• ${mark}${h(time)}<a href="${h(e.url)}">${h(e.title)}</a>`;
}

/**
 * 매일 정리 메시지. owner=true 면 자동 신청 결과(완료·직접 신청 필요·실패)와 신청용 정보를 포함한다.
 * data: { dateLabel, agenda:{today,tomorrow,closing}, newEvents, registered, manual, failed, replays, materials, profileHint }
 */
export function dailyDigestMessage(config, data, { owner = false } = {}) {
  const { agenda, newEvents, replays, materials } = data;
  const registered = data.registered || [];
  const manual = data.manual || [];
  const failed = data.failed || [];
  const parts = [`☀️ <b>${h(data.dateLabel)} 무료 강의 정리</b>`];
  if (agenda.today.length) parts.push(`<b>📌 오늘 강의</b>\n${agenda.today.map((e) => agendaLine(e, owner)).join('\n')}`);
  if (agenda.tomorrow.length) parts.push(`<b>🗓 내일 강의</b>\n${agenda.tomorrow.map((e) => agendaLine(e, owner)).join('\n')}`);
  if (owner) {
    if (registered.length) parts.push(`<b>✅ 자동 신청 완료 ${registered.length}건</b>\n${capped(registered, registeredLine)}`);
    if (manual.length) parts.push(`<b>✋ 직접 신청 필요 ${manual.length}건</b>\n${capped(manual, manualLine)}`);
    if (failed.length) parts.push(`<b>⚠️ 자동 신청 실패 ${failed.length}건</b> (다음 수집 때 다시 시도)\n${capped(failed, manualLine)}`);
  } else {
    if (agenda.closing.length) parts.push(`<b>⏰ 오늘 신청 마감</b>\n${agenda.closing.map((e) => `• <a href="${h(e.url)}">${h(e.title)}</a> — ${h(formatKst(deadlineOf(e)).slice(-5))}까지`).join('\n')}`);
    if (newEvents.length) parts.push(`<b>🆕 새 강의 ${newEvents.length}건</b>\n\n${newEvents.map(eventLine).join('\n\n')}`);
  }
  if (replays.length) parts.push(`<b>🎥 새 다시보기 ${replays.length}건</b>\n${replays.slice(0, 10).map((r) => `• <a href="${h(r.playlists[0]?.url || '')}">${h(r.title)}</a> — ${h(r.host)}`).join('\n')}`);
  if (materials.length) parts.push(`<b>📎 새 발표자료 ${materials.length}건</b>\n${materials.slice(0, 10).map((m) => `• <a href="${h(materialLink(config, m))}">${h(m.sources[0].title)}</a>`).join('\n')}`);
  if (parts.length === 1) parts.push('새 소식이 없습니다.');
  if (owner && manual.length && data.profileHint) parts.push(data.profileHint);
  return parts.join('\n\n');
}

/** /today 용: 오늘·내일·오늘 마감. 없으면 null. */
export function digestMessage({ today, tomorrow, closing }) {
  const parts = ['☀️ <b>오늘·내일 무료 강의</b>'];
  if (today.length) parts.push(`<b>📌 오늘 강의</b>\n${today.map(eventLine).join('\n\n')}`);
  if (closing.length) parts.push(`<b>⏰ 오늘 신청 마감</b>\n${closing.map(eventLine).join('\n\n')}`);
  if (tomorrow.length) parts.push(`<b>🗓 내일 강의</b>\n${tomorrow.map(eventLine).join('\n\n')}`);
  return parts.length > 1 ? parts.join('\n\n') : null;
}

// ---------------------------------------------------------------- 개인정보·도움말

const hasProfile = (p) => Boolean(p && (p.email || p.phone || p.name));

/** 강의 알림 끝에 붙이는 신청용 정보(소유자에게만). 탭하면 복사되도록 <code> 로 감싼다. */
export function signupHint(profile) {
  if (!hasProfile(profile)) return '';
  const parts = [profile.name, profile.email, profile.phone].filter(Boolean).map((v) => `<code>${h(v)}</code>`);
  return `📝 신청용: ${parts.join(' · ')}`;
}

export function profileMessage(profile) {
  if (!hasProfile(profile)) return '등록된 기본 정보가 없습니다. 서버 .env 에 PROFILE_EMAIL·PROFILE_PHONE 을 넣어 주세요.';
  const rows = [
    profile.name && `이름: <code>${h(profile.name)}</code>`,
    profile.email && `이메일: <code>${h(profile.email)}</code>`,
    profile.phone && `전화: <code>${h(profile.phone)}</code>`,
  ].filter(Boolean);
  return `👤 <b>신청용 기본 정보</b>\n${rows.join('\n')}\n\n항목을 탭하면 복사됩니다.`;
}

export const HELP = [
  '<b>무료 강의 알리미</b>',
  '무료 웨비나·온라인 강의를 모아 매일 정리해 드립니다.',
  '',
  '/queue — 신청 현황(자동 신청 완료·직접 신청 필요)',
  '/upcoming — 접수 중·예정된 무료 온라인 강의',
  '/today — 오늘·내일 일정',
  '/replay — 최근 다시보기 행사',
  '/replay 키워드 — 다시보기 세션 검색 (예: /replay 쿠버네티스)',
  '/materials — 최근 발표자료',
  '/status — 수집 현황',
  '/profile — 신청용 기본 정보(소유자 전용)',
  '/start · /stop — 알림 구독 · 해지',
].join('\n');
