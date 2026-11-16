import test from 'node:test';
import assert from 'node:assert/strict';
import { claimsFromToken, countdown, imageUrl, parseDate, positiveInteger } from '../src/lib.js';

test('LocalDateTime is interpreted as Vietnam time, not browser local time',()=>{
  assert.equal(parseDate('2026-11-10T09:00:00').toISOString(),'2026-11-10T02:00:00.000Z');
  assert.equal(parseDate('2026-11-10T09:00:00Z').toISOString(),'2026-11-10T09:00:00.000Z');
  assert.equal(parseDate('invalid'),null);
});
test('countdown includes days and never becomes negative',()=>{
  assert.equal(countdown('2026-11-11T09:01:01',Date.parse('2026-11-10T02:00:00Z')),'1 ngày 00:01:01');
  assert.equal(countdown('2026-11-09T09:00:00',Date.parse('2026-11-10T02:00:00Z')),'00:00:00');
});
test('money and IDs reject fractional, unsafe or negative numbers',()=>{
  for(const bad of ['-1','0','1.5','not a number','9007199254740992']) assert.throws(()=>positiveInteger(bad,'Giá'));
  assert.equal(positiveInteger('100000','Giá'),100000);
});
test('images allow only absolute HTTP(S) URLs',()=>{
  assert.equal(imageUrl('javascript:alert(1)'),''); assert.equal(imageUrl('data:image/svg+xml,test'),'');
  assert.equal(imageUrl('https://example.com/image.jpg'),'https://example.com/image.jpg');
});
test('JWT presentation parsing rejects invalid or expired claims',()=>{
  const token=body=>`a.${Buffer.from(JSON.stringify(body)).toString('base64url')}.b`;
  assert.equal(claimsFromToken('broken'),null);
  assert.equal(claimsFromToken(token({sub:'user',exp:1})),null);
  const claims=claimsFromToken(token({sub:'Người dùng',exp:Math.floor(Date.now()/1000)+60,roles:['ROLE_ADMIN']}));
  assert.equal(claims.username,'Người dùng');assert.equal(claims.admin,true);
});
