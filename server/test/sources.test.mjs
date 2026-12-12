import assert from 'node:assert/strict';
import { test } from 'node:test';
import { times } from '../src/config.mjs';
import { toEvent } from '../src/collectors/eventus.mjs';
import { fromJsonLd, fromText } from '../src/collectors/lecture-time.mjs';
import { isWanted, parseOnoffmixDate, parseOnoffmixDetail, parseOnoffmixList } from '../src/collectors/onoffmix.mjs';
import { buildKeywordRegex, canonicalKey, deadlineOf, upsertEvent } from '../src/events.mjs';
import { Jobs } from '../src/jobs.mjs';
import { dailyDigestMessage, registrationKeyboard } from '../src/notify/messages.mjs';
import { answerQuestion, SKIP } from '../src/register/answer.mjs';
import { externalApplyUrl } from '../src/register/eventus.mjs';
import { parseGoogleForm, planGoogleForm } from '../src/register/google-form.mjs';

const cfg = {
  itKeywords: ['AI', '개발', '클라우드', 'IT'],
  excludeTitle: '모집|부트캠프',
  eventus: { categories: ['IT/프로그래밍'], eventTypes: ['강연/세미나'] },
  onoffmix: { keywords: ['웨비나'], maxPages: 1 },
};

test('일정 시각 파싱', () => {
  assert.deepEqual(times('0:00, 7:30,25:00,abc, 07'), ['00:00', '07:30', '07:00']);
});

test('온오프믹스 날짜·목록·상세', () => {
  assert.deepEqual(parseOnoffmixDate('2026.12.16 (수) 14:00 ~ 15:30'), { start: '2026-12-16T05:00:00.000Z', end: '2026-12-16T06:30:00.000Z' });
  assert.equal(parseOnoffmixDate('2026.12.14 (월) 13:00 ~ 2026.12.16 (수) 16:30').end, '2026-12-16T07:30:00.000Z');
  const li = `<li><a href='/event/354515'><h5 class='title' title='AI 에이전트 개발 웨비나'></h5>
    <span class='category_type'>강연/세미나</span><div class='list_date_place'><span class='date'>2026.12.16 (수) 14:00 ~ 15:30</span>
    <span class='place'>온라인</span></div><span class='payment_type free'>무료</span></a></li>`;
  const [it] = parseOnoffmixList(`<ul>${li}<li><a href='https://ad'>광고</a></li></ul>`);
  assert.equal(it.no, '354515');
  assert.equal(it.place, '온라인');
  assert.ok(isWanted(it, cfg, buildKeywordRegex(cfg.itKeywords)));
  assert.ok(!isWanted({ ...it, place: '서울 강남구' }, cfg, buildKeywordRegex(cfg.itKeywords)));
  assert.ok(!isWanted({ ...it, title: '부동산 투자 웨비나' }, cfg, buildKeywordRegex(cfg.itKeywords)));
  const d = parseOnoffmixDetail('<script type="application/ld+json">{"@type":"Event","startDate":"2026-12-16T14:00:00+09:00","endDate":"2026-12-16T15:30:00+09:00","organizer":{"name":"잇츠맨"}}</script><span class="etc_group date">2026.12.15 (화) 00:00 까지 신청가능</span>');
  assert.deepEqual(d, { lectureStart: '2026-12-16T05:00:00.000Z', lectureEnd: '2026-12-16T06:30:00.000Z', host: '잇츠맨', registerDue: '2026-12-14T15:00:00.000Z' });
});

test('IT 키워드: 짧은 영문 약어는 단어 경계', () => {
  const re = buildKeywordRegex(['IT', 'AI']);
  assert.ok(re.test('IT 트렌드'));
  assert.ok(!re.test('Digital Marketing summit'));
  assert.ok(re.test('생성형AI 활용'));
});

test('이벤터스 검색 결과 → 강의', () => {
  const r = (o) => Object.fromEntries(Object.entries(o).map(([k, v]) => [k, { raw: v }]));
  const base = { id: '141669', subdomain: 'theori', title: '해킹 비용이 0에 수렴할 때', event_type: '강연/세미나', category: 'IT/프로그래밍',
    start_date: '2026-12-09T10:00:00Z', close_date: '2026-12-09T11:30:00Z', register_due_date: '2026-12-09T07:00:00Z', reception_type: 'eventus', app_title: 'Theori', tags: ['보안'] };
  const ev = toEvent(r(base), cfg);
  assert.equal(ev.url, 'https://event-us.kr/theori/event/141669');
  assert.equal(ev.lectureStart, '2026-12-09T10:00:00.000Z');
  assert.equal(ev.registerDue, '2026-12-09T07:00:00.000Z');
  assert.equal(toEvent(r({ ...base, category: '마케팅', title: '브랜드 전략' }), cfg), null);
  assert.ok(toEvent(r({ ...base, category: '마케팅', title: 'AI 마케팅 자동화' }), cfg));
  assert.equal(toEvent(r({ ...base, close_date: '2027-01-30T00:00:00Z' }), cfg), null, '장기 과정 제외');
});

