/**
 * 구글폼 자동 제출.
 *
 * viewform 페이지의 FB_PUBLIC_LOAD_DATA_ 에서 질문을 읽고, answer.mjs 규칙으로 모든 필수 질문에
 * 답할 수 있을 때만 formResponse 로 제출한다. 하나라도 답할 수 없으면 제출하지 않고 이유를 돌려준다.
 */
import { fetchWithTimeout } from '../lib/http.mjs';
import { answerQuestion, SKIP } from './answer.mjs';

const KIND = { 0: 'text', 1: 'paragraph', 2: 'radio', 3: 'dropdown', 4: 'checkbox' };

export const isGoogleForm = (url) => /^https?:\/\/(forms\.gle|docs\.google\.com\/forms)\//.test(url);

/** 페이지 → { formUrl, title, questions, sections, fbzx, requiresLogin } */
export function parseGoogleForm(html, finalUrl) {
  const m = html.match(/FB_PUBLIC_LOAD_DATA_ = (\[[\s\S]*?\]);<\/script>/);
  if (!m) return null;
  const d = JSON.parse(m[1]);
  const questions = [];
  let sections = 0;
  for (const it of d[1]?.[1] || []) {
    const [, title, desc, type, fields] = it;
    if (type === 8) { sections++; continue; }
    if (!fields?.length) continue; // 안내문·이미지
    for (const f of fields) {
      questions.push({
        entry: f[0],
        title: title || '',
        desc: desc || '',
        type,
        kind: KIND[type] || 'other',
        options: (f[1] || []).map((o) => o[0]).filter((o) => o !== ''),
        hasOther: (f[1] || []).some((o) => o[0] === '' || o[4] === 1),
        required: f[2] === 1,
      });
    }
  }
  const base = finalUrl.replace(/\/(viewform|formResponse).*$/, '').replace(/\?.*$/, '');
  return {
    formUrl: base,
    title: d[1]?.[8] || d[3] || '',
    questions,
    sections,
    fbzx: html.match(/name="fbzx" value="([^"]+)"/)?.[1] || '',
    // 응답자 이메일 수집(구글 로그인 필요) 설정이면 자동 제출 불가
    requiresLogin: /accounts\.google\.com/.test(finalUrl),
  };
}

/** 답 만들기. 못 하는 질문이 있으면 { ok:false, reason }. */
export function planGoogleForm(form, ctx) {
  const params = new URLSearchParams();
  for (const q of form.questions) {
    if (q.kind === 'other') {
      if (q.required) return { ok: false, reason: `답할 수 없는 필수 질문: "${q.title.slice(0, 40)}"` };
      continue;
    }
    const a = answerQuestion(q, ctx);
    if (a === SKIP) continue;
    if (a === null || a === undefined) return { ok: false, reason: `답할 수 없는 필수 질문: "${q.title.slice(0, 40)}"` };
    params.append(`entry.${q.entry}`, a);
  }
  return { ok: true, params };
}

export async function submitGoogleForm(url, ctx, { dryRun = false } = {}) {
  const viewUrl = /forms\.gle/.test(url) ? url : url.replace(/\/(formResponse|edit).*$/, '/viewform');
  const res = await fetchWithTimeout(viewUrl, { headers: { 'accept-language': 'ko' } });
  const html = await res.text();
  if (/accounts\.google\.com/.test(res.url)) return { status: 'manual', reason: '구글 로그인이 필요한 폼' };
  const form = parseGoogleForm(html, res.url);
  if (!form) return { status: 'manual', reason: '구글폼을 읽지 못함(마감되었거나 비공개)' };
  const plan = planGoogleForm(form, ctx);
  if (!plan.ok) return { status: 'manual', reason: plan.reason };
  if (dryRun) return { status: 'ready', method: 'google-form', answers: Object.fromEntries(plan.params) };

  plan.params.set('fvv', '1');
  plan.params.set('pageHistory', Array.from({ length: form.sections + 1 }, (_, i) => i).join(','));
  if (form.fbzx) plan.params.set('fbzx', form.fbzx);
  if (ctx.profile.email) plan.params.set('emailAddress', ctx.profile.email);
  const post = await fetchWithTimeout(`${form.formUrl}/formResponse`, {
    method: 'POST',
    headers: { 'content-type': 'application/x-www-form-urlencoded', referer: res.url },
    body: plan.params.toString(),
  });
  const body = await post.text();
  const ok = post.ok && /ResponseConfirmation|응답이 기록|response has been recorded|freebirdFormviewerViewResponseConfirmationMessage/i.test(body);
  if (!ok) return { status: 'failed', reason: `구글폼 제출 실패(HTTP ${post.status})` };
  return { status: 'registered', method: 'google-form', confirmUrl: form.formUrl };
}
