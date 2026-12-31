import React, { useEffect, useState } from 'react';
import axios from 'axios';
import { Link } from 'react-router-dom';
import { API_BASE_URL } from '../config';
import { fetchFavoriteTheaters, updateFavoriteTheater } from '../utils/favoriteTheaters';
import './MyTheaters.css';

const MyTheaters = () => {
  const [theaters, setTheaters] = useState([]);
  const [favorites, setFavorites] = useState([]);
  const [loading, setLoading] = useState(true);
  const [loaded, setLoaded] = useState(false);
  const [pendingId, setPendingId] = useState(null);
  const [error, setError] = useState('');
  const [reload, setReload] = useState(0);

  useEffect(() => {
    let active = true;
    const load = async () => {
      try {
        const token = localStorage.getItem('token');
        if (!token) throw new Error('Vui lòng đăng nhập lại.');
        const [theaterResponse, favoriteIds] = await Promise.all([
          axios.get(`${API_BASE_URL}/api/theaters`),
          fetchFavoriteTheaters(token)
        ]);
        if (!theaterResponse.data.success || !Array.isArray(theaterResponse.data.data)) {
          throw new Error('Dữ liệu rạp không hợp lệ.');
        }
        if (active) {
          setTheaters(theaterResponse.data.data);
          setFavorites(favoriteIds);
          setError('');
          setLoaded(true);
        }
      } catch (loadError) {
        console.error('Không thể tải rạp yêu thích:', loadError);
        if (active) setError('Không thể tải danh sách rạp. Vui lòng thử lại.');
      } finally {
        if (active) setLoading(false);
      }
    };
    load();
    return () => { active = false; };
  }, [reload]);

  const toggleFavorite = async (theater) => {
    const isFavorite = favorites.includes(theater.id);
    setPendingId(theater.id);
    setError('');
    try {
      const token = localStorage.getItem('token');
      if (!token) throw new Error('Vui lòng đăng nhập lại.');
      await updateFavoriteTheater(token, theater.id, isFavorite);
      setFavorites(previous => isFavorite
        ? previous.filter(id => id !== theater.id)
        : [...previous, theater.id]);
    } catch (updateError) {
      console.error('Không thể cập nhật rạp yêu thích:', updateError);
      setError('Không thể cập nhật rạp yêu thích. Vui lòng thử lại.');
    } finally {
      setPendingId(null);
    }
  };

  const renderTheaters = (items) => items.map(theater => (
    <li className="my-theater-item" key={theater.id}>
      <div>
        <h3>{favorites.includes(theater.id)
          ? <Link to={`/theaters/${theater.id}/showtimes`}>{theater.name}</Link>
          : theater.name}</h3>
        <p>{[theater.addressDetail || theater.address, theater.city].filter(Boolean).join(', ')}</p>
        {theater.status === 'PAUSED' && <p>Đang tạm ngưng</p>}
      </div>
      <button type="button" disabled={pendingId !== null} onClick={() => toggleFavorite(theater)}>
        {favorites.includes(theater.id) ? 'Bỏ yêu thích' : 'Thêm yêu thích'}
        <span className="my-theater-sr-only"> {theater.name}</span>
      </button>
    </li>
  ));

  if (loading) return <div className="loading">Đang tải danh sách rạp...</div>;

  const favoriteTheaters = theaters.filter(theater => favorites.includes(theater.id));
  const otherTheaters = theaters.filter(theater => !favorites.includes(theater.id));

  return (
    <div className="my-theaters">
      {error && (
        <div className="my-theaters-error" role="alert">
          {error}
          <button type="button" onClick={() => { setLoading(true); setReload(value => value + 1); }}>Tải lại</button>
        </div>
      )}
      {loaded && (
        <>
          <section>
            <h2>Rạp yêu thích</h2>
            {favoriteTheaters.length ? <ul>{renderTheaters(favoriteTheaters)}</ul> : <p>Bạn chưa có rạp yêu thích.</p>}
          </section>
          <section>
            <h2>Thêm rạp yêu thích</h2>
            {otherTheaters.length ? <ul>{renderTheaters(otherTheaters)}</ul> : <p>Không còn rạp nào để thêm.</p>}
          </section>
        </>
      )}
    </div>
  );
};

export default MyTheaters;
