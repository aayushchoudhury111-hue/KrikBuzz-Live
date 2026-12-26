import { useCallback, useEffect, useRef, useState } from 'react';
import { receiveBall, receiveCommentary, receiveSnapshot, type Ball, type Card, type MatchView } from './matchView';
import { mergeChats, type Chat } from './chatView';
import type { GameScorecard } from './scorecard';

function readPublicCache<T>(key: string): T | null {
  try { const raw = localStorage.getItem(key); return raw ? JSON.parse(raw) as T : null; } catch { return null; }
}
function writePublicCache(key: string, value: unknown) {
  try { localStorage.setItem(key, JSON.stringify(value)); } catch { /* Storage may be unavailable. */ }
}
export function useMatch(onChat: (chat: Chat) => void, onSummary: (text: string) => void, onLeaderboard: () => void) {
  const [view, setView] = useState<MatchView>(() => {
    const card = readPublicCache<Card>('krikbuzz-public-card-v1');
    return card ? receiveSnapshot({ card: null, feed: [], pending: [] }, card) : { card: null, feed: [], pending: [] };
  });
  const [status, setStatus] = useState(navigator.onLine ? 'Connecting' : 'Offline');
  const [error, setError] = useState('');
  const last = useRef(view.card?.lastSeq ?? 0);
  const hasCard = useRef(!!view.card);
  const socket = useRef<WebSocket | null>(null);
  const refresh = useCallback(async () => {
    try {
      const r = await fetch('/api/matches/demo');
      if (!r.ok) throw Error('Scoreboard unavailable');
      const snapshot = await r.json() as Card;
      if (snapshot.lastSeq >= last.current) writePublicCache('krikbuzz-public-card-v1', snapshot);
      setView(v => receiveSnapshot(v, snapshot));
      hasCard.current = true;
      last.current = Math.max(last.current, snapshot.lastSeq);
      setError('');
    } catch {
      if (!hasCard.current) setError('Could not load the scoreboard. Please try again.');
    }
  }, []);
  useEffect(() => {
    let dead = false, retries = 0, timer: number | undefined, lastMessage = Date.now();
    const connect = () => {
      if (!navigator.onLine) { setStatus('Offline'); return; }
      if (dead || socket.current?.readyState === WebSocket.OPEN || socket.current?.readyState === WebSocket.CONNECTING) return;
      const scheme = location.protocol === 'https:' ? 'wss:' : 'ws:';
      const ws = new WebSocket(`${scheme}//${location.host}/ws?matchId=demo&since=${last.current}`);
      socket.current = ws;
      setStatus(navigator.onLine ? 'Connecting' : 'Offline');
      ws.onopen = () => { retries = 0; lastMessage = Date.now(); setStatus('Live'); };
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
            // Refresh the post-delivery striker and bowler from the authoritative snapshot.
            void refresh();
          } else if (message.type === 'commentary') setView(v => receiveCommentary(v, message.ballSeq, message.text, message.source ?? 'ai'));
          else if (message.type === 'prediction_window' && message.over === 1) void refresh();
          else if (message.type === 'innings_summary') onSummary(message.text);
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
    const wake = () => { if (!dead) connect(); };
    const offline = () => { setStatus('Offline'); window.clearTimeout(timer); socket.current?.close(); };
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
  return { view, status, error, refresh };
}

export function useScorecard(game: number | undefined, seq: number | undefined) {
  const [data, setData] = useState<GameScorecard | null>(() => readPublicCache<GameScorecard>('krikbuzz-public-scorecard-v1'));
  const dataRef = useRef(data);
  dataRef.current = data;
  const [error, setError] = useState('');
  const [retry, setRetry] = useState(0);
  const wanted = useRef({ game, seq });
  const running = useRef(false);
  wanted.current = { game, seq };
  useEffect(() => {
    if (game === undefined || running.current) return;
    const load = async () => {
      running.current = true;
      const requested = wanted.current;
      try {
        const r = await fetch('/api/matches/demo/scorecard');
        if (!r.ok) throw Error(`Scorecard request failed (HTTP ${r.status}).`);
        const result = await r.json() as GameScorecard;
        if (result.game === wanted.current.game &&
            !(dataRef.current?.game === result.game && dataRef.current.lastSeq > result.lastSeq)) {
          writePublicCache('krikbuzz-public-scorecard-v1', result);
          setData(result); setError('');
        }
      } catch (e) {
        if (dataRef.current?.game !== requested.game)
          setError(e instanceof Error ? e.message : 'Scorecard unavailable.');
      } finally {
        running.current = false;
        if (wanted.current.game !== requested.game || wanted.current.seq !== requested.seq) setRetry(n => n + 1);
      }
    };
    const timer = window.setTimeout(() => void load(), 150);
    return () => window.clearTimeout(timer);
  }, [game, seq, retry]);
  return { data: data?.game === game ? data : null, error, retry: () => setRetry(n => n + 1) };
}
