#!/usr/bin/env node
/** 진입점: 설정 → 저장소 → 텔레그램 → 스케줄러 → API 서버. */
import { createApi } from './api.mjs';
import { loadConfig } from './config.mjs';
import { Jobs } from './jobs.mjs';
import { log, logError } from './lib/util.mjs';
import { HELP, materialsMessage, openEventsMessage, digestMessage, profileMessage, registrationCardText, registrationKeyboard, replayListMessage, sessionSearchMessage, signupHint } from './notify/messages.mjs';
import { Telegram } from './notify/telegram.mjs';
import { dayAgenda, listEvents, listMaterials, listRegistrations, listReplays, searchSessions } from './queries.mjs';
import { openStore } from './store.mjs';

const config = loadConfig();
const store = openStore(config.dataDir);
const telegram = new Telegram(config, store);
const jobs = new Jobs(config, store, telegram);

function registerCommands() {
  telegram.on('start', ({ chatId, chat }) => {
    store.subscribers[chatId] = { chatId, title: chat.title || chat.username || chat.first_name || '', since: new Date().toISOString() };
    store.save();
    return `✅ 알림을 구독했습니다.\n\n${HELP}`;
  });
  telegram.on('stop', ({ chatId }) => {
    delete store.subscribers[chatId];
    store.save();
    return '알림 구독을 해지했습니다. 다시 받으려면 /start';
  });
  telegram.on('help', () => HELP);
  // 소유자에게는 강의 목록 끝에 신청용 정보를 붙인다.
  const withHint = (chatId, html) => {
    const hint = telegram.isOwner(chatId) ? signupHint(config.profile) : '';
    return hint ? `${html}\n\n${hint}` : html;
  };
  telegram.on('upcoming', ({ chatId }) => withHint(chatId, openEventsMessage(listEvents(store, { status: 'open' }).slice(0, 20))));
  telegram.on('queue', async ({ chatId }) => {
    if (!telegram.isOwner(chatId)) return '소유자 전용 명령입니다.';
    await jobs.sendQueue(chatId);
    return null;
  });
  // 신청 카드 버튼: r:<d|s|p>:<eventId> → 완료·건너뜀·되돌리기
  telegram.onCallback(({ chatId, data }) => {
    const m = data.match(/^r:([dsp]):(.+)$/);
    if (!m) return { toast: '' };
    if (!telegram.isOwner(chatId)) return { toast: '소유자 전용입니다.' };
    const status = { d: 'done', s: 'skipped', p: 'pending' }[m[1]];
    const e = jobs.setRegistration(m[2], status);
    if (!e) return { toast: '강의를 찾지 못했습니다.' };
    return {
      toast: { done: '신청 완료로 표시했습니다', skipped: '건너뜀으로 표시했습니다', pending: '신청 대기로 되돌렸습니다' }[status],
      html: registrationCardText(e),
      replyMarkup: registrationKeyboard(e),
    };
  });
  telegram.on('profile', ({ chatId }) => (telegram.isOwner(chatId)
    ? profileMessage(config.profile)
    : '소유자 전용 명령입니다.'));
  telegram.on('today', ({ chatId }) => {
    const msg = digestMessage(dayAgenda(store));
    return msg ? withHint(chatId, msg) : '오늘·내일 예정된 무료 강의와 오늘 마감되는 접수가 없습니다.';
  });
  telegram.on('replay', ({ arg }) => (arg
    ? sessionSearchMessage(arg, searchSessions(store, arg).slice(0, 15))
    : replayListMessage(listReplays(store).slice(0, 10))));
  telegram.on('materials', ({ arg }) => materialsMessage(config, listMaterials(store, { q: arg }).slice(0, 15), '📎 <b>발표자료</b>'));
  telegram.on('status', () => {
    const s = store.stats();
    const last = store.meta.lastRun;
    return [
      '📊 <b>수집 현황</b>',
      `무료 온라인 강의 ${s.matchedEvents}건 (전체 행사 ${s.events}건) · 신청 대기 ${listRegistrations(store).length}건`,
      `다시보기 행사 ${s.replays}건 · 세션 ${s.sessions}개`,
      `발표자료 ${s.materials}건 (다운로드 가능 ${s.materialFiles}건)`,
      `구독자 ${s.subscribers}명`,
      last ? `마지막 수집: ${last.finishedAt || last.startedAt}` : '아직 수집 전',
      `일정(KST): 수집·대기열 ${config.collectTimes.join(', ')} · 정리 발송 ${config.digestTimes.join(', ')}`,
    ].join('\n');
  });
}

registerCommands();
const server = createApi(config, store, jobs, telegram);
server.listen(config.port, config.host, () => {
  log(`edu-collector → http://${config.host}:${config.port} (data: ${config.dataDir}, env: ${config.envFiles.join(', ') || '없음'})`);
  log(`telegram: ${telegram.enabled ? `사용 (수신자 ${telegram.recipients().length}, 명령어 ${config.telegram.commands ? '켜짐' : '꺼짐'})` : '토큰 없음 — 알림 꺼짐'}`);
  jobs.start();
  telegram.startPolling().catch((err) => logError('telegram', err));
});

function shutdown(signal) {
  log(`${signal} — 종료`);
  jobs.stop();
  telegram.stopPolling();
  store.flush();
  server.close(() => process.exit(0));
  setTimeout(() => process.exit(0), 3000).unref();
}
process.on('SIGTERM', () => shutdown('SIGTERM'));
process.on('SIGINT', () => shutdown('SIGINT'));
process.on('unhandledRejection', (err) => logError('unhandledRejection', err));
