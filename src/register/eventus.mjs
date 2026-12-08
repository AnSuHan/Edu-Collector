/**
 * 이벤터스 비회원 신청(이벤터스 자체 신청 행사).
 *
 * 신청 페이지(apply.event-us.kr)가 쓰는 API 를 그대로 따른다.
 *   GET  /{sub}/event/{id}/applicant                 쿠키(ARRAffinity 등) 받기
 *   GET  …/applicant/info · bundles · surveys        신청서 구성
 *   POST …/applicant/applicantsavedatajson (form)    입력값 검증·임시 저장
 *   POST …/applicant/applicantsavedata (json)        신청 확정
 * 결제·파일 첨부·이메일 인증·회원 전용·답할 수 없는 필수 질문이 있으면 신청하지 않고 이유를 돌려준다.
 */
import { randomUUID } from 'node:crypto';
import { fetchWithTimeout } from '../lib/http.mjs';
import { answerQuestion, SKIP } from './answer.mjs';

const APPLY = 'https://apply.event-us.kr';

/** 행사 URL → { sub, id } */
export function eventusIds(url) {
  const m = String(url).match(/event-us\.kr\/([^/]+)\/event\/(\d+)/);
  return m ? { sub: m[1], id: m[2] } : null;
}

/** 이벤터스 행사 페이지에서 외부 신청 링크(신청하기(외부) 버튼). */
export function externalApplyUrl(html) {
  const i = html.indexOf('신청하기(외부)');
  if (i < 0) return null;
  const before = html.slice(Math.max(0, i - 1500), i);
  const all = [...before.matchAll(/href="(https?:\/\/[^"]+)"/g)];
  return all.length ? all[all.length - 1][1].replace(/&amp;/g, '&') : null;
}

class Session {
  constructor(referer) {
    this.cookies = new Map();
    this.referer = referer;
  }

  #store(res) {
    for (const c of res.headers.getSetCookie?.() || []) {
      const [pair] = c.split(';');
      const eq = pair.indexOf('=');
      if (eq > 0) this.cookies.set(pair.slice(0, eq).trim(), pair.slice(eq + 1).trim());
    }
  }

  async request(url, opts = {}) {
    const headers = {
      cookie: [...this.cookies].map(([k, v]) => `${k}=${v}`).join('; '),
      'x-requested-with': 'XMLHttpRequest',
      accept: 'application/json, text/plain, */*',
      origin: APPLY,
      referer: this.referer,
      ...(opts.headers || {}),
    };
    const res = await fetchWithTimeout(url, { ...opts, headers });
    this.#store(res);
    return res;
  }

  async json(url, opts) {
    const res = await this.request(url, opts);
    if (!res.ok) throw new Error(`${url} → HTTP ${res.status}`);
    return res.json();
  }
}

/** 설문 하나 → 답을 채운 설문 객체(못 하면 null, 건너뛰면 원본 그대로). */
function fillSurvey(s, ctx) {
  const items = s.surveyItems || [];
  const kind = items.length ? (s.btnType === 'Checkbox' ? 'checkbox' : s.displayType === 'Select' ? 'dropdown' : 'radio') : (s.ansType === 'Short' ? 'text' : 'paragraph');
  const q = { title: s.title, desc: s.description, kind, options: items.map((x) => x.title), required: Boolean(s.isEssential) };
  // 이벤터스의 '마케팅 수신 동의' 설문은 필수 응답이어도 '동의하지 않음'을 고를 수 있다.
  const a = s.ansType === 'Marketing'
    ? (items.find((x) => /않|아니|거부/.test(x.title))?.title ?? null)
    : answerQuestion(q, ctx);
  if (a === SKIP) return { ...s };
  if (a === null || a === undefined) return null;
  if (!items.length) return { ...s, shortAns: a };
  return { ...s, surveyItems: items.map((x) => ({ ...x, isChoice: x.title === a })) };
}

