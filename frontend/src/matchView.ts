export type Ball = {
  type: string; seq: number; game: number; innings: number; over: number; ballInOver: number;
  striker: string; nonStriker: string; bowler: string; runsBat: number; extras: number;
  extraType: string | null; legal: boolean; wicket: string | null; commentary: string; commentarySource?: string;
  playerOut?: string | null;
  stateAfter?: { game: number; innings: number; striker: string; nonStriker: string; bowler: string; score: Ball['score'] };
  score: { runs: number; wickets: number; legalBalls: number; overs: string; runRate: number; target: number | null };
};
export type BatterFigure = { name: string; runs: number; balls: number; fours: number; sixes: number };
export type BowlerFigure = { name: string; overs: string; legalBalls: number; runs: number; wickets: number };
export type LiveHighlights = { game: number; innings: number; summary: string; highlights: string[]; source: string };
export type Card = {
  title: string; teams: string[]; score: Ball['score']; batters: string[]; bowlers: string[];
  battingFigures: BatterFigure[]; bowlingFigures: BowlerFigure[]; recentBalls: Ball[];
  lastSeq: number; game: number; predictionWindow: { game: number; innings: number; over: number; open: boolean };
  liveHighlights?: LiveHighlights | null; overTotals?: Record<string, number>;
};
export type MatchView = { card: Card | null; feed: Ball[]; pending: Ball[] };

export function ballLabel(ball: Pick<Ball, 'over' | 'ballInOver'>): string {
  return `${ball.over - 1}.${ball.ballInOver}`;
}

function mergeBalls(...groups: Ball[][]): Ball[] {
  const bySeq = new Map<number, Ball>();
  for (const group of groups) for (const ball of group) bySeq.set(ball.seq, ball);
  return [...bySeq.values()].sort((a, b) => a.seq - b.seq).slice(-300);
}

function highlights(game: number, innings: number, score: Ball['score'], batting: BatterFigure[],
  bowling: BowlerFigure[], totals: Record<string, number>): LiveHighlights | null {
  if (!batting.length || !bowling.length || !Object.keys(totals).length) return null;
  const top = batting.reduce((a, b) => b.runs > a.runs ? b : a);
  const best = bowling.reduce((a, b) => b.wickets > a.wickets || (b.wickets === a.wickets && b.runs < a.runs) ? b : a);
  const over = Object.entries(totals).reduce((a, b) => b[1] > a[1] ? b : a);
  const lines = [`Innings score: ${score.runs}/${score.wickets}. Top scorer: ${top.name} made ${top.runs} runs from ${top.balls} balls.`,
    `Best bowling figures: ${best.name}, ${best.wickets} wickets for ${best.runs} runs.`,
    `Highest-scoring over: ${over[0]}, ${over[1]} runs.`];
  return { game, innings, summary: lines.join(' '), highlights: lines, source: 'computed' };
}

function advanceCard(card: Card, ball: Ball): Card {
  if (ball.seq <= card.lastSeq) return card;
  const newInnings = card.game !== ball.game || card.predictionWindow.innings !== ball.innings;
  const batting = new Map<string, BatterFigure>((newInnings ? [] : card.battingFigures).map(x => [x.name, x] as const));
  for (const name of [ball.striker, ball.nonStriker]) {
    if (!batting.has(name)) batting.set(name, { name, runs: 0, balls: 0, fours: 0, sixes: 0 });
  }
  const striker = batting.get(ball.striker)!;
  batting.set(ball.striker, { ...striker, runs: striker.runs + ball.runsBat,
    balls: striker.balls + (ball.extraType === 'wide' ? 0 : 1),
    fours: striker.fours + (ball.runsBat === 4 ? 1 : 0), sixes: striker.sixes + (ball.runsBat === 6 ? 1 : 0) });
  const bowling = new Map<string, BowlerFigure>((newInnings ? [] : card.bowlingFigures).map(x => [x.name, x] as const));
  const previous = bowling.get(ball.bowler) || { name: ball.bowler, overs: '0.0', legalBalls: 0, runs: 0, wickets: 0 };
  const legalBalls = previous.legalBalls + (ball.legal ? 1 : 0);
  bowling.set(ball.bowler, { ...previous, legalBalls, overs: `${Math.floor(legalBalls / 6)}.${legalBalls % 6}`,
    runs: previous.runs + ball.runsBat + ball.extras,
    wickets: previous.wickets + (ball.wicket && ball.wicket.toLowerCase().replace(/[^a-z]/g, '') !== 'runout' ? 1 : 0) });
  const after = ball.stateAfter;
  const changed = !!after && (after.game !== ball.game || after.innings !== ball.innings);
  const totals = { ...(newInnings ? {} : card.overTotals) };
  totals[ball.over] = (totals[ball.over] ?? 0) + ball.runsBat + ball.extras;
  const nextGame = after?.game ?? ball.game, nextInnings = after?.innings ?? ball.innings;
  return { ...card, lastSeq: ball.seq, game: after?.game ?? ball.game, score: after?.score ?? ball.score,
    batters: after ? [after.striker, after.nonStriker] : [ball.striker, ball.nonStriker],
    bowlers: [after?.bowler ?? ball.bowler], battingFigures: changed ? [] : [...batting.values()],
    bowlingFigures: changed ? [] : [...bowling.values()], recentBalls: mergeBalls(card.recentBalls, [ball]).slice(-20),
    overTotals: changed ? {} : totals,
    liveHighlights: changed ? null : highlights(nextGame, nextInnings, after?.score ?? ball.score,
      [...batting.values()], [...bowling.values()], totals),
    predictionWindow: { game: after?.game ?? ball.game, innings: after?.innings ?? ball.innings,
      over: changed ? 1 : ball.over + 1, open: true } };
}

export function receiveBall(view: MatchView, ball: Ball): MatchView {
  return drainPending({ ...view, pending: mergeBalls(view.pending, [ball]) });
}

export function receiveSnapshot(view: MatchView, snapshot: Card): MatchView {
  const card = view.card && view.card.lastSeq > snapshot.lastSeq ? view.card : snapshot;
  const included = view.pending.filter(ball => ball.seq <= card.lastSeq);
  const feed = mergeBalls(snapshot.recentBalls, view.feed, included);
  return drainPending({ card, feed, pending: view.pending.filter(ball => ball.seq > card.lastSeq) });
}

function drainPending(view: MatchView): MatchView {
  if (!view.card) return view;
  let card = view.card;
  const accepted: Ball[] = [];
  const pending = view.pending.filter(ball => ball.seq > card.lastSeq);
  for (const ball of pending) {
    if (ball.seq !== card.lastSeq + 1) break;
    card = advanceCard(card, ball);
    accepted.push(ball);
  }
  return { card, feed: mergeBalls(view.feed, accepted), pending: pending.slice(accepted.length) };
}

export function receiveCommentary(view: MatchView, seq: number, text: string, source = 'ai'): MatchView {
  const update = (ball: Ball) => ball.seq === seq ? { ...ball, commentary: text, commentarySource: source } : ball;
  return { ...view, feed: view.feed.map(update), pending: view.pending.map(update) };
}

