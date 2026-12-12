#!/usr/bin/env node
/** 로컬 점검용: `npm run collect` — 서버 없이 한 번 수집하고 결과를 출력한다. */
import { loadConfig } from './config.mjs';
import { Jobs } from './jobs.mjs';
import { Telegram } from './notify/telegram.mjs';
import { openStore } from './store.mjs';

const config = loadConfig();
const store = openStore(config.dataDir);
const telegram = new Telegram(config, store);
const jobs = new Jobs(config, store, telegram);

const cmd = process.argv[2] || 'collect';
if (cmd === 'collect') {
  const result = await jobs.runAll('cli');
  store.flush();
  console.log(JSON.stringify({ result, stats: store.stats() }, null, 2));
} else {
  console.error(`알 수 없는 명령: ${cmd}`);
  process.exit(1);
}
