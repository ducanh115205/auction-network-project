import test from 'node:test';
import assert from 'node:assert/strict';
import { startAuction, startBlockReason, bidViewState } from '../src/auction-flow.js';
const now = Date.parse('2026-11-12T10:00:00+07:00');
const auction = { status: 'SCHEDULED', endTime: '2026-11-12T10:30:00' };
test('start gate rejects terminal, paused and active states, expired and missing end time', () => {
  assert.equal(startBlockReason(auction, now), '');
  for (const status of ['ENDED','CANCELLED','PAUSED','ACTIVE']) assert.ok(startBlockReason({...auction,status},now));
  assert.ok(startBlockReason({...auction,endTime:'2026-11-12T10:00:00'},now));
  assert.ok(startBlockReason({...auction,endTime:null},now));
});
test('start rechecks latest state and does not send mutation if another admin cancelled', async () => {
  const calls=[];
  await assert.rejects(startAuction(5,async (...args)=>{calls.push(args);return {...auction,status:'CANCELLED'};}));
  assert.equal(calls.length,1);
});
test('start uses PATCH /start without command body after a fresh read', async () => {
  const calls=[];
  await startAuction(5,async (...args)=>{calls.push(args);return {...auction,endTime:'2099-01-01T00:00:00'};});
  assert.deepEqual(calls,[['/auctions/5'],['/admin/auctions/5/start',{method:'PATCH'}]]);
});
test('deadline is not presented as a finalized result before server confirms ENDED', () => {
  assert.equal(bidViewState({...auction,status:'ACTIVE'},now),'unavailable');
  assert.equal(bidViewState({...auction,status:'ACTIVE',endTime:'2026-11-12T10:00:00'},now),'expired');
  assert.equal(bidViewState({...auction,status:'ENDED'},now),'ended');
  assert.equal(bidViewState(auction,now),'waiting');
  assert.equal(bidViewState({...auction,status:'PAUSED'},now),'paused');
  assert.equal(bidViewState({...auction,status:'CANCELLED'},now),'cancelled');
});
