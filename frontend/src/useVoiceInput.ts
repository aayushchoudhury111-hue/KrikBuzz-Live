import { useEffect, useRef, useState } from 'react';

type SpeechResult = { isFinal: boolean; [index: number]: { transcript: string } };
type SpeechEvent = { resultIndex: number; results: ArrayLike<SpeechResult> };
type SpeechRecognizer = {
  lang: string; continuous: boolean; interimResults: boolean;
  onstart: (() => void) | null; onresult: ((event: SpeechEvent) => void) | null;
  onend: (() => void) | null; onerror: ((event: { error: string }) => void) | null;
  start(): void; stop(): void; abort(): void;
};
type SpeechWindow = Window & {
  SpeechRecognition?: new () => SpeechRecognizer;
  webkitSpeechRecognition?: new () => SpeechRecognizer;
};
type VoiceState = 'idle' | 'starting' | 'listening' | 'stopping';

function errorMessage(code: string) {
  switch (code) {
    case 'not-allowed': return 'Microphone access was denied. Allow microphone access in your browser site settings, then try again.';
    case 'service-not-allowed': return 'Your browser blocked its speech service. Check browser permissions or use Chrome with an allowed microphone.';
    case 'audio-capture': return 'No usable microphone was found. Check your device microphone and try again.';
    case 'network': return 'The browser speech service could not connect. Check your internet connection and try again.';
    case 'no-speech': return 'No speech was detected. Try again and speak after listening starts.';
    case 'language-not-supported': return 'This speech language is unavailable. Choose another language and try again.';
    case 'aborted': return 'Voice input stopped. You can try again.';
    default: return 'Voice input could not complete. Try again or type your question.';
  }
}

export function useVoiceInput(enabled: boolean, onText: (text: string) => void) {
  const Speech = (window as SpeechWindow).SpeechRecognition ?? (window as SpeechWindow).webkitSpeechRecognition;
  const available = window.isSecureContext && !!Speech;
  const [state, setState] = useState<VoiceState>('idle');
  const [error, setError] = useState('');
  const [language, setLanguage] = useState(navigator.language || 'en-IN');
  const active = useRef<SpeechRecognizer | null>(null);
  const stopRequested = useRef(false);
  const timeout = useRef<number | undefined>(undefined);
  const onTextRef = useRef(onText);
  onTextRef.current = onText;

  const dispose = () => {
    window.clearTimeout(timeout.current);
    const r = active.current;
    active.current = null;
    if (r) {
      r.onstart = null; r.onresult = null; r.onerror = null; r.onend = null;
      try { r.abort(); } catch { /* Already stopped. */ }
    }
  };
  useEffect(() => {
    if (!enabled) { dispose(); setState('idle'); setError(''); }
    return dispose;
  }, [enabled]);

  const toggle = () => {
    if (!enabled || !available || !Speech) return;
    if (active.current) {
      stopRequested.current = true;
      setState('stopping');
      try { active.current.stop(); } catch { dispose(); setState('idle'); }
      return;
    }
    setError('');
    try {
      const r = new Speech();
      active.current = r;
      r.lang = language;
      r.continuous = false;
      r.interimResults = false;
      let received = false;
      let failed = false;
      let transcript = '';
      stopRequested.current = false;
      r.onstart = () => {
        if (active.current !== r) return;
        window.clearTimeout(timeout.current);
        if (!stopRequested.current) setState('listening');
      };
      r.onresult = event => {
        if (active.current !== r) return;
        const parts: string[] = [];
        for (let i = event.resultIndex; i < event.results.length; i++) {
          const result = event.results[i];
          if (result.isFinal && result[0]?.transcript.trim()) parts.push(result[0].transcript.trim());
        }
        if (parts.length) {
          received = true;
          transcript = [transcript, ...parts].filter(Boolean).join(' ');
          onTextRef.current(transcript.slice(0, 300));
        }
      };
      r.onerror = event => {
        if (active.current !== r) return;
        failed = true;
        window.clearTimeout(timeout.current);
        if (!(stopRequested.current && event.error === 'aborted')) setError(errorMessage(event.error));
        dispose();
        setState('idle');
      };
      r.onend = () => {
        if (active.current !== r) return;
        window.clearTimeout(timeout.current);
        active.current = null;
        setState('idle');
        if (!received && !failed && !stopRequested.current) setError(errorMessage('no-speech'));
      };
      setState('starting');
      // Start directly in the click handler so mobile browsers retain user activation.
      timeout.current = window.setTimeout(() => {
        if (active.current !== r) return;
        dispose(); setState('idle');
        setError('Speech did not start. Check the microphone permission prompt and try again.');
      }, 25000);
      r.start();
    } catch {
      dispose(); setState('idle');
      setError('Voice input could not start. Check microphone permissions and try again.');
    }
  };
  return { available, secure: window.isSecureContext, state, error, language, setLanguage, toggle };
}