test('행사 페이지에서 강의 일시 읽기', () => {
  assert.equal(fromJsonLd('<script type="application/ld+json">{"@graph":[{"@type":"BusinessEvent","startDate":"2026-12-10T14:00:00+09:00"}]}</script>').lectureStart, '2026-12-10T05:00:00.000Z');
  const t = fromText('<p>게시일 2026.11.01</p><p>일시: 2026년 12월 10일(목) 오후 2시 ~ 4시</p>', { notBefore: '2026-12-09T14:59:00Z', year: 2026 });
  assert.equal(t.lectureStart, '2026-12-10T05:00:00.000Z');
  assert.equal(t.lectureEnd, '2026-12-10T07:00:00.000Z');
});

test('출처가 달라도 같은 행사는 합친다', () => {
  const store = { events: {}, save() {} };
  const a = upsertEvent(store, { source: 'dev-event', id: 'abc', title: '해킹 비용이 0에 수렴할 때', url: 'https://event-us.kr/theori/event/141669', tags: [], registerDue: '2026-12-09T09:00:00Z', matched: true });
  const b = upsertEvent(store, { source: 'eventus', title: '해킹 비용이 0에 수렴할 때', url: 'https://event-us.kr/theori/event/141669?utm=x', tags: [], lectureStart: '2026-12-09T10:00:00Z', matched: true });
  assert.ok(a);
  assert.equal(b, null);
  assert.equal(Object.keys(store.events).length, 1);
  assert.equal(store.events.abc.lectureStart, '2026-12-09T10:00:00Z');
  assert.deepEqual(store.events.abc.sources, ['dev-event', 'eventus']);
  assert.equal(canonicalKey('https://www.onoffmix.com/event/1?x'), 'onoffmix:1');
  assert.equal(deadlineOf(store.events.abc), '2026-12-09T09:00:00.000Z');
});

test('대기열 등록·정해진 시각 실행은 하루 한 번', () => {
  const store = { events: {}, replays: {}, materials: {}, meta: { bootstrapped: {} }, save() {} };
  const jobs = new Jobs({ collectTimes: ['00:00'], digestTimes: ['07:00'], profile: {} }, store, {});
  const soon = new Date(Date.now() + 86400e3).toISOString();
  store.events.x = { id: 'x', title: 't', url: 'u', tags: [], matched: true, lectureStart: soon, registerDue: soon };
  store.events.y = { id: 'y', title: 'old', url: 'u2', tags: [], matched: true, lectureStart: '2020-01-01T00:00:00Z' };
  assert.equal(jobs.queueRegistrations(), 1);
  assert.equal(store.events.x.reg.status, 'pending');
  assert.equal(jobs.queueRegistrations(), 0);
  const at = (hhmm) => new Date(`2026-12-09T${hhmm}:00+09:00`);
  assert.equal(jobs.due('digest', ['07:00'], at('06:59')), null);
  assert.ok(jobs.due('digest', ['07:00'], at('07:00')));
  assert.equal(jobs.due('digest', ['07:00'], at('07:10')), null, '같은 날 두 번 안 보냄');
  assert.equal(jobs.due('collect', ['00:00'], at('00:40')), null, '30분 지나면 건너뜀');
  assert.equal(jobs.setRegistration('x', 'done').reg.status, 'done');
  assert.deepEqual(registrationKeyboard(store.events.x).inline_keyboard[1][0].callback_data, 'r:p:x');
});

test('정리 메시지: 소유자에게만 자동 신청 결과', () => {
  const ev = { id: 'm', title: '주최사 웨비나', url: 'https://x.com/e', tags: [], registerDue: '2026-12-10T03:00:00Z', reg: { status: 'manual', reason: '주최사 사이트(x.com)에서 신청', applyUrl: 'https://x.com/apply' } };
  const done = { id: 'r', title: '이벤터스 웨비나', url: 'https://event-us.kr/a/event/1', tags: [], lectureStart: '2026-12-09T10:00:00Z', reg: { status: 'registered', confirmUrl: 'https://event-us.kr/a/User/AttendResult/1?id=k' } };
  const data = { dateLabel: '12.09(수)', agenda: { today: [], tomorrow: [], closing: [] }, newEvents: [], registered: [done], manual: [ev], failed: [], replays: [], materials: [], profileHint: '📝 신청용: x' };
  const owner = dailyDigestMessage({}, data, { owner: true });
  const other = dailyDigestMessage({}, data, { owner: false });
  assert.match(owner, /자동 신청 완료 1건/);
  assert.match(owner, /직접 신청 필요 1건/);
  assert.match(owner, /https:\/\/x\.com\/apply/);
  assert.match(owner, /신청 내역/);
  assert.doesNotMatch(other, /신청용|자동 신청|직접 신청/);
  assert.match(other, /새 소식이 없습니다/);
});

