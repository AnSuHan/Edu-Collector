/** 외부 요청 공용 도우미. 타임아웃·User-Agent·ETag 조건부 요청. */

const UA = 'Mozilla/5.0 (compatible; EduCollector/0.1; +webinar-collector)';

// 일부 사이트는 식별 문구가 붙은 User-Agent 에 500 을 돌려준다(온오프믹스 실측). 그런 곳만 기본값을 쓴다.
const PLAIN_UA_HOSTS = /(^|\.)onoffmix\.com$/;
function uaFor(url) {
  try {
    return PLAIN_UA_HOSTS.test(new URL(url).hostname) ? 'Mozilla/5.0' : UA;
  } catch {
    return UA;
  }
}

export async function fetchWithTimeout(url, { timeoutMs = 20000, headers = {}, ...opts } = {}) {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), timeoutMs);
  try {
    return await fetch(url, {
      redirect: 'follow',
      ...opts,
      headers: { 'user-agent': uaFor(url), 'accept-language': 'ko-KR,ko;q=0.9,en;q=0.8', ...headers },
      signal: ctrl.signal,
    });
  } finally {
    clearTimeout(timer);
  }
}

/**
 * 텍스트를 받아 온다. etags 객체를 주면 If-None-Match 로 조건부 요청하고,
 * 바뀌지 않았으면 { notModified: true } 를 돌려준다.
 */
export async function fetchText(url, { etags, headers = {}, timeoutMs } = {}) {
  const h = { ...headers };
  if (etags?.[url]) h['if-none-match'] = etags[url];
  const res = await fetchWithTimeout(url, { headers: h, timeoutMs });
  if (res.status === 304) return { notModified: true, text: null };
  if (!res.ok) throw new Error(`GET ${url} → HTTP ${res.status}`);
  const text = await res.text();
  if (etags && res.headers.get('etag')) etags[url] = res.headers.get('etag');
  return { notModified: false, text, url: res.url };
}
