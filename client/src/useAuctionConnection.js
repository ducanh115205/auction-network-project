import { useCallback, useEffect, useRef, useState } from 'react';
import { TOKEN_KEY } from './api';
import { AuctionConnection, websocketUrl } from './realtime';

export function useAuctionConnection(id) {
  const connection = useRef(null);
  const [state, setState] = useState({ status: 'connecting', auction: null, error: '' });

  useEffect(() => {
    let disposed = false;
    let joined = false;
    const earlyEvents = [];
    setState({ status: 'connecting', auction: null, error: '' });
    const applyEvent = event => {
      if (String(event.auctionId) !== String(id) || !event.payload) return;
      setState(previous => ({ ...previous, auction: previous.auction ? {
        ...previous.auction, ...event.payload,
        // Event contains an ID but no username; never display the old winner's name.
        winningUsername: previous.auction.winningUserId === event.payload.winningUserId ? previous.auction.winningUsername : null,
      } : null }));
    };
    const client = new AuctionConnection({
      url: websocketUrl(window.location),
      onEvent: event => { if (!disposed) { if (joined) applyEvent(event); else earlyEvents.push(event); } },
      onClose: () => { if (!disposed) setState(s => s.status === 'error' ? s : ({ ...s, status: 'disconnected', error: 'Mất kết nối. Tải lại trang để tham gia lại.' })); },
    });
    connection.current = client;
    (async () => {
      try {
        const token = sessionStorage.getItem(TOKEN_KEY);
        if (!token) throw new Error('Vui lòng đăng nhập lại.');
        await client.open();
        await client.request('AUTH', { token });
        const result = await client.request('JOIN_AUCTION', { auctionId: Number(id) });
        if (disposed) return;
        setState({ status: 'ready', auction: result.snapshot, error: '' });
        joined = true;
        earlyEvents.forEach(applyEvent);
      } catch (error) {
        if (!disposed) setState(s => ({ ...s, status: 'error', error: error.message }));
        client.close();
      }
    })();
    return () => { disposed = true; connection.current = null; client.close(); };
  }, [id]);

  const bid = useCallback(amount => connection.current.request('PLACE_BID', { auctionId: Number(id), amount }), [id]);
  return { ...state, bid };
}
