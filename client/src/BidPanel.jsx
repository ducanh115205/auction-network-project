import { useState } from 'react';
import { Link } from 'react-router-dom';
import { Clock3, Gavel, Minus, Plus, Trophy, WifiOff } from 'lucide-react';
import { useAuth } from './auth';
import { useNow } from './hooks';
import { money } from './lib';
import { bidViewState } from './auction-flow';

const copy = {
  waiting: ['Chờ quản trị viên mở phiên', 'Phiên chỉ bắt đầu khi quản trị viên xác nhận mở.'],
  paused: ['Phiên đang tạm dừng', 'Bạn có thể tiếp tục đặt giá khi phiên được mở lại.'],
  expired: ['Đã hết thời gian hiển thị', 'Đang chờ máy chủ xác nhận kết quả. Hãy làm mới thông tin phiên.'],
  cancelled: ['Phiên đã bị hủy', 'Phiên này không tiếp tục nhận lượt đặt giá.'],
  unknown: ['Chưa thể xác định trạng thái', 'Hãy làm mới thông tin trước khi tham gia.'],
  unavailable: ['Phiên đang diễn ra', 'Nhập mức giá bạn muốn đặt.'],
};

export function BidPanel({ auction, live }) {
  const { user } = useAuth();
  const now = useNow();
  const state = bidViewState(auction, now);
  const [draft, setDraft] = useState('');
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState('');
  const suggested = Number(auction.currentPrice) + Number(auction.step);
  const validSuggestion = Number.isSafeInteger(suggested) && suggested > 0;
  const amount = draft === '' ? (validSuggestion ? String(suggested) : '') : draft;
  const editable = state === 'unavailable' && validSuggestion && live.status === 'ready' && !busy;
  const invalid = amount === '' || !Number.isSafeInteger(Number(amount)) || Number(amount) < suggested;
  async function submitBid() {
    if (!editable || invalid) return;
    setBusy(true); setResult('');
    try {
      const response = await live.bid(Number(amount));
      setDraft('');
      setResult(response?.message || 'Đặt giá thành công.');
    } catch (error) { setResult(error.message); }
    finally { setBusy(false); }
  }
  function adjust(direction) {
    const next = Number(amount) + direction * Number(auction.step);
    if (Number.isSafeInteger(next) && next > 0) setDraft(String(next));
  }
  if (state === 'ended') {
    const hasWinner = auction.winningUserId != null || Boolean(auction.winningUsername);
    const won = auction.winningUserId != null && user?.userId != null && String(auction.winningUserId) === String(user.userId);
    return <section className="auction-result" aria-label="Kết quả đấu giá">
      <Trophy size={30}/><span>KẾT QUẢ PHIÊN</span>
      <h3>{won ? 'Bạn đã thắng phiên này!' : hasWinner ? 'Phiên đã có người thắng' : 'Chưa có người thắng được ghi nhận'}</h3>
      <p>{hasWinner ? `Người thắng: ${auction.winningUsername || '#' + auction.winningUserId}` : 'Máy chủ chưa trả về người thắng cho phiên này.'}</p>
      {hasWinner && <strong>{money(auction.currentPrice)}</strong>}
      <Link className="button secondary full" to={won ? '/me/inventory' : '/auctions'}>{won ? 'Xem kho vật phẩm' : 'Khám phá phiên khác'}</Link>
    </section>;
  }
  const [title, description] = copy[state];
  return <section className="bid-workspace" aria-label="Đặt giá">
    <div className={`bid-state ${state}`}><Clock3 size={19}/><div><strong>{title}</strong><p>{description}</p></div></div>
    {!['cancelled', 'expired'].includes(state) && <>
      <label className="field" htmlFor="bid-amount"><span>Mức giá dự kiến (VND)</span></label>
      <div className="bid-stepper">
        <button type="button" aria-label="Giảm một bước giá" disabled={!editable || Number(amount) <= Number(auction.step)} onClick={() => adjust(-1)}><Minus size={18}/></button>
        <input id="bid-amount" type="number" inputMode="numeric" min="1" step="1" max={Number.MAX_SAFE_INTEGER} value={amount} disabled={!editable} onChange={e => setDraft(e.target.value)} aria-describedby="bid-draft-note" aria-invalid={invalid}/>
        <button type="button" aria-label="Tăng một bước giá" disabled={!editable || !Number.isSafeInteger(Number(amount) + Number(auction.step))} onClick={() => adjust(1)}><Plus size={18}/></button>
      </div>
      <p id="bid-draft-note" className="form-note">{invalid ? `Nhập số nguyên hợp lệ từ ${money(suggested)} trở lên.` : `Mỗi nút tăng/giảm thay đổi ${money(auction.step)}.`}</p>
      <button type="button" className="button primary full" disabled={!editable || invalid} onClick={submitBid}><Gavel size={18}/> {busy ? 'Đang gửi…' : 'Đặt giá'}</button>
      {result && <p role="status">{result}</p>}
      <div className="connection-label"><WifiOff size={15}/> {live.status === 'ready' ? 'Đã kết nối phiên đấu giá' : live.error || 'Đang kết nối phiên đấu giá…'}</div>
    </>}
  </section>;
}

export function AuctionActivity() {
  return <section className="panel auction-activity"><div className="section-heading"><h2>Diễn biến phiên</h2></div>
    <div className="activity-placeholder"><Gavel size={25}/><h3>Giá và trạng thái được cập nhật tại thông tin phiên</h3><p>Lịch sử lượt đặt giá của bạn có tại liên kết bên dưới.</p><Link className="table-link" to="/me/bids">Xem lịch sử đặt giá của tôi →</Link></div>
  </section>;
}
