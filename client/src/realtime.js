// Each browser tab owns one WebSocket and therefore one TCP session in the gateway.
export class AuctionConnection {
  constructor({ onEvent, onClose, WebSocketImpl = WebSocket, url }) {
    this.onEvent = onEvent;
    this.onClose = onClose;
    this.pending = new Map();
    this.socket = new WebSocketImpl(url);
    this.socket.onmessage = ({ data }) => {
      let message;
      try { message = JSON.parse(data); } catch { this.socket.close(); return; }
      if (message.type === 'EVENT') { this.onEvent(message); return; }
      if (message.type !== 'RESPONSE') return;
      const entry = this.pending.get(message.requestId);
      if (!entry) return;
      clearTimeout(entry.timer);
      this.pending.delete(message.requestId);
      if (message.status === 'OK') entry.resolve(message.payload);
      else entry.reject(new Error(message.error?.message || 'Máy chủ từ chối yêu cầu.'));
    };
    this.socket.onclose = () => {
      for (const entry of this.pending.values()) {
        clearTimeout(entry.timer);
        entry.reject(new Error('Mất kết nối; kết quả yêu cầu đang gửi chưa xác định.'));
      }
      this.pending.clear();
      this.onClose();
    };
  }

  open() {
    return new Promise((resolve, reject) => {
      this.socket.onopen = resolve;
      this.socket.onerror = () => reject(new Error('Không kết nối được gateway.'));
      const previousClose = this.socket.onclose;
      this.socket.onclose = event => { previousClose(event); reject(new Error('Kết nối đã đóng.')); };
    });
  }

  request(command, payload) {
    if (this.socket.readyState !== 1) return Promise.reject(new Error('Chưa kết nối gateway.'));
    const requestId = crypto.randomUUID();
    return new Promise((resolve, reject) => {
      const timer = setTimeout(() => {
        this.pending.delete(requestId);
        reject(new Error('Hết thời gian chờ; kết quả chưa xác định. Hãy kiểm tra lịch sử trước khi gửi lại.'));
        this.socket.close();
      }, 15000);
      this.pending.set(requestId, { resolve, reject, timer });
      try { this.socket.send(JSON.stringify({ type: 'REQUEST', requestId, command, payload })); }
      catch (error) { clearTimeout(timer); this.pending.delete(requestId); reject(error); }
    });
  }

  close() { this.socket.close(); }
}

export function websocketUrl(location) {
  return `${location.protocol === 'https:' ? 'wss:' : 'ws:'}//${location.host}/ws/auction`;
}
