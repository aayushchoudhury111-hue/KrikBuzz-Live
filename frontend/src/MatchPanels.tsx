import { Fragment, useEffect, useRef, useState, type ReactNode } from 'react';
import { ballLabel, type Ball, type Card } from './matchView';
import { ballResult, ballTone, overs, strikeRate, type GameScorecard, type Innings, type InningsSummary } from './scorecard';

export function Empty({ children }: { children: ReactNode }) {
  return <p className="empty-state" role="status">{children}</p>;
}
export function MatchHeader({ card, status, account, onAccount }: { card: Card | null; status: string; account: string; onAccount: () => void }) {
  const score = card?.score;
  const left = score?.target != null ? Math.max(0, score.target - score.runs) : null;
  const ballsLeft = score?.target != null ? Math.max(0, 120 - score.legalBalls) : null;
  const latest = card?.recentBalls.filter(b => b.game === card.game && b.innings === card.predictionWindow.innings).at(-1);
  const over = latest ? card!.recentBalls.filter(b => b.game === latest.game && b.innings === latest.innings && b.over === latest.over) : [];
  const lastSeq = useRef<number | undefined>(latest?.seq);
  const [moment, setMoment] = useState<'four' | 'six' | 'wicket' | null>(null);
  useEffect(() => {
    const previous = lastSeq.current;
    lastSeq.current = latest?.seq;
    if (!latest) { setMoment(null); return; }
    if (previous === undefined || latest.seq === previous) return;
    const kind = ballTone(latest);
    const event = kind === 'four' || kind === 'six' || kind === 'wicket' ? kind : null;
    setMoment(event);
    if (!event) return;
    const timer = window.setTimeout(() => setMoment(null), 2200);
    return () => window.clearTimeout(timer);
  }, [latest?.seq]); // Each delivery starts a fresh, short-lived highlight.
  return <header className="match-header">
    <div className="header-inner">
      <div className="header-top"><span className="wordmark">Krikbuzz <b>Match centre</b></span>
        <div className="header-actions"><span className={'connection-status ' + status.toLowerCase()} role="status">{status}</span>
          <button onClick={onAccount}>{account}</button></div></div>
      <div className="score-strip">
        <div className="team-names">{card ? card.teams.map((team, index) => <Fragment key={team}>
          {index > 0 && <span className="team-versus" aria-label="versus">v/s</span>}
          <span className={'team-name ' +
            (team === 'Mumbai Meteors' ? 'team-mumbai' : team === 'Delhi Dynamos' ? 'team-delhi' : '')}>{team}</span>
        </Fragment>) : <span>Loading match…</span>}</div>
        <div className="header-score"><strong>{score ? `${score.runs}/${score.wickets}` : '—/—'}</strong><span>{score ? score.overs : '—'} overs</span></div>
        <dl className="rate-list">
          <div><dt>CRR</dt><dd>{score ? score.runRate.toFixed(2) : '—'}</dd></div>
          <div><dt>Target</dt><dd>{score?.target ?? '—'}</dd></div>
          <div><dt>RRR</dt><dd>{left !== null && ballsLeft ? (left * 6 / ballsLeft).toFixed(2) : '—'}</dd></div>
        </dl>
      </div>
      <div className={'header-balls-strip' + (moment ? ' moment-' + moment : '')}>
        {moment && <span className="moment-wash" key={latest?.seq} aria-hidden="true" />}
        <div className="header-balls" aria-label={latest ? `Over ${latest.over} deliveries` : 'Over deliveries'}>
          {over.length ? over.map(b => <BallMarker key={b.seq} ball={b} />) : <span className="strip-empty">Awaiting delivery</span>}
        </div>
        <span className="header-moment" aria-live="polite" key={moment ? latest?.seq : 'chase'}>
          {moment === 'wicket' ? 'Wicket!' : moment === 'four' ? 'Four!' : moment === 'six' ? 'Six!'
            : left !== null && ballsLeft !== null ? `Need ${left} off ${ballsLeft}` : ''}
        </span>
      </div>
    </div>
  </header>;
}
function Table({ headings, rows, caption }: { headings: string[]; rows: ReactNode[][]; caption: string }) {
  return <div className="table-scroll"><table className="figures"><caption className="sr-only">{caption}</caption>
    <thead><tr>{headings.map(h => <th scope="col" key={h}>{h}</th>)}</tr></thead>
    <tbody>{rows.map((row, i) => <tr key={i}>{row.map((cell, j) => j === 0
      ? <th scope="row" key={j}>{cell}</th> : <td key={j}>{cell}</td>)}</tr>)}</tbody>
  </table></div>;
}
function BowlingTable({ innings, names }: { innings: Innings; names?: string[] }) {
  const rows = names ? names.map(name => {
    const b = innings.bowling.find(line => line.name === name);
    return b ? [b.name, b.overs, b.maidens, b.runs, b.wickets, b.economy.toFixed(2)] : [name, '—', '—', '—', '—', '—'];
  }) : innings.bowling.map(b => [b.name, b.overs, b.maidens, b.runs, b.wickets, b.economy.toFixed(2)]);
  return rows.length ? <Table caption="Bowling figures" headings={['Bowler', 'O', 'M', 'R', 'W', 'Econ']}
    rows={rows} /> : <Empty>No bowling figures recorded.</Empty>;
}
function BallMarker({ ball }: { ball: Ball }) {
  return <span className={'ball-token ' + ballTone(ball)}
    aria-label={`Ball ${ballLabel(ball)}: ${ballResult(ball)}`}>{ballResult(ball)}</span>;
}
export function OverGroups({ balls, limit = 4 }: { balls: Ball[]; limit?: number }) {
  const groups = new Map<number, Ball[]>();
  for (const ball of balls) groups.set(ball.over, [...(groups.get(ball.over) ?? []), ball]);
  return <div className="over-groups">{groups.size ? [...groups].reverse().slice(0, limit).map(([number, deliveries]) =>
    <div className="over-row" key={number}><strong>Over {number}</strong>
      <div className="ball-tokens">{deliveries.map(b => <BallMarker key={b.seq} ball={b} />)}</div>
      <span className="over-total">{deliveries.reduce((n, b) => n + b.runsBat + b.extras, 0)} runs</span>
    </div>) : <Empty>No deliveries recorded yet.</Empty>}</div>;
}
export function teamsInPlay(card: Card | null) {
  const innings = card?.predictionWindow.innings;
  if (!card || (innings !== 1 && innings !== 2) || card.teams.length < 2) return null;
  return { batting: card.teams[innings === 1 ? 0 : 1], bowling: card.teams[innings === 1 ? 1 : 0] };
}
export function LivePanel({ card, data, balls, compact = false }: { card: Card | null; data: GameScorecard | null; balls: Ball[]; compact?: boolean }) {
  const innings = data?.innings.find(i => i.number === card?.predictionWindow.innings);
  const current = balls.filter(b => b.innings === card?.predictionWindow.innings);
  const bowler = card?.bowlers[0];
  const previous = [...current].reverse().find(b => b.bowler !== bowler)?.bowler;
  const stand = innings?.partnerships.at(-1);
  const wicketIndex = current.reduce((index, b, i) => b.wicket ? i : index, -1);
  const completeStand = wicketIndex >= 0 || (current[0]?.over === 1 && current[0]?.ballInOver === 1);
  const standBalls = current.slice(wicketIndex + 1);
  const liveStand = completeStand ? {
    runs: standBalls.reduce((n, b) => n + b.runsBat + b.extras, 0),
    balls: standBalls.filter(b => b.legal).length
  } : null;
  const lastWicket = innings?.fall.at(-1);
  const wicketBall = [...current].reverse().find(b => !!b.wicket);
  const wicketText = wicketBall
    ? `${lastWicket?.wicket === wicketBall.score.wickets ? lastWicket.player ?? wicketBall.wicket : wicketBall.wicket} · ${wicketBall.score.runs}/${wicketBall.score.wickets}`
    : lastWicket ? `${lastWicket.player ?? 'Unknown batter'} · ${lastWicket.runs}/${lastWicket.wicket}`
    : card?.score.wickets ? `Wickets: ${card.score.wickets} · details unavailable` : 'No wickets yet';
  const latest = current.at(-1);
  const teams = teamsInPlay(card);
  if (!card) return <Empty>Loading live match…</Empty>;
  return <div className="panel-stack live-panel">
    <div className="teams-in-play" aria-label="Teams in play">
      <div><span>Batting</span><strong>{teams?.batting ?? 'Unavailable'}</strong></div>
      <div><span>Bowling</span><strong>{teams?.bowling ?? 'Unavailable'}</strong></div>
    </div>
    <section><h2>At the crease</h2>
      <Table caption="Current batting" headings={['Batter', 'R', 'B', '4s', '6s', 'SR']}
        rows={card.batters.map((name, i) => {
          const b = card.battingFigures.find(x => x.name === name) ?? { runs: 0, balls: 0, fours: 0, sixes: 0 };
          return [<span>{name}{i === 0 && <span className="strike-mark" aria-label="on strike"> *</span>}</span>,
            b.runs, b.balls, b.fours, b.sixes, b.balls ? strikeRate(b.runs, b.balls) : '0.0'];
        })} />
    </section>
    <section><h2>Bowling now</h2><p className="detail-line">Current · {bowler ?? '—'} {previous && <> / Previous · {previous}</>}</p>
      {innings ? <BowlingTable innings={innings} names={[bowler, previous].filter((n): n is string => !!n)} />
      : <Table caption="Current bowling" headings={['Bowler', 'O', 'M', 'R', 'W', 'Econ']}
          rows={[bowler, previous].filter((n): n is string => !!n).map(name => {
            const b = card.bowlingFigures.find(x => x.name === name);
            return [name, b?.overs ?? '—', '—', b?.runs ?? '—', b?.wickets ?? '—',
              b && b.legalBalls ? (b.runs * 6 / b.legalBalls).toFixed(2) : '—'];
          })} />}</section>
    {!compact && <section className="fact-row"><div><h3>Partnership</h3><p>{liveStand
      ? `${liveStand.runs} (${liveStand.balls} balls)`
      : stand && !stand.endedWithWicket ? `${stand.runs} (${stand.balls} balls)` : '—'}</p></div>
      <div><h3>Last wicket</h3><p>{wicketText}</p></div></section>}
    <section><h2>Recent balls</h2><OverGroups balls={compact ? current.slice(-12) : current} limit={compact ? 2 : 4} /></section>
    <section><h2>Latest commentary</h2><div className="latest-row">{latest ? <CommentaryRow ball={latest} /> : <Empty>Waiting for the first delivery.</Empty>}</div></section>
  </div>;
}
export function ScorecardPanel({ data }: { data: GameScorecard | null }) {
  if (!data?.innings.length) return <Empty>No innings have been recorded yet.</Empty>;
  return <div className="panel-stack">{data.innings.map(i => <section className="innings-card" key={i.number}>
    <h2>Innings {i.number} <span className="heading-score">{i.runs}/{i.wickets} · {overs(i.legalBalls)} overs</span></h2>
    <Table caption={`Innings ${i.number} batting`} headings={['Batter', 'Dismissal', 'R', 'B', '4s', '6s', 'SR']}
      rows={i.batting.map(b => [b.name, b.dismissal ? [b.dismissal, b.bowler].filter(Boolean).join(' · ') : 'Not out',
        b.runs, b.balls, b.fours, b.sixes, strikeRate(b.runs, b.balls)])} />
    <p className="detail-line"><b>Extras</b> {Object.entries(i.extras).map(([type, n]) => `${type} ${n}`).join(' · ') || '0'}</p>
    <p className="detail-line"><b>Total</b> {i.runs}/{i.wickets} ({overs(i.legalBalls)} overs)</p>
    <p className="detail-line"><b>Yet to bat</b> Playing XI not recorded</p>
    <h3>Bowling</h3><BowlingTable innings={i} />
    <h3>Fall of wickets</h3>{i.fall.length ? <p className="detail-line">{i.fall.map(f => `${f.runs}/${f.wicket} ${f.player ?? 'Unknown'} (${f.ball})`).join(' · ')}</p> : <Empty>{i.wickets ? `${i.wickets} wickets recorded; details unavailable.` : 'No wickets yet.'}</Empty>}
    <h3>Partnerships</h3>{i.partnerships.length ? <Table caption="Partnerships" headings={['Batters', 'R', 'B']}
      rows={i.partnerships.map(p => [[p.first, p.second].filter(Boolean).join(' / '), p.runs, p.balls])} /> : <Empty>No partnerships recorded.</Empty>}
  </section>)}</div>;
}
function CommentaryRow({ ball: b }: { ball: Ball }) {
  const kind = ballTone(b);
  return <article className={'commentary-row ' + kind}><div className="commentary-marker"><b className="ball-index">{ballLabel(b)}</b><BallMarker ball={b} /></div>
    <div><strong>{b.wicket ? 'Wicket' : b.runsBat === 6 ? 'Six' : b.runsBat === 4 ? 'Four' : `${ballResult(b)} runs`}</strong>
      <span className="commentary-source">{b.commentarySource === 'ai' ? 'AI commentary' : 'Template'}</span>
      <p title={b.commentary || `${b.bowler} to ${b.striker}`}>{b.commentary || `${b.bowler} to ${b.striker}`}</p></div></article>;
}
export function InningsSummaryCards({ summaries, live = false }: { summaries: InningsSummary[]; live?: boolean }) {
  return <>{summaries.map(s => <aside className="summary" key={`${s.game}-${s.innings}`}>
    <h3>{live ? 'Live innings highlights' : 'Innings summary'} · Innings {s.innings} · Game {s.game}</h3>
    {!live && <p>{s.summary}</p>}
    <ol>{s.highlights.map((line, i) => <li key={i}>{line}</li>)}</ol>
    <p>{live ? 'Computed from live deliveries' : s.source === 'ai' ? 'AI-written' : s.source === 'mixed' ? 'AI-assisted and computed' : 'Computed'}</p>
  </aside>)}</>;
}
export function CommentaryPanel({ balls }: { balls: Ball[] }) {
  const [filter, setFilter] = useState<'All' | 'Wickets' | 'Boundaries'>('All');
  const groups = new Map<string, Ball[]>();
  for (const b of balls) {
    const key = `${b.innings}-${b.over}`;
    groups.set(key, [...(groups.get(key) ?? []), b]);
  }
  return <><div className="filter-bar" aria-label="Commentary filter">{(['All', 'Wickets', 'Boundaries'] as const).map(f =>
    <button key={f} aria-pressed={filter === f} onClick={() => setFilter(f)}>{f}</button>)}</div>
    <div className="commentary-list">{!balls.length && <Empty>No commentary recorded yet.</Empty>}{[...groups.values()].reverse().map(group => {
      const last = group.at(-1)!;
      const visible = [...group].reverse().filter(b => filter === 'All' || (filter === 'Wickets' ? !!b.wicket : b.runsBat === 4 || b.runsBat === 6));
      if (!visible.length) return null;
      return <section className="commentary-over" key={`${last.innings}-${last.over}`}>
        <h3>Innings {last.innings} · Over {last.over}</h3>
        {group.filter(b => b.legal).length === 6 && <p className="over-summary">Over end · {group.reduce((n, b) => n + b.runsBat + b.extras, 0)} runs · {group.filter(b => b.wicket).length} wickets · {last.score.runs}/{last.score.wickets}</p>}
        {visible.map(b => <CommentaryRow key={b.seq} ball={b} />)}
      </section>;
    })}</div></>;
}
export function OversPanel({ data }: { data: GameScorecard | null }) {
  return data?.innings.length ? <div className="panel-stack">{data.innings.map(i => <section key={i.number}>
    <h2>Innings {i.number}</h2>{i.overs.length ? i.overs.map(o => <div className="over-row" key={o.number}>
      <strong>Over {o.number}</strong><div className="ball-tokens">{data.balls.filter(b => b.innings === i.number && b.over === o.number).map(b =>
        <BallMarker key={b.seq} ball={b} />)}</div>
      <span className="over-total">{o.runs} runs · {o.wickets} wkts · {o.endScore}/{o.endWickets}</span>
    </div>) : <Empty>No overs recorded.</Empty>}
  </section>)}</div> : <Empty>No overs recorded yet.</Empty>;
}
export function MatchInfo({ card, balls }: { card: Card | null; balls: Ball[] }) {
  const observed = [...new Set(balls.flatMap(b => [b.striker, b.nonStriker, b.bowler]))];
  return <div className="panel-stack"><section>
    <p className="detail-line"><b>Teams</b> {card?.teams.join(' · ') ?? 'Loading…'}</p>
    <p className="detail-line"><b>Playing XI</b> A confirmed XI is not recorded in the match data.</p>
    <h3>Players observed in deliveries</h3><div className="players-scroll">{observed.length
      ? <ul className="player-list">{observed.map(n => <li key={n}>{n}</li>)}</ul> : <Empty>No players recorded yet.</Empty>}</div>
  </section></div>;
}
