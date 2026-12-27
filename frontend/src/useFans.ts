import { useCallback, useRef, useState, type FormEvent } from 'react';
import { mergeChats, reconcileChatHistory, type Chat } from './chatView';
import type { Card } from './matchView';

export type Rank = { rank: number; name: string; points: number; correct: number; total: number };
export type AskAnswer = { answer: string; grounded: boolean };
export function useFans() {
  const [token, setToken] = useState(() => localStorage.getItem('krikbuzz-token') || '');
  const [userName, setUserName] = useState(() => localStorage.getItem('krikbuzz-name') || '');
  const [authOpen, setAuthOpen] = useState(false);
  const [authMode, setAuthMode] = useState<'login' | 'signup'>('login');
  const [email, setEmail] = useState(''), [password, setPassword] = useState(''), [name, setName] = useState('');
  const [chats, setChats] = useState<Chat[]>([]), [ranks, setRanks] = useState<Rank[]>([]);
  const chatRequest = useRef<{ arrivals: Chat[] } | null>(null);
  const [message, setMessage] = useState(''), [bucket, setBucket] = useState('');
  const [question, setQuestion] = useState(''), [answer, setAnswer] = useState<AskAnswer | null>(null);
  const [busy, setBusy] = useState(false), [chatLoading, setChatLoading] = useState(false);
  const [rankLoading, setRankLoading] = useState(false), [askLoading, setAskLoading] = useState(false);
  const [error, setError] = useState(''), [notice, setNotice] = useState('');
  const logout = useCallback(() => {
    localStorage.removeItem('krikbuzz-token'); localStorage.removeItem('krikbuzz-name');
    setToken(''); setUserName('');
  }, []);
  const request = useCallback(async <T,>(path: string, body?: unknown): Promise<T> => {
    const r = await fetch(path, { method: body === undefined ? 'GET' : 'POST',
      headers: { ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
        ...(token ? { Authorization: `Bearer ${token}` } : {}) },
      ...(body === undefined ? {} : { body: JSON.stringify(body) }) });
    if (r.status === 401 && !path.startsWith('/api/auth/')) {
      logout(); throw Error('Your session expired. Please log in again.');
    }
    const result = await r.json().catch(() => ({})) as T & { message?: string };
    if (!r.ok) throw Error(result.message || `Request failed (${r.status})`);
    return result;
  }, [token, logout]);
  const report = (e: unknown) => setError(e instanceof Error ? e.message : 'Request failed.');
  const onChat = useCallback((chat: Chat) => {
    chatRequest.current?.arrivals.push(chat);
    setChats(a => mergeChats(a, [chat]));
  }, []);
  const loadChat = useCallback(async () => {
    const request = { arrivals: [] as Chat[] };
    chatRequest.current = request;
    setChatLoading(true);
    try {
      const r = await fetch('/api/matches/demo/chat');
      if (!r.ok) throw Error('Chat unavailable.');
      const body = await r.json() as { messages: Chat[] };
      if (chatRequest.current === request) setChats(reconcileChatHistory(body.messages, request.arrivals));
    } catch (e) {
      if (chatRequest.current === request) setError(e instanceof Error ? e.message : 'Chat unavailable.');
    } finally {
      if (chatRequest.current === request) { chatRequest.current = null; setChatLoading(false); }
    }
  }, []);
  const loadRanks = useCallback(async () => {
    setRankLoading(true);
    try {
      const r = await fetch('/api/matches/demo/leaderboard');
      if (!r.ok) throw Error('Leaderboard unavailable.');
      setRanks((await r.json() as { leaderboard: Rank[] }).leaderboard);
    } catch (e) { setError(e instanceof Error ? e.message : 'Leaderboard unavailable.'); }
    finally { setRankLoading(false); }
  }, []);
  const requireLogin = () => { if (token) return true; setAuthOpen(true); return false; };
  const submitAuth = async (e: FormEvent) => {
    e.preventDefault(); setBusy(true); setError('');
    try {
      const r = await request<{ token: string; user: { name: string } }>(`/api/auth/${authMode}`,
        authMode === 'signup' ? { email, password, name } : { email, password });
      localStorage.setItem('krikbuzz-token', r.token); localStorage.setItem('krikbuzz-name', r.user.name);
      setToken(r.token); setUserName(r.user.name); setAuthOpen(false); setPassword('');
    } catch (err) { report(err); } finally { setBusy(false); }
  };
  const submitPrediction = async (card: Card | null) => {
    if (!requireLogin() || !card || !bucket) return;
    setBusy(true); setError(''); setNotice('');
    try {
      await request('/api/matches/demo/predictions', { innings: card.predictionWindow.innings, over: card.predictionWindow.over, bucket });
      setNotice(`Prediction saved for over ${card.predictionWindow.over}.`); setBucket('');
    } catch (e) { report(e); } finally { setBusy(false); }
  };
  const submitChat = async (e: FormEvent) => {
    e.preventDefault(); if (!requireLogin() || !message.trim()) return;
    setBusy(true); setError('');
    try { onChat(await request<Chat>('/api/matches/demo/chat', { text: message })); setMessage(''); }
    catch (err) { report(err); } finally { setBusy(false); }
  };
  const submitAsk = async (e: FormEvent) => {
    e.preventDefault(); if (!requireLogin() || !question.trim()) return;
    setAskLoading(true); setError(''); setAnswer(null);
    try { setAnswer(await request<AskAnswer>('/api/matches/demo/ask', { question })); }
    catch (err) { report(err); } finally { setAskLoading(false); }
  };
  return { token, userName, logout, authOpen, setAuthOpen, authMode, setAuthMode, email, setEmail, password, setPassword,
    name, setName, chats, ranks, message, setMessage, bucket, setBucket, question, setQuestion, answer, setAnswer,
    busy, chatLoading, rankLoading, askLoading, error, setError, notice, setNotice, onChat, loadChat, loadRanks,
    submitAuth, submitPrediction, submitChat, submitAsk };
}
export type Fans = ReturnType<typeof useFans>;
