/**
 * REST API (node:http, 의존성 0).
 *
 * 에그호스팅 라우트 프록시는 경로 접두사(/edu-collector)를 떼고 넘기므로 앱은 루트 기준으로 받는다.
 * 헬스체크가 / 로 들어오므로 / 는 항상 200 이어야 한다.
 */
import { createReadStream, existsSync } from 'node:fs';
import { createServer } from 'node:http';
import { join } from 'node:path';
import { fetchReplaySessions } from './collectors/replay.mjs';
import { logError } from './lib/util.mjs';
import { registerPending } from './register/index.mjs';
import { dayAgenda, listEvents, listMaterials, listRegistrations, listReplays, searchSessions } from './queries.mjs';

const VERSION = '0.1.0';

function send(res, status, body, headers = {}) {
  const json = JSON.stringify(body, null, 2);
  res.writeHead(status, {
    'content-type': 'application/json; charset=utf-8',
    'access-control-allow-origin': '*',
    'cache-control': 'no-cache',
    ...headers,
  });
  res.end(json);
}

function page(items, query) {
  const limit = Math.min(500, Math.max(1, Number(query.get('limit')) || 50));
  const offset = Math.max(0, Number(query.get('offset')) || 0);
  return { total: items.length, offset, limit, items: items.slice(offset, offset + limit) };
}

const replaySummary = ({ sessions, ...r }) => ({ ...r, sessionsLoaded: (sessions || []).length });

/**
 * 공개 응답용 강의 레코드. 신청 정보(reg — 신청 결과 링크·신청 방법 등)는 소유자 개인 정보라
 * 관리자 토큰이 있을 때만 내보낸다.
 */
const publicEvent = (e, admin) => {
  if (admin || !e) return e;
  const { reg, ...rest } = e;
  return rest;
};

