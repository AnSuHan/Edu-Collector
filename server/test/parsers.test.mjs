import assert from 'node:assert/strict';
import { test } from 'node:test';
import { matchesFilter, parseDateRange, parseDevEvent } from '../src/collectors/dev-event.mjs';
import { classifyLink, extractMaterialLinks } from '../src/collectors/materials.mjs';
import { parseReplayEvent, parseReplayReadme, splitRow, youtubeId } from '../src/collectors/replay.mjs';
import { parseEnv } from '../src/config.mjs';
import { splitMessage } from '../src/notify/telegram.mjs';

const DEV_EVENT = `
## 다시보기 🎥
- __[무시](https://x.test/ignore)__

## \`26년 12월\`
- __[Google Cloud Fundamentals: Vertex AI](https://www.megazonesoft.com/gcp)__
  - 분류: \`온라인\`, \`무료\`, \`세미나\`, \`AI\`
  - 주최: 메가존소프트
  - 일시: 12. 05(토) 13:00 ~ 12. 05(토) 15:00
- __[AI와 함께 [스위프 앱 8기]](https://event-us.kr/swypim/event/140684)__
  - 분류: \`오프라인\`, \`온라인\`, \`유료\`, \`모임\`
  - 주최: 스위프
  - 접수: 11. 20(금) ~ 12. 06(일) 23:30

## \`27년 01월\`
- __[월간 해커톤](https://daker.ai/h)__
  - 분류: \`온라인\`, \`무료\`, \`대회\`
  - 주최: 데이콘
  - 접수: 12. 02(수) 10:00 ~ 01. 04(월) 10:00

## 지난 행사 기록
- __[옛날](https://x.test/old)__
`;

test('Dev-Event README 파싱', () => {
  const events = parseDevEvent(DEV_EVENT);
  assert.equal(events.length, 3);
  const [a, b, c] = events;
  assert.equal(a.title, 'Google Cloud Fundamentals: Vertex AI');
  assert.deepEqual(a.tags, ['온라인', '무료', '세미나', 'AI']);
  assert.equal(a.host, '메가존소프트');
  assert.equal(a.dateKind, '일시');
  assert.equal(a.start, '2026-12-05T13:00:00+09:00');
  assert.equal(a.end, '2026-12-05T15:00:00+09:00');
  assert.equal(b.title, 'AI와 함께 [스위프 앱 8기]');
  assert.equal(b.start, '2026-11-20T00:00:00+09:00');
  assert.equal(b.end, '2026-12-06T23:30:00+09:00');
  // 27년 01월 섹션의 12월 날짜는 2026년
  assert.equal(c.start, '2026-12-02T10:00:00+09:00');
  assert.equal(c.end, '2027-01-04T10:00:00+09:00');
});

test('연도 넘어가는 날짜(12월 섹션의 1월)', () => {
  assert.deepEqual(parseDateRange('01. 03(일)', 2026, 12), {
    start: '2027-01-03T00:00:00+09:00',
    end: '2027-01-03T23:59:00+09:00',
  });
});

test('무료·온라인 필터', () => {
  const cfg = { requireTags: ['무료', '온라인'], excludeTags: ['대회', '유료'] };
  const [a, b, c] = parseDevEvent(DEV_EVENT);
  assert.equal(matchesFilter(a, cfg), true);
  assert.equal(matchesFilter(b, cfg), false); // 유료
  assert.equal(matchesFilter(c, cfg), false); // 대회
  assert.equal(matchesFilter({ tags: ['온라인(줌)', '무료'] }, cfg), true);
});

const REPLAY_README = `
## 2026년

| 행사 | 다시보기 | 세션 | 분류 | 주최 | 일시 |
|---|---|---|---|---|---|
| GUARDIANS 26 | [유튜브](https://www.youtube.com/playlist?list=PLa) | [7개 보기](./events/2026-guardians.md) | \`보안\` | 토스 | 11. 06 |
| [if(kakao)26](https://if.kakao.com/2026) | [Keynote](https://www.youtube.com/playlist?list=PLb) · [Day 1](https://www.youtube.com/playlist?list=PLc) | [56개 보기](./events/2026-ifkakao.md) | \`기술일반\` | 카카오 | 10. 13 ~ 14 |
| 세션없음 \\| 행사 | [유튜브](https://youtu.be/abc) | - | \`AI\` | 누군가 | - |

## 2025년
`;

test('Dev-Event-Replay README 파싱', () => {
  const rows = parseReplayReadme(REPLAY_README);
  assert.equal(rows.length, 3);
  assert.equal(rows[0].slug, '2026-guardians');
  assert.equal(rows[0].sessionCount, 7);
  assert.equal(rows[1].title, 'if(kakao)26');
  assert.equal(rows[1].pageUrl, 'https://if.kakao.com/2026');
  assert.equal(rows[1].playlists.length, 2);
  assert.equal(rows[2].title, '세션없음 | 행사');
  assert.equal(rows[2].hasSessionFile, false);
  assert.equal(rows[2].date, '');
});

