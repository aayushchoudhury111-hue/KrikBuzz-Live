import { useEffect, useState } from 'react';

function keyBytes(key: string): Uint8Array<ArrayBuffer> {
  const padded = (key + '='.repeat((4 - key.length % 4) % 4)).replace(/-/g, '+').replace(/_/g, '/');
  return Uint8Array.from(atob(padded), c => c.charCodeAt(0));
}

export function PushOptIn({ token, login }: { token: string; login: () => void }) {
  const [key, setKey] = useState(''), [subscribed, setSubscribed] = useState(false);
  const [message, setMessage] = useState(''), [busy, setBusy] = useState(false);
  useEffect(() => {
    if (!('serviceWorker' in navigator) || !('PushManager' in window) || !('Notification' in window)) return;
    let cancelled = false;
    void fetch('/api/push/config').then(r => r.ok ? r.json() : null).then(async config => {
      if (!config?.enabled || !config.publicKey || cancelled) return;
      const registration = await navigator.serviceWorker.getRegistration('/');
      const sub = await registration?.pushManager.getSubscription();
      if (!cancelled) { setKey(config.publicKey); setSubscribed(!!sub); }
    }).catch(() => {});
    return () => { cancelled = true; };
  }, []);
  async function toggle() {
    if (!token) { login(); return; }
    setBusy(true); setMessage('');
    const post = async (path: string, body: unknown) => {
      const r = await fetch('/api/push/' + path, { method: 'POST',
        headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + token }, body: JSON.stringify(body) });
      if (!r.ok) throw Error('Could not update wicket notifications.');
    };
    try {
      const registration = await navigator.serviceWorker.getRegistration('/');
      if (!registration?.active) throw Error('The service worker is not ready yet.');
      const existing = await registration.pushManager.getSubscription();
      if (subscribed && existing) {
        await post('unsubscribe', { endpoint: existing.endpoint });
        await existing.unsubscribe(); setSubscribed(false); setMessage('Wicket notifications off.');
      } else {
        if (await Notification.requestPermission() !== 'granted') throw Error('Notification permission was denied.');
        const sub = existing ?? await registration.pushManager.subscribe({ userVisibleOnly: true, applicationServerKey: keyBytes(key) });
        await post('subscribe', sub.toJSON()); setSubscribed(true); setMessage('Wicket notifications on.');
      }
    } catch (e) { setMessage(e instanceof Error ? e.message : 'Notifications unavailable.'); }
    finally { setBusy(false); }
  }
  if (!key) return null;
  return <div><button type="button" disabled={busy} onClick={() => void toggle()}>
    {subscribed ? 'Turn off wicket alerts' : 'Enable wicket alerts'}</button>
    {message && <p role="status">{message}</p>}</div>;
}