export function createApi(config, store, jobs, telegram) {
  const base = config.publicBaseUrl;
  const authorized = (req) =>
    Boolean(config.adminToken) && (req.headers.authorization || '') === `Bearer ${config.adminToken}`;

  const routes = [
    ['GET', /^\/$/, () => ({
      service: 'edu-collector',
      version: VERSION,
      description: '무료 웨비나·온라인 강의 수집 → 텔레그램 알림, 발표자료 다운로드, 다시보기 안내',
      profileConfigured: Boolean(config.profile.email || config.profile.phone),
      telegram: { enabled: telegram.enabled, commands: telegram.enabled && config.telegram.commands, recipients: telegram.recipients().length },
      stats: store.stats(),
      schedule: { collectTimes: config.collectTimes, digestTimes: config.digestTimes, timezone: 'Asia/Seoul' },
      lastRun: store.meta.lastRun,
      endpoints: {
        'GET /health': '상태',
        'GET /api/events?status=open|past|all&scope=matched|all&source=dev-event|eventus|onoffmix&q=&tag=': '무료 온라인 강의(행사) 목록 — lectureStart·registerDue 포함',
        'GET /api/events/today': '오늘·내일 일정, 오늘 접수 마감',
        'GET /api/events/:id': '행사 상세',
        'GET /api/replays?year=&q=&tag=': '다시보기 행사 목록',
        'GET /api/replays/:slug': '다시보기 행사 + 세션(영상) 목록',
        'GET /api/sessions?q=': '다시보기 세션 검색',
        'GET /api/materials?q=&downloadable=1': '발표자료 목록',
        'GET /materials/:id': '발표자료 다운로드',
        'GET /api/profile': '신청용 기본 정보 (관리자)',
        'GET /api/registrations?status=registered|manual|failed|pending|all': '신청 현황 (관리자)',
        'POST /api/registrations/:id?status=registered|manual|pending': '신청 상태 변경 (관리자)',
        'POST /api/register?dryRun=1': '신청 대기 강의 자동 신청 지금 실행 (관리자, dryRun=1 이면 제출 없이 결과만)',
        'POST /api/collect': '즉시 수집 (Authorization: Bearer ADMIN_TOKEN)',
        'POST /api/telegram/test': '텔레그램 테스트 발송 (관리자)',
        'POST /api/digest': '정리 메시지 즉시 발송 (관리자)',
      },
      links: base ? { events: `${base}/api/events`, replays: `${base}/api/replays`, materials: `${base}/api/materials` } : undefined,
    })],
    ['GET', /^\/health$/, () => ({ ok: true, version: VERSION, node: process.version, uptimeSec: Math.round(process.uptime()) })],

    ['GET', /^\/api\/events\/today$/, (q, _m, req) => {
      const admin = authorized(req);
      const day = dayAgenda(store);
      return Object.fromEntries(Object.entries(day).map(([k, list]) => [k, list.map((e) => publicEvent(e, admin))]));
    }],
    ['GET', /^\/api\/events$/, (q, _m, req) => {
      const admin = authorized(req);
      const p = page(listEvents(store, {
        status: q.get('status') || 'open', scope: q.get('scope') || 'matched', q: q.get('q'), tag: q.get('tag'), source: q.get('source'),
      }), q);
      return { ...p, items: p.items.map((e) => publicEvent(e, admin)) };
    }],
    ['GET', /^\/api\/events\/([\w-]+)$/, (q, [id], req) => publicEvent(store.events[id], authorized(req)) || [404, { error: 'not found' }]],

    ['GET', /^\/api\/replays$/, (q) => {
      const p = page(listReplays(store, { year: q.get('year'), q: q.get('q'), tag: q.get('tag') }), q);
      return { ...p, items: p.items.map(replaySummary) };
    }],
    ['GET', /^\/api\/replays\/([\w.-]+)$/, async (q, [slug]) => {
      const r = store.replays[slug];
      if (!r) return [404, { error: 'not found' }];
      if (r.hasSessionFile && !r.sessionsFetchedAt) await fetchReplaySessions(store, config, r);
      const materials = listMaterials(store).filter((m) => m.sources.some((s) => s.replay === slug));
      return { ...r, materials };
    }],
    ['GET', /^\/api\/sessions$/, (q) => {
      const kw = (q.get('q') || '').trim();
      if (!kw) return [400, { error: 'q 가 필요합니다' }];
      const p = page(searchSessions(store, kw), q);
      return { ...p, items: p.items.map(({ r, s }) => ({ ...s, replay: { slug: r.slug, title: r.title, host: r.host, year: r.year } })) };
    }],

    ['GET', /^\/api\/materials$/, (q) => {
      const p = page(listMaterials(store, { q: q.get('q'), downloadable: q.get('downloadable') === '1' }), q);
      return { ...p, items: p.items.map((m) => ({ ...m, downloadUrl: m.file ? `${base}/materials/${m.id}` : null })) };
    }],

    ['GET', /^\/api\/profile$/, (q, _m, req) => (authorized(req) ? config.profile : [401, { error: 'unauthorized' }])],
    ['POST', /^\/api\/collect$/, (q, _m, req) => {
      if (!authorized(req)) return [401, { error: 'unauthorized' }];
      jobs.runAll('api').catch((e) => logError('api:collect', e));
      return [202, { accepted: true, message: '수집을 시작했습니다. 결과는 GET / 의 lastRun 에서 확인하세요.' }];
    }],
    ['POST', /^\/api\/digest$/, async (q, _m, req) => {
      if (!authorized(req)) return [401, { error: 'unauthorized' }];
      return await jobs.sendDailyDigest();
    }],
    ['POST', /^\/api\/register$/, async (q, _m, req) => {
      if (!authorized(req)) return [401, { error: 'unauthorized' }];
      jobs.queueRegistrations();
      return registerPending(store, config, { dryRun: q.get('dryRun') === '1' });
    }],
    ['GET', /^\/api\/registrations$/, (q, _m, req) => {
      if (!authorized(req)) return [401, { error: 'unauthorized' }];
      return page(listRegistrations(store, { status: q.get('status') || 'pending' }), q);
    }],
    ['POST', /^\/api\/registrations\/([^/]+)$/, async (q, [id], req) => {
      if (!authorized(req)) return [401, { error: 'unauthorized' }];
      const e = jobs.setRegistration(decodeURIComponent(id), q.get('status') || 'done');
      return e ? { id: e.id, title: e.title, reg: e.reg } : [404, { error: 'not found 또는 잘못된 status(pending|done|skipped)' }];
    }],
    ['POST', /^\/api\/telegram\/test$/, async (q, _m, req) => {
      if (!authorized(req)) return [401, { error: 'unauthorized' }];
      if (!telegram.enabled) return [400, { error: 'TELEGRAM_BOT_TOKEN 이 설정되지 않았습니다' }];
      const sent = await telegram.broadcast('✅ edu-collector 텔레그램 연결 테스트입니다.');
      return { sent, recipients: telegram.recipients().length };
    }],
  ];

  function serveMaterial(req, res, id) {
    const m = store.materials[id];
    if (!m) return send(res, 404, { error: 'not found' });
    const path = m.file ? join(store.materialsDir, m.file) : null;
    if (!path || !existsSync(path)) {
      res.writeHead(302, { location: m.originUrl }).end();
      return;
    }
    res.writeHead(200, {
      'content-type': m.contentType || 'application/octet-stream',
      'content-length': m.size,
      'content-disposition': `attachment; filename*=UTF-8''${encodeURIComponent(m.filename || m.file)}`,
      'x-content-type-options': 'nosniff',
    });
    if (req.method === 'HEAD') return res.end();
    createReadStream(path).pipe(res);
  }

  return createServer(async (req, res) => {
    try {
      const url = new URL(req.url || '/', 'http://local');
      const path = url.pathname.replace(/\/+$/, '') || '/';
      if (req.method === 'OPTIONS') {
        res.writeHead(204, {
          'access-control-allow-origin': '*',
          'access-control-allow-methods': 'GET, POST, OPTIONS',
          'access-control-allow-headers': 'authorization, content-type',
        }).end();
        return;
      }
      const mat = path.match(/^\/materials\/([\w-]+)$/);
      if (mat && (req.method === 'GET' || req.method === 'HEAD')) return serveMaterial(req, res, mat[1]);

      const method = req.method === 'HEAD' ? 'GET' : req.method;
      for (const [m, re, handler] of routes) {
        if (m !== method) continue;
        const match = path.match(re);
        if (!match) continue;
        const out = await handler(url.searchParams, match.slice(1), req);
        if (Array.isArray(out)) return send(res, out[0], out[1]);
        return send(res, 200, out);
      }
      send(res, 404, { error: 'not found', hint: 'GET / 에서 엔드포인트 목록을 확인하세요' });
    } catch (err) {
      logError('api', err);
      if (!res.headersSent) send(res, 500, { error: 'internal error' });
      else res.end();
    }
  });
}
