import test from 'node:test';
import assert from 'node:assert/strict';
import { webcrypto } from 'node:crypto';
import { AuctionConnection, websocketUrl } from '../src/realtime.js';

globalThis.crypto ||= webcrypto;
class FakeSocket {
  constructor() { this.readyState = 0; FakeSocket.instance = this; }
  open() { this.readyState = 1; this.onopen(); }
  send(data) { this.sent = JSON.parse(data); }
  receive(data) { this.onmessage({ data: JSON.stringify(data) }); }
  close() { this.readyState = 3; this.onclose(); }
}

test('correlates responses and forwards events even while a request is pending', async () => {
  const events = [];
  const connection = new AuctionConnection({ url: 'ws://example/ws/auction', WebSocketImpl: FakeSocket, onEvent: e => events.push(e), onClose: () => {} });
  const opening = connection.open(); FakeSocket.instance.open(); await opening;
  const pending = connection.request('JOIN_AUCTION', { auctionId: 1 });
  const request = FakeSocket.instance.sent;
  FakeSocket.instance.receive({ type: 'EVENT', eventType: 'BID_ACCEPTED', auctionId: 1, payload: {} });
  FakeSocket.instance.receive({ type: 'RESPONSE', requestId: request.requestId, status: 'OK', payload: { snapshot: { id: 1 } } });
  assert.equal(events.length, 1);
  assert.equal((await pending).snapshot.id, 1);
  connection.close();
});

test('rejects pending request on disconnect and constructs same-origin URL', async () => {
  const connection = new AuctionConnection({ url: 'ws://example', WebSocketImpl: FakeSocket, onEvent: () => {}, onClose: () => {} });
  const opening = connection.open(); FakeSocket.instance.open(); await opening;
  const pending = connection.request('PLACE_BID', { auctionId: 1, amount: 100 });
  FakeSocket.instance.close();
  await assert.rejects(pending, /chưa xác định/);
  assert.equal(websocketUrl({ protocol: 'https:', host: 'example.test' }), 'wss://example.test/ws/auction');
});
