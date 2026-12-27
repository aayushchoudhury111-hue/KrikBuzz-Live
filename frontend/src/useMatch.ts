import { useCallback, useEffect, useRef, useState } from 'react';
import { receiveBall, receiveCommentary, receiveSnapshot, type Ball, type Card, type MatchView } from './matchView';
import { mergeChats, type Chat } from './chatView';
import type { GameScorecard, SummaryEvent } from './scorecard';
import { applyScorecardBalls } from './scorecardLive';

function readPublicCache<T>(key: string): T | null {
  try { const raw = localStorage.getItem(key); return raw ? JSON.parse(raw) as T : null; } catch { return null; }
}
function writePublicCache(key: string, value: unknown) {
  try { localStorage.setItem(key, JSON.stringify(value)); } catch { /* Storage may be unavailable. */ }
}
export function useMatch(onChat: (chat: Chat) => void, onSummary: (summary: SummaryEvent) => void, onLeaderboard: () => void) {
  const [view, setView] = useState<MatchView>(() => {
    const card = readPublicCache<Card>('krikbuzz-public-card-v1');
    return card ? receiveSnapshot({ card: null, feed: [], pending: [] }, card) : { card: null, feed: [], pending: [] };
  });
  const [status, setStatus] = useState(navigator.onLine ? 'Connecting' : 'Offline');
  const [error, setError] = useState('');
  const [stale, setStale] = useState(!navigator.onLine);
  const [lastUpdated, setLastUpdated] = useState<string | null>(() => readPublicCache<string>('krikbuzz-public-updated-v1'));
  const last = useRef(view.card?.lastSeq ?? 0);
  const hasCard = useRef(!!view.card);
  const socket = useRef<WebSocket | null>(null);
  const refreshing = useRef<Promise<void> | null>(null);
  const refresh = useCallback(async () => {
    if (refreshing.current) return refreshing.current;
    const work = async () => {
    try {
      const r = await fetch('/api/matches/demo');
      if (!r.ok) throw Error('Scoreboard unavailable');
      const snapshot = await r.json() as Card;
      const offlineCopy = r.headers.get('X-Krikbuzz-Offline') === 'true';
      const updated = offlineCopy ? r.headers.get('X-Krikbuzz-Cached-At') : new Date().toISOString();
      setStale(offlineCopy);
      if (snapshot.lastSeq >= last.current) {
        writePublicCache('krikbuzz-public-card-v1', snapshot);
        if (updated && Number.isFinite(Date.parse(updated))) {
          writePublicCache('krikbuzz-public-updated-v1', updated);
          setLastUpdated(updated);
        }
      }
      setView(v => receiveSnapshot(v, snapshot));
      hasCard.current = true;
      last.current = Math.max(last.current, snapshot.lastSeq);
      setError('');
    } catch {
      setStale(true);
      if (!hasCard.current) setError('Could not load the scoreboard. Please try again.');
    }
    };
    refreshing.current = work();
    try { await refreshing.current; } finally { refreshing.current = null; }
  }, []);
  useEffect(() => {
    let dead = false, retries = 0, timer: number | undefined, lastMessage = Date.now(), connected = false;
    const connect = () => {
      if (!navigator.onLine) { setStatus('Offline'); return; }
      if (dead || socket.current?.readyState === WebSocket.OPEN || socket.current?.readyState === WebSocket.CONNECTING) return;
      const scheme = location.protocol === 'https:' ? 'wss:' : 'ws:';
      const ws = new WebSocket(`${scheme}//${location.host}/ws?matchId=demo&since=${last.current}`);
      socket.current = ws;
      setStatus(navigator.onLine ? 'Connecting' : 'Offline');
      ws.onopen = () => {
        retries = 0; lastMessage = Date.now(); setStatus('Live');
        if (connected || !hasCard.current) void refresh();
        connected = true;
      };
      ws.onmessage = e => {
        try {
          lastMessage = Date.now();
          const message = JSON.parse(e.data);
          if (message.type === 'ball') {
            const ball = message as Ball;
            if (ball.seq <= last.current) return;
            if (ball.seq > last.current + 1) void refresh();
            if (ball.seq === last.current + 1) last.current = ball.seq;
            setView(v => receiveBall(v, ball));
            // Legacy deliveries lack the post-ball state. Fetch once to recover it.
            if (!ball.stateAfter) void refresh();
          } else if (message.type === 'commentary') setView(v => receiveCommentary(v, message.ballSeq, message.text, message.source ?? 'ai'));
          else if (message.type === 'prediction_window' && message.over === 1) { /* stateAfter carries the new innings */ }
          else if (message.type === 'innings_summary') onSummary(message as SummaryEvent);
          else if (message.type === 'chat' && message.message) onChat(message.message as Chat);
          else if (message.type === 'leaderboard') onLeaderboard();
        } catch { /* Ignore malformed messages and continue the connection. */ }
      };
      ws.onclose = () => {
        if (dead) return;
        setStatus(navigator.onLine ? 'Reconnecting' : 'Offline');
        if (!navigator.onLine) return;
        timer = window.setTimeout(connect, Math.min(10000, 500 * 2 ** retries++) * (.75 + Math.random() * .5));
      };
      ws.onerror = () => ws.close();
    };
    const wake = () => { if (!dead && document.visibilityState !== 'hidden') connect(); };
    const offline = () => { setStatus('Offline'); setStale(true); window.clearTimeout(timer); socket.current?.close(); };
    const stale = window.setInterval(() => {
      if (Date.now() - lastMessage > 45000 && socket.current?.readyState === WebSocket.OPEN) socket.current.close();
    }, 2000);
    void refresh().finally(connect);
    window.addEventListener('online', wake);
    window.addEventListener('offline', offline);
    document.addEventListener('visibilitychange', wake);
    return () => {
      dead = true; window.clearTimeout(timer); window.clearInterval(stale);
      window.removeEventListener('online', wake); document.removeEventListener('visibilitychange', wake);
      window.removeEventListener('offline', offline);
      socket.current?.close(); socket.current = null;
    };
  }, [refresh, onChat, onSummary, onLeaderboard]);
  useEffect(() => { if (view.card) last.current = Math.max(last.current, view.card.lastSeq); }, [view.card]);
  return { view, status, error, refresh, stale, lastUpdated };
}

