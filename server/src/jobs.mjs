/**
 * 수집 → 신청 대기열 → 정리 알림 오케스트레이션과 스케줄러.
 *
 * - 수집 시각(COLLECT_TIMES, 기본 00:00): Dev-Event·이벤터스·온오프믹스·다시보기·발표자료를 모으고,
 *   마감 전인 무료 온라인 강의를 모두 신청 대기열에 등록한다(조용히 — 한밤 알림 없음).
 * - 정리 시각(DIGEST_TIMES, 기본 07:00): 오늘·내일 강의, 오늘 마감, 새 강의, 새 다시보기·발표자료를
 *   한 번에 보내고, 소유자에게는 새 강의마다 신청 카드(신청 페이지·완료·건너뜀 버튼)를 붙인다.
 * - NOTIFY_INSTANT=true 면 예전처럼 수집 즉시 알린다.
 */
import { collectDevEvents } from './collectors/dev-event.mjs';
import { collectEventus } from './collectors/eventus.mjs';
import { enrichLectureTimes } from './collectors/lecture-time.mjs';
import { collectMaterials } from './collectors/materials.mjs';
import { collectOnoffmix, enrichOnoffmix } from './collectors/onoffmix.mjs';
import { collectReplays } from './collectors/replay.mjs';
import { activeUntil, deadlineOf, lectureEndOf, mergeDuplicates, upsertEvent } from './events.mjs';
import { formatKst, kstDate, log, logError } from './lib/util.mjs';
import {
  dailyDigestMessage, materialsMessage, newEventsMessage, newReplaysMessage,
  registrationStatusMessage, signupHint,
} from './notify/messages.mjs';
import { dayAgenda, listEvents, listRegistrations } from './queries.mjs';
import { registerPending } from './register/index.mjs';

/** KST 'HH:MM'. */
const kstHHMM = (d = new Date()) => new Date(d.getTime() + 9 * 3600e3).toISOString().slice(11, 16);

export class Jobs {
  constructor(config, store, telegram) {
    this.config = config;
    this.store = store;
    this.telegram = telegram;
    this.running = null;
    this.timers = [];
  }

  /** 한 번에 하나만 돈다. 이미 돌고 있으면 그 실행을 기다린다. */
  runAll(reason = 'schedule') {
    if (!this.running) {
      this.running = this.#runAll(reason).finally(() => { this.running = null; });
    }
    return this.running;
  }

