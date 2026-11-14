import { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { AlertCircle, ArrowRight, Clock3, ImageOff, Inbox, LoaderCircle, RefreshCw, X } from 'lucide-react';
import { countdown, imageUrl, money, parseDate, statuses } from './lib';
import { useNow } from './hooks';

export function PageHeader({ eyebrow = 'KHÔNG GIAN ĐẤU GIÁ', title, subtitle, action }) { return <div className="page-header"><div><div className="eyebrow">{eyebrow}</div><h1>{title}</h1>{subtitle && <p>{subtitle}</p>}</div>{action}</div>; }
export function Status({ value }) { const status = statuses[value] || { label: value || 'Chưa xác định', tone: 'gray' }; return <span className={`status ${status.tone}`}><span/>{status.label}</span>; }
export function ProductImage({ src, alt, className = '' }) {
  const url = imageUrl(src); const [broken, setBroken] = useState(false);
  useEffect(() => setBroken(false), [src]);
  return url && !broken ? <img className={`product-photo ${className}`} src={url} alt={alt} onError={() => setBroken(true)} loading="lazy" referrerPolicy="no-referrer"/> : <div className={`image-fallback ${className}`} role="img" aria-label={`${alt} — chưa có ảnh`}><ImageOff size={36} strokeWidth={1.2}/><span>Chưa có ảnh</span></div>;
}
export function Timer({ auction, now }) {
  if (auction.status === 'SCHEDULED') return <><Clock3 size={15}/> Chờ quản trị viên mở phiên</>;
  if (auction.status === 'PAUSED') return <><Clock3 size={15}/> Đang tạm dừng</>;
  if (['ENDED', 'CANCELLED'].includes(auction.status)) return <><Clock3 size={15}/> {statuses[auction.status].label}</>;
  const time = auction.status === 'SCHEDULED' ? auction.startTime : auction.endTime;
  if ((parseDate(time)?.getTime() || 0) <= now) return <><Clock3 size={15}/> Chờ cập nhật trạng thái</>;
  return <><Clock3 size={15}/><span>{auction.status === 'SCHEDULED' ? 'Bắt đầu sau' : 'Còn lại'}</span><b>{countdown(time, now)}</b></>;
}
export function AuctionCard({ auction, now }) { return <article className="auction-card"><Link to={`/auctions/${auction.id}`} className="card-image" aria-label={`Xem ${auction.item?.name || 'phiên đấu giá'}`}><ProductImage src={auction.item?.images?.[0]} alt={auction.item?.name || 'Vật phẩm'}/><Status value={auction.status}/></Link><div className="card-body"><p className="card-description">{auction.item?.description || 'Khám phá thông tin chi tiết của vật phẩm.'}</p><Link className="card-title" to={`/auctions/${auction.id}`}>{auction.item?.name || `Phiên #${auction.id}`}</Link><div className="card-price"><span>Giá hiện tại</span><strong>{money(auction.currentPrice)}</strong></div><div className="timer"><Timer auction={auction} now={now}/></div><Link className="button dark full" to={`/auctions/${auction.id}`}>Vào phiên đấu giá <ArrowRight size={17}/></Link></div></article>; }
export function ErrorMessage({ error, onRetry }) { if (!error) return null; return <div className="error-box" role="alert"><AlertCircle size={20}/><div><strong>Chưa thể hoàn tất</strong><p>{error.message || error}</p></div>{onRetry && <button className="button secondary" onClick={onRetry}><RefreshCw size={15}/> Thử lại</button>}</div>; }
export function Empty({ title = 'Chưa có dữ liệu', children, action }) { return <div className="empty-state"><span className="empty-symbol"><Inbox size={30} strokeWidth={1.3}/></span><h2>{title}</h2><p>{children}</p>{action}</div>; }
export function Loading() { return <div className="loading" role="status"><LoaderCircle className="spin" size={24}/> Đang tải dữ liệu…</div>; }
export function ResourceState({ resource, children }) { if (resource.loading) return <Loading/>; if (resource.error) return <ErrorMessage error={resource.error} onRetry={resource.reload}/>; return children; }
export function RefreshButton({ resource }) { return <button className="button secondary" disabled={resource.loading} onClick={resource.reload}><RefreshCw size={16} className={resource.loading ? 'spin' : ''}/> Làm mới</button>; }
export function FormField({ label, children, hint }) { return <label className="field"><span>{label}</span>{children}{hint && <small>{hint}</small>}</label>; }
export function SubmitButton({ busy, children }) { return <button className="button primary" type="submit" disabled={busy}>{busy ? <><LoaderCircle size={17} className="spin"/> Đang xử lý…</> : children}</button>; }
export function Modal({ title, children, onClose, busy = false }) {
  const ref = useRef(null); const close = useRef(onClose); close.current = onClose;
  useEffect(() => { const dialog = ref.current; const previous = document.activeElement; dialog.showModal(); return () => { dialog.close(); previous?.focus?.(); }; }, []);
  return <dialog ref={ref} className="modal" onCancel={event => { event.preventDefault(); if (!busy) close.current(); }}><div className="modal-heading"><h2>{title}</h2><button className="icon-button" aria-label="Đóng" onClick={onClose} disabled={busy}><X size={20}/></button></div>{children}</dialog>;
}
export function AuctionClock({ auction }) { const now = useNow(); return <div className="timer detail-timer"><Timer auction={auction} now={now}/></div>; }
