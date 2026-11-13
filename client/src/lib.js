export const statuses = {
  SCHEDULED: { label: 'Sắp bắt đầu', tone: 'blue' },
  ACTIVE: { label: 'Đang diễn ra', tone: 'green' },
  PAUSED: { label: 'Tạm dừng', tone: 'amber' },
  ENDED: { label: 'Đã kết thúc', tone: 'gray' },
  CANCELLED: { label: 'Đã hủy', tone: 'red' },
};
export const money = value => value == null ? '—' : new Intl.NumberFormat('vi-VN', { style: 'currency', currency: 'VND', maximumFractionDigits: 0 }).format(value);
// Backend LocalDateTime has no offset. Interpret it consistently as Vietnam time,
// including on a browser configured in a different timezone.
export function parseDate(value) {
  if (!value) return null;
  const text = /(?:Z|[+-]\d{2}:?\d{2})$/.test(value) ? value : `${value}+07:00`;
  const date = new Date(text);
  return Number.isNaN(date.getTime()) ? null : date;
}
export const dateTime = value => {
  const date = parseDate(value);
  return date ? new Intl.DateTimeFormat('vi-VN', { dateStyle: 'medium', timeStyle: 'short', timeZone: 'Asia/Ho_Chi_Minh' }).format(date) : '—';
};
export function countdown(value, now = Date.now()) {
  const target = parseDate(value);
  if (!target) return '—';
  const total = Math.max(0, Math.floor((target.getTime() - now) / 1000));
  const days = Math.floor(total / 86400);
  return `${days ? `${days} ngày ` : ''}${String(Math.floor(total / 3600) % 24).padStart(2, '0')}:${String(Math.floor(total / 60) % 60).padStart(2, '0')}:${String(total % 60).padStart(2, '0')}`;
}
export function positiveInteger(value, label) {
  const result = Number(value);
  if (!Number.isSafeInteger(result) || result <= 0) throw new Error(`${label} phải là số nguyên dương trong giới hạn an toàn.`);
  return result;
}
export function imageUrl(value) {
  if (typeof value !== 'string') return '';
  try { const url = new URL(value); return ['https:', 'http:'].includes(url.protocol) ? url.href : ''; } catch { return ''; }
}
export function claimsFromToken(token) {
  try {
    const middle = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
    const bytes = Uint8Array.from(atob(middle.padEnd(Math.ceil(middle.length / 4) * 4, '=')), c => c.charCodeAt(0));
    const data = JSON.parse(new TextDecoder().decode(bytes));
    if (!data.sub || !Number.isFinite(data.exp) || data.exp * 1000 <= Date.now()) return null;
    return { username: data.sub, userId: data.userId, expires: data.exp * 1000, admin: Array.isArray(data.roles) && data.roles.includes('ROLE_ADMIN') };
  } catch { return null; }
}