  async #step(result, name, fn) {
    try {
      result[name] = await fn();
    } catch (err) {
      result.errors.push(`${name}: ${err.message}`);
      logError(`collect:${name}`, err);
    }
  }

  async #runAll(reason) {
    const { store, config } = this;
    const result = { reason, startedAt: new Date().toISOString(), errors: [] };
    log(`collect start (${reason})`);
    const added = [];

    await this.#step(result, 'devEvent', async () => {
      const r = await collectDevEvents(store, config);
      this.#bootstrapDevEvent();
      added.push(...r.added);
      return { parsed: r.parsed, added: r.added.length, notModified: r.notModified };
    });

    if (config.eventus.enabled) {
      await this.#step(result, 'eventus', async () => {
        const r = await collectEventus(config);
        const fresh = r.events.map((ev) => upsertEvent(store, ev)).filter(Boolean);
        added.push(...fresh);
        store.save();
        return { scanned: r.scanned, matched: r.events.length, added: fresh.length };
      });
    }

    if (config.onoffmix.enabled) {
      await this.#step(result, 'onoffmix', async () => {
        const r = await collectOnoffmix(config);
        const fresh = [];
        for (const ev of r.events) {
          const rec = upsertEvent(store, ev);
          if (rec) { await enrichOnoffmix(rec); fresh.push(rec); }
        }
        added.push(...fresh);
        store.save();
        return { scanned: r.scanned, matched: r.events.length, added: fresh.length };
      });
    }

    await this.#step(result, 'lectureTime', () => enrichLectureTimes(store, config));
    result.merged = mergeDuplicates(store);
    store.save();

    await this.#step(result, 'replays', async () => {
      const r = await collectReplays(store, config);
      this.#bootstrapReplays();
      if (config.notifyInstant && r.added.length) {
        await this.telegram.broadcast(newReplaysMessage(r.added));
        for (const x of r.added) x.notifiedAt = new Date().toISOString();
      }
      return { added: r.added.length, fetchedSessions: r.fetchedSessions, failed: r.failed };
    });

    await this.#step(result, 'materials', async () => {
      const r = await collectMaterials(store, config);
      if (config.notifyInstant) await this.#notifyMaterialsNow();
      return { scanned: r.scanned, found: r.found.length, remainingSessions: r.remainingSessions };
    });

    result.queued = this.queueRegistrations();
    await this.#step(result, 'register', () => registerPending(store, config));
    if (config.notifyInstant) await this.#notifyEventsNow(added);

    result.finishedAt = new Date().toISOString();
    store.meta.lastRun = result;
    store.save();
    log(`collect done ${JSON.stringify(result)}`);
    return result;
  }

  /** 첫 수집: 이미 있던 행사는 '새 강의' 로 치지 않는다(대기열에는 들어간다). */
  #bootstrapDevEvent() {
    const { store } = this;
    if (store.meta.bootstrapped.events) return;
    for (const e of Object.values(store.events)) if (!e.notifiedAt) e.notifiedAt = 'silent';
    store.meta.bootstrapped.events = new Date().toISOString();
  }

  /** 다시보기 첫 수집: 기존 행사를 새 소식으로 치지 않는다. */
  #bootstrapReplays() {
    const { store } = this;
    if (store.meta.bootstrapped.replays) return;
    for (const r of Object.values(store.replays)) if (!r.notifiedAt) r.notifiedAt = 'silent';
    store.meta.bootstrapped.replays = new Date().toISOString();
  }

  /** 마감 전인 무료 온라인 강의를 모두 신청 대기열에 넣는다. 새로 넣은 개수를 돌려준다. */
  queueRegistrations(now = Date.now()) {
    let queued = 0;
    for (const e of listEvents(this.store, { status: 'open', now })) {
      if (e.reg) continue;
      const due = deadlineOf(e);
      if (due && Date.parse(due) < now) continue;
      e.reg = { status: 'pending', queuedAt: new Date(now).toISOString(), cardSentAt: null };
      queued++;
    }
    this.store.save();
    return queued;
  }

  /** 신청 상태 변경(버튼·API). */
  setRegistration(id, status) {
    const e = this.store.events[id];
    if (!e || !['pending', 'done', 'skipped', 'registered', 'manual'].includes(status)) return null;
    e.reg = { ...(e.reg || { queuedAt: new Date().toISOString() }), status, updatedAt: new Date().toISOString() };
    this.store.save();
    return e;
  }

  #ownerExtra() {
    return { ownerSuffix: signupHint(this.config.profile) };
  }

  async #notifyEventsNow(added) {
    const fresh = added.filter((e) => e.matched && activeUntil(e) >= Date.now() && !e.notifiedAt);
    if (!fresh.length) return;
    await this.telegram.broadcast(newEventsMessage(fresh), this.#ownerExtra());
    const now = new Date().toISOString();
    for (const e of fresh) e.notifiedAt = now;
    this.store.save();
  }

  async #notifyMaterialsNow() {
    const pending = Object.values(this.store.materials).filter((m) => !m.notifiedAt);
    if (!pending.length) return;
    await this.telegram.broadcast(materialsMessage(this.config, pending));
    const now = new Date().toISOString();
    for (const m of pending) m.notifiedAt = now;
    this.store.save();
  }

  /** 정리 메시지에 들어갈 데이터. */
  digestData(now = new Date()) {
    const { store, config } = this;
    const t = now.getTime();
    const open = (e) => Date.parse(deadlineOf(e) || 0) >= t;
    const regs = Object.values(store.events).filter((e) => e.reg);
    const soon = (e) => Date.parse(deadlineOf(e) || 0) - t < 2 * 86400e3;
    const byDeadline = (x, y) => (deadlineOf(x) || '').localeCompare(deadlineOf(y) || '');
    return {
      dateLabel: formatKst(now.toISOString(), false),
      agenda: dayAgenda(store, now),
      newEvents: listEvents(store, { status: 'open', now: t }).filter((e) => !e.notifiedAt),
      registered: regs.filter((e) => e.reg.status === 'registered' && !e.reg.notifiedAt).sort(byDeadline),
      // 직접 신청 필요: 처음 알리는 것 + 이틀 안에 마감되는 것(다시 알림)
      manual: regs.filter((e) => e.reg.status === 'manual' && open(e) && (!e.reg.notifiedAt || soon(e))).sort(byDeadline),
      failed: regs.filter((e) => e.reg.status === 'failed' && open(e)).sort(byDeadline),
      pending: listRegistrations(store, { status: 'pending', now: t }),
      replays: Object.values(store.replays).filter((r) => !r.notifiedAt),
      materials: Object.values(store.materials).filter((m) => !m.notifiedAt),
      profileHint: signupHint(config.profile),
    };
  }

  /**
   * 매일 정리 발송. 소유자에게는 자동 신청 결과(완료·직접 신청 필요)까지, 그 밖의 구독자에게는 강의 정리만.
   * 보낸 뒤 새 강의·신청 결과·다시보기·발표자료를 '알림 완료'로 표시한다.
   */
  async sendDailyDigest(now = new Date()) {
    const { store, config, telegram } = this;
    const data = this.digestData(now);
    let sent = 0;
    if (telegram.enabled) {
      for (const chatId of telegram.recipients()) {
        try {
          await telegram.send(chatId, dailyDigestMessage(config, data, { owner: telegram.isOwner(chatId) }));
          sent++;
        } catch (err) {
          logError(`digest:${chatId}`, err.message);
        }
      }
    }
    const ts = now.toISOString();
    if (sent) {
      for (const e of data.newEvents) e.notifiedAt = ts;
      for (const e of [...data.registered, ...data.manual]) e.reg.notifiedAt = e.reg.notifiedAt || ts;
      for (const r of data.replays) r.notifiedAt = ts;
      for (const m of data.materials) m.notifiedAt = ts;
    }
    store.meta.lastDigestAt = ts;
    store.save();
    return { sent, newEvents: data.newEvents.length, registered: data.registered.length, manual: data.manual.length, failed: data.failed.length };
  }

  /** /queue: 마감 전인 '직접 신청 필요' 강의 전체. */
  async sendQueue(chatId) {
    const items = listRegistrations(this.store, { status: 'manual' }).filter((e) => Date.parse(deadlineOf(e) || 0) >= Date.now());
    const done = listRegistrations(this.store, { status: 'registered' }).filter((e) => Date.parse(lectureEndOf(e) || deadlineOf(e) || 0) >= Date.now());
    await this.telegram.send(chatId, registrationStatusMessage({ manual: items, registered: done }));
    return null;
  }

  /**
   * 정해진 시각 실행. 그 시각부터 30분 안에 아직 안 돌았으면 돈다(재시작으로 놓친 경우 포함).
   * 같은 날 같은 시각은 한 번만 — 기록은 저장소에 남아 재시작해도 유지된다.
   */
  due(kind, times, now = new Date()) {
    const today = kstDate(now);
    const [ch, cm] = kstHHMM(now).split(':').map(Number);
    const done = (this.store.meta.scheduleDone ||= {});
    const list = (done[kind] ||= []);
    for (const t of times) {
      const key = `${today} ${t}`;
      const [h, m] = t.split(':').map(Number);
      const diff = ch * 60 + cm - (h * 60 + m);
      if (diff >= 0 && diff < 30 && !list.includes(key)) {
        done[kind] = [...list.slice(-20), key];
        this.store.save();
        return key;
      }
    }
    return null;
  }

  tick(now = new Date()) {
    if (this.due('collect', this.config.collectTimes, now)) {
      this.runAll('schedule').catch((e) => logError('jobs', e));
    }
    if (this.due('digest', this.config.digestTimes, now)) {
      // 수집이 돌고 있으면 끝난 뒤에 보낸다.
      Promise.resolve(this.running).catch(() => {}).then(() => this.sendDailyDigest()).catch((e) => logError('digest', e));
    }
  }

  start() {
    const { config } = this;
    if (config.collectOnStart) {
      this.timers.push(setTimeout(() => this.runAll('startup').catch((e) => logError('jobs', e)), 10e3));
    }
    if (config.collectIntervalMin > 0) {
      this.timers.push(setInterval(() => this.runAll('interval').catch((e) => logError('jobs', e)), Math.max(10, config.collectIntervalMin) * 60e3));
    }
    this.timers.push(setInterval(() => this.tick(), 30e3));
    log(`scheduler: 수집·대기열 등록 ${config.collectTimes.join(', ')} / 정리 발송 ${config.digestTimes.join(', ')} (KST)${config.collectIntervalMin > 0 ? ` / 추가 수집 ${config.collectIntervalMin}분마다` : ''}`);
  }

  stop() {
    for (const t of this.timers) { clearTimeout(t); clearInterval(t); }
    this.timers = [];
  }
}
