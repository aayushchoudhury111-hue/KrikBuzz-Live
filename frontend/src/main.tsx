import { StrictMode, useCallback, useEffect, useMemo, useState } from 'react';
import { createRoot } from 'react-dom/client';
import { AuthDialog, FanPanel } from './FanPanels';
import { CommentaryPanel, Empty, InningsSummaryCards, LivePanel, MatchHeader, MatchInfo, OversPanel, ScorecardPanel } from './MatchPanels';
import { mergeDeliveries, type SummaryEvent } from './scorecard';
import { useMatch, useScorecard } from './useMatch';
import { useFans } from './useFans';
import { registerOfflineShell } from './pwa';
import { PushOptIn } from './PushOptIn';
import './style.css';

const destinations = ['Home', 'Scorecard', 'Play', 'Chat', 'Ask'] as const;
const scoreViews = ['Scorecard', 'Commentary', 'Overs', 'Match info'] as const;
const playViews = ['Predict', 'Leaderboard'] as const;
type Destination = typeof destinations[number];
type ScoreView = typeof scoreViews[number];
type PlayView = typeof playViews[number];

function App() {
  const fans = useFans();
  const [destination, setDestination] = useState<Destination>('Home');
  const [scoreView, setScoreView] = useState<ScoreView>('Scorecard');
  const [playView, setPlayView] = useState<PlayView>('Predict');
  const [liveSummaries, setLiveSummaries] = useState<SummaryEvent[]>([]);
  const onSummary = useCallback((event: SummaryEvent) => {
    if (!Number.isInteger(event.game) || !Number.isInteger(event.innings)) return;
    setLiveSummaries(old => [...old.filter(s => s.game !== event.game || s.innings !== event.innings), event].slice(-8));
  }, []);
  const onLeaderboard = useCallback(() => { void fans.loadRanks(); }, [fans.loadRanks]);
  const { view, status, error, refresh, stale, lastUpdated } = useMatch(fans.onChat, onSummary, onLeaderboard);
  const { card, feed } = view;
  const scorecard = useScorecard(destination === 'Scorecard', card?.game, card?.predictionWindow.innings, feed, status);
  const summaries = new Map((scorecard.data?.summaries ?? []).map(s => [`${s.game}-${s.innings}`, s]));
  for (const s of liveSummaries) if (card && s.game >= card.game - 1 && s.game <= card.game)
    summaries.set(`${s.game}-${s.innings}`, s);
  const balls = useMemo(() => mergeDeliveries(scorecard.data?.balls ?? [], feed, card?.game),
    [scorecard.data, feed, card?.game]);
  useEffect(() => {
    if (destination === 'Chat') void fans.loadChat();
  }, [destination, status, fans.loadChat]);
  useEffect(() => {
    if (destination === 'Play' && playView === 'Leaderboard') void fans.loadRanks();
  }, [destination, playView, fans.loadRanks]);
  const account = () => {
    if (fans.token) fans.logout();
    else { fans.setError(''); fans.setAuthOpen(true); }
  };
  const navigate = (view: Destination) => { setDestination(view); window.scrollTo(0, 0); };
  const openPlay = (view: PlayView) => { setPlayView(view); navigate('Play'); };
  const needsData = destination === 'Scorecard' && (scoreView === 'Scorecard' || scoreView === 'Overs');
  const title = destination === 'Home' ? 'Live match' : destination === 'Ask' ? 'Ask the match'
    : destination === 'Play' ? playView : destination === 'Scorecard' ? scoreView : destination;
  return <div className="centre">
    <MatchHeader card={card} status={status} account={fans.token ? `${fans.userName} · Log out` : 'Log in'} onAccount={account} />
    <div className="centre-body">
      {(status === 'Offline' || stale || status === 'Reconnecting') && <div className="match-status-slot" role="status">
        {(status === 'Offline' || stale) && card ? `Offline, last updated ${lastUpdated ? new Date(lastUpdated).toLocaleString() : 'time unavailable'}`
          : status === 'Offline' ? 'Offline. No saved scorecard is available.' : 'Reconnecting. Scores may be delayed.'}
      </div>}
      {(error || fans.error) && !fans.authOpen && <div className="notice" role="alert">{error || fans.error}
        {error ? <button onClick={() => void refresh()}>Retry</button> : <button onClick={() => fans.setError('')}>Dismiss</button>}</div>}
      {fans.notice && <div className="notice" role="status">{fans.notice}<button onClick={() => fans.setNotice('')}>Dismiss</button></div>}
      <div className={'content-grid ' + (destination === 'Home' ? 'home-grid' : '')}>
        <main id="match-panel">
          <div className="panel-title"><h1>{title}</h1></div>
          {destination === 'Scorecard' && <nav className="sub-nav" aria-label="Scorecard sections">
            {scoreViews.map(item => <button key={item} aria-current={scoreView === item ? 'page' : undefined} onClick={() => setScoreView(item)}>{item}</button>)}
          </nav>}
          {destination === 'Play' && <nav className="sub-nav" aria-label="Play sections">
            {playViews.map(item => <button key={item} aria-current={playView === item ? 'page' : undefined} onClick={() => setPlayView(item)}>{item}</button>)}
          </nav>}
          {needsData && scorecard.error && <div className="notice" role="alert">{scorecard.error}<button onClick={scorecard.retry}>Retry</button></div>}
          {destination === 'Home' && <LivePanel compact card={card} data={scorecard.data} balls={balls} />}
          {destination === 'Home' && card?.liveHighlights && <InningsSummaryCards summaries={[card.liveHighlights]} live />}
          {destination === 'Home' && <PushOptIn token={fans.token} login={() => fans.setAuthOpen(true)} />}
          {destination === 'Scorecard' && scoreView === 'Scorecard' && (!scorecard.data
            ? <Empty>{scorecard.error ? 'Scorecard details are unavailable.' : 'Loading scorecard…'}</Empty>
            : <ScorecardPanel data={scorecard.data} />)}
          {destination === 'Scorecard' && scoreView === 'Commentary' && <><InningsSummaryCards summaries={[...summaries.values()].sort((a, b) => b.game - a.game || b.innings - a.innings)} />
            {card?.liveHighlights && <InningsSummaryCards summaries={[card.liveHighlights]} live />}
            {!card ? <Empty>Loading commentary…</Empty> : <CommentaryPanel balls={balls} />}</>}
          {destination === 'Scorecard' && scoreView === 'Overs' && (!scorecard.data && !scorecard.error
            ? <Empty>Loading overs…</Empty> : <OversPanel data={scorecard.data} />)}
          {destination === 'Scorecard' && scoreView === 'Match info' && <MatchInfo card={card} balls={balls} />}
          {destination === 'Play' && <FanPanel tab={playView} fans={fans} card={card} />}
          {(destination === 'Chat' || destination === 'Ask') && <FanPanel tab={destination} fans={fans} card={card} />}
        </main>
        {destination === 'Home' && <aside className="play-shortcuts" aria-label="Play shortcuts">
          <button onClick={() => openPlay('Predict')}><strong>Predict</strong><span>Pick the next over’s runs</span></button>
          <button onClick={() => openPlay('Leaderboard')}><strong>Leaderboard</strong><span>See fan rankings</span></button>
        </aside>}
      </div>
    </div>
    <nav className="primary-nav" aria-label="Match centre navigation">
      {destinations.map(item => <button key={item} aria-current={destination === item ? 'page' : undefined}
        onClick={() => navigate(item)}>{item}</button>)}
    </nav>
    {fans.authOpen && <AuthDialog fans={fans} />}
  </div>;
}
registerOfflineShell();
createRoot(document.getElementById('root')!).render(<StrictMode><App /></StrictMode>);
