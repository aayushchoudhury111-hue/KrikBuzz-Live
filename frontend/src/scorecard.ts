import type { Ball } from './matchView';

export type Batting = { name: string; runs: number; balls: number; fours: number; sixes: number; dismissal: string | null; bowler: string | null };
export type Bowling = { name: string; overs: string; maidens: number; runs: number; wickets: number; economy: number };
export type Fall = { wicket: number; runs: number; player: string | null; kind: string; bowler: string | null; ball: string };
export type Partnership = { first: string | null; second: string | null; runs: number; balls: number; endedWithWicket: boolean };
export type Over = { number: number; runs: number; wickets: number; legalBalls: number; endScore: number; endWickets: number; complete: boolean };
export type Innings = { number: number; runs: number; wickets: number; legalBalls: number; extras: Record<string, number>;
  batting: Batting[]; bowling: Bowling[]; fall: Fall[]; partnerships: Partnership[]; overs: Over[] };
export type InningsSummary = { game: number; innings: number; summary: string; highlights: string[]; source: string };
export type SummaryEvent = InningsSummary & { text: string; type: 'innings_summary' };
export type GameScorecard = { game: number; lastSeq: number; innings: Innings[]; balls: Ball[]; summaries?: InningsSummary[]; liveHighlights?: InningsSummary | null };

export const overs = (balls: number) => `${Math.floor(balls / 6)}.${balls % 6}`;
export const strikeRate = (runs: number, balls: number) => balls ? (runs * 100 / balls).toFixed(1) : '—';
export function mergeDeliveries(history: Ball[], live: Ball[], game: number | undefined): Ball[] {
  const map = new Map<number, Ball>();
  for (const b of [...history, ...live]) if (b.game === game) map.set(b.seq, b);
  return [...map.values()].sort((a, b) => a.seq - b.seq);
}
export function ballResult(b: Ball): string {
  if (b.wicket) return 'W';
  if (b.extraType === 'wide') return `Wd${b.extras > 1 ? b.extras : ''}`;
  if (b.extraType === 'no-ball') return `Nb${b.runsBat ? '+' + b.runsBat : ''}`;
  return String(b.runsBat + b.extras);
}
export function ballTone(b: Ball): string {
  if (b.wicket) return 'wicket';
  if (b.extraType === 'wide' || b.extraType === 'no-ball') return 'extra';
  if (b.runsBat === 6) return 'six';
  if (b.runsBat === 4) return 'four';
  return 'normal';
}