test('신청서 자동 답변: 확실한 것만 답하고 나머지는 직접 신청', () => {
  const ctx = { profile: { name: '안수한', email: 'a@b.c', phone: '010-1234-5678' }, sourceLabel: '이벤터스' };
  const q = (title, kind = 'text', options = [], required = true) => answerQuestion({ title, kind, options, required }, ctx);
  assert.equal(q('성함을 입력해 주세요.'), '안수한');
  assert.equal(q('휴대폰 번호 (-제외, 숫자만 입력)'), '01012345678');
  assert.equal(q('이메일 주소'), 'a@b.c');
  assert.equal(q('소속'), '개인');
  assert.equal(q('[필수] 개인정보 수집 및 이용 동의', 'radio', ['동의합니다.', '동의하지 않습니다.']), '동의합니다.');
  assert.equal(q('마케팅 정보 수신 동의', 'radio', ['동의합니다.', '동의하지 않습니다.']), '동의하지 않습니다.');
  assert.equal(q('마케팅 정보 수신 동의', 'checkbox', ['동의'], false), SKIP);
  assert.equal(q('참여방법', 'radio', ['오프라인(30명)', '온라인']), '온라인');
  assert.equal(q('연사님께 궁금한 점', 'paragraph'), '없습니다.');
  assert.equal(q('생년월일'), null);
  assert.equal(q('경력 단절 기간은 어떻게 되십니까?', 'radio', ['1년 미만', '7년 이상']), null);
  assert.equal(q('(선택) 동반인 성함', 'text', [], false), SKIP);
});

test('구글폼 파싱·답변 계획', () => {
  const data = [null, [null, [
    [1, '성명', null, 0, [[111, null, 1]]],
    [2, '연락처', null, 0, [[222, null, 1]]],
    [3, '개인정보 수집 동의', null, 2, [[333, [['동의'], ['비동의']], 1]]],
    [4, '현재 직업', null, 2, [[444, [['대학생'], ['직장인']], 0]]],
  ], null, null, null, null, null, null, '폼']];
  const html = `<script>var FB_PUBLIC_LOAD_DATA_ = ${JSON.stringify(data)};</script><input name="fbzx" value="z">`;
  const form = parseGoogleForm(html, 'https://docs.google.com/forms/d/e/ID/viewform');
  assert.equal(form.formUrl, 'https://docs.google.com/forms/d/e/ID');
  const ctx = { profile: { name: '안수한', email: 'a@b.c', phone: '010-1234-5678' } };
  const plan = planGoogleForm(form, ctx);
  assert.ok(plan.ok);
  assert.equal(plan.params.get('entry.111'), '안수한');
  assert.equal(plan.params.get('entry.333'), '동의');
  assert.equal(plan.params.has('entry.444'), false, '선택 질문은 건너뜀');
  data[1][1][3][4][0][2] = 1; // 직업을 필수로
  const plan2 = planGoogleForm(parseGoogleForm(`<script>var FB_PUBLIC_LOAD_DATA_ = ${JSON.stringify(data)};</script>`, 'https://docs.google.com/forms/d/e/ID/viewform'), ctx);
  assert.equal(plan2.ok, false);
  assert.match(plan2.reason, /현재 직업/);
});

test('이벤터스 외부 신청 링크 추출', () => {
  const html = '<a href="https://event-us.kr/x">x</a><ev-button data-mp="add_to_cart" href="https://chontv.com/apply/1?a=1&amp;b=2" target="_blank"><span>신청하기(외부)</span>';
  assert.equal(externalApplyUrl(html), 'https://chontv.com/apply/1?a=1&b=2');
  assert.equal(externalApplyUrl('<span>신청하기</span>'), null);
});

test('제목이 조금 달라도 강의 시각이 같으면 같은 행사', () => {
  const store = { events: {}, save() {} };
  const t = '2026-12-10T05:00:00.000Z';
  upsertEvent(store, { source: 'dev-event', id: 'a', title: '[잇츠맨 웨비나] 텔레메트리 기반 수집부터 AI 연계까지, 실제 구축 사례', url: 'https://onoffmix.com/event/353826', tags: [], lectureStart: t, matched: true });
  assert.equal(upsertEvent(store, { source: 'eventus', title: '텔레메트리 기반 수집부터 AI 연계까지, 실제 구축 사례로 보는 인프라 장애 대응', url: 'https://event-us.kr/x/event/1', tags: [], lectureStart: t, matched: true }), null);
  assert.ok(upsertEvent(store, { source: 'eventus', title: '전혀 다른 강의 제목입니다 정말로', url: 'https://event-us.kr/x/event/2', tags: [], lectureStart: t, matched: true }));
});