export function useScorecard(active: boolean, game: number | undefined, innings: number | undefined,
                             feed: Ball[], connection: string) {
  const [data, setData] = useState<GameScorecard | null>(() => readPublicCache<GameScorecard>('krikbuzz-public-scorecard-v1'));
  const [error, setError] = useState('');
  const [retry, setRetry] = useState(0);
  useEffect(() => {
    if (!active || game === undefined) return;
    const controller = new AbortController();
    void (async () => {
      try {
        const response = await fetch('/api/matches/demo/scorecard', { signal: controller.signal });
        if (!response.ok) throw Error(`Scorecard request failed (HTTP ${response.status}).`);
        const result = await response.json() as GameScorecard;
        if (controller.signal.aborted || result.game !== game) return;
        writePublicCache('krikbuzz-public-scorecard-v1', result);
        setData(old => {
          const newer = old?.game === game && old.lastSeq > result.lastSeq ? old : result;
          return applyScorecardBalls(newer, feed);
        });
        setError('');
      } catch (e) {
        if (!controller.signal.aborted) setError(e instanceof Error ? e.message : 'Scorecard unavailable.');
      }
    })();
    return () => controller.abort();
    // Socket deliveries are applied below. REST is needed on entry, reconnect or innings change.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [active, game, innings, connection === 'Live', retry]);
  useEffect(() => {
    if (active) setData(old => old && old.game === game ? applyScorecardBalls(old, feed) : old);
  }, [active, game, feed]);
  return { data: active && data?.game === game ? data : null, error, retry: () => setRetry(n => n + 1) };
}

