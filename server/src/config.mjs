/**
 * 설정. 환경변수(.env 포함)에서 읽는다.
 *
 * .env 는 dotenv 없이 직접 읽는다(의존성 0 유지). 이미 설정된 환경변수는 덮어쓰지 않는다.
 * 에그호스팅은 앱 폴더(<앱>/.env)에 두고, 코드는 <앱>/blue|green 에서 실행되므로
 * 실행 폴더와 그 상위 폴더를 모두 살핀다.
 */
import { existsSync, readFileSync } from 'node:fs';
import { basename, dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

export const APP_DIR = resolve(dirname(fileURLToPath(import.meta.url)), '..');

/** 블루그린 슬롯(blue/green) 안에서 돌고 있으면 슬롯 바깥(앱 폴더)을 돌려준다. */
const SLOT_PARENT = ['blue', 'green'].includes(basename(APP_DIR)) ? resolve(APP_DIR, '..') : APP_DIR;

export function parseEnv(text) {
  const out = {};
  for (const raw of text.split(/\r?\n/)) {
    const line = raw.trim();
    if (!line || line.startsWith('#')) continue;
    const m = line.match(/^(?:export\s+)?([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)$/);
    if (!m) continue;
    let value = m[2];
    if (/^(['"]).*\1$/.test(value)) value = value.slice(1, -1);
    else value = value.replace(/\s+#.*$/, '');
    out[m[1]] = value;
  }
  return out;
}

function loadEnvFiles() {
  const candidates = [
    process.env.ENV_FILE,
    resolve(process.cwd(), '.env'),
    resolve(APP_DIR, '.env'),
    resolve(SLOT_PARENT, '.env'),
  ].filter(Boolean);
  const loaded = [];
  for (const file of [...new Set(candidates)]) {
    if (!existsSync(file)) continue;
    const vars = parseEnv(readFileSync(file, 'utf8'));
    for (const [k, v] of Object.entries(vars)) {
      if (process.env[k] === undefined) process.env[k] = v;
    }
    loaded.push(file);
  }
  return loaded;
}

const list = (v) => (v || '').split(',').map((s) => s.trim()).filter(Boolean);
const int = (v, d) => (Number.isFinite(Number(v)) && v !== '' && v !== undefined ? Number(v) : d);
const bool = (v, d) => (v === undefined || v === '' ? d : /^(1|true|yes|on)$/i.test(v));

/** '00:00, 7:30' → ['00:00', '07:30']. 잘못된 값은 버린다. */
export function times(v) {
  return list(v)
    .map((t) => t.match(/^(\d{1,2}):?(\d{2})?$/))
    .filter((m) => m && Number(m[1]) < 24 && Number(m[2] || 0) < 60)
    .map((m) => `${m[1].padStart(2, '0')}:${(m[2] || '00').padStart(2, '0')}`);
}

/** 예전 설정(DIGEST_HOUR_KST=9) 호환. */
const legacyHour = (h) => (h !== undefined && h !== '' ? `${String(h).padStart(2, '0')}:00` : undefined);

export function loadConfig() {
  const envFiles = loadEnvFiles();
  const e = process.env;
  return {
    envFiles,
    port: int(e.PORT, 8080),
    host: e.HOST || '0.0.0.0',
    dataDir: resolve(e.DATA_DIR || resolve(SLOT_PARENT, 'data')),
    publicBaseUrl: (e.PUBLIC_BASE_URL || '').replace(/\/+$/, ''),
    adminToken: e.ADMIN_TOKEN || '',

    // 일정(KST, HH:MM, 쉼표로 여러 개). 수집 시각에 새 강의를 모아 신청 대기열에 등록하고,
    // 정리 시각에 텔레그램으로 한 번에 정리해 보낸다.
    collectTimes: times(e.COLLECT_TIMES ?? e.COLLECT_TIME ?? '00:00'),
    digestTimes: times(e.DIGEST_TIMES ?? e.DIGEST_TIME ?? legacyHour(e.DIGEST_HOUR_KST) ?? '07:00'),
    // 0 이면 끔. 켜면 위 시각과 별개로 N분마다 추가 수집한다.
    collectIntervalMin: int(e.COLLECT_INTERVAL_MIN, 0),
    collectOnStart: bool(e.COLLECT_ON_START, true),
    // true 면 새 강의·다시보기·발표자료를 수집 즉시 알린다. 기본은 정리 시각에 모아서.
    notifyInstant: bool(e.NOTIFY_INSTANT, false),

    // IT 분야 판별 키워드(이벤터스 IT 외 분야·온오프믹스에 적용).
    itKeywords: list(e.IT_KEYWORDS ?? 'AI,인공지능,LLM,GPT,생성형,에이전트,Agent,머신러닝,딥러닝,개발,개발자,프로그래밍,코딩,바이브코딩,클라우드,AWS,Azure,GCP,쿠버네티스,Kubernetes,DevOps,데이터,DB,데이터베이스,보안,해킹,백엔드,프론트엔드,API,오픈소스,파이썬,Python,자바,Java,SW,소프트웨어,IT,AX,DX,디지털전환,자동화,SaaS,MCP,Claude,Copilot'),

    eventus: {
      // 이벤터스 회원 계정(가입한 이메일·비밀번호). 아직 신청에는 쓰지 않고, 회원 신청 기능이 붙으면 쓴다.
      email: e.EVENTUS_EMAIL || '',
      password: e.EVENTUS_PASSWORD || '',
      enabled: bool(e.EVENTUS_ENABLED, true),
      // 이벤터스 분야 중 그대로 받을 분야. 그 밖의 분야는 제목·태그에 IT 키워드가 있을 때만.
      categories: list(e.EVENTUS_CATEGORIES ?? 'IT/프로그래밍,과학기술'),
      eventTypes: list(e.EVENTUS_EVENT_TYPES ?? '강연/세미나,모임/커뮤니티,워크샵/클리닉'),
    },
    onoffmix: {
      enabled: bool(e.ONOFFMIX_ENABLED, true),
      // 제목 검색어. 장소가 '온라인'(또는 미정인데 제목에 온라인·웨비나)인 무료 행사만 받는다.
      keywords: list(e.ONOFFMIX_KEYWORDS ?? '웨비나,온라인,세미나,특강,AI,개발,클라우드,데이터'),
      maxPages: int(e.ONOFFMIX_MAX_PAGES, 2),
    },
    // 강의 일시를 모르는 행사(주로 Dev-Event '접수' 항목)의 페이지를 읽어 일시를 채운다.
    lectureTimeLookup: bool(e.LECTURE_TIME_LOOKUP, true),

    // 행사 필터: requireTags 는 모두 있어야 하고, excludeTags 중 하나라도 있으면 제외.
    // '온라인' 은 '온라인(…)' 같은 변형도 일치로 본다(접두 일치).
    requireTags: list(e.EVENT_REQUIRE_TAGS ?? '무료,온라인'),
    excludeTags: list(e.EVENT_EXCLUDE_TAGS ?? '대회,유료'),
    // 행사 유형: 이 중 하나는 있어야 한다(비우면 검사 안 함).
    typeTags: list(e.EVENT_TYPE_TAGS ?? '세미나,모임,교육'),
    // 제목에 이 단어가 있으면 강의가 아닌 모집·선발 공고로 보고 제외(정규식, 대소문자 무시).
    // Dev-Event 의 '교육' 분류에는 펠로십·창업 기수 모집 같은 장기 프로그램도 섞여 있다.
    excludeTitle: e.EVENT_EXCLUDE_TITLE ?? '모집|오디션|선발|펠로우?십|fellowship|부트캠프|bootcamp|batch|기수|해커톤|공모전|찾습니다|스터디원|자동매매|주식|코인|재테크|투자|부동산|속기|유튜버|수익화|부업|창업',

    // 다시보기: 최근 N년치 행사의 세션 목록을 미리 받아 둔다(그 이전은 요청 시 받음).
    replayPrefetchYears: int(e.REPLAY_PREFETCH_YEARS, 2),

    materials: {
      enabled: bool(e.MATERIALS_ENABLED, true),
      scanPerRun: int(e.MATERIALS_SCAN_PER_RUN, 60),
      requestDelayMs: int(e.MATERIALS_REQUEST_DELAY_MS, 1500),
      maxFileMb: int(e.MATERIALS_MAX_FILE_MB, 60),
      maxTotalMb: int(e.MATERIALS_MAX_TOTAL_MB, 1000),
    },

    // 강의 신청 때 쓰는 기본 개인정보. 소유자(TELEGRAM_CHAT_IDS)에게 가는 메시지와
    // /profile 명령, 관리자 API 에만 나오고 공개 API·다른 구독자에게는 나가지 않는다.
    profile: {
      name: e.PROFILE_NAME || '',
      email: e.PROFILE_EMAIL || '',
      phone: e.PROFILE_PHONE || '',
      // 비우면 소속은 '개인', 부서·직함은 '없음'으로 답한다(이벤터스 신청서 등).
      company: e.PROFILE_COMPANY || '',
      department: e.PROFILE_DEPARTMENT || '',
      job: e.PROFILE_JOB || '',
    },

    // 수집 시각에 신청 대기 강의를 자동으로 신청한다(이벤터스 비회원 신청·구글폼).
    // 답할 수 없는 질문이 있거나 로그인이 필요한 곳은 '직접 신청 필요'로 정리해 알린다.
    autoRegister: bool(e.AUTO_REGISTER, true),

    telegram: {
      token: e.TELEGRAM_BOT_TOKEN || '',
      chatIds: list(e.TELEGRAM_CHAT_IDS || e.TELEGRAM_CHAT_ID),
      // 명령어(/start, /upcoming …) 처리를 위한 getUpdates 폴링. 같은 봇 토큰을 다른 프로그램이
      // 폴링 중이면 서로 메시지를 뺏으므로, 전용 봇일 때만 켠다.
      commands: bool(e.TELEGRAM_COMMANDS, true),
      allowedChatIds: list(e.TELEGRAM_ALLOWED_CHAT_IDS),
    },

    sources: {
      devEventReadme: e.DEV_EVENT_URL || 'https://raw.githubusercontent.com/brave-people/Dev-Event/master/README.md',
      replayReadme: e.REPLAY_URL || 'https://raw.githubusercontent.com/brave-people/Dev-Event-Replay/main/README.md',
      replayEventBase: e.REPLAY_EVENT_BASE || 'https://raw.githubusercontent.com/brave-people/Dev-Event-Replay/main/events/',
    },
  };
}
