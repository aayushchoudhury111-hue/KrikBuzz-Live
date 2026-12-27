import test from 'node:test';
import assert from 'node:assert/strict';
import { receiveBall, receiveSnapshot } from '../src/matchView.ts';
import { applyScorecardBalls } from '../src/scorecardLive.ts';

const score = (runs, wickets, legalBalls) => ({ runs, wickets, legalBalls,
  overs: `${Math.floor(legalBalls / 6)}.${legalBalls % 6}`, runRate: 0, target: null });
const ball = (seq, extra = {}) => ({ type: 'ball', seq, game: 1, innings: 1, over: 1,
  ballInOver: seq, striker: 'A', nonStriker: 'B', bowler: 'X', runsBat: 1, extras: 0,
  extraType: null, legal: true, wicket: null, commentary: 'Single', score: score(seq, 0, seq),
  stateAfter: { game: 1, innings: 1, striker: 'B', nonStriker: 'A', bowler: 'X', score: score(seq, 0, seq) }, ...extra });
const card = { title: 'Match', teams: ['A', 'B'], score: score(0, 0, 0), batters: ['A', 'B'],
  bowlers: ['X'], battingFigures: [], bowlingFigures: [], recentBalls: [], lastSeq: 0, game: 1,
  predictionWindow: { game: 1, innings: 1, over: 1, open: true } };

test('socket updates post-ball strike, figures and recent balls without a REST snapshot', () => {
  let view = receiveSnapshot({ card: null, feed: [], pending: [] }, card);
  view = receiveBall(view, ball(1));
  assert.deepEqual(view.card.batters, ['B', 'A']);
  assert.equal(view.card.battingFigures[0].runs, 1);
  assert.equal(view.card.recentBalls.length, 1);
  view = receiveBall(view, ball(2, { stateAfter: { game: 1, innings: 2, striker: 'C', nonStriker: 'D',
    bowler: 'Y', score: score(0, 0, 0) } }));
  assert.equal(view.card.predictionWindow.innings, 2);
  assert.deepEqual(view.card.battingFigures, []);
  assert.equal(view.card.score.runs, 0);
});
test('scorecard applies only contiguous new balls and preserves dismissed players', () => {
  const data = { game: 1, lastSeq: 0, balls: [], innings: [] };
  const a = ball(1, { wicket: 'caught', playerOut: 'A', runsBat: 0, score: score(0, 1, 1) });
  const result = applyScorecardBalls(data, [a, ball(3)]);
  assert.equal(result.lastSeq, 1);
  assert.equal(result.innings[0].batting[0].dismissal, 'caught');
  assert.equal(result.innings[0].bowling[0].wickets, 1);
  assert.equal(result.innings[0].fall.length, 1);
  assert.equal(applyScorecardBalls(result, [a]).lastSeq, 1);
});
