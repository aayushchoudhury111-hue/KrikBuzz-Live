import type { Ball } from './matchView';
import type { Batting, Bowling, Fall, GameScorecard, Innings, Over, Partnership } from './scorecard';

const credited = (kind: string | null) => !!kind &&
  ['bowled', 'caught', 'caughtandbowled', 'lbw', 'stumped', 'hitwicket'].includes(kind.toLowerCase().replace(/[^a-z]/g, ''));
const conceded = (b: Ball) => b.runsBat +
  (['bye', 'byes', 'leg-bye', 'leg-byes'].includes(b.extraType?.toLowerCase() ?? '') ? 0 : b.extras);

// Mirrors GameScorecard using the stored delivery snapshot and subsequent socket balls.
export function buildInnings(number: number, balls: Ball[]): Innings {
  const batting = new Map<string, Batting>(), bowling = new Map<string, Bowling>();
  const overs = new Map<number, Over & { conceded: number; bowler: string; shared: boolean }>();
  const extras: Record<string, number> = {}, fall: Fall[] = [], partnerships: Partnership[] = [];
  let first: string | null = null, second: string | null = null, runs = 0, count = 0;
  for (const b of balls) {
    for (const name of [b.striker, b.nonStriker]) if (name && !batting.has(name))
      batting.set(name, { name, runs: 0, balls: 0, fours: 0, sixes: 0, dismissal: null, bowler: null });
    const batter = batting.get(b.striker);
    if (batter) {
      batter.runs += b.runsBat; if (b.extraType !== 'wide') batter.balls++;
      if (b.runsBat === 4) batter.fours++; if (b.runsBat === 6) batter.sixes++;
    }
    if (b.extras) { const type = b.extraType?.toLowerCase() ?? 'unspecified'; extras[type] = (extras[type] ?? 0) + b.extras; }
    const bowler = bowling.get(b.bowler) ?? { name: b.bowler, overs: '0.0', maidens: 0, runs: 0, wickets: 0, economy: 0 };
    // Keep legal-ball counts separately from cricket's decimal overs notation.
    const [whole, part] = bowler.overs.split('.').map(Number);
    const legal = whole * 6 + part + (b.legal ? 1 : 0);
    bowler.overs = `${Math.floor(legal / 6)}.${legal % 6}`;
    bowler.runs += conceded(b); if (credited(b.wicket)) bowler.wickets++;
    bowler.economy = legal ? Math.round(bowler.runs * 600 / legal) / 100 : 0;
    bowling.set(b.bowler, bowler);
    const over = overs.get(b.over) ?? { number: b.over, runs: 0, wickets: 0, legalBalls: 0,
      endScore: 0, endWickets: 0, complete: false, conceded: 0, bowler: b.bowler, shared: false };
    over.shared ||= over.bowler !== b.bowler;
    over.runs += b.runsBat + b.extras; over.conceded += conceded(b);
    if (b.legal) over.legalBalls++; if (b.wicket) over.wickets++;
    over.complete = over.legalBalls >= 6; over.endScore = b.score.runs; over.endWickets = b.score.wickets;
    overs.set(b.over, over);
    if (b.wicket) {
      const out = b.playerOut ?? b.striker, dismissed = batting.get(out);
      if (dismissed) { dismissed.dismissal = b.wicket; dismissed.bowler = credited(b.wicket) ? b.bowler : null; }
      fall.push({ wicket: b.score.wickets, runs: b.score.runs, player: out, kind: b.wicket,
        bowler: credited(b.wicket) ? b.bowler : null, ball: `${b.over - 1}.${b.ballInOver}` });
    }
    const same = (first === b.striker && second === b.nonStriker) || (first === b.nonStriker && second === b.striker);
    if (!same && first !== null) { partnerships.push({ first, second, runs, balls: count, endedWithWicket: false }); runs = 0; count = 0; }
    if (!same) { first = b.striker; second = b.nonStriker; }
    runs += b.runsBat + b.extras; if (b.legal) count++;
    if (b.wicket) { partnerships.push({ first, second, runs, balls: count, endedWithWicket: true }); first = second = null; runs = count = 0; }
  }
  if (first !== null) partnerships.push({ first, second, runs, balls: count, endedWithWicket: false });
  for (const over of overs.values()) if (over.complete && !over.shared && !over.conceded) {
    const bowler = bowling.get(over.bowler); if (bowler) bowler.maidens++;
  }
  const last = balls.at(-1);
  return { number, runs: last?.score.runs ?? 0, wickets: last?.score.wickets ?? 0,
    legalBalls: last?.score.legalBalls ?? 0, extras, batting: [...batting.values()], bowling: [...bowling.values()],
    fall, partnerships, overs: [...overs.values()].map(({ number, runs, wickets, legalBalls, endScore, endWickets, complete }) =>
      ({ number, runs, wickets, legalBalls, endScore, endWickets, complete })) };
}

export function applyScorecardBalls(data: GameScorecard, incoming: Ball[]): GameScorecard {
  const fresh = incoming.filter(b => b.game === data.game && b.seq > data.lastSeq).sort((a, b) => a.seq - b.seq);
  if (!fresh.length) return data;
  let seq = data.lastSeq;
  const accepted: Ball[] = [];
  for (const b of fresh) { if (b.seq !== seq + 1) break; accepted.push(b); seq = b.seq; }
  if (!accepted.length) return data;
  const balls = [...data.balls, ...accepted];
  const grouped = new Map<number, Ball[]>();
  for (const b of balls) grouped.set(b.innings, [...(grouped.get(b.innings) ?? []), b]);
  return { ...data, balls, lastSeq: seq, innings: [...grouped].map(([n, rows]) => buildInnings(n, rows)) };
}
