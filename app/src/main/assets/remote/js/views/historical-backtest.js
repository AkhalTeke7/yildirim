import {api} from '../api.js';
import {button, el, field, modal} from '../ui.js';
import {createChart} from '../chart.js';
import {aggregateHistory, openHistoryTrade, advanceHistoryTrade, closeHistoryTrade} from '../historical-simulation.js';

/** Each browser's replay and simulated trades stay local to the open panel. */
export function openHistoricalBacktest(symbol) {
  let disposed=false, downloading=false, stopDownload=false, busy=false, running=false, timer=null, progressTimer=null;
  let historySupported=false, available=false, bars=[], position=null, trades=[], pendingGap=false, uncertain=false, uncertainCount=0, timeframe=1;
  const message=el('p',{class:'history-status',role:'status',text:'Checking history on the phone…'});
  const note=el('p',{class:'history-note',text:'HistData bid M1 · fixed UTC−5 · simulated trades only. History is stored on the phone; the live chart and alerts are separate.'});
  const indexWarning=el('p',{class:'history-warning',hidden:true,text:'This index CFD is from a different provider than the live chart; quotes and contract details differ.'});
  const date=field({label:'Start date (YYYY-MM-DD, UTC−5)',value:'2000-01-01',type:'date'});
  const quantity=field({label:'Quantity (base units)',value:'1000',type:'number'});
  const spread=field({label:'Spread (price)',value:'0',type:'number'});
  const fee=field({label:'Fee per side',value:'0',type:'number'});
  const stop=field({label:'Stop (optional)',type:'number'});
  const target=field({label:'Target (optional)',type:'number'});
  const summary=el('div',{class:'history-summary'}), tradeList=el('div',{class:'history-trades'});
  const chartHost=el('div',{class:'history-chart'});
  const chart=createChart(chartHost);
  const replay=el('div',{class:'history-replay',hidden:true});
  const request=(action, extra={})=>api.post('/api/markets/history',{symbol,action,...extra});
  function setMessage(text){if(!disposed) message.textContent=text;}
  async function pollDownloadProgress(){
    if(!downloading||disposed)return;
    try {
      const state=await api.get(`/api/markets/history/progress?symbol=${encodeURIComponent(symbol)}`);
      if(downloading&&!disposed&&state.active&&state.message)setMessage(state.message);
    } catch { /* the period request remains authoritative */ }
    if(downloading&&!disposed)progressTimer=window.setTimeout(pollDownloadProgress,1000);
  }
  function display() {
    if (disposed) return;
    replay.hidden=!bars.length;
    download.disabled=!historySupported || busy || running || !!position;
    download.querySelector('span').textContent=downloading?'Stop after this period':'Download history';
    open.disabled=!available || busy || downloading || running || !!position;
    next.disabled=!bars.length || busy || running || downloading || pendingGap;
    play.disabled=!bars.length || (busy && !running) || downloading || pendingGap;
    play.querySelector('span').textContent=running?'Pause':'Play';
    gapButton.hidden=!pendingGap;
    buy.disabled=sell.disabled=!bars.length || busy || running || downloading || !!position || pendingGap;
    closeTrade.disabled=!position || busy || running || downloading;
    if (!bars.length) return;
    const bar=bars.at(-1), local=new Date(bar.t-5*3600000).toISOString().slice(0,16).replace('T',' ');
    summary.textContent=`Revealed through ${local} UTC−5 · ${position?`Open ${position.side} @ ${position.entry}`:'Flat'} · ${trades.length} trades · net ${trades.reduce((n,t)=>n+t.net,0).toFixed(2)} (quote currency)${uncertainCount||uncertain?' · outcomes across gaps are estimates':''}`;
    tradeList.replaceChildren(...trades.slice(-10).reverse().map(t=>el('div',{text:`${t.position.side} ${t.position.entry} → ${t.exitPrice} · ${t.reason} · ${t.net.toFixed(2)}`})));
    chart.update({symbol:`HISTDATA:${symbol}`, interval:timeframe<60?String(timeframe):`${timeframe/60}H`, candles:aggregateHistory(bars,timeframe), replay:true});
  }
  async function refreshAvailability() {
    const info=await api.get(`/api/markets/history?symbol=${encodeURIComponent(symbol)}`);
    historySupported=true;available=info.available;indexWarning.hidden=!info.differentFeed;
    setMessage(available?'Local history ready. Choose a start date.':'No history on this phone yet.');display();
  }
  const download=button('Download history',{onClick:async()=>{
    if(downloading){stopDownload=true;setMessage('Stopping after the current period finishes on the phone…');return}
    downloading=true;stopDownload=false;display();
    progressTimer=window.setTimeout(pollDownloadProgress,250);
    try {
      setMessage('Requesting available periods from HistData…');
      const {periods}=await request('periods');
      const missing=[];
      for(let i=0;i<periods.length && !stopDownload && !disposed;i++){
        setMessage(`Downloading ${i+1}/${periods.length} · ${periods[i]} (monthly fallback if needed)…`);
        await new Promise(resolve=>window.setTimeout(resolve,300));
        if (stopDownload || disposed) break;
        const result=await request('download',{period:periods[i]});
        missing.push(...(Array.isArray(result.missing) ? result.missing : []));
        if(result.imported === undefined || result.imported > 0) available=true;
        display();
      }
      if(!disposed) setMessage(stopDownload?'Download stopped; completed periods kept.':missing.length?`History partially downloaded. Unavailable: ${missing.join(', ')}. Retry later.`:'History download complete. Choose a start date.');
    } catch(e){
      // A failed annual request can have committed individual fallback months.
      try { available=(await api.get(`/api/markets/history?symbol=${encodeURIComponent(symbol)}`)).available; } catch {}
      setMessage(`${e.message}. Completed periods are kept; retry to resume.`);
    }
    finally {downloading=false;window.clearTimeout(progressTimer);progressTimer=null;display();}
  }});
  const open=button('Open backtest',{onClick:async()=>{
    if(!date.input.value) {setMessage('Choose a valid start date.');return}
    busy=true;display();
    try {const data=await request('open',{date:date.input.value});if(!data.found){setMessage('No downloaded bars at or after this date.');return}
      bars=data.candles;position=null;trades=[];pendingGap=false;uncertain=false;uncertainCount=0;setMessage('Replay ready · steps use M1.');
    } catch(e){setMessage(e.message)} finally {busy=false;display()}
  }});
  async function advance(allowGap=false) {
    if(busy || !bars.length || disposed)return false;
    busy=true;display();
    try {
      const previous=bars.at(-1);
      const data=await request('next',{after:previous.t,positionOpen:!!position,allowGap});
      if(disposed)return false;
      if(data.gap){pendingGap=true;setMessage('Gap before next bar. Stop or target may have been hit: close now or continue under an assumption.');return false}
      if(!data.found){setMessage('End of downloaded history.');return false}
      const bar=data.candles[0], gap=bar.t-previous.t>60000;
      if(gap&&position) uncertain=true;
      pendingGap=false;
      if(position){const result=advanceHistoryTrade(position,bar);if(result.trade){trades.push(result.trade);if(uncertain)uncertainCount++;uncertain=false;position=null;setMessage(`${result.trade.reason} · ${result.trade.net.toFixed(2)} quote currency`)}else position=result.position}
      bars=[...bars,bar].slice(-5000);
      if(gap)setMessage('Data gap before this candle; no missing bars were fabricated.');
      return true;
    }catch(e){setMessage(e.message);return false}finally{busy=false;display()}
  }
  const next=button('Next bar',{onClick:()=>advance()});
  const play=button('Play',{onClick:()=>{
    if(running){running=false;window.clearTimeout(timer);display();return}
    running=true;display();
    const step=async()=>{if(!running||disposed)return;const ok=await advance();if(!ok||!running||disposed){running=false;display();return}timer=window.setTimeout(step,250)};
    step();
  }});
  const gapButton=button('Continue across gap',{variant:'red',onClick:()=>advance(true)});
  function trade(side){try{
    const opt=input=>input.value.trim()===''?null:Number(input.value);
    if ([quantity, spread, fee].some(f=>f.input.value.trim()==='')) throw new Error('Enter quantity, spread and fee.');
    position=openHistoryTrade(side,bars.at(-1),Number(quantity.input.value),opt(stop.input),opt(target.input),Number(spread.input.value),Number(fee.input.value));
    uncertain=false;setMessage(`${side} opened at ${position.entry}`);display();
  }catch(e){setMessage(e.message)}}
  const buy=button('Buy',{onClick:()=>trade('LONG')}), sell=button('Sell',{onClick:()=>trade('SHORT')});
  const closeTrade=button('Close trade',{variant:'ghost',onClick:()=>{
    try {const result=closeHistoryTrade(position,bars.at(-1));trades.push(result);if(uncertain)uncertainCount++;position=null;uncertain=false;pendingGap=false;setMessage(`Closed · ${result.net.toFixed(2)} quote currency`);display()}catch(e){setMessage(e.message)}
  }});
  const timeButtons=[1,3,5,15,30,60,240].map(m=>button(m<60?`${m}M`:`${m/60}H`,{variant:'ghost',onClick:()=>{timeframe=m;timeButtons.forEach((b,i)=>b.setAttribute('aria-pressed',String([1,3,5,15,30,60,240][i]===m)));display()}}));
  timeButtons[0].setAttribute('aria-pressed','true');
  replay.append(el('div',{class:'history-row history-timeframes'},...timeButtons),chartHost,
    el('div',{class:'history-row'},next,play,gapButton),
    el('p',{class:'history-note',text:'Steps are one minute. Stops win when both levels are hit in one bar. Gaps and partial higher-timeframe bars can affect results. Trades are session-only.'}),
    el('div',{class:'history-grid'},quantity,spread,fee,stop,target),el('div',{class:'history-row'},buy,sell,closeTrade),summary,tradeList);
  const body=el('div',{class:'history-panel'},note,indexWarning,message,el('div',{class:'history-row'},download),
    el('p',{class:'history-note',text:'Keep this panel open while downloading. Stopping or closing the panel stops future periods; an in-flight period may finish on the phone. Completed periods are retained.'}),date,open,replay);
  const dialog=modal({title:`Historical backtest · ${symbol}`,body,onClose:()=>{disposed=true;stopDownload=true;running=false;window.clearTimeout(timer);window.clearTimeout(progressTimer);chart.destroy()}});
  dialog.node.querySelector('.modal').classList.add('modal--history');
  display();refreshAvailability().catch(e=>setMessage(e.message));
  return dialog;
}