test('Replay 행사 세션 표 파싱(트랙 열 유무)', () => {
  const md = `# x\n\n| 세션 | 발표자 | 트랙 | 길이 |\n|---|---|---|---|\n| [제목 \\| 부제](https://www.youtube.com/watch?v=8jKyaSdM74Y) | 홍길동 | Day 1 | 36분 |\n| [둘](https://www.youtube.com/watch?v=QMYWRoIlJqs) |  | Keynote | 1시간 |\n`;
  const s = parseReplayEvent(md);
  assert.equal(s.length, 2);
  assert.equal(s[0].title, '제목 | 부제');
  assert.equal(s[0].videoId, '8jKyaSdM74Y');
  assert.equal(s[0].speakers, '홍길동');
  assert.equal(s[0].track, 'Day 1');
  assert.equal(s[1].duration, '1시간');
});

test('splitRow / youtubeId', () => {
  assert.deepEqual(splitRow('| a | b \\| c | d |'), ['a', 'b | c', 'd']);
  assert.equal(youtubeId('https://youtu.be/-nQFirx1oMw'), '-nQFirx1oMw');
  assert.equal(youtubeId('https://www.youtube.com/playlist?list=PL'), null);
});

test('발표자료 링크 분류', () => {
  assert.equal(classifyLink('https://speakerdeck.com/user/my-talk').kind, 'speakerdeck');
  assert.equal(classifyLink('https://docs.google.com/presentation/d/1AbCdEfGhIjKlMnOpQrStUvWxYz/edit#slide=1').kind, 'gslides');
  assert.equal(classifyLink('https://example.com/files/deck.pdf').kind, 'file');
  assert.equal(classifyLink('https://example.com/files/deck.PPTX?x=1').kind, 'file');
  assert.equal(classifyLink('https://www.slideshare.net/user/talk').kind, 'slideshare');
  assert.equal(classifyLink('https://github.com/u/r/blob/main/slides.pdf').downloadUrl, 'https://github.com/u/r/blob/main/slides.pdf?raw=1');
  assert.equal(classifyLink('https://example.com/blog'), null);
  // strict: 단서 없는 PDF(약관 등)는 제외
  assert.equal(classifyLink('https://example.com/privacy.pdf', { strict: true }), null);
  assert.equal(classifyLink('https://example.com/session1_slides.pdf', { strict: true }).kind, 'file');
});

test('설명란에서 링크 추출', () => {
  const desc = '발표자료: https://speakerdeck.com/a/b.\n블로그 https://tech.example.com/post\n슬라이드 (https://example.com/x.pdf)';
  const links = extractMaterialLinks(desc);
  assert.deepEqual(links.map((l) => l.url), ['https://speakerdeck.com/a/b', 'https://example.com/x.pdf']);
});

test('.env 파싱', () => {
  assert.deepEqual(parseEnv('# c\nA=1\nexport B="x y"\nC=z # note\nbad line\n'), { A: '1', B: 'x y', C: 'z' });
});

test('긴 메시지 분할', () => {
  const text = Array.from({ length: 100 }, (_, i) => `문단 ${i} `.repeat(10)).join('\n\n');
  const chunks = splitMessage(text);
  assert.ok(chunks.length > 1);
  assert.ok(chunks.every((c) => c.length <= 3900));
});

test('신청용 정보 문구', async () => {
  const { signupHint, profileMessage } = await import('../src/notify/messages.mjs');
  assert.equal(signupHint({}), '');
  assert.equal(signupHint({ email: 'a@b.c', phone: '010' }), '📝 신청용: <code>a@b.c</code> · <code>010</code>');
  assert.match(profileMessage({ email: 'a@b.c' }), /이메일: <code>a@b\.c<\/code>/);
});

test('소유자에게만 신청용 정보를 붙인다', async () => {
  const { Telegram } = await import('../src/notify/telegram.mjs');
  const store = { subscribers: { 222: {} }, save() {} };
  const tg = new Telegram({ telegram: { token: 'x', chatIds: ['111'], allowedChatIds: [] } }, store);
  const sent = [];
  tg.send = async (chatId, html) => { sent.push([chatId, html]); };
  await tg.broadcast('본문', { ownerSuffix: '비밀' });
  assert.deepEqual(sent, [['111', '본문\n\n비밀'], ['222', '본문']]);
});

test('강의가 아닌 모집·선발 공고는 제외', async () => {
  const { loadConfig } = await import('../src/config.mjs');
  const cfg = loadConfig();
  const ev = (title, tags) => ({ title, tags });
  assert.equal(matchesFilter(ev('[잇츠맨 웨비나] PostgreSQL for the Enterprise', ['온라인', '무료', '세미나']), cfg), true);
  assert.equal(matchesFilter(ev('AAIF Daegu: AI Agent Show & Tell', ['온라인', '무료', '모임']), cfg), true);
  assert.equal(matchesFilter(ev('2027 KRAFTON AI FELLOWSHIP PROGRAM', ['온라인', '오프라인', '무료', '교육']), cfg), false);
  assert.equal(matchesFilter(ev('창업천재단 2027 BATCH 공개 오디션', ['온라인', '무료', '교육']), cfg), false);
  assert.equal(matchesFilter(ev('AI 기본기 무료 특강', ['온라인', '무료', '교육']), cfg), true);
  assert.equal(matchesFilter(ev('유형 없는 행사', ['온라인', '무료', 'AI']), cfg), false);
});
