import { parseDate } from './lib.js';

// UI checks improve feedback. The server must enforce these rules atomically too.
export function startBlockReason(auction, now = Date.now()) {
  if (auction.status !== 'SCHEDULED') return 'Chỉ có thể bắt đầu phiên đang chờ.';
  const end = parseDate(auction.endTime);
  if (!end || end.getTime() <= now) return 'Giờ kết thúc đã qua hoặc không hợp lệ. Chưa thể bắt đầu phiên này.';
  return '';
}

export async function startAuction(id, send) {
  const path = `/admin/auctions/${encodeURIComponent(id)}/start`;
  const latest = await send(`/auctions/${encodeURIComponent(id)}`);
  const reason = startBlockReason(latest);
  if (reason) throw new Error(reason);
  return send(path, { method: 'PATCH' });
}

export function bidViewState(auction, now = Date.now()) {
  if (auction.status === 'ENDED') return 'ended';
  if (auction.status === 'CANCELLED') return 'cancelled';
  if (auction.status === 'PAUSED') return 'paused';
  if (auction.status === 'SCHEDULED') return 'waiting';
  if (auction.status !== 'ACTIVE') return 'unknown';
  const end = parseDate(auction.endTime);
  if (!end) return 'unknown';
  return end.getTime() <= now ? 'expired' : 'unavailable';
}
