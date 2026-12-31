import React, { useEffect, useState } from 'react';
import axios from 'axios';
import { useNavigate } from 'react-router-dom';
import { API_BASE_URL } from '../config';
import { getToken } from '../utils/auth';
import { fetchFavoriteTheaters, updateFavoriteTheater } from '../utils/favoriteTheaters';
import Header from './Header';
import './PublicInfo.css';

const Theaters = () => {
  const navigate = useNavigate();
  const [theaters, setTheaters] = useState([]);
  const [status, setStatus] = useState('loading');
  const [attempt, setAttempt] = useState(0);
  const [token, setToken] = useState(getToken);
  const [favorites, setFavorites] = useState([]);
  const [favoritesStatus, setFavoritesStatus] = useState(token ? 'loading' : 'signedOut');
  const [favoritesError, setFavoritesError] = useState('');
  const [favoritesAttempt, setFavoritesAttempt] = useState(0);
  const [pendingId, setPendingId] = useState(null);

  useEffect(() => {
    const updateAuth = () => setToken(getToken());
    window.addEventListener('storage', updateAuth);
    window.addEventListener('userLogin', updateAuth);
    window.addEventListener('userLogout', updateAuth);
    return () => {
      window.removeEventListener('storage', updateAuth);
      window.removeEventListener('userLogin', updateAuth);
      window.removeEventListener('userLogout', updateAuth);
    };
  }, []);

  useEffect(() => {
    let active = true;
    setFavorites([]);
    setFavoritesError('');
    setPendingId(null);
    if (!token) {
      setFavoritesStatus('signedOut');
      return () => { active = false; };
    }
    setFavoritesStatus('loading');
    fetchFavoriteTheaters(token)
      .then(ids => {
        if (active) {
          setFavorites(ids);
          setFavoritesStatus('ready');
        }
      })
      .catch(error => {
        console.error('Không thể tải rạp yêu thích:', error);
        if (active) {
          setFavoritesError('Không thể tải rạp yêu thích. Vui lòng thử lại.');
          setFavoritesStatus('error');
        }
      });
    return () => { active = false; };
  }, [token, favoritesAttempt]);

  useEffect(() => {
    let active = true;
    const load = async () => {
      setStatus('loading');
      try {
        const response = await axios.get(`${API_BASE_URL}/api/theaters`);
        if (!response.data.success || !Array.isArray(response.data.data)) throw new Error('Dữ liệu rạp không hợp lệ');
        if (active) {
          setTheaters(response.data.data);
          setStatus('ready');
        }
      } catch (error) {
        console.error('Không thể tải danh sách rạp:', error);
        if (active) setStatus('error');
      }
    };
    load();
    return () => { active = false; };
  }, [attempt]);

  const toggleFavorite = async (theater) => {
    const currentToken = getToken();
    if (!currentToken) {
      navigate('/login');
      return;
    }
    if (currentToken !== token || favoritesStatus !== 'ready' || pendingId !== null) return;
    const isFavorite = favorites.includes(theater.id);
    setPendingId(theater.id);
    setFavoritesError('');
    try {
      await updateFavoriteTheater(currentToken, theater.id, isFavorite);
      if (getToken() === currentToken) {
        setFavorites(previous => isFavorite
          ? previous.filter(id => id !== theater.id)
          : [...previous, theater.id]);
      }
    } catch (error) {
      console.error('Không thể cập nhật rạp yêu thích:', error);
      if (getToken() === currentToken) setFavoritesError('Không thể cập nhật rạp yêu thích. Vui lòng thử lại.');
    } finally {
      if (getToken() === currentToken) setPendingId(null);
    }
  };

  return (
    <>
      <Header />
      <main className="public-info">
        <h1>Tất Cả Rạp</h1>
        {favoritesError && (
          <div className="theater-favorites-error" role="alert">
            {favoritesError}
            {favoritesStatus === 'error' && (
              <button type="button" onClick={() => setFavoritesAttempt(value => value + 1)}>Thử lại</button>
            )}
          </div>
        )}
        {status === 'loading' && <p>Đang tải danh sách rạp...</p>}
        {status === 'error' && <div role="alert">Không thể tải danh sách rạp. <button onClick={() => setAttempt(value => value + 1)}>Thử lại</button></div>}
        {status === 'ready' && (theaters.length ? (
          <div className="public-info-grid">
            {theaters.map(theater => (
              <article className={`public-info-card theater-card${theater.status === 'PAUSED' ? ' theater-card-paused' : ''}`} key={theater.id}>
                <div className="theater-card-details">
                  <h2>{theater.name}</h2>
                  <p>{[theater.addressDetail || theater.address, theater.city].filter(Boolean).join(', ') || 'Chưa cập nhật địa chỉ'}</p>
                  {theater.phone && <p>Điện thoại: {theater.phone}</p>}
                  {theater.status === 'PAUSED' && <p>Đang tạm ngưng</p>}
                </div>
                <button
                  type="button"
                  className="theater-favorite"
                  aria-label={`${favorites.includes(theater.id) ? 'Bỏ yêu thích' : 'Thêm yêu thích'} ${theater.name}`}
                  aria-pressed={favorites.includes(theater.id)}
                  disabled={favoritesStatus === 'loading' || favoritesStatus === 'error' || pendingId !== null}
                  onClick={() => toggleFavorite(theater)}
                >
                  <span aria-hidden="true">{favorites.includes(theater.id) ? '♥' : '♡'}</span>
                  {favorites.includes(theater.id) ? 'Đã yêu thích' : 'Yêu thích'}
                </button>
              </article>
            ))}
          </div>
        ) : <p>Hiện chưa có rạp nào.</p>)}
      </main>
    </>
  );
};

export default Theaters;
