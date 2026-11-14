export class ApiError extends Error {
  constructor(message, status, fields = {}) { super(message); this.status = status; this.fields = fields; }
}
// JWT storage is scoped to the browser tab. The backend validates its signature
// and authorization; decoding claims in React only controls presentation.
export const TOKEN_KEY = 'gavel.session';
export async function request(path, { method = 'GET', body, signal, anonymous = false } = {}) {
  const token = anonymous ? null : sessionStorage.getItem(TOKEN_KEY);
  // Existing Spring write endpoints return raw strings, sometimes labeled JSON.
  const textResponse = path === '/login' || method !== 'GET';
  const headers = { Accept: textResponse ? 'text/plain, application/json' : 'application/json' };
  if (token) headers.Authorization = `Bearer ${token}`;
  const multipart = typeof FormData !== 'undefined' && body instanceof FormData;
  if (body !== undefined && !multipart) headers['Content-Type'] = 'application/json';
  let response;
  try {
    response = await fetch(`/api${path}`, { method, headers, body: body === undefined ? undefined : multipart ? body : JSON.stringify(body), signal });
  } catch (error) {
    if (error.name === 'AbortError') throw error;
    throw new ApiError('Không kết nối được máy chủ. Kiểm tra backend rồi thử lại.', 0);
  }
  const raw = await response.text();
  let data = raw;
  if (response.headers.get('content-type')?.includes('application/json')) {
    try { data = JSON.parse(raw); } catch {
      if (response.ok && !textResponse) {
        throw new ApiError('Máy chủ trả về dữ liệu không hợp lệ.', response.status);
      }
      // Preserve text for string-returning endpoints and error handling.
      data = raw;
    }
  }
  if (!response.ok) {
    if (response.status === 401 && !anonymous) {
      sessionStorage.removeItem(TOKEN_KEY);
      window.dispatchEvent(new Event('gavel:expired'));
    }
    const fields = data && typeof data === 'object' && !('timestamp' in data) ? data : {};
    const message = response.status >= 500 ? 'Máy chủ chưa xử lý được yêu cầu. Hãy kiểm tra thông tin và thử lại.'
      : response.status === 403 ? 'Bạn không có quyền thực hiện thao tác này.'
      : response.status === 401 ? (anonymous ? 'Tên đăng nhập hoặc mật khẩu không đúng.' : 'Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.')
      : typeof data === 'string' && data && !data.startsWith('<') ? data
      : Object.values(fields).filter(v => typeof v === 'string').join(' · ') || 'Yêu cầu không thành công.';
    throw new ApiError(message, response.status, fields);
  }
  return data;
}
