/**
 * 텔레그램 봇. 알림 발송(sendMessage) + 명령어 처리(getUpdates 롱폴링).
 * 토큰이 없으면 아무것도 하지 않는다(수집·API 는 그대로 동작).
 */
import { fetchWithTimeout } from '../lib/http.mjs';
import { log, logError, sleep } from '../lib/util.mjs';

const MAX_LEN = 3900;

/** 4096자 제한에 맞게 문단(빈 줄) 단위로 나눈다. */
export function splitMessage(text) {
  if (text.length <= MAX_LEN) return [text];
  const chunks = [];
  let cur = '';
  for (const para of text.split('\n\n')) {
    const piece = para.length > MAX_LEN ? para.slice(0, MAX_LEN) : para;
    if (cur && cur.length + piece.length + 2 > MAX_LEN) {
      chunks.push(cur);
      cur = piece;
    } else {
      cur = cur ? `${cur}\n\n${piece}` : piece;
    }
  }
  if (cur) chunks.push(cur);
  return chunks;
}

export class Telegram {
  constructor(config, store) {
    this.cfg = config.telegram;
    this.store = store;
    this.enabled = Boolean(this.cfg.token);
    this.handlers = {};
    this.polling = false;
  }

  async api(method, body, timeoutMs = 30000) {
    const res = await fetchWithTimeout(`https://api.telegram.org/bot${this.cfg.token}/${method}`, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify(body),
      timeoutMs,
    });
    const json = await res.json().catch(() => ({}));
    if (!json.ok) {
      const err = new Error(`telegram ${method}: ${json.description || `HTTP ${res.status}`}`);
      err.code = json.error_code;
      err.retryAfter = json.parameters?.retry_after;
      throw err;
    }
    return json.result;
  }

  recipients() {
    return [...new Set([...this.cfg.chatIds, ...Object.keys(this.store.subscribers)])];
  }

  /** 소유자 = TELEGRAM_CHAT_IDS 에 적힌 대화. 개인정보는 소유자에게만 보낸다. */
  isOwner(chatId) {
    return this.cfg.chatIds.includes(String(chatId));
  }

  isAllowed(chatId) {
    return !this.cfg.allowedChatIds.length || this.cfg.allowedChatIds.includes(String(chatId));
  }

  /** 메시지를 보낸다. replyMarkup(인라인 버튼)은 마지막 조각에만 붙인다. 마지막 메시지를 돌려준다. */
  async send(chatId, html, { replyMarkup } = {}) {
    const chunks = splitMessage(html);
    let last = null;
    for (const [i, chunk] of chunks.entries()) {
      const body = { chat_id: chatId, text: chunk, parse_mode: 'HTML', disable_web_page_preview: true };
      if (replyMarkup && i === chunks.length - 1) body.reply_markup = replyMarkup;
      for (let attempt = 0; attempt < 3; attempt++) {
        try {
          last = await this.api('sendMessage', body);
          break;
        } catch (err) {
          if (err.code === 429 && attempt < 2) { await sleep((err.retryAfter || 3) * 1000); continue; }
          if (err.code === 403) {
            // 사용자가 봇을 차단함 → 구독 해지
            delete this.store.subscribers[chatId];
            this.store.save();
          }
          throw err;
        }
      }
      await sleep(60);
    }
    return last;
  }

  /** 보낸 메시지의 본문·버튼을 바꾼다(신청 상태 표시). */
  async edit(chatId, messageId, html, { replyMarkup } = {}) {
    const body = { chat_id: chatId, message_id: messageId, text: html, parse_mode: 'HTML', disable_web_page_preview: true };
    if (replyMarkup) body.reply_markup = replyMarkup;
    try {
      await this.api('editMessageText', body);
    } catch (err) {
      if (!/message is not modified/.test(err.message)) throw err;
    }
  }

  /**
   * 모든 수신자에게 보낸다. ownerSuffix 는 소유자에게만 덧붙인다(신청용 개인정보 등).
   * 실패는 기록만 하고 계속한다. 보낸 수신자 수를 돌려준다.
   */
  async broadcast(html, { ownerSuffix = '' } = {}) {
    if (!this.enabled || !html) return 0;
    let sent = 0;
    for (const chatId of this.recipients()) {
      try {
        await this.send(chatId, ownerSuffix && this.isOwner(chatId) ? `${html}\n\n${ownerSuffix}` : html);
        sent++;
      } catch (err) {
        logError(`telegram:${chatId}`, err.message);
      }
    }
    return sent;
  }

  on(command, handler) {
    this.handlers[command] = handler;
  }

  /** 인라인 버튼 콜백 처리기. handler({ chatId, data, messageId }) → { toast, html, replyMarkup } */
  onCallback(handler) {
    this.callbackHandler = handler;
  }

  async handleCallback(cb) {
    const chatId = String(cb.message?.chat?.id ?? cb.from.id);
    let result = { toast: '' };
    if (this.callbackHandler) result = (await this.callbackHandler({ chatId, data: cb.data || '', messageId: cb.message?.message_id })) || result;
    await this.api('answerCallbackQuery', { callback_query_id: cb.id, text: result.toast || '' }).catch(() => {});
    if (result.html && cb.message) await this.edit(chatId, cb.message.message_id, result.html, { replyMarkup: result.replyMarkup });
  }

  async startPolling() {
    if (!this.enabled || !this.cfg.commands || this.polling) return;
    this.polling = true;
    try {
      const me = await this.api('getMe', {});
      log(`telegram: @${me.username} 명령어 폴링 시작`);
      await this.api('setMyCommands', {
        commands: [
          { command: 'queue', description: '신청 현황(자동 신청·직접 신청 필요)' },
          { command: 'upcoming', description: '접수 중·예정된 무료 온라인 강의' },
          { command: 'today', description: '오늘·내일 일정' },
          { command: 'replay', description: '다시보기 (키워드로 세션 검색)' },
          { command: 'materials', description: '최근 발표자료' },
          { command: 'status', description: '수집 현황' },
          { command: 'profile', description: '신청용 기본 정보(소유자 전용)' },
          { command: 'start', description: '알림 구독' },
          { command: 'stop', description: '알림 해지' },
        ],
      }).catch(() => {});
    } catch (err) {
      logError('telegram', `봇 확인 실패 — 폴링하지 않습니다: ${err.message}`);
      this.polling = false;
      return;
    }
    while (this.polling) {
      try {
        const updates = await this.api('getUpdates', {
          offset: this.store.meta.telegramOffset || 0,
          timeout: 50,
          allowed_updates: ['message', 'callback_query'],
        }, 65000);
        for (const u of updates) {
          this.store.meta.telegramOffset = u.update_id + 1;
          if (u.callback_query) await this.handleCallback(u.callback_query).catch((err) => logError('telegram:cb', err));
          else await this.handleMessage(u.message).catch((err) => logError('telegram:cmd', err));
        }
        if (updates.length) this.store.save();
      } catch (err) {
        // 409: 같은 토큰을 다른 곳에서 폴링 중. 잠시 쉬고 다시 시도.
        logError('telegram:poll', err.message);
        await sleep(err.code === 409 ? 30000 : 5000);
      }
    }
  }

  stopPolling() {
    this.polling = false;
  }

  async handleMessage(msg) {
    if (!msg?.text || !msg.text.startsWith('/')) return;
    const chatId = String(msg.chat.id);
    const [head, ...rest] = msg.text.trim().split(/\s+/);
    const command = head.slice(1).split('@')[0].toLowerCase();
    const arg = rest.join(' ');
    if (!this.isAllowed(chatId)) {
      await this.send(chatId, '이 봇은 허용된 대화에서만 쓸 수 있습니다.');
      return;
    }
    const handler = this.handlers[command] || this.handlers.help;
    if (!handler) return;
    const reply = await handler({ chatId, arg, chat: msg.chat });
    if (reply) await this.send(chatId, reply);
  }
}