export async function registerEventus(event, ctx, { dryRun = false } = {}) {
  const ids = eventusIds(event.url);
  if (!ids) return { status: 'manual', reason: '이벤터스 주소가 아님' };
  const base = `${APPLY}/${ids.sub}/event/${ids.id}/applicant`;
  const s = new Session(base);
  await s.request(base, { headers: { accept: 'text/html' } });

  const infoResp = await s.request(`${base}/info`);
  if (infoResp.status === 401 || infoResp.status === 403) return { status: 'manual', reason: '회원 전용 행사(비회원 신청 불가)' };
  if (!infoResp.ok) throw new Error(`${base}/info → HTTP ${infoResp.status}`);
  const infoRes = await infoResp.json();
  const info = infoRes.applicantInfo || {};
  const opt = infoRes.applicantOption || {};
  if (info.receptionType && info.receptionType !== 'eventus') return { status: 'manual', reason: '외부 사이트에서 신청' };
  if (info.state && info.state !== 'Start') return { status: 'manual', reason: `신청 기간이 아님(${info.state})` };
  if (info.isPayment || info.eventMoneyMax > 0) return { status: 'manual', reason: '유료(결제 필요)' };
  if (info.isFile && info.isFileRequired) return { status: 'manual', reason: '파일 첨부 필요' };
  if (opt.email?.isUseCertification) return { status: 'manual', reason: '이메일 인증 필요' };
  if (opt.isGender || opt.isAge || opt.isWorkExpYear) return { status: 'manual', reason: '성별·나이·경력 입력 필요' };

  const { profile } = ctx;
  if (!profile.name || !profile.email || !profile.phone) return { status: 'manual', reason: '이름·이메일·전화가 설정되지 않음' };
  const user = {
    name: profile.name,
    email: profile.email,
    phone: profile.phone.replace(/\D/g, ''),
    countryCode: '대한민국 (Republic of Korea) +82',
  };
  if (opt.isAffiliation) user.affiliation = profile.company || '개인';
  if (opt.isDepartment) user.department = profile.department || '없음';
  if (opt.isStafflevel) user.stafflevel = profile.job || '없음';
  for (const k of ['applicantEtc1', 'applicantEtc2', 'applicantEtc3', 'applicantEtc4']) {
    if (!opt[k]?.isUse) continue;
    const a = answerQuestion({ title: opt[k].title, kind: 'text', options: [], required: true }, ctx);
    if (a === null || a === SKIP) return { status: 'manual', reason: `답할 수 없는 필수 항목: "${opt[k].title}"` };
    user[k] = a;
  }

  // 티켓: 무료이고 남아 있는 것. 여러 개면 온라인·웨비나 이름을 우선.
  const bundles = await s.json(`${base}/bundles`);
  const groups = bundles.flatMap((b) => (b.group || []).map((g) => ({ ...g, bundleName: b.bundleName })))
    .filter((g) => !g.groupMoney && (g.groupLimit == null || g.groupCount < g.groupLimit));
  if (!groups.length) return { status: 'manual', reason: '신청 가능한 무료 티켓이 없음(마감)' };
  const g = groups.find((x) => /온라인|웨비나|online|zoom/i.test(x.groupName)) || groups[0];
  const selected = [{
    id: g.id, bundleId: g.bundleId ?? null, max: g.groupMaxCount ?? 0, title: g.groupName ?? '', amount: 0,
    left: g.groupLimit == null ? null : g.groupLimit - g.groupCount, isWaitingApplicant: false,
    isCoupon: g.isCoupon, isUsedCoupon: g.isUsedCoupon, couponAmount: g.couponAmount ?? 0, isAlmostDone: g.isAlmostDone,
    bundleName: g.bundleName ?? '', count: g.isRequired ? 1 : Math.max(1, g.groupMinCount ?? 1), minCount: g.isRequired ? null : g.groupMinCount ?? null, isRequired: g.isRequired,
  }];

  const surveys = await s.json(`${base}/surveys`);
  const filled = [];
  for (const sv of surveys) {
    const f = fillSurvey(sv, ctx);
    if (!f) return { status: 'manual', reason: `답할 수 없는 필수 질문: "${String(sv.title).slice(0, 40)}"` };
    filled.push(f);
  }
  if (dryRun) return { status: 'ready', method: 'eventus-guest', ticket: g.groupName, user, surveys: filled.map((x) => [x.title, x.shortAns || x.surveyItems?.find((i) => i.isChoice)?.title || '']) };

  const key = randomUUID();
  const fd = new FormData();
  fd.append('IdempotencyKey', key);
  fd.append('UserSelectedGroupsJson', JSON.stringify(selected));
  fd.append('UserDatumJson', JSON.stringify(user));
  fd.append('ApplicantSurveysJson', JSON.stringify(filled));
  if (infoRes.showMarketingAgree) fd.append('MarketingAgree', 'false');
  const step1 = await s.json(`${base}/applicantsavedatajson`, { method: 'POST', body: fd });
  if (!step1.success) return { status: step1.message === 'memberonly' ? 'manual' : 'failed', reason: step1.message === 'memberonly' ? '회원만 신청 가능' : `이벤터스 거절: ${step1.message}` };
  const step2 = await s.json(`${base}/applicantsavedata`, {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ idempotencyKey: key }),
  });
  if (!step2.success) return { status: step2.message === 'memberonly' ? 'manual' : 'failed', reason: step2.message === 'memberonly' ? '회원만 신청 가능' : `이벤터스 거절: ${step2.message}` };
  const t = step2.attendResultToken ? `&t=${encodeURIComponent(step2.attendResultToken)}` : '';
  return { status: 'registered', method: 'eventus-guest', confirmUrl: `https://event-us.kr/${ids.sub}/User/AttendResult/${ids.id}?id=${key}${t}`, ticket: g.groupName };
}
