import { createContext, useContext, useEffect, useState } from 'react';
import { Navigate, useLocation } from 'react-router-dom';
import { request, TOKEN_KEY } from './api';
import { claimsFromToken } from './lib';

const Context = createContext(null);
export function AuthProvider({ children }) {
  const [user, setUser] = useState(() => claimsFromToken(sessionStorage.getItem(TOKEN_KEY) || ''));
  const [expired, setExpired] = useState(false);
  useEffect(() => {
    const expire = () => { sessionStorage.removeItem(TOKEN_KEY); setUser(null); setExpired(true); };
    window.addEventListener('gavel:expired', expire);
    const interval = setInterval(() => { if (user && Date.now() >= user.expires) expire(); }, 1000);
    return () => { clearInterval(interval); window.removeEventListener('gavel:expired', expire); };
  }, [user]);
  async function login(body) {
    const token = await request('/login', { method: 'POST', body, anonymous: true });
    const claims = claimsFromToken(token);
    if (!claims) throw new Error('Không đọc được phiên đăng nhập từ máy chủ.');
    sessionStorage.setItem(TOKEN_KEY, token); setUser(claims); setExpired(false);
    return claims;
  }
  function logout() { sessionStorage.removeItem(TOKEN_KEY); setUser(null); setExpired(false); }
  return <Context.Provider value={{ user, login, logout, expired }}>{children}</Context.Provider>;
}
export const useAuth = () => useContext(Context);
export function Protected({ children, admin = false }) {
  const { user } = useAuth(); const location = useLocation();
  if (!user) return <Navigate to="/login" state={{ from: location.pathname + location.search }} replace/>;
  if (admin && !user.admin) return <Navigate to="/auctions" replace/>;
  return children;
}
