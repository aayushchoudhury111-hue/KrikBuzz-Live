import React, { FormEvent, useCallback, useEffect, useRef, useState } from 'react';
import { createRoot } from 'react-dom/client';
import './style.css';
import './navigation.css';
import { mergeChats, type Chat } from './chatView';
import { ballLabel, receiveBall, receiveCommentary, receiveSnapshot, type Card, type MatchView } from './matchView';

const sections = [
 { id:'Commentary', label:'Commentary', hint:'Live ball updates' },
 { id:'Predict', label:'Predictions', hint:'Pick over runs' },
 { id:'Leaderboard', label:'Leaderboard', hint:'View rankings' },
 { id:'Chat', label:'Chat', hint:'Talk to fans' },
 { id:'Ask', label:'Ask the match', hint:'Ask about play' },
] as const;
type Rank={rank:number;name:string;points:number;correct:number;total:number};
type AskAnswer={answer:string;grounded:boolean};
function App(){
 const [view,setView]=useState<MatchView>({card:null,feed:[],pending:[]});
 const {card,feed}=view;
 const [chats,setChats]=useState<Chat[]>([]),[ranks,setRanks]=useState<Rank[]>([]),[status,setStatus]=useState('Connecting'),[tab,setTab]=useState('Commentary'),[error,setError]=useState(''),[busy,setBusy]=useState(false),[leaderboardLoading,setLeaderboardLoading]=useState(false),[chatLoading,setChatLoading]=useState(false),[inningsSummary,setInningsSummary]=useState('');
 const [token,setToken]=useState(()=>localStorage.getItem('krikbuzz-token')||''),[userName,setUserName]=useState(()=>localStorage.getItem('krikbuzz-name')||''),[authOpen,setAuthOpen]=useState(false),[authMode,setAuthMode]=useState<'login'|'signup'>('login'),[email,setEmail]=useState(''),[password,setPassword]=useState(''),[name,setName]=useState(''),[message,setMessage]=useState(''),[bucket,setBucket]=useState(''),[askQuestion,setAskQuestion]=useState(''),[askAnswer,setAskAnswer]=useState<AskAnswer|null>(null),[askLoading,setAskLoading]=useState(false);
 const last=useRef(0),socket=useRef<WebSocket|null>(null),retries=useRef(0),timer=useRef<number|undefined>(undefined);
 const authHeaders=()=>token?{'Authorization':`Bearer ${token}`}:{};
 const refresh=useCallback(async()=>{try{
  const r=await fetch('/api/matches/demo');if(!r.ok)throw Error('Scoreboard unavailable');
  const snapshot=await r.json() as Card;
  setView(v=>receiveSnapshot(v,snapshot));last.current=Math.max(last.current,snapshot.lastSeq);setError('');
 }catch(e){setError(e instanceof Error?e.message:'Could not load match')}},[]);
 const loadLeaderboard=useCallback(async()=>{setLeaderboardLoading(true);try{const r=await fetch('/api/matches/demo/leaderboard');if(!r.ok)throw Error('Leaderboard unavailable');setRanks((await r.json()).leaderboard);setError('')}catch(e){setError(e instanceof Error?e.message:'Could not load leaderboard')}finally{setLeaderboardLoading(false)}},[]);
 const loadChat=useCallback(async()=>{setChatLoading(true);try{const r=await fetch('/api/matches/demo/chat');if(!r.ok)throw Error('Chat unavailable');const body=await r.json() as {messages:Chat[]};setChats(a=>mergeChats(a,body.messages));setError('')}catch(e){setError(e instanceof Error?e.message:'Could not load chat')}finally{setChatLoading(false)}},[]);
 useEffect(()=>{
  let dead=false;
  const connect=()=>{
   if(dead)return;
   const scheme=location.protocol==='https:'?'wss:':'ws:';
   const ws=new WebSocket(`${scheme}//${location.host}/ws?matchId=demo&since=${last.current}`);
   socket.current=ws;setStatus(navigator.onLine?'Connecting':'Offline');
   ws.onopen=()=>{(window as any).__ballAt=Date.now();retries.current=0;setStatus('Live')};
   ws.onmessage=e=>{try{
    const message=JSON.parse(e.data);
    if(message.type==='ball'){
     (window as any).__ballAt=Date.now();
     const ball=message as import('./matchView').Ball;
     if(ball.seq<=last.current)return;
     if(ball.seq>last.current+1)void refresh();
     if(ball.seq===last.current+1)last.current=ball.seq;
     setView(v=>receiveBall(v,ball));
     if(ball.wicket)void refresh();
    }else if(message.type==='commentary')setView(v=>receiveCommentary(v,message.ballSeq,message.text));
    else if(message.type==='prediction_window'&&message.over===1)void refresh();
    else if(message.type==='innings_summary')setInningsSummary(message.text);
    else if(message.type==='chat'&&message.message){const incoming=message.message as Chat;setChats(a=>mergeChats(a,[incoming]));}
    else if(message.type==='leaderboard')void loadLeaderboard();
   }catch{}};
   ws.onclose=()=>{if(dead)return;setStatus(navigator.onLine?'Reconnecting':'Offline');timer.current=window.setTimeout(connect,Math.min(10000,500*2**retries.current++)*(.75+Math.random()*.5))};
   ws.onerror=()=>ws.close();
  };
  void refresh().finally(connect);
  const wake=()=>{if(!dead&&socket.current?.readyState!==WebSocket.OPEN)connect()};
  const stale=window.setInterval(()=>{if(Date.now()-Number((window as any).__ballAt||Date.now())>8000&&socket.current?.readyState===WebSocket.OPEN){socket.current.close();setStatus('Reconnecting')}},2000);
  window.addEventListener('online',wake);document.addEventListener('visibilitychange',wake);
  return()=>{dead=true;window.clearInterval(stale);window.clearTimeout(timer.current);window.removeEventListener('online',wake);document.removeEventListener('visibilitychange',wake);socket.current?.close()};
 },[loadLeaderboard,refresh]);
 useEffect(()=>{if(card)last.current=Math.max(last.current,card.lastSeq)},[card?.lastSeq]);
 useEffect(()=>{if(tab==='Leaderboard')void loadLeaderboard();if(tab==='Chat')void loadChat()},[tab,loadChat,loadLeaderboard]);
 const logout=()=>{localStorage.removeItem('krikbuzz-token');localStorage.removeItem('krikbuzz-name');setToken('');setUserName('');setError('Please sign in again to continue.');};
 const request=async(path:string,options:RequestInit={})=>{const r=await fetch(path,{...options,headers:{'Content-Type':'application/json',...authHeaders(),...(options.headers||{})} as any});if(r.status===401){logout();throw Error('Your session expired. Please sign in again.')}const body=await r.json().catch(()=>({}));if(!r.ok)throw Error(body.message||`Request failed (${r.status})`);return body};
 const submitAuth=async(e:FormEvent)=>{e.preventDefault();setBusy(true);setError('');try{const result=await request(`/api/auth/${authMode}`,{method:'POST',body:JSON.stringify(authMode==='signup'?{email,password,name}:{email,password})});setToken(result.token);setUserName(result.user.name);localStorage.setItem('krikbuzz-token',result.token);localStorage.setItem('krikbuzz-name',result.user.name);setAuthOpen(false);setPassword('')}catch(err){setError(err instanceof Error?err.message:'Sign in failed')}finally{setBusy(false)}};
 const submitPrediction=async()=>{if(!token){setAuthOpen(true);return}if(!card||!bucket)return;setBusy(true);setError('');try{await request('/api/matches/demo/predictions',{method:'POST',body:JSON.stringify({innings:card.predictionWindow.innings,over:card.predictionWindow.over,bucket})});setError(`Prediction saved for over ${card.predictionWindow.over}.`);setBucket('')}catch(e){setError(e instanceof Error?e.message:'Prediction failed')}finally{setBusy(false)}};
 const submitChat=async(e:FormEvent)=>{e.preventDefault();if(!token){setAuthOpen(true);return}if(!message.trim())return;setBusy(true);setError('');try{const saved=await request('/api/matches/demo/chat',{method:'POST',body:JSON.stringify({text:message})}) as Chat;setChats(a=>mergeChats(a,[saved]));setMessage('')}catch(e){setError(e instanceof Error?e.message:'Message failed')}finally{setBusy(false)}};
 const submitAsk=async(e:FormEvent)=>{e.preventDefault();if(!token){setAuthOpen(true);return}if(!askQuestion.trim())return;setAskLoading(true);setError('');setAskAnswer(null);try{setAskAnswer(await request('/api/matches/demo/ask',{method:'POST',body:JSON.stringify({question:askQuestion})}) as AskAnswer)}catch(err){setError(err instanceof Error?err.message:'Could not get an answer')}finally{setAskLoading(false)}};
 const tabKey=(e:React.KeyboardEvent<HTMLElement>)=>{if(e.key!=='ArrowRight'&&e.key!=='ArrowLeft')return;const tabs=Array.from(e.currentTarget.querySelectorAll<HTMLButtonElement>('[role=tab]'));const current=tabs.findIndex(t=>t===document.activeElement);const next=(current+(e.key==='ArrowRight'?1:tabs.length-1))%tabs.length;tabs[next]?.focus();tabs[next]?.click();e.preventDefault()};
 const recent=feed.slice(-24).reverse();const lastBall=feed.at(-1);const thisOver=lastBall&&card&&lastBall.game===card.game&&lastBall.innings===card.predictionWindow.innings?feed.filter(b=>b.game===lastBall.game&&b.innings===lastBall.innings&&b.over===lastBall.over):[];
 return <main className="app"><header><div><small>KRIKBUZZ LIVE · GAME {card?.game??1}</small><h1>{card?.title??'Live Match Centre'}</h1><p>{card?.teams?.join(' vs ')??'Ball by ball cricket'}</p></div><div className="head-actions"><span className={'connection '+status.toLowerCase()}><i/>{status}</span>{token?<button className="account" onClick={logout}>{userName} · Log out</button>:<button className="account" onClick={()=>setAuthOpen(true)}>Log in</button>}</div></header>
 <section className="scoreboard" aria-live="polite"><div className="bigscore">{card?`${card.score.runs}/${card.score.wickets}`:'—/—'}<small> {card?.score.overs??'0.0'} overs</small></div><div className="stats"><span>RUN RATE<strong>{card?.score.runRate?.toFixed(2)??'0.00'}</strong></span><span>TARGET<strong>{card?.score.target||'—'}</strong></span><span>GAME<strong>{card?.game??'—'}</strong></span></div><div className="players"><span>Batting<strong>{card?.batters?.join(' · ')??'Loading…'}</strong></span><span>Bowling<strong>{card?.bowlers?.join(' · ')??'Loading…'}</strong></span></div><div className="figure-grid"><section><b>Batting figures</b>{card?.battingFigures?.length?card.battingFigures.map(x=><p key={x.name}><strong>{x.name}</strong><span>{x.runs} ({x.balls}) · 4s {x.fours} · 6s {x.sixes}</span></p>):<small>No batting figures yet</small>}</section><section><b>Bowling figures</b>{card?.bowlingFigures?.length?card.bowlingFigures.map(x=><p key={x.name}><strong>{x.name}</strong><span>{x.overs} overs · {x.runs} runs · {x.wickets} wkts</span></p>):<small>No bowling figures yet</small>}</section></div><div className="this-over"><span>This over</span><div>{thisOver.length?thisOver.map(b=><b key={`${b.game}-${b.seq}`} aria-label={`${b.wicket?'Wicket':b.extraType||`${b.runsBat+b.extras} runs`} at ball ${b.ballInOver}`}>{b.wicket?'W':b.extraType==='wide'?'Wd':b.extraType==='no-ball'?'Nb':b.runsBat+b.extras}</b>):<small>Waiting for first ball</small>}</div></div></section>
 <div className="section-picker"><p className="section-prompt">Match sections <span>Choose what to explore</span></p><nav className="match-nav" role="tablist" aria-label="Match sections" onKeyDown={tabKey}>{sections.map(({id,label,hint})=><button role="tab" aria-selected={tab===id} tabIndex={tab===id?0:-1} id={`tab-${id.toLowerCase()}`} aria-controls="match-panel" className={tab===id?'selected':''} onClick={()=>setTab(id)} key={id}><span>{label}</span><small>{hint}</small></button>)}</nav></div>
 {error&&<div className="notice" role="alert">{error}{tab==='Leaderboard'?<button onClick={()=>void loadLeaderboard()}>Retry</button>:tab==='Chat'?<button onClick={()=>void loadChat()}>Retry</button>:tab==='Commentary'?<button onClick={()=>void refresh()}>Retry</button>:<button aria-label="Dismiss" onClick={()=>setError('')}>×</button>}</div>}
 <section className="feed" id="match-panel" role="tabpanel" aria-labelledby={`tab-${tab.toLowerCase()}`}>
 {tab==='Commentary'&&<><div className="feedhead"><h2>Live commentary</h2><span>{feed.length?`Latest · #${feed.at(-1)?.seq}`:'Waiting for first ball'}</span></div>{inningsSummary&&<aside className="summary" aria-live="polite"><strong>Innings summary</strong><p>{inningsSummary}</p></aside>}{recent.length?recent.map(b=><article className="ball" key={`${b.game}-${b.seq}`}><b className="over">{ballLabel(b)}</b><div><strong>{b.wicket?`WICKET · ${b.wicket}`:b.runsBat===4?'FOUR':b.runsBat===6?'SIX':`${b.runsBat+b.extras} run${b.runsBat+b.extras===1?'':'s'}`}</strong><p>{b.commentary||`${b.bowler} to ${b.striker}`}</p></div><span className="seq">#{b.seq}</span></article>):<div className="empty" aria-live="polite">{card?'Waiting for the next delivery…':'Loading match feed…'}</div>}</>}
 {tab==='Predict'&&<><div className="feedhead"><h2>Predict the over</h2><span>{card?.predictionWindow.open?'OPEN':'LOCKED'}</span></div><p className="muted">How many runs will over {card?.predictionWindow.over??1} produce?</p><div className="bucket-row">{['0-5','6-10','11+'].map(x=><button key={x} className={`bucket ${bucket===x?'chosen':''}`} onClick={()=>setBucket(x)} aria-pressed={bucket===x}>{x}<small>runs</small></button>)}</div><button className="primary" disabled={!bucket||busy||!card?.predictionWindow.open} onClick={()=>void submitPrediction()}>{token?'Lock prediction':'Log in to predict'}</button><p className="fine">Exact bucket earns 10 points · adjacent bucket earns 3.</p></>}
 {tab==='Leaderboard'&&<><div className="feedhead"><h2>Leaderboard</h2><button className="refresh" onClick={()=>void loadLeaderboard()} disabled={leaderboardLoading}>Refresh</button></div>{leaderboardLoading?<div className="empty" role="status">Loading leaderboard…</div>:ranks.length?<div className="rank-list">{ranks.map(r=><div className="rank" key={r.rank}><b>{r.rank}</b><strong>{r.name}<small>{r.correct} correct · {r.total} predictions</small></strong><em>{r.points} pts</em></div>)}</div>:<div className="empty">No predictions yet. Make the first one!</div>}</>}
 {tab==='Chat'&&<><div className="feedhead"><h2>Match chat</h2><span>Be kind · 280 characters max</span></div><div className="chat-list" aria-live="polite">{chatLoading?<div className="empty">Loading messages…</div>:chats.length?chats.map(c=><article className="chat" key={c.id}><b>{c.name}</b><p>{c.text}</p><time>{new Date(c.createdAt).toLocaleTimeString([], {hour:'2-digit',minute:'2-digit'})}</time></article>):<div className="empty">No messages yet. Start the conversation.</div>}</div><form className="chat-form" onSubmit={e=>void submitChat(e)}><label className="sr-only" htmlFor="chat-message">Your message</label><input id="chat-message" maxLength={280} value={message} onChange={e=>setMessage(e.target.value)} placeholder={token?'Say something about the match…':'Log in to join the chat'} onFocus={()=>{if(!token)setAuthOpen(true)}}/><button className="primary" disabled={busy||!message.trim()}>Send</button></form></>}
 {tab==='Ask'&&<><div className="feedhead"><h2>Ask the match</h2><span>Answers use this game’s score data</span></div><div className="ask-suggestions" aria-label="Suggested questions">{['Where is the match happening?','Who is batting?','Who is bowling?','What is the stadium type?'].map(q=><button key={q} type="button" onClick={()=>{setAskQuestion(q);setAskAnswer(null)}}>{q}</button>)}</div><form className="ask-form" onSubmit={e=>void submitAsk(e)}><label htmlFor="ask-question">What would you like to know?</label><textarea id="ask-question" maxLength={300} rows={3} value={askQuestion} onChange={e=>setAskQuestion(e.target.value)} placeholder="Who is the top scorer?"/><div className="ask-actions"><small>{askQuestion.length}/300</small><button className="primary" disabled={askLoading||!askQuestion.trim()}>{askLoading?'Checking match data…':token?'Ask':'Log in to ask'}</button></div></form>{askLoading&&<div className="empty" role="status">Checking the scorecard…</div>}{askAnswer&&<div className="ask-answer" aria-live="polite"><strong>{askAnswer.grounded?'Match data answer':'Unable to answer from this match'}</strong><p>{askAnswer.answer}</p></div>}</>}
 </section>
 <footer>Live match centre <span>Updates automatically</span></footer>
 {authOpen&&<div className="modal-shade" onMouseDown={e=>{if(e.target===e.currentTarget)setAuthOpen(false)}}><section className="modal" role="dialog" aria-modal="true" aria-labelledby="auth-title"><button className="close" onClick={()=>setAuthOpen(false)} aria-label="Close">×</button><small>KRIKBUZZ FAN ACCOUNT</small><h2 id="auth-title">{authMode==='login'?'Welcome back':'Create your account'}</h2><div className="mode-switch"><button className={authMode==='login'?'active':''} onClick={()=>setAuthMode('login')}>Log in</button><button className={authMode==='signup'?'active':''} onClick={()=>setAuthMode('signup')}>Sign up</button></div><form onSubmit={e=>void submitAuth(e)}>{authMode==='signup'&&<label>Name<input required value={name} onChange={e=>setName(e.target.value)} autoComplete="name"/></label>}<label>Email<input type="email" required value={email} onChange={e=>setEmail(e.target.value)} autoComplete="email"/></label><label>Password<input type="password" required minLength={8} value={password} onChange={e=>setPassword(e.target.value)} autoComplete={authMode==='login'?'current-password':'new-password'}/></label><button className="primary" disabled={busy}>{busy?'Please wait…':authMode==='login'?'Log in':'Create account'}</button></form></section></div>}
 </main>
}
createRoot(document.getElementById('root')!).render(<React.StrictMode><App/></React.StrictMode>);
