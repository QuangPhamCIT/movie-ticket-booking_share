import { API_BASE_URL } from '../config';
import React, { useState, useEffect, useCallback } from 'react';
import { useParams, useNavigate, useSearchParams } from 'react-router-dom';
import axios from 'axios';
import Header from './Header';
import Notification from './Notification';
import { getUserInfo } from '../utils/auth';
import { buildSeatCodes } from '../utils/seatLayoutUtils';
import { isShowtimeBookable } from '../utils/showtimeAvailability';
import './Booking.css';

const ticketItems = (seatNumbers, ticketTypes, isAdmin) => seatNumbers.map(seatNumber => ({
  seatNumber,
  ticketType: isAdmin ? (ticketTypes[seatNumber] || 'ADULT') : 'ADULT'
}));

const Booking = () => {
  const { movieId } = useParams();
  const navigate = useNavigate();
  const [searchParams] = useSearchParams();
  const requestedShowtimeId = searchParams.get('showtimeId');
  const isAdmin = getUserInfo()?.role === 'ADMIN';

  // State management
  const [movieResult, setMovieResult] = useState(null);
  const movie = movieResult?.movieId === movieId ? movieResult.data : null;
  const [theaters, setTheaters] = useState([]);
  const [showtimes, setShowtimes] = useState([]);
  const [seats, setSeats] = useState({});
  const [loading, setLoading] = useState(true);
  const [hold, setHold] = useState(null);
  const [ticketTypes, setTicketTypes] = useState({});
  const [quote, setQuote] = useState(null);
  const [busy, setBusy] = useState(false);
  const [remainingSeconds, setRemainingSeconds] = useState(0);
  const [currentTime, setCurrentTime] = useState(Date.now());

  const [selectedTheater, setSelectedTheater] = useState(null);
  const [selectedShowtime, setSelectedShowtime] = useState(null);
  const [selectedSeats, setSelectedSeats] = useState([]);
  const [localSelectedSeats, setLocalSelectedSeats] = useState({});
  const [notification, setNotification] = useState(null);

  useEffect(() => {
    const timer = setInterval(() => setCurrentTime(Date.now()), 10000);
    return () => clearInterval(timer);
  }, []);

  // Fetch movie details
  useEffect(() => {
    let active = true;
    let redirectTimer;
    const fetchMovie = async () => {
      try {
        const response = await axios.get(`${API_BASE_URL}/api/movies/${movieId}`);
        if (active) setMovieResult({ movieId, data: response.data.data });
      } catch (error) {
        if (!active) return;
        console.error('Error fetching movie:', error);
        setNotification({ message: 'Không thể tải thông tin phim', type: 'error' });
        redirectTimer = setTimeout(() => navigate('/'), 2000);
      }
    };

    fetchMovie();
    return () => { active = false; clearTimeout(redirectTimer); };
  }, [movieId, navigate]);

  // Fetch showtimes and extract unique theaters
  useEffect(() => {
    let active = true;
    const fetchShowtimes = async () => {
      try {
        setLoading(true);
        const response = await axios.get(`${API_BASE_URL}/api/showtimes?movieId=${movieId}`);
        const showtimesData = response.data.data;
        if (!active) return;

        // Extract unique theaters from showtimes
        const uniqueTheaters = [];
        const theaterIds = new Set();

        showtimesData.forEach(showtime => {
          if (!theaterIds.has(showtime.theaterId)) {
            theaterIds.add(showtime.theaterId);
            uniqueTheaters.push({
              id: showtime.theaterId,
              name: showtime.theaterName
            });
          }
        });

        setTheaters(uniqueTheaters);
        setShowtimes(showtimesData);

        const requestedShowtime = requestedShowtimeId
          ? showtimesData.find(showtime => String(showtime.id) === requestedShowtimeId)
          : null;
        setSelectedTheater(requestedShowtime?.theaterId ?? uniqueTheaters[0]?.id ?? null);
        setSelectedShowtime(null);
        setSeats({});
        setSelectedSeats([]);
        setLocalSelectedSeats({});
        if (requestedShowtimeId) {
          if (requestedShowtime && isShowtimeBookable(requestedShowtime)) {
            setSelectedShowtime(requestedShowtime.id);
          } else {
            setNotification({ message: 'Suất chiếu đã chọn không còn mở bán hoặc không tồn tại. Vui lòng chọn suất khác.', type: 'warning' });
          }
        }
      } catch (error) {
        if (!active) return;
        console.error('[ERROR] Error fetching showtimes:', error);
        setNotification({ message: 'Không thể tải danh sách suất chiếu.', type: 'error' });
      } finally {
        if (active) setLoading(false);
      }
    };

    if (movieId && movie && movie.status !== 'ENDED') {
      fetchShowtimes();
    }
    return () => { active = false; };
  }, [movieId, requestedShowtimeId, movie]);

  const fetchSeats = useCallback(async (signal) => {
    if (!selectedShowtime) return;
    try {
      const response = await axios.get(`${API_BASE_URL}/api/showtimes/${selectedShowtime}/seats`, {
        headers: { Authorization: `Bearer ${localStorage.getItem('token')}` },
        signal
      });
      setSeats(Object.fromEntries(response.data.data.map(seat => [seat.seatNumber, seat])));
    } catch (error) {
      if (axios.isCancel(error)) return;
      console.error('Lỗi tải ghế:', error);
      setNotification({ message: 'Không thể tải sơ đồ ghế.', type: 'error' });
    }
  }, [selectedShowtime]);

  useEffect(() => {
    const controller = new AbortController();
    fetchSeats(controller.signal);
    return () => controller.abort();
  }, [fetchSeats]);

  useEffect(() => {
    if (!hold) return;
    const update = () => {
      const seconds = Math.max(0, Math.ceil((new Date(hold.expiresAt).getTime() - Date.now()) / 1000));
      setRemainingSeconds(seconds);
      if (seconds === 0) {
        setHold(null);
        setQuote(null);
        setSelectedSeats([]);
        setLocalSelectedSeats({});
        setNotification({ message: 'Đã hết thời gian giữ chỗ', type: 'warning' });
        fetchSeats();
      }
    };
    update();
    const timer = setInterval(update, 1000);
    return () => clearInterval(timer);
  }, [hold, fetchSeats]);

  useEffect(() => {
    if (!hold) return;
    let active = true;
    setQuote(null);
    const items = ticketItems(hold.seatNumbers, ticketTypes, isAdmin);
    axios.post(`${API_BASE_URL}/api/showtimes/${selectedShowtime}/quote`, { items, holdId: hold.holdId }, {
      headers: { Authorization: `Bearer ${localStorage.getItem('token')}` }
    }).then(response => {
      if (active) setQuote(response.data.data);
    }).catch(error => {
      if (active) setNotification({ message: error.response?.data?.message || 'Không thể báo giá.', type: 'error' });
    });
    return () => { active = false; };
  }, [hold, ticketTypes, isAdmin, selectedShowtime]);

  const handleSeatClick = (seatId) => {
    const seat = seats[seatId];
    if (!seat || hold || seat.status === 'OCCUPIED' || seat.status === 'BLOCKED'
      || (seat.status === 'HELD' && !seat.heldByMe)) return;
    if (seat.status === 'HELD' && seat.heldByMe) {
      const ownSeats = Object.values(seats).filter(s => s.heldByMe && s.holdId === seat.holdId);
      const numbers = ownSeats.map(s => s.seatNumber);
      setSelectedSeats(numbers);
      setLocalSelectedSeats(Object.fromEntries(numbers.map(number => [number, true])));
      setTicketTypes(Object.fromEntries(numbers.map(number => [number, 'ADULT'])));
      setHold({ holdId: seat.holdId, expiresAt: seat.holdExpiresAt, seatNumbers: numbers });
      return;
    }

    const isCurrentlySelected = localSelectedSeats[seatId];
    setLocalSelectedSeats(prev => {
      const newSeats = { ...prev };
      if (isCurrentlySelected) {
        delete newSeats[seatId];
      } else {
        newSeats[seatId] = true;
      }
      return newSeats;
    });

    setSelectedSeats(prevSeats => {
      if (isCurrentlySelected) {
        return prevSeats.filter(s => s !== seatId);
      } else {
        if (prevSeats.includes(seatId)) {
          return prevSeats;
        }
        return [...prevSeats, seatId];
      }
    });
  };

  const handleHold = async () => {
    if (!selectedShowtime || selectedSeats.length === 0) return;
    setBusy(true);
    try {
      const response = await axios.post(`${API_BASE_URL}/api/showtimes/${selectedShowtime}/holds`,
        { seatNumbers: selectedSeats }, { headers: { Authorization: `Bearer ${localStorage.getItem('token')}` } });
      setTicketTypes(Object.fromEntries(selectedSeats.map(number => [number, 'ADULT'])));
      setHold(response.data.data);
      await fetchSeats();
    } catch (error) {
      const conflicts = error.response?.data?.data?.conflictingSeats;
      const message = error.response?.data?.message || 'Không thể giữ chỗ.';
      setNotification({ message: conflicts?.length ? `${message}: ${conflicts.join(', ')}` : message, type: 'error' });
      if (error.response?.status === 409) {
        setSelectedSeats([]);
        setLocalSelectedSeats({});
        await fetchSeats();
      }
    } finally {
      setBusy(false);
    }
  };

  const handleRelease = async () => {
    if (!hold) return;
    setBusy(true);
    try {
      await axios.delete(`${API_BASE_URL}/api/holds/${hold.holdId}`, {
        headers: { Authorization: `Bearer ${localStorage.getItem('token')}` }
      });
      setHold(null);
      setQuote(null);
      setSelectedSeats([]);
      setLocalSelectedSeats({});
      await fetchSeats();
    } catch (error) {
      setNotification({ message: error.response?.data?.message || 'Không thể hủy giữ chỗ.', type: 'error' });
    } finally {
      setBusy(false);
    }
  };

  const handleConfirm = () => {
    if (selectedSeats.length === 0) {
      setNotification({ message: 'Vui lòng chọn ít nhất một ghế!', type: 'warning' });
      return;
    }

    const userInfo = getUserInfo();

    if (!hold || !quote || remainingSeconds <= 0) {
      setNotification({ message: 'Vui lòng giữ chỗ và chờ báo giá.', type: 'warning' });
      return;
    }

    if (!selectedShowtime) {
      setNotification({ message: 'Vui lòng chọn suất chiếu!', type: 'warning' });
      return;
    }

    // Age validation
    if (userInfo && userInfo.birthDate && movie && movie.ageRating) {
      const birthDate = new Date(userInfo.birthDate);
      const today = new Date();
      let age = today.getFullYear() - birthDate.getFullYear();
      const monthDiff = today.getMonth() - birthDate.getMonth();
      if (monthDiff < 0 || (monthDiff === 0 && today.getDate() < birthDate.getDate())) {
        age--;
      }

      const rating = movie.ageRating;
      let requiredAge = 0;
      let ratingMessage = '';

      if (rating === 'T13') {
        requiredAge = 13;
        ratingMessage = 'T13 - Cấm khán giả dưới 13 tuổi';
      } else if (rating === 'T16') {
        requiredAge = 16;
        ratingMessage = 'T16 - Cấm khán giả dưới 16 tuổi';
      } else if (rating === 'T18' || rating === 'C18') {
        requiredAge = 18;
        ratingMessage = 'T18 - Cấm khán giả dưới 18 tuổi';
      } else if (rating === 'C') {
        setNotification({ message: 'Phim này đã bị cấm chiếu và không thể đặt vé.', type: 'error' });
        return;
      }

      if (requiredAge > 0 && age < requiredAge) {
        setNotification({
          message: `Bạn không đủ tuổi để xem phim này!\n\nPhim được phân loại: ${ratingMessage}\nTuổi của bạn: ${age} tuổi\nYêu cầu tối thiểu: ${requiredAge} tuổi`,
          type: 'error'
        });
        return;
      }
    }

    const showtime = showtimes.find(s => s.id === selectedShowtime);
    if (!showtime) return;

    // Navigate to payment page with booking data
    navigate('/payment', {
      state: {
        movieTitle: movie.title,
        movieGenre: movie.genre,
        movieAgeRating: movie.ageRating,
        movieId: movieId,
        showtimeId: selectedShowtime,
        theater: showtime.theaterName,
        showDate: showtime.showDate,
        showTime: showtime.showTime,
        seats: selectedSeats,
        totalPrice: quote.total,
        holdId: hold.holdId,
        expiresAt: hold.expiresAt,
        items: ticketItems(selectedSeats, ticketTypes, isAdmin)
      }
    });
  };

  // Get filtered showtimes for selected theater
  const getFilteredShowtimes = () => {
    if (!selectedTheater) return [];
    return showtimes.filter(s => s.theaterId === selectedTheater && s.status !== 'COMPLETED');
  };

  // Get rows and columns from seats data
  const getSeatsLayout = () => {
    const showtime = showtimes.find(s => s.id === selectedShowtime);
    if (!showtime)     return { rows: [], cols: [], layout: null, seatCodes: {} };
    const roomRows = showtime.roomRows;
    const roomCols = showtime.roomCols;
    if (!roomRows || !roomCols) {
      const seatNumbers = Object.keys(seats);
      if (seatNumbers.length === 0) return { rows: [], cols: [], layout: null };
      const rows = [...new Set(seatNumbers.map(seatNumber => {
        const coupleMatch = /^([A-Z])/.exec(seatNumber);
        return coupleMatch?.[1] || seatNumber.charAt(0);
      }))].sort();
      const cols = [...new Set(seatNumbers.flatMap(seatNumber => {
        const coupleMatch = /^([A-Z])(\d+)-[A-Z](\d+)$/;
        const match = seatNumber.match(coupleMatch);
        if (match) return [parseInt(match[2]), parseInt(match[3])];
        const matchSingle = /^([A-Z])(\d+)/.exec(seatNumber);
        return matchSingle ? [parseInt(matchSingle[2])] : [];
      }))].sort((a, b) => a - b);
      return { rows, cols, layout: null, seatCodes: {} };
    }
    let layout = null;
    try {
      layout = showtime.roomLayout ? JSON.parse(showtime.roomLayout) : null;
    } catch {
      layout = null;
    }
    const rows = Array.from({ length: roomRows }, (_, index) => String.fromCharCode(65 + index));
    const cols = Array.from({ length: roomCols }, (_, index) => index + 1);
    const layoutCells = layout?.cells || [];
    const seatCodes = buildSeatCodes(roomRows, roomCols, layoutCells);
    return { rows, cols, layout, seatCodes };
  };

  if (movie?.status === 'ENDED') {
    return (
      <>
        <Header />
        <div className="booking-container">
          <p>Phim này không còn mở bán.</p>
          <button type="button" onClick={() => navigate('/')}>Về trang chủ</button>
        </div>
      </>
    );
  }

  if (loading || !movie) {
    return (
      <>
        <Header />
        <div className="booking-container">
          <div className="loading">Đang tải thông tin...</div>
        </div>
      </>
    );
  }

  return (
    <>
      <Header />
      <div className="booking-container">
        <div className="booking-header">
          <h1>Đặt Vé Xem Phim</h1>
          <h2>{movie.title} <span className="age-rating-badge">{movie.ageRating || '13+'}</span></h2>
        </div>

        <div className="booking-content">
          <div className="booking-info">
            <div className="info-section">
              <h3>Rạp xem</h3>
              {theaters.length === 0 ? (
                <p className="no-data">Không có rạp chiếu phim này</p>
              ) : (
                <div className="theater-buttons">
                  {theaters.map((theater) => (
                    <button
                      key={theater.id}
                      className={selectedTheater === theater.id ? 'active' : ''}
                      disabled={Boolean(hold) || busy}
                      onClick={() => {
                        setSelectedTheater(theater.id);
                        setSelectedShowtime(null);
                        setSeats({});
                        setSelectedSeats([]);
                        setLocalSelectedSeats({});
                      }}
                    >
                      {theater.name}
                    </button>
                  ))}
                </div>
              )}
            </div>

            <div className="info-section">
              <h3>Khung giờ chiếu</h3>
              {!selectedTheater ? (
                <p className="no-data">Vui lòng chọn rạp</p>
              ) : getFilteredShowtimes().length === 0 ? (
                <p className="no-data">Không có suất chiếu</p>
              ) : (
                <div className="time-slots">
                  {getFilteredShowtimes().map((showtime) => {
                    const displayTime = `${showtime.showTime.substring(0, 5)}`;
                    const displayDate = new Date(showtime.showDate).toLocaleDateString('vi-VN');

                    const isUnavailable = !isShowtimeBookable(showtime, currentTime);
                    const statusLabel = {
                      CLOSED_BOOKING: 'Đã ngừng bán',
                      CANCELLED: 'Đã hủy'
                    }[showtime.status] || 'Đã ngừng bán';

                    return (
                      <button
                        key={showtime.id}
                        className={`time-slot ${selectedShowtime === showtime.id ? 'active' : ''} ${isUnavailable ? 'disabled' : ''}`}
                        onClick={() => {
                          if (isUnavailable) return;
                          setSeats({});
                          setSelectedShowtime(showtime.id);
                          setSelectedSeats([]);
                          setLocalSelectedSeats({});
                        }}
                        disabled={isUnavailable || Boolean(hold) || busy}
                        title={isUnavailable ? statusLabel : `${displayDate} - ${displayTime}`}
                      >
                        <div className="time-slot-time">{displayTime}</div>
                        <div className="time-slot-date">{displayDate}</div>
                        {isUnavailable && <div className="time-slot-status">{statusLabel}</div>}
                      </button>
                    );
                  })}
                </div>
              )}
            </div>
          </div>

          <div className="seating-section">
            <h3>Chọn ghế</h3>
            {!selectedShowtime ? (
              <p className="no-data">Vui lòng chọn suất chiếu</p>
            ) : Object.keys(seats).length === 0 ? (
              <p className="no-data">Đang tải sơ đồ ghế...</p>
            ) : (() => {
              const { rows, cols, layout, seatCodes } = getSeatsLayout();
              return (
                <div className="seat-layout-shell">
                  <div className="screen">MÀN HÌNH</div>

                  <div className="seats-grid">
                    <div className="row-numbers">
                      {rows.map(row => (
                        <div key={row} className="row-number">{row}</div>
                      ))}
                    </div>
                    <div className="seats-container">
                      {rows.map(row => (
                        <div key={row} className="seat-row">
                          {cols.map(col => {
                            const rowIndex = row.charCodeAt(0) - 64;
                            const layoutCells = layout?.cells || [];
                            const layoutCell = layoutCells.find(cell => cell.row === rowIndex && cell.col === col);
                            if (layoutCell?.hidden) {
                              return <div key={`${row}-${col}`} className="seat-layout-spacer" aria-hidden="true" />;
                            }
                            if (layoutCell?.aisle) {
                              return <div key={`${row}-${col}`} className="seat-layout-spacer" aria-hidden="true" />;
                            }
                            if (layoutCell?.blocked) {
                              return <div key={`${row}-${col}`} className="seat seat-layout-blocked" title="Ghế bị khóa">×</div>;
                            }

                            const fallbackCouple = !layout && Object.values(seats).find(seat =>
                              seat.seatType === 'COUPLE' && seat.seatNumber.startsWith(`${row}${col}-`));
                            if (layoutCell?.seatType === 'COUPLE' || fallbackCouple) {
                              const coupleId = layoutCell?.coupleId;
                              const pair = layoutCells.filter(cell => cell.row === rowIndex && cell.coupleId === coupleId);
                              const pairCols = fallbackCouple
                                ? [col, Number(fallbackCouple.seatNumber.split('-')[1].slice(1))]
                                : pair.map(cell => cell.col).sort((a, b) => a - b);
                              if (col !== pairCols[0]) return null;
                              const seatId = fallbackCouple?.seatNumber || seatCodes[`${rowIndex}:${pairCols[0]}`]
                                || `${row}${pairCols[0]}-${row}${pairCols[1]}`;
                              const seat = seats[seatId];
                              if (!seat) {
                                return <div key={`${row}-${col}`} className="seat-layout-spacer" aria-hidden="true" />;
                              }
                              const isSelected = localSelectedSeats[seatId];
                              const isOccupied = seat.status === 'OCCUPIED' || seat.status === 'BLOCKED';
                              const isHeld = seat.status === 'HELD';
                              const seatClass = seat.status === 'BLOCKED' ? 'blocked' : isOccupied ? 'occupied' : isHeld ? (seat.heldByMe ? 'held-mine' : 'held') : isSelected ? 'selected' : 'available';
                              const dataStatus = isSelected && !isHeld ? 'SELECTED' : seat.status;
                              return (
                                <button
                                  key={seatId}
                                  className={`seat seat-couple ${seatClass} type-couple`}
                                  data-testid={`seat-${seatId}`}
                                  data-status={dataStatus}
                                  title={`${seatId} - Ghế đôi`}
                                  onClick={() => handleSeatClick(seatId)}
                                  disabled={isOccupied || (isHeld && !seat.heldByMe) || Boolean(hold) || busy}
                                  style={{ width: '88px' }}
                                >
                                  {seatId}
                                </button>
                              );
                            }

                            const seatId = seatCodes[`${rowIndex}:${col}`] || `${row}${col}`;
                            const seat = seats[seatId];
                            if (!seat) return null;
                            const isSelected = localSelectedSeats[seatId];
                            const isOccupied = seat.status === 'OCCUPIED' || seat.status === 'BLOCKED';
                            const isHeld = seat.status === 'HELD';
                            const seatClass = seat.status === 'BLOCKED' ? 'blocked' : isOccupied ? 'occupied' : isHeld ? (seat.heldByMe ? 'held-mine' : 'held') : isSelected ? 'selected' : 'available';
                            const dataStatus = isSelected && !isHeld ? 'SELECTED' : seat.status;

                            return (
                              <button
                                key={seatId}
                                className={`seat ${seatClass} type-${seat.seatType.toLowerCase()}`}
                                data-testid={`seat-${seatId}`}
                                data-status={dataStatus}
                                title={`${seatId} - ${seat.seatType}`}
                                onClick={() => handleSeatClick(seatId)}
                                disabled={isOccupied || (isHeld && !seat.heldByMe) || Boolean(hold) || busy}
                              >
                                {seatId}
                              </button>
                            );
                          })}
                        </div>
                      ))}
                    </div>
                  </div>
                  <div className="seats-legend">
                    <div className="legend-item">
                      <div className="seat-sample available"></div>
                      <span>Trống</span>
                    </div>
                    <div className="legend-item"><div className="seat-sample normal-seat"></div><span>Ghế thường</span></div>
                    <div className="legend-item"><div className="seat-sample vip-seat"></div><span>Ghế VIP</span></div>
                    <div className="legend-item"><div className="seat-sample couple-seat"></div><span>Ghế đôi</span></div>
                    <div className="legend-item">
                      <div className="seat-sample selected"></div>
                      <span>Đang chọn</span>
                    </div>
                    <div className="legend-item">
                      <div className="seat-sample occupied">✕</div>
                      <span>Đã đặt</span>
                    </div>
                    <div className="legend-item"><div className="seat-sample held"></div><span>Đang giữ</span></div>
                    <div className="legend-item"><div className="seat-sample held-mine"></div><span>Bạn đang giữ</span></div>
                  </div>
                </div>
              );
            })()}
          </div>

          <div className="booking-summary">
            <div className="summary-info">
              <p><strong>Ghế đã chọn:</strong> {selectedSeats.length > 0 ? selectedSeats.join(', ') : 'Chưa chọn'}</p>
              {hold && (
                <>
                  <p>Thời gian giữ chỗ: <strong data-testid="hold-countdown">
                    {String(Math.floor(remainingSeconds / 60)).padStart(2, '0')}:{String(remainingSeconds % 60).padStart(2, '0')}
                  </strong></p>
                  {selectedSeats.map(number => (
                    <div key={number}>
                      {isAdmin && <>
                        <label htmlFor={`ticket-${number}`}>Đối tượng ghế {number}:</label>{' '}
                        <select id={`ticket-${number}`} value={ticketTypes[number] || 'ADULT'}
                          onChange={event => setTicketTypes(prev => ({ ...prev, [number]: event.target.value }))}>
                          <option value="ADULT">Người lớn</option>
                          {seats[number]?.seatType !== 'COUPLE' && <>
                            <option value="CHILD">Trẻ em</option>
                            <option value="STUDENT">Học sinh/Sinh viên</option>
                            <option value="SENIOR">Người cao tuổi</option>
                          </>}
                        </select>
                      </>}
                      {seats[number]?.seatType === 'COUPLE' && <span> (1 mã là 1 cặp)</span>}
                      {quote && <p><strong>Ghế {number}:</strong>{' '}
                        {quote.items.find(item => item.seatNumber === number)?.price.toLocaleString('vi-VN')}đ
                      </p>}
                    </div>
                  ))}
                  {quote && <p className="total-price"><strong>Tổng tiền:</strong> {quote.total.toLocaleString('vi-VN')}đ</p>}
                </>
              )}
              {selectedSeats.length === 0 && (
                <p className="no-selection">Vui lòng chọn ghế để xem giá</p>
              )}
            </div>
            {hold ? (
              <>
                <button onClick={handleRelease} disabled={busy}>Hủy chọn</button>
                <button className="confirm-btn" onClick={handleConfirm} disabled={busy || !quote || remainingSeconds <= 0}>
                  Tiếp tục thanh toán
                </button>
              </>
            ) : (
              <button className="confirm-btn" onClick={handleHold} disabled={busy || selectedSeats.length === 0}>
                Giữ chỗ
              </button>
            )}
          </div>
        </div>
      </div>

      {/* Notification popup */}
      {notification && (
        <Notification
          message={notification.message}
          type={notification.type}
          onClose={() => setNotification(null)}
        />
      )}
    </>
  );
};

export default Booking;