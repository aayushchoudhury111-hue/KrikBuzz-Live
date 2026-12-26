import { useEffect, useRef, useState } from 'react';
import { Empty } from './MatchPanels';
import type { Card } from './matchView';
import type { Fans } from './useFans';

type SpeechResult = { results: ArrayLike<ArrayLike<{ transcript: string }>> };
type SpeechRecognizer = {
  lang: string; onresult: ((event: SpeechResult) => void) | null;
  onend: (() => void) | null; onerror: (() => void) | null;
  start(): void; stop(): void;
};
type SpeechWindow = Window & {
  SpeechRecognition?: new () => SpeechRecognizer;
  webkitSpeechRecognition?: new () => SpeechRecognizer;
};
export function FanPanel({ tab, fans: f, card }: { tab: string; fans: Fans; card: Card | null }) {
  const [listening, setListening] = useState(false);
  const recognition = useRef<SpeechRecognizer | null>(null);
  const Speech = (window as SpeechWindow).SpeechRecognition ?? (window as SpeechWindow).webkitSpeechRecognition;
  useEffect(() => () => recognition.current?.stop(), []);
  const startVoice = () => {
    if (!Speech) return;
    if (listening) { recognition.current?.stop(); return; }
    const r = new Speech(); recognition.current = r; r.lang = 'en-US';
    r.onresult = e => { const text = e.results[0]?.[0]?.transcript; if (text) f.setQuestion(text.slice(0, 300)); };
    r.onend = r.onerror = () => setListening(false);
    try { r.start(); setListening(true); } catch { setListening(false); }
  };
  if (tab === 'Predict') return <section><h2>Predict the next over</h2>
    <p className="detail-line">Over {card?.predictionWindow.over ?? '—'} · {card?.predictionWindow.open ? 'Open' : 'Locked'}</p>
    <div className="choice-row">{['0-5', '6-10', '11+'].map(b => <button key={b} aria-pressed={f.bucket === b} onClick={() => f.setBucket(b)}>{b} runs</button>)}</div>
    <button className="primary" disabled={!f.bucket || f.busy || !card?.predictionWindow.open} onClick={() => void f.submitPrediction(card)}>{f.token ? 'Submit prediction' : 'Log in to predict'}</button>
    <p className="detail-line">Exact bucket earns 10 points. Adjacent bucket earns 3.</p></section>;
  if (tab === 'Leaderboard') return <section><div className="panel-heading"><h2>Leaderboard</h2>
    <button onClick={() => void f.loadRanks()} disabled={f.rankLoading}>Refresh</button></div>
    {f.rankLoading ? <Empty>Loading leaderboard…</Empty> : f.ranks.length ?
      <div className="table-scroll"><table className="figures"><thead><tr><th>Rank</th><th>Fan</th><th>Correct</th><th>Points</th></tr></thead>
        <tbody>{f.ranks.map(r => <tr key={r.rank}><th scope="row">{r.rank}</th><td>{r.name}</td><td>{r.correct}/{r.total}</td><td>{r.points}</td></tr>)}</tbody></table></div>
      : <Empty>No predictions recorded yet.</Empty>}</section>;
  if (tab === 'Chat') return <section><h2>Match chat</h2>
    {f.chatLoading ? <Empty>Loading messages…</Empty> : f.chats.length ? <div className="chat-list" aria-live="polite">
      {f.chats.map(c => <article className="chat-item" key={c.id}><div><b>{c.name}</b><time>{new Date(c.createdAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}</time></div><p>{c.text}</p></article>)}
    </div> : <Empty>No messages yet.</Empty>}
    <form className="input-row" onSubmit={e => void f.submitChat(e)}><label className="sr-only" htmlFor="chat-text">Message</label>
      <input id="chat-text" value={f.message} maxLength={280} onChange={e => f.setMessage(e.target.value)} placeholder="Write a message" />
      <button className="primary" disabled={f.busy || !f.message.trim()}>{f.token ? 'Send' : 'Log in'}</button></form></section>;
  return <section><h2>Ask the match</h2><p className="detail-line">Answers use recorded match data.</p>
    <div className="choice-row">{['Who is batting?', 'Who is bowling?', 'Who is the top scorer?', 'Where is the match happening?'].map(q =>
      <button key={q} onClick={() => { f.setQuestion(q); f.setAnswer(null); }}>{q}</button>)}</div>
    <form className="ask-form" onSubmit={e => void f.submitAsk(e)}><label htmlFor="question">Your question</label>
      <textarea id="question" value={f.question} onChange={e => f.setQuestion(e.target.value)} maxLength={300} rows={3} />
      <div className="choice-row"><button className="primary" disabled={f.askLoading || !f.question.trim()}>{f.askLoading ? 'Checking…' : f.token ? 'Ask' : 'Log in to ask'}</button>
        {Speech && <button type="button" onClick={startVoice}>{listening ? 'Stop listening' : 'Voice input'}</button>}</div>
    </form>{f.answer && <p className="answer" role="status">{f.answer.answer}</p>}</section>;
}
export function AuthDialog({ fans: f }: { fans: Fans }) {
  const dialog = useRef<HTMLDialogElement>(null);
  useEffect(() => { const d = dialog.current; d?.showModal(); return () => { if (d?.open) d.close(); }; }, []);
  return <dialog ref={dialog} className="auth-dialog" onCancel={() => f.setAuthOpen(false)}>
    <div className="panel-heading"><h2>{f.authMode === 'login' ? 'Log in' : 'Create account'}</h2>
      <button onClick={() => f.setAuthOpen(false)} aria-label="Close account dialog">Close</button></div>
    <div className="choice-row"><button aria-pressed={f.authMode === 'login'} onClick={() => f.setAuthMode('login')}>Log in</button>
      <button aria-pressed={f.authMode === 'signup'} onClick={() => f.setAuthMode('signup')}>Sign up</button></div>
    <form onSubmit={e => void f.submitAuth(e)} className="auth-form">
      {f.authMode === 'signup' && <label>Name<input required autoComplete="name" value={f.name} onChange={e => f.setName(e.target.value)} /></label>}
      <label>Email<input required type="email" autoComplete="email" value={f.email} onChange={e => f.setEmail(e.target.value)} /></label>
      <label>Password<input required type="password" minLength={8} autoComplete={f.authMode === 'login' ? 'current-password' : 'new-password'} value={f.password} onChange={e => f.setPassword(e.target.value)} /></label>
      {f.error && <p role="alert">{f.error}</p>}
      <button className="primary" disabled={f.busy}>{f.busy ? 'Please wait…' : f.authMode === 'login' ? 'Log in' : 'Create account'}</button>
    </form>
  </dialog>;
}
