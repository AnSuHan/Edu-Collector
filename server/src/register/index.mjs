/**
 * 자동 신청 오케스트레이터.
 *
 * 신청 대기(reg.status='pending') 강의마다 신청 경로를 찾아 자동으로 신청한다.
 *   - 이벤터스 자체 신청  → 비회원 신청(eventus.mjs)
 *   - 구글폼(직접 링크·이벤터스 외부 링크·온오프믹스 본문 링크) → 폼 제출(google-form.mjs)
 *   - 그 밖(온오프믹스 로그인, 주최사 사이트 등) → 'manual'(직접 신청 필요)과 이유
 * 결과는 e.reg 에 남는다: registered | manual | failed(일시 오류, 다음 수집 때 최대 3번 재시도)
 */
import { fetchText } from '../lib/http.mjs';
import { log, logError, sleep } from '../lib/util.mjs';
import { deadlineOf } from '../events.mjs';
import { eventusIds, externalApplyUrl, registerEventus } from './eventus.mjs';
import { isGoogleForm, submitGoogleForm } from './google-form.mjs';

const MAX_ATTEMPTS = 3;
const SOURCE_NAME = { eventus: '이벤터스', onoffmix: '온오프믹스', 'dev-event': 'Dev-Event' };
const GFORM_RE = /https?:\/\/(?:forms\.gle\/[\w-]+|docs\.google\.com\/forms\/d\/(?:e\/)?[\w-]+(?:\/viewform)?)/;

function hostOf(url) {
  try { return new URL(url).hostname.replace(/^www\./, ''); } catch { return url; }
}

/** 한 강의 신청 시도 → 결과 { status, method?, reason?, confirmUrl?, applyUrl? } */
export async function registerOne(e, config, { dryRun = false } = {}) {
  const src = (e.sources || [e.source || 'dev-event']).find(Boolean) || 'dev-event';
  const ctx = { profile: config.profile, sourceLabel: SOURCE_NAME[eventusIds(e.url) ? 'eventus' : src] || '이벤터스' };

  if (isGoogleForm(e.url)) return { ...(await submitGoogleForm(e.url, ctx, { dryRun })), applyUrl: e.url };

  if (eventusIds(e.url)) {
    const { text } = await fetchText(e.url);
    const ext = externalApplyUrl(text);
    if (!ext) return { ...(await registerEventus(e, ctx, { dryRun })), applyUrl: e.url };
    if (isGoogleForm(ext)) return { ...(await submitGoogleForm(ext, ctx, { dryRun })), applyUrl: ext };
    return { status: 'manual', reason: `주최사 사이트(${hostOf(ext)})에서 신청`, applyUrl: ext };
  }

  if (/onoffmix\.com\/event\/\d+/.test(e.url)) {
    const { text } = await fetchText(e.url);
    const gf = text.match(GFORM_RE)?.[0];
    if (gf) return { ...(await submitGoogleForm(gf, { ...ctx, sourceLabel: '온오프믹스' }, { dryRun })), applyUrl: gf };
    return { status: 'manual', reason: '온오프믹스 로그인 필요', applyUrl: e.url };
  }

  // 그 밖의 페이지: 본문에 구글폼 링크가 있으면 그걸로
  try {
    const { text } = await fetchText(e.url);
    const gf = text.match(GFORM_RE)?.[0];
    if (gf) return { ...(await submitGoogleForm(gf, ctx, { dryRun })), applyUrl: gf };
  } catch { /* 페이지를 못 읽으면 직접 신청 */ }
  return { status: 'manual', reason: `주최사 사이트(${hostOf(e.url)})에서 신청`, applyUrl: e.url };
}

/** 대기 중인 강의를 모두 신청 시도. 결과 개수를 돌려준다. */
export async function registerPending(store, config, { dryRun = false, now = Date.now() } = {}) {
  if (!config.autoRegister && !dryRun) return { skipped: 'AUTO_REGISTER=false' };
  const targets = Object.values(store.events).filter((e) => e.reg
    && (e.reg.status === 'pending' || (e.reg.status === 'failed' && (e.reg.attempts || 0) < MAX_ATTEMPTS))
    && Date.parse(deadlineOf(e) || 0) >= now);
  const count = { registered: 0, manual: 0, failed: 0, ready: 0 };
  const results = [];
  for (const e of targets) {
    let r;
    try {
      r = await registerOne(e, config, { dryRun });
    } catch (err) {
      r = { status: 'failed', reason: err.message };
      logError(`register:${e.id}`, err.message);
    }
    count[r.status] = (count[r.status] || 0) + 1;
    results.push({ id: e.id, title: e.title, ...r });
    if (!dryRun) {
      e.reg = {
        ...e.reg,
        ...r,
        status: r.status,
        attempts: (e.reg.attempts || 0) + 1,
        attemptedAt: new Date().toISOString(),
        ...(r.status === 'registered' ? { registeredAt: new Date().toISOString(), notifiedAt: null } : {}),
      };
      store.save();
    }
    log(`register ${r.status}: ${e.title.slice(0, 40)}${r.reason ? ` — ${r.reason}` : ''}`);
    await sleep(800);
  }
  return dryRun ? { ...count, results } : count;
}
