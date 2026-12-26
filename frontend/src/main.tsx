import { StrictMode, useCallback, useEffect, useMemo, useState, type KeyboardEvent } from 'react';
import { createRoot } from 'react-dom/client';
import { AuthDialog, FanPanel } from './FanPanels';
import { CommentaryPanel, Empty, LivePanel, MatchHeader, MatchInfo, OverGroups, OversPanel, ScorecardPanel } from './MatchPanels';
import { mergeDeliveries } from './scorecard';
import { useMatch, useScorecard } from './useMatch';
import { useFans } from './useFans';
import './style.css';

const tabs = ['Live', 'Scorecard', 'Commentary', 'Overs', 'Predict', 'Leaderboard', 'Chat', 'Ask', 'Match info'] as const;
type Tab = typeof tabs[number];
function Tabs({ active, select }: { active: Tab; select: (tab: Tab) => void }) {
  const onKeyDown = (e: KeyboardEvent<HTMLElement>) => {
    const index = tabs.indexOf(active);
    const next = e.key === 'ArrowRight' ? (index + 1) % tabs.length
      : e.key === 'ArrowLeft' ? (index + tabs.length - 1) % tabs.length
      : e.key === 'Home' ? 0 : e.key === 'End' ? tabs.length - 1 : -1;
    if (next < 0) return;
    e.preventDefault(); select(tabs[next]);
    document.getElementById(`match-tab-${next}`)?.focus();
  };
  return <nav className="match-tabs" role="tablist" aria-label="Match centre sections" onKeyDown={onKeyDown}>
    {tabs.map((tab, i) => <button key={tab} id={`match-tab-${i}`} role="tab" aria-selected={active === tab}
      aria-controls="match-panel" tabIndex={active === tab ? 0 : -1} onClick={() => select(tab)}>{tab}</button>)}
  </nav>;
}
function App() {
  const fans = useFans();
  const [tab, setTab] = useState<Tab>('Live');
  const [summary, setSummary] = useState('');
  const onLeaderboard = useCallback(() => { void fans.loadRanks(); }, [fans.loadRanks]);
  const { view, status, error, refresh } = useMatch(fans.onChat, setSummary, onLeaderboard);
  const { card, feed } = view;
  const scorecard = useScorecard(card?.game, card?.lastSeq);
  const balls = useMemo(() => mergeDeliveries(scorecard.data?.balls ?? [], feed, card?.game),
    [scorecard.data, feed, card?.game]);
  const currentBalls = useMemo(() => balls.filter(b => b.innings === card?.predictionWindow.innings), [balls, card?.predictionWindow.innings]);
  useEffect(() => {
    if (tab === 'Chat') void fans.loadChat();
    if (tab === 'Leaderboard') void fans.loadRanks();
  }, [tab, fans.loadChat, fans.loadRanks]);
  const account = () => {
    if (fans.token) fans.logout();
    else { fans.setError(''); fans.setAuthOpen(true); }
  };
  const needsData = ['Live', 'Scorecard', 'Commentary', 'Overs', 'Match info'].includes(tab);
  return <div className="centre">
    <MatchHeader card={card} status={status} account={fans.token ? `${fans.userName} · Log out` : 'Log in'} onAccount={account} />
    <div className="centre-body">
      <Tabs active={tab} select={setTab} />
      {(status === 'Offline' || status === 'Reconnecting') && <p className="status-note" role="status">
        {status === 'Offline' ? 'Offline. Showing the last available score.' : 'Reconnecting. Scores may be delayed.'}</p>}
      {(error || fans.error) && !fans.authOpen && <div className="notice" role="alert">{error || fans.error}
        {error ? <button onClick={() => void refresh()}>Retry</button> : <button onClick={() => fans.setError('')}>Dismiss</button>}</div>}
      {fans.notice && <div className="notice" role="status">{fans.notice}<button onClick={() => fans.setNotice('')}>Dismiss</button></div>}
      <div className="content-grid">
        <main id="match-panel" role="tabpanel" aria-labelledby={`match-tab-${tabs.indexOf(tab)}`} tabIndex={0}>
          <div className="panel-title"><h1>{tab === 'Ask' ? 'Ask the match' : tab}</h1>
            {card && <span>Game {card.game} · Innings {card.predictionWindow.innings}</span>}</div>
          {needsData && scorecard.error && <div className="notice" role="alert">{scorecard.error}<button onClick={scorecard.retry}>Retry</button></div>}
          {tab === 'Live' && scorecard.data && card && scorecard.data.lastSeq < card.lastSeq &&
            <p className="status-note" role="status">Updating detailed figures…</p>}
          {tab === 'Live' && <LivePanel card={card} data={scorecard.data} balls={balls} />}
          {tab === 'Scorecard' && (card && !scorecard.data && !scorecard.error ? <Empty>Loading scorecard…</Empty> : <ScorecardPanel data={scorecard.data} />)}
          {tab === 'Commentary' && <>{summary && <aside className="summary"><h3>Innings summary</h3><p>{summary}</p></aside>}
            {!card ? <Empty>Loading commentary…</Empty> : <CommentaryPanel balls={balls} />}</>}
          {tab === 'Overs' && <OversPanel data={scorecard.data} />}
          {tab === 'Match info' && <MatchInfo card={card} data={scorecard.data} />}
          {['Predict', 'Leaderboard', 'Chat', 'Ask'].includes(tab) && <FanPanel tab={tab} fans={fans} card={card} />}
        </main>
        <aside className="side-column" aria-label="Match at a glance">
          <section><h2>Recent overs</h2><OverGroups balls={currentBalls} limit={3} /></section>
          <section><h2>Match information</h2><p>{card?.title ?? 'Loading match…'}</p>
            <button className="text-link" onClick={() => setTab('Match info')}>View match info</button></section>
        </aside>
      </div>
    </div>
    {fans.authOpen && <AuthDialog fans={fans} />}
  </div>;
}
createRoot(document.getElementById('root')!).render(<StrictMode><App /></StrictMode>);
