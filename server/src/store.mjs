/**
 * JSON 파일 저장소.
 *
 * 데이터 규모가 작고(행사 수백·세션 수천) 프로세스가 하나뿐이라 DB 대신 파일 하나로 둔다.
 * 쓰기는 모아서(debounce) 임시 파일에 쓴 뒤 rename 해, 쓰다가 죽어도 파일이 깨지지 않는다.
 * 데이터 폴더는 블루그린 슬롯 바깥(<앱>/data)이라 재배포해도 유지된다.
 */
import { existsSync, mkdirSync, readFileSync, renameSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { log, logError } from './lib/util.mjs';

const EMPTY = () => ({
  version: 1,
  meta: { bootstrapped: {}, etags: {}, lastRun: null, lastDigestDate: null, telegramOffset: 0 },
  events: {},
  replays: {},
  materials: {},
  subscribers: {},
});

export class Store {
  constructor(dataDir) {
    this.dataDir = dataDir;
    this.file = join(dataDir, 'db.json');
    this.materialsDir = join(dataDir, 'materials');
    mkdirSync(this.materialsDir, { recursive: true });
    this.data = EMPTY();
    if (existsSync(this.file)) {
      try {
        this.data = { ...EMPTY(), ...JSON.parse(readFileSync(this.file, 'utf8')) };
        this.data.meta = { ...EMPTY().meta, ...this.data.meta };
      } catch (err) {
        // 깨진 파일은 덮어쓰지 않게 옆으로 치워 두고 새로 시작한다.
        const broken = `${this.file}.broken-${Date.now()}`;
        renameSync(this.file, broken);
        logError('store', `db.json 을 읽지 못해 ${broken} 로 옮기고 새로 시작합니다: ${err.message}`);
      }
    }
    this.timer = null;
  }

  get meta() { return this.data.meta; }
  get events() { return this.data.events; }
  get replays() { return this.data.replays; }
  get materials() { return this.data.materials; }
  get subscribers() { return this.data.subscribers; }

  save() {
    if (this.timer) return;
    this.timer = setTimeout(() => this.flush(), 500);
  }

  flush() {
    clearTimeout(this.timer);
    this.timer = null;
    try {
      const tmp = `${this.file}.tmp`;
      writeFileSync(tmp, JSON.stringify(this.data));
      renameSync(tmp, this.file);
    } catch (err) {
      logError('store', err);
    }
  }

  stats() {
    const sessions = Object.values(this.replays).reduce((n, r) => n + (r.sessions?.length || 0), 0);
    const files = Object.values(this.materials).filter((m) => m.file).length;
    return {
      events: Object.keys(this.events).length,
      matchedEvents: Object.values(this.events).filter((e) => e.matched).length,
      replays: Object.keys(this.replays).length,
      sessions,
      materials: Object.keys(this.materials).length,
      materialFiles: files,
      subscribers: Object.keys(this.subscribers).length,
    };
  }
}

export function openStore(dataDir) {
  const store = new Store(dataDir);
  log(`store: ${store.file}`);
  return store;
}
