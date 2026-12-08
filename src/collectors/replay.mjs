/**
 * 다시보기 수집 — brave-people/Dev-Event-Replay.
 *
 * README 의 연도별 표(행사 | 다시보기 | 세션 | 분류 | 주최 | 일시)에서 행사 목록을,
 * events/<slug>.md 의 표(세션 | 발표자 | [트랙] | 길이)에서 세션(유튜브 영상) 목록을 읽는다.
 */
import { fetchText } from '../lib/http.mjs';
import { mapLimit, shortHash, logError } from '../lib/util.mjs';

const LINK_RE = /\[((?:[^\]\\]|\\.)*)\]\(([^)\s]+)\)/g;

/** 이스케이프되지 않은 | 로 표 행을 나눈다. */
export function splitRow(line) {
  const cells = [];
  let cur = '';
  for (let i = 0; i < line.length; i++) {
    const c = line[i];
    if (c === '\\' && line[i + 1] === '|') { cur += '|'; i++; continue; }
    if (c === '|') { cells.push(cur.trim()); cur = ''; continue; }
    cur += c;
  }
  cells.push(cur.trim());
  // 앞뒤 빈 칸(행 양끝의 |) 제거
  if (cells[0] === '') cells.shift();
  if (cells[cells.length - 1] === '') cells.pop();
  return cells;
}

const links = (cell) => [...cell.matchAll(LINK_RE)].map((m) => ({ label: m[1].replace(/\\(.)/g, '$1'), url: m[2] }));
const tagsOf = (cell) => [...cell.matchAll(/`([^`]+)`/g)].map((m) => m[1]);
const plain = (cell) => cell.replace(LINK_RE, '$1').replace(/\\(.)/g, '$1').trim();

export function youtubeId(url) {
  const m = String(url).match(/(?:youtube\.com\/watch\?(?:.*&)?v=|youtu\.be\/|youtube\.com\/(?:live|shorts)\/)([\w-]{11})/);
  return m ? m[1] : null;
}

export function parseReplayReadme(markdown) {
  const out = [];
  let year = null;
  for (const line of markdown.split(/\r?\n/)) {
    const y = line.match(/^##\s+(\d{4})년/);
    if (y) { year = Number(y[1]); continue; }
    if (line.startsWith('## ')) { year = null; continue; }
    if (!year || !line.startsWith('|') || /^\|\s*-/.test(line) || /^\|\s*행사\s*\|/.test(line)) continue;
    const cells = splitRow(line);
    if (cells.length < 6) continue;
    const [nameCell, replayCell, sessionCell, tagCell, hostCell, dateCell] = cells;
    const nameLink = links(nameCell)[0];
    const sessionLink = links(sessionCell)[0];
    const slugMatch = sessionLink?.url.match(/events\/([^/]+)\.md$/);
    const title = plain(nameCell);
    const slug = slugMatch ? slugMatch[1] : `x-${shortHash(`${year}:${title}`)}`;
    const countMatch = sessionCell.match(/(\d[\d,]*)\s*개/);
    out.push({
      slug,
      year,
      title,
      pageUrl: nameLink?.url || null,
      playlists: links(replayCell),
      sessionCount: countMatch ? Number(countMatch[1].replace(/,/g, '')) : 0,
      hasSessionFile: Boolean(slugMatch),
      tags: tagsOf(tagCell),
      host: plain(hostCell),
      date: dateCell === '-' ? '' : plain(dateCell),
    });
  }
  return out;
}

/** events/<slug>.md → 세션 목록. 표 머리글로 열 위치를 정한다. */
export function parseReplayEvent(markdown) {
  const lines = markdown.split(/\r?\n/);
  const headerIdx = lines.findIndex((l) => /^\|\s*세션\s*\|/.test(l));
  if (headerIdx < 0) return [];
  const header = splitRow(lines[headerIdx]);
  const col = (name) => header.findIndex((h) => h === name);
  const iTitle = col('세션');
  const iSpeaker = col('발표자');
  const iTrack = col('트랙');
  const iLen = col('길이');
  const sessions = [];
  for (const line of lines.slice(headerIdx + 2)) {
    if (!line.startsWith('|')) break;
    const cells = splitRow(line);
    const link = links(cells[iTitle] || '')[0];
    const url = link?.url || null;
    sessions.push({
      title: link ? link.label : plain(cells[iTitle] || ''),
      url,
      videoId: url ? youtubeId(url) : null,
      speakers: iSpeaker >= 0 ? plain(cells[iSpeaker] || '') : '',
      track: iTrack >= 0 ? plain(cells[iTrack] || '') : '',
      duration: iLen >= 0 ? plain(cells[iLen] || '') : '',
      materialsScannedAt: null,
    });
  }
  return sessions;
}

export async function fetchReplaySessions(store, config, replay) {
  if (!replay.hasSessionFile) return replay;
  const { text } = await fetchText(`${config.sources.replayEventBase}${replay.slug}.md`);
  const prevBySession = new Map((replay.sessions || []).map((s) => [s.url || s.title, s]));
  replay.sessions = parseReplayEvent(text).map((s) => {
    const prev = prevBySession.get(s.url || s.title);
    return prev ? { ...s, materialsScannedAt: prev.materialsScannedAt } : s;
  });
  replay.sessionsFetchedAt = new Date().toISOString();
  store.save();
  return replay;
}

/**
 * README 를 반영하고, 새 행사와 최근 N년 행사 중 세션을 아직 안 받은 것의 세션을 받는다.
 * 새로 생긴 행사 목록을 돌려준다.
 */
export async function collectReplays(store, config) {
  const { notModified, text } = await fetchText(config.sources.replayReadme, { etags: store.meta.etags });
  const now = new Date().toISOString();
  const added = [];
  const changed = [];
  if (!notModified) {
    for (const r of parseReplayReadme(text)) {
      const prev = store.replays[r.slug];
      if (!prev) {
        const rec = { ...r, sessions: [], sessionsFetchedAt: null, firstSeen: now, notifiedAt: null };
        store.replays[r.slug] = rec;
        added.push(rec);
        continue;
      }
      if (prev.sessionCount !== r.sessionCount) changed.push(prev);
      Object.assign(prev, r);
    }
    store.save();
  }

  const minYear = new Date().getFullYear() - (config.replayPrefetchYears - 1);
  const targets = Object.values(store.replays).filter(
    (r) => r.hasSessionFile && (changed.includes(r) || (!r.sessionsFetchedAt && r.year >= minYear)),
  );
  let failed = 0;
  await mapLimit(targets, 4, async (r) => {
    try {
      await fetchReplaySessions(store, config, r);
    } catch (err) {
      failed++;
      logError(`replay:${r.slug}`, err.message);
    }
  });
  return { added, fetchedSessions: targets.length - failed, failed, notModified };
}
