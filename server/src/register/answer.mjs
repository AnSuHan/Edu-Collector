/**
 * 신청서 질문에 대한 자동 답변 규칙.
 *
 * 확실히 답할 수 있는 것만 답한다: 이름·이메일·연락처·소속, 필수 개인정보 동의, 온라인 참여 선택,
 * 알게 된 경로, 사전 질문(필수면 '없습니다.'). 경력·직업·생년월일·자격 같은 질문은 사실과 다르게
 * 답할 수 없으므로 null(=직접 신청 필요)을 돌려준다. 선택 질문은 건너뛴다(SKIP).
 */

export const SKIP = Symbol('skip');

const has = (s, re) => re.test(String(s || ''));
const DISAGREE = /않|미동의|비동의|거부|아니/;
const MARKETING = /마케팅|광고|프로모션|뉴스레터|혜택|홍보성|이벤트\s*정보|정보\s*수신|수신\s*동의/;

/** 동의 문항에서 '동의' 쪽 / '비동의' 쪽 선택지. */
const agreeOption = (opts) => opts.find((o) => has(o, /동의|agree|예|네/i) && !has(o, DISAGREE));
const disagreeOption = (opts) => opts.find((o) => has(o, DISAGREE));

/**
 * q: { title, desc, kind: 'text'|'paragraph'|'radio'|'checkbox'|'dropdown'|'other', options: string[], required }
 * ctx: { profile, sourceLabel }
 * → 텍스트 답 | 고른 선택지(문자열) | SKIP | null(답할 수 없음)
 */
export function answerQuestion(q, { profile, sourceLabel = '이벤터스' }) {
  const t = String(q.title || '').replace(/\s+/g, ' ');
  const text = `${t} ${q.desc || ''}`;
  const opts = q.options || [];
  const choice = ['radio', 'checkbox', 'dropdown'].includes(q.kind);
  const digitsOnly = has(text, /-\s*(제외|없이)|숫자만/);

  if (!choice) {
    if (has(t, /이메일|e-?mail|메일\s*주소/i)) return profile.email || null;
    if (has(t, /연락처|전화|휴대폰|핸드폰|휴대전화|phone|mobile/i)) {
      if (!profile.phone) return null;
      return digitsOnly ? profile.phone.replace(/\D/g, '') : profile.phone;
    }
    if (has(t, /동반|추천인|닉네임/)) return q.required ? null : SKIP;
    if (has(t, /성명|성함|이름|name/i) && !has(t, /회사|기관|소속|팀/)) return profile.name || null;
    if (has(t, /소속|회사|기관명|직장|단체/)) return profile.company || '개인';
    if (has(t, /부서/)) return profile.department || '없음';
    if (has(t, /직책|직급|직위|직무/)) return profile.job || (q.required ? '없음' : SKIP);
    if (has(t, /알게|경로|보셨|접하|유입/)) return sourceLabel;
    if (has(t, /질문|궁금|고민|기대|바라|하고\s*싶은|의견|문의|남기실|요청/)) return q.required ? '없습니다.' : SKIP;
    return q.required ? null : SKIP;
  }

  // 선택형
  const consentish = has(text, /동의|개인정보|제3자|약관/) || opts.some((o) => has(o, /동의/));
  if (consentish) {
    const marketing = has(t, MARKETING) && !has(t, /\[?필수\]?/);
    if (marketing) {
      if (!q.required) return SKIP;
      return disagreeOption(opts) || null; // 필수로 답해야 하는 마케팅 문항: 거부 선택
    }
    return agreeOption(opts) || (opts.length === 1 ? opts[0] : null);
  }
  if (has(t, /참여\s*방[법식]|참석\s*방[법식]|참가\s*방[법식]|수강\s*방[법식]|온라인.*오프라인/)) {
    return opts.find((o) => has(o, /온라인|online|zoom|줌|웨비나/i)) || null;
  }
  if (has(t, /알게|경로|보셨|접하|유입/)) {
    return opts.find((o) => o && has(o, new RegExp(sourceLabel)))
      || opts.find((o) => has(o, /이벤터스|온오프믹스|웹\s*페이지|웹사이트|홈페이지|인터넷|검색|플랫폼/))
      || (q.required ? null : SKIP);
  }
  return q.required ? null : SKIP;
}
