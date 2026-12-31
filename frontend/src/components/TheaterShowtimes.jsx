import React, { useEffect, useState } from 'react';
import axios from 'axios';
import { Link, useParams } from 'react-router-dom';
import { API_BASE_URL } from '../config';
import { isShowtimeBookable } from '../utils/showtimeAvailability';
import Header from './Header';
import './PublicInfo.css';
import './TheaterShowtimes.css';

const ShowtimePoster = ({ src, title }) => {
  const [failed, setFailed] = useState(false);

  if (!src || failed) {
    return <div className="theater-showtimes-poster theater-showtimes-poster-placeholder">
      {failed ? 'Không thể tải poster' : 'Chưa có poster'}
    </div>;
  }

  return <img className="theater-showtimes-poster" src={src} alt={`Poster phim ${title}`} onError={() => setFailed(true)} />;
};

const TheaterShowtimes = () => {
  const { theaterId } = useParams();
  const [result, setResult] = useState({ status: 'loading' });
  const [attempt, setAttempt] = useState(0);
  const [posters, setPosters] = useState({ status: 'loading', byMovieId: {} });
  const [posterAttempt, setPosterAttempt] = useState(0);

  useEffect(() => {
    let active = true;
    const loadPosters = async () => {
      try {
        const response = await axios.get(`${API_BASE_URL}/api/movies`);
        if (!response.data.success || !Array.isArray(response.data.data)) {
          throw new Error('Dữ liệu poster không hợp lệ.');
        }
        if (active) {
          setPosters({
            status: 'ready',
            byMovieId: Object.fromEntries(response.data.data.map(movie => [movie.id, movie.imageUrl]))
          });
        }
      } catch (error) {
        console.error('Không thể tải poster phim:', error);
        if (active) setPosters({ status: 'error', byMovieId: {} });
      }
    };
    loadPosters();
    return () => { active = false; };
  }, [posterAttempt]);

  useEffect(() => {
    let active = true;
    setResult({ status: 'loading' });
    const load = async () => {
      try {
        const [theaterResponse, showtimeResponse] = await Promise.all([
          axios.get(`${API_BASE_URL}/api/theaters/${encodeURIComponent(theaterId)}`),
          axios.get(`${API_BASE_URL}/api/showtimes`)
        ]);
        const theater = theaterResponse.data.data;
        const showtimes = showtimeResponse.data.data;
        if (!theaterResponse.data.success || !theater || String(theater.id) !== theaterId
          || !showtimeResponse.data.success || !Array.isArray(showtimes)
          || showtimes.some(showtime => !['COMING_SOON', 'NOW_SHOWING', 'ENDED'].includes(showtime.movieStatus))) {
          throw new Error('Dữ liệu lịch chiếu không hợp lệ.');
        }
        if (active) {
          setResult({
            status: 'ready',
            theater,
            showtimes: showtimes
              .filter(showtime => String(showtime.theaterId) === theaterId
                && showtime.movieStatus !== 'ENDED'
                && ['OPEN', 'CLOSED_BOOKING'].includes(showtime.status))
              .sort((a, b) => `${a.showDate}T${a.showTime}`.localeCompare(`${b.showDate}T${b.showTime}`))
          });
        }
      } catch (error) {
        console.error('Không thể tải lịch chiếu của rạp:', error);
        if (active) setResult({ status: 'error' });
      }
    };
    load();
    return () => { active = false; };
  }, [theaterId, attempt]);

  return (
    <>
      <Header />
      <main className="public-info theater-showtimes">
        <Link to="/account" state={{ activeTab: 'theaters' }} className="theater-showtimes-back">
          ← Rạp của tôi
        </Link>
        <h1>Lịch chiếu của rạp</h1>
        {result.status === 'loading' && <p>Đang tải lịch chiếu...</p>}
        {result.status === 'error' && (
          <div role="alert">
            Không thể tải lịch chiếu của rạp. Vui lòng thử lại.
            <button type="button" onClick={() => setAttempt(value => value + 1)}>Thử lại</button>
          </div>
        )}
        {result.status === 'ready' && (
          <>
            <h2>{result.theater.name}</h2>
            {result.theater.status === 'PAUSED' && <p>Rạp đang tạm ngưng.</p>}
            {posters.status === 'error' && (
              <div role="alert">
                Không thể tải poster phim.
                <button type="button" onClick={() => {
                  setPosters({ status: 'loading', byMovieId: {} });
                  setPosterAttempt(value => value + 1);
                }}>Thử lại</button>
              </div>
            )}
            {result.showtimes.length === 0 ? <p>Hiện chưa có lịch chiếu.</p> : (
              <ul className="theater-showtimes-list">
                {result.showtimes.map(showtime => (
                  <li className="public-info-card theater-showtimes-card" key={showtime.id}>
                    <div className="theater-showtimes-details">
                      <h3>{isShowtimeBookable(showtime) ? (
                        <Link
                          to={`/booking/${showtime.movieId}?showtimeId=${showtime.id}`}
                          aria-label={`Đặt vé ${showtime.movieTitle}, ${showtime.showDate}, ${showtime.showTime.slice(0, 5)}, ${showtime.roomName}`}
                        >
                          {showtime.movieTitle}
                        </Link>
                      ) : showtime.movieTitle}</h3>
                      <p>Ngày chiếu: {showtime.showDate.split('-').reverse().join('/')}</p>
                      <p>Giờ chiếu: {showtime.showTime.slice(0, 5)}</p>
                      <p>Phòng chiếu: {showtime.roomName}</p>
                      <p>{isShowtimeBookable(showtime) ? 'Đang mở bán' : 'Ngừng bán / Đang chiếu'}</p>
                    </div>
                    {posters.status === 'ready' ? (
                      <ShowtimePoster
                        src={posters.byMovieId[showtime.movieId]}
                        title={showtime.movieTitle}
                      />
                    ) : (
                      <div className="theater-showtimes-poster theater-showtimes-poster-placeholder">
                        {posters.status === 'loading' ? 'Đang tải poster' : 'Không thể tải poster'}
                      </div>
                    )}
                  </li>
                ))}
              </ul>
            )}
          </>
        )}
      </main>
    </>
  );
};

export default TheaterShowtimes;
