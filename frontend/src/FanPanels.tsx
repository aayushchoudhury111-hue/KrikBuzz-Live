import { useEffect, useRef } from 'react';
import { Empty } from './MatchPanels';
import type { Card } from './matchView';
import type { Fans } from './useFans';
import { useVoiceInput } from './useVoiceInput';

export function FanPanel({ tab, fans: f, card }: { tab: string; fans: Fans; card: Card | null }) {
  const voice = useVoiceInput(tab === 'Ask', text => { f.setQuestion(text); f.setAnswer(null); });
  const chatList = useRef<HTMLDivElement>(null);
  const newest = f.chats.at(-1)?.id;
  useEffect(() => {
    if (tab === 'Chat' && chatList.current) chatList.current.scrollTop = chatList.current.scrollHeight;
  }, [tab, newest, f.chatLoading]);
  if (tab === 'Predict') return <section><h2>Predict the next over</h2>
    <p className="detail-line">Over {card?.predictionWindow.over ?? '—'} · {card?.predictionWindow.open ? 'Open' : 'Locked'}</p>
    <div className="choice-row">{['0-5', '6-10', '11+'].map(b => <button key={b} aria-pressed={f.bucket === b} onClick={() => f.setBucket(b)}>{b} runs</button>)}</div>
    <button className="primary" disabled={!f.bucket || f.busy || !card?.predictionWindow.open} onClick={() => void f.submitPrediction(card)}>{f.token ? 'Submit prediction' : 'Log in to predict'}</button>
    <p className="detail-line">Exact bucket earns 10 points. Adjacent bucket earns 3.</p></section>;
  if (tab === 'Leaderboard') return <section><div className="panel-heading">
    <button onClick={() => void f.loadRanks()} disabled={f.rankLoading}>Refresh</button></div>
    {f.rankLoading ? <Empty>Loading leaderboard…</Empty> : f.ranks.length ?
      <div className="table-scroll"><table className="figures leaderboard-table"><thead><tr><th>Rank</th><th>Fan</th><th>Correct</th><th>Points</th></tr></thead>
        <tbody>{f.ranks.map(r => <tr key={r.rank}><th scope="row">{r.rank}</th><td>{r.name}</td><td>{r.correct}/{r.total}</td><td>{r.points}</td></tr>)}</tbody></table></div>
      : <Empty>No predictions recorded yet.</Empty>}</section>;
  if (tab === 'Chat') return <section><h2>Match chat</h2>
    {f.chatLoading ? <Empty>Loading messages…</Empty> : f.chats.length ? <div ref={chatList} className="chat-list" aria-live="polite">
      {f.chats.map(c => <article className="chat-item" key={c.id}><div><b>{c.name}</b><time>{new Date(c.createdAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}</time></div><p>{c.text}</p></article>)}
    </div> : <Empty>No messages yet.</Empty>}
    <form className="input-row" onSubmit={e => void f.submitChat(e)}><label className="sr-only" htmlFor="chat-text">Message</label>
      <input id="chat-text" value={f.message} maxLength={280} onChange={e => f.setMessage(e.target.value)} placeholder="Write a message" />
      <button className="primary" disabled={f.busy || !f.message.trim()}>{f.token ? 'Send' : 'Log in'}</button></form></section>;
    return <section><p className="detail-line">Ask about this match’s score, players, teams or venue. Answers use recorded match data.</p>
      <div className="choice-row">{['Who is batting right now?', 'Which team is bowling?', 'Which team is batting?', 'What is the score?', 'Who is the wicketkeeper?'].map(q =>
      <button key={q} onClick={() => { f.setQuestion(q); f.setAnswer(null); }}>{q}</button>)}</div>
    <form className="ask-form" onSubmit={e => void f.submitAsk(e)}><label htmlFor="question">Your question</label>
      <textarea id="question" value={f.question} onChange={e => f.setQuestion(e.target.value)} maxLength={300} rows={3} />
      <div className="choice-row"><button className="primary" disabled={f.askLoading || !f.question.trim()}>{f.askLoading ? 'Checking…' : f.token ? 'Ask' : 'Log in to ask'}</button>
        {voice.available && <button type="button" onClick={voice.toggle} disabled={voice.state === 'stopping'}
          aria-pressed={voice.state !== 'idle'}>{voice.state === 'idle' ? 'Voice input' : 'Stop listening'}</button>}</div>
      {voice.available && <label className="voice-language">Speech language
        <select value={voice.language} disabled={voice.state !== 'idle'} onChange={e => voice.setLanguage(e.target.value)}>
          {[...new Set([voice.language, 'en-IN', 'hi-IN', 'en-US'])].map(lang =>
            <option key={lang} value={lang}>{lang === 'en-IN' ? 'English (India)' : lang === 'hi-IN' ? 'Hindi (India)' : lang === 'en-US' ? 'English (US)' : lang}</option>)}
        </select></label>}
      {!voice.available && <p className="detail-line" role="status">{!voice.secure
        ? 'Voice input requires HTTPS or localhost. You can still type your question.'
        : 'Voice input is unavailable in this browser. Try Chrome or type your question.'}</p>}
      {voice.available && voice.state === 'idle' && !voice.error && <p className="detail-line">Allow microphone access when prompted, then speak when listening starts.</p>}
      {voice.state !== 'idle' && <p role="status">{voice.state === 'starting' ? 'Starting microphone… Check the permission prompt.' : voice.state === 'stopping' ? 'Finishing…' : 'Listening…'}</p>}
      {voice.error && <p role="alert">{voice.error} Typing is still available.</p>}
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
