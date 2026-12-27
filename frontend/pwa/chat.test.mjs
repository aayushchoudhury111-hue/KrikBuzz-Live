import test from 'node:test';
import assert from 'node:assert/strict';
import { reconcileChatHistory } from '../src/chatView.ts';

test('an empty server history clears previously displayed messages', () => {
  assert.deepEqual(reconcileChatHistory([], []), []);
});

test('messages arriving during a history request survive reconciliation once', () => {
  const message = { id: 42, name: 'Fan', text: 'Hello', createdAt: '2026-01-01T00:00:00Z' };
  assert.deepEqual(reconcileChatHistory([message], [message]), [message]);
  assert.deepEqual(reconcileChatHistory([], [message]), [message]);
});
