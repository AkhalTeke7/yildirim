import fs from 'node:fs';import assert from 'node:assert/strict';
import {openHistoryTrade,advanceHistoryTrade,closeHistoryTrade} from '../../../app/src/main/assets/remote/js/historical-simulation.js';
const lines=fs.readFileSync(process.argv[2],'utf8').trim().split(/\r?\n/);
const bar={t:1000,o:100,h:102,l:99,c:101};
const long=openHistoryTrade('LONG',bar,10,95,110,1,2),short=openHistoryTrade('SHORT',bar,10,110,90,1,2);
const bars=[{t:2000,o:100,h:111,l:94,c:100},{t:2000,o:92,h:105,l:90,c:100},{t:2000,o:100,h:105,l:99,c:104}];
const results=[[long,bars[0]],[short,bars[0]],[long,bars[1]],[long,bars[2]]].map(([p,b])=>{const r=advanceHistoryTrade(p,b);return r.trade||closeHistoryTrade(r.position,b)});
for(let i=0;i<results.length;i++){const [reason,price,net]=lines[i].split('|');assert.equal(results[i].reason,reason);assert(Math.abs(results[i].exitPrice-Number(price))<1e-9);assert(Math.abs(results[i].net-Number(net))<1e-9)}
console.log('OK — web simulation matches production Kotlin for long/short, dual hits, gaps, spread and fees');
