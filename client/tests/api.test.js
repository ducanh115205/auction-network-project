import test from 'node:test';
import assert from 'node:assert/strict';
import { request } from '../src/api.js';

test('API supports raw Spring string responses without masking JSON or HTTP errors', async () => {
  const originalFetch = globalThis.fetch;
  const originalStorage = globalThis.sessionStorage;
  globalThis.sessionStorage = { getItem: () => null };
  try {
    globalThis.fetch = async () => new Response('Đăng ký thành công', { headers: { 'content-type': 'application/json' } });
    assert.equal(await request('/public/register', { method: 'POST', body: {}, anonymous: true }), 'Đăng ký thành công');
    globalThis.fetch = async () => new Response('raw.jwt.token', { headers: { 'content-type': 'application/json' } });
    assert.equal(await request('/login', { method: 'POST', anonymous: true }), 'raw.jwt.token');
    globalThis.fetch = async () => new Response('Tên đăng nhập đã tồn tại', { status: 400, headers: { 'content-type': 'application/json' } });
    await assert.rejects(request('/public/register', { method: 'POST', anonymous: true }), e => e.status === 400 && e.message.includes('đã tồn tại'));
    globalThis.fetch = async () => new Response('[]', { headers: { 'content-type': 'application/json' } });
    assert.deepEqual(await request('/auctions'), []);
    globalThis.fetch = async () => new Response('broken', { headers: { 'content-type': 'application/json' } });
    await assert.rejects(request('/auctions'), /dữ liệu không hợp lệ/);
    globalThis.fetch = async () => new Response('Unauthorized', { status: 401, headers: { 'content-type': 'application/json' } });
    await assert.rejects(request('/login', { method: 'POST', anonymous: true }), e => e.status === 401);
  } finally {
    globalThis.fetch = originalFetch;
    globalThis.sessionStorage = originalStorage;
  }
});