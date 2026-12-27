export type Chat = { id: number; name: string; text: string; createdAt: string };

export function mergeChats(previous: Chat[], incoming: Chat[]): Chat[] {
  const byId = new Map<number, Chat>();
  for (const message of [...previous, ...incoming]) byId.set(message.id, message);
  return [...byId.values()].sort((a, b) => a.id - b.id).slice(-50);
}

// A history response is authoritative, including an empty list after a clear.
// Preserve only socket messages received while that request was in flight.
export function reconcileChatHistory(history: Chat[], arrivals: Chat[]): Chat[] {
  return mergeChats(history, arrivals);
}
