import React from 'react';
import { render, screen, fireEvent, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import axios from 'axios';
import Booking from '../components/Booking';
import TheaterShowtimes from '../components/TheaterShowtimes';
import { getUserInfo } from '../utils/auth';

vi.mock('axios', () => ({ default: { get: vi.fn(), post: vi.fn(), delete: vi.fn(), isCancel: vi.fn() } }));
vi.mock('../components/Header', () => ({ default: () => null }));
vi.mock('../utils/auth', () => ({ getUserInfo: vi.fn() }));

const seat = { seatNumber: 'A1', status: 'AVAILABLE', seatType: 'NORMAL', heldByMe: false };

beforeEach(() => {
  vi.clearAllMocks();
  getUserInfo.mockReturnValue({ role: 'USER' });
  localStorage.setItem('token', 'test');
  axios.get.mockImplementation(url => {
    if (url.includes('/seats')) return Promise.resolve({ data: { data: [seat] } });
    if (url.includes('/showtimes')) return Promise.resolve({ data: { data: [{
      id: 2, theaterId: 3, theaterName: 'Rạp', showDate: '2099-12-31', showTime: '12:00:00', price: 85000, status: 'OPEN'
    }] } });
    return Promise.resolve({ data: { data: { title: 'Phim' } } });
  });
});

function openBooking(path = '/booking/1') {
  const PaymentProbe = () => <div data-testid="payment-state">{JSON.stringify(useLocation().state)}</div>;
  render(<MemoryRouter initialEntries={[path]}><Routes>
    <Route path="/booking/:movieId" element={<Booking />} />
    <Route path="/payment" element={<PaymentProbe />} />
  </Routes></MemoryRouter>);
}

describe('Giữ chỗ', () => {
  it('không hiển thị hoặc tải suất của phim đã rời rạp khi truy cập trực tiếp', async () => {
    axios.get.mockResolvedValue({ data: { data: { title: 'Phim đã rời rạp', status: 'ENDED' } } });
    openBooking('/booking/1?showtimeId=2');
    expect(await screen.findByText('Phim này không còn mở bán.')).toBeInTheDocument();
    expect(screen.queryByText('Phim đã rời rạp')).not.toBeInTheDocument();
    expect(axios.get.mock.calls.some(([url]) => url.includes('/showtimes'))).toBe(false);
  });

  it('chọn suất từ lịch chiếu rạp và mở đúng sơ đồ ghế', async () => {
    const showtime = {
      id: 4, movieId: 1, movieTitle: 'Phim', movieStatus: 'COMING_SOON', theaterId: 5, theaterName: 'Rạp B',
      roomName: 'Phòng 1', showDate: '2099-12-31', showTime: '13:00:00', status: 'OPEN'
    };
    const originalGet = axios.get.getMockImplementation();
    axios.get.mockImplementation((url, ...args) => {
      if (url.endsWith('/api/theaters/5')) return Promise.resolve({ data: { success: true, data: { id: 5, name: 'Rạp B' } } });
      if (url.endsWith('/api/showtimes')) return Promise.resolve({ data: { success: true, data: [showtime] } });
      if (url.endsWith('/api/movies')) return Promise.resolve({ data: { success: true, data: [] } });
      if (url.includes('/showtimes?')) return Promise.resolve({ data: { data: [showtime] } });
      return originalGet(url, ...args);
    });
    render(<MemoryRouter initialEntries={['/theaters/5/showtimes']}><Routes>
      <Route path="/theaters/:theaterId/showtimes" element={<TheaterShowtimes />} />
      <Route path="/booking/:movieId" element={<Booking />} />
    </Routes></MemoryRouter>);
    fireEvent.click(await screen.findByRole('link', { name: /Đặt vé Phim/ }));
    expect(await screen.findByTestId('seat-A1')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Rạp B' })).toHaveClass('active');
    expect(screen.getByText('13:00').closest('button')).toHaveClass('active');
  });

  it('tự chọn đúng rạp và suất chiếu được yêu cầu', async () => {
    const originalGet = axios.get.getMockImplementation();
    axios.get.mockImplementation((url, ...args) => url.includes('/showtimes?')
      ? Promise.resolve({ data: { data: [
        { id: 2, theaterId: 3, theaterName: 'Rạp A', showDate: '2099-12-31', showTime: '12:00:00', status: 'OPEN' },
        { id: 4, theaterId: 5, theaterName: 'Rạp B', showDate: '2099-12-31', showTime: '13:00:00', status: 'OPEN' }
      ] } }) : originalGet(url, ...args));
    openBooking('/booking/1?showtimeId=4');
    expect(await screen.findByTestId('seat-A1')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Rạp B' })).toHaveClass('active');
    expect(screen.getByText('13:00').closest('button')).toHaveClass('active');
    expect(axios.get).toHaveBeenCalledWith(expect.stringContaining('/api/showtimes/4/seats'), expect.any(Object));
  });

  it('cảnh báo và không chọn suất đã ngừng bán khi mở đường dẫn', async () => {
    const originalGet = axios.get.getMockImplementation();
    axios.get.mockImplementation((url, ...args) => url.includes('/showtimes?')
      ? Promise.resolve({ data: { data: [{
        id: 2, theaterId: 3, theaterName: 'Rạp', showDate: '2099-12-31', showTime: '12:00:00', status: 'CLOSED_BOOKING'
      }] } }) : originalGet(url, ...args));
    openBooking('/booking/1?showtimeId=2');
    expect(await screen.findByText(/Suất chiếu đã chọn không còn mở bán/)).toBeInTheDocument();
    expect(screen.getByText('Vui lòng chọn suất chiếu')).toBeInTheDocument();
    expect(axios.get.mock.calls.some(([url]) => url.endsWith('/seats'))).toBe(false);
  });

  it('cảnh báo khi suất trong đường dẫn không thuộc phim', async () => {
    openBooking('/booking/1?showtimeId=999');
    expect(await screen.findByText(/Suất chiếu đã chọn không còn mở bán/)).toBeInTheDocument();
    expect(screen.getByText('Vui lòng chọn suất chiếu')).toBeInTheDocument();
    expect(axios.get.mock.calls.some(([url]) => url.endsWith('/seats'))).toBe(false);
  });

  it('ẩn suất hoàn thành và giữ các suất ngừng bán hoặc bị hủy ở trạng thái không chọn được', async () => {
    const originalGet = axios.get.getMockImplementation();
    axios.get.mockImplementation((url, ...args) => url.includes('/showtimes')
      ? Promise.resolve({ data: { data: [
        { id: 2, theaterId: 3, theaterName: 'Rạp', showDate: '2099-12-31', showTime: '12:00:00', status: 'CLOSED_BOOKING' },
        { id: 4, theaterId: 3, theaterName: 'Rạp', showDate: '2099-12-31', showTime: '13:00:00', status: 'COMPLETED' },
        { id: 5, theaterId: 3, theaterName: 'Rạp', showDate: '2099-12-31', showTime: '14:00:00', status: 'CANCELLED' },
        { id: 6, theaterId: 3, theaterName: 'Rạp', showDate: '2099-12-31', showTime: '15:00:00', status: 'OPEN' }
      ] } }) : originalGet(url, ...args));
    openBooking();
    expect(await screen.findByTitle('Đã ngừng bán')).toBeDisabled();
    expect(screen.queryByTitle('Đã hoàn thành')).not.toBeInTheDocument();
    expect(screen.queryByText('13:00')).not.toBeInTheDocument();
    expect(screen.getByTitle('Đã hủy')).toBeDisabled();
    expect(screen.getByText('15:00').closest('button')).toBeEnabled();
  });

  it('hiển thị thông báo không có suất khi rạp chỉ còn suất hoàn thành', async () => {
    const originalGet = axios.get.getMockImplementation();
    axios.get.mockImplementation((url, ...args) => url.includes('/showtimes?')
      ? Promise.resolve({ data: { data: [{
        id: 4, theaterId: 3, theaterName: 'Rạp', showDate: '2099-12-31', showTime: '13:00:00', status: 'COMPLETED'
      }] } }) : originalGet(url, ...args));
    openBooking('/booking/1?showtimeId=4');
    expect(await screen.findByText(/Suất chiếu đã chọn không còn mở bán/)).toBeInTheDocument();
    expect(screen.getByText('Không có suất chiếu')).toBeInTheDocument();
    expect(screen.queryByText('13:00')).not.toBeInTheDocument();
    expect(axios.get.mock.calls.some(([url]) => url.endsWith('/seats'))).toBe(false);
  });

  it('khóa suất OPEN khi đã đến mốc ngừng bán', async () => {
    const start = new Date(Date.now() + 10 * 60 * 1000);
    const pad = number => String(number).padStart(2, '0');
    const showDate = `${start.getFullYear()}-${pad(start.getMonth() + 1)}-${pad(start.getDate())}`;
    const showTime = `${pad(start.getHours())}:${pad(start.getMinutes())}:00`;
    const originalGet = axios.get.getMockImplementation();
    axios.get.mockImplementation((url, ...args) => url.includes('/showtimes')
      ? Promise.resolve({ data: { data: [{
        id: 2, theaterId: 3, theaterName: 'Rạp', showDate, showTime, status: 'OPEN'
      }] } }) : originalGet(url, ...args));
    openBooking();
    expect(await screen.findByTitle('Đã ngừng bán')).toBeDisabled();
  });

  it('giữ ghế và hiển thị giá từ báo giá', async () => {
    const originalGet = axios.get.getMockImplementation();
    axios.get.mockImplementation((url, ...args) => url.endsWith('/api/movies/1')
      ? Promise.resolve({ data: { data: { title: 'Phim', genre: 'Hành động', ageRating: 'T16' } } })
      : originalGet(url, ...args));
    const expiresAt = new Date(Date.now() + 600000).toISOString();
    axios.post.mockImplementation(url => Promise.resolve({ data: { data: url.endsWith('/holds')
      ? { holdId: 'hold-1', expiresAt, seatNumbers: ['A1'] }
      : { items: [{ seatNumber: 'A1', price: 85000 }], total: 85000 } } }));
    openBooking();
    fireEvent.click(await screen.findByText('12:00'));
    const button = await screen.findByTestId('seat-A1');
    expect(button).toHaveAttribute('data-status', 'AVAILABLE');
    fireEvent.click(button);
    expect(button).toHaveAttribute('data-status', 'SELECTED');
    fireEvent.click(screen.getByText('Giữ chỗ'));
    expect(await screen.findByTestId('hold-countdown')).toBeInTheDocument();
    await waitFor(() => expect(screen.getByText(/Tổng tiền:/).parentElement).toHaveTextContent('85.000'));
    expect(axios.post).toHaveBeenCalledWith(expect.stringContaining('/holds'),
      { seatNumbers: ['A1'] }, expect.any(Object));
    expect(axios.post).toHaveBeenCalledWith(expect.stringContaining('/quote'),
      { items: [{ seatNumber: 'A1', ticketType: 'ADULT' }], holdId: 'hold-1' }, expect.any(Object));
    expect(screen.queryByLabelText('Đối tượng ghế A1:')).not.toBeInTheDocument();
    expect(screen.getByText('Tiếp tục thanh toán')).toBeEnabled();
    fireEvent.click(screen.getByText('Tiếp tục thanh toán'));
    expect(JSON.parse(screen.getByTestId('payment-state').textContent)).toMatchObject({
      items: [{ seatNumber: 'A1', ticketType: 'ADULT' }],
      movieGenre: 'Hành động',
      movieAgeRating: 'T16'
    });
  });

  it('ghế Couple được báo giá người lớn và hiển thị là một cặp', async () => {
    const couple = { ...seat, seatNumber: 'A1-A2', seatType: 'COUPLE' };
    const originalGet = axios.get.getMockImplementation();
    axios.get.mockImplementation((url, ...args) => url.includes('/seats')
      ? Promise.resolve({ data: { data: [couple] } }) : originalGet(url, ...args));
    axios.post.mockImplementation(url => Promise.resolve({ data: { data: url.endsWith('/holds')
      ? { holdId: 'couple-hold', expiresAt: new Date(Date.now() + 600000).toISOString(), seatNumbers: ['A1-A2'] }
      : { items: [{ seatNumber: 'A1-A2', price: 170000 }], total: 170000 } } }));
    openBooking();
    fireEvent.click(await screen.findByText('12:00'));
    fireEvent.click(await screen.findByTestId('seat-A1-A2'));
    fireEvent.click(screen.getByText('Giữ chỗ'));
    expect(await screen.findByText('(1 mã là 1 cặp)')).toBeInTheDocument();
    expect(screen.queryByLabelText('Đối tượng ghế A1-A2:')).not.toBeInTheDocument();
    await waitFor(() => expect(screen.getByText(/Tổng tiền:/).parentElement).toHaveTextContent('170.000'));
    expect(axios.post).toHaveBeenCalledWith(expect.stringContaining('/quote'),
      { items: [{ seatNumber: 'A1-A2', ticketType: 'ADULT' }], holdId: 'couple-hold' }, expect.any(Object));
  });

  it('giữ lựa chọn đối tượng cho tài khoản admin', async () => {
    getUserInfo.mockReturnValue({ role: 'ADMIN' });
    axios.post.mockImplementation(url => Promise.resolve({ data: { data: url.endsWith('/holds')
      ? { holdId: 'hold-1', expiresAt: new Date(Date.now() + 600000).toISOString(), seatNumbers: ['A1'] }
      : { items: [{ seatNumber: 'A1', price: 51000 }], total: 51000 } } }));
    openBooking();
    fireEvent.click(await screen.findByText('12:00'));
    fireEvent.click(await screen.findByTestId('seat-A1'));
    fireEvent.click(screen.getByText('Giữ chỗ'));
    const select = await screen.findByLabelText('Đối tượng ghế A1:');
    fireEvent.change(select, { target: { value: 'CHILD' } });
    await waitFor(() => expect(axios.post).toHaveBeenCalledWith(expect.stringContaining('/quote'),
      { items: [{ seatNumber: 'A1', ticketType: 'CHILD' }], holdId: 'hold-1' }, expect.any(Object)));
    await waitFor(() => expect(screen.getByText('Tiếp tục thanh toán')).toBeEnabled());
    fireEvent.click(screen.getByText('Tiếp tục thanh toán'));
    expect(JSON.parse(screen.getByTestId('payment-state').textContent).items)
      .toEqual([{ seatNumber: 'A1', ticketType: 'CHILD' }]);
  });

  it('cho admin chọn hơn 10 ghế và tiếp tục thanh toán', async () => {
    getUserInfo.mockReturnValue({ role: 'ADMIN' });
    const numbers = Array.from({ length: 11 }, (_, index) => `A${index + 1}`);
    const originalGet = axios.get.getMockImplementation();
    axios.get.mockImplementation((url, ...args) => url.endsWith('/seats')
      ? Promise.resolve({ data: { data: numbers.map(seatNumber => ({ ...seat, seatNumber })) } })
      : originalGet(url, ...args));
    axios.post.mockImplementation(url => Promise.resolve({ data: { data: url.endsWith('/holds')
      ? { holdId: 'hold-1', expiresAt: new Date(Date.now() + 600000).toISOString(), seatNumbers: numbers }
      : { items: numbers.map(seatNumber => ({ seatNumber, price: 85000 })), total: 935000 } } }));
    openBooking();
    fireEvent.click(await screen.findByText('12:00'));
    for (const number of numbers) fireEvent.click(await screen.findByTestId(`seat-${number}`));
    fireEvent.click(screen.getByText('Giữ chỗ'));
    await waitFor(() => expect(screen.getByText('Tiếp tục thanh toán')).toBeEnabled());
    fireEvent.click(screen.getByText('Tiếp tục thanh toán'));
    expect(JSON.parse(screen.getByTestId('payment-state').textContent).seats).toEqual(numbers);
    expect(axios.post).toHaveBeenCalledWith(expect.stringContaining('/holds'),
      { seatNumbers: numbers }, expect.any(Object));
  }, 30000);

  it('hiển thị ghế xung đột và tải lại sơ đồ khi giữ thất bại', async () => {
    axios.post.mockRejectedValue({ response: { status: 409, data: {
      message: 'Ghế đã được giữ', data: { conflictingSeats: ['A1'] }
    } } });
    openBooking();
    fireEvent.click(await screen.findByText('12:00'));
    fireEvent.click(await screen.findByTestId('seat-A1'));
    fireEvent.click(screen.getByText('Giữ chỗ'));
    expect(await screen.findByText('Ghế đã được giữ: A1')).toBeInTheDocument();
    await waitFor(() => expect(axios.get.mock.calls.filter(([url]) => url.endsWith('/seats')).length).toBe(2));
  });

  it('xóa lựa chọn và khóa thanh toán khi hết hạn', async () => {
    axios.post.mockImplementation(url => Promise.resolve({ data: { data: url.endsWith('/holds')
      ? { holdId: 'hold-1', expiresAt: new Date(Date.now() + 1500).toISOString(), seatNumbers: ['A1'] }
      : { items: [{ seatNumber: 'A1', price: 85000 }], total: 85000 } } }));
    openBooking();
    fireEvent.click(await screen.findByText('12:00'));
    fireEvent.click(await screen.findByTestId('seat-A1'));
    fireEvent.click(screen.getByText('Giữ chỗ'));
    expect(await screen.findByTestId('hold-countdown')).toBeInTheDocument();
    expect(await screen.findByText('Đã hết thời gian giữ chỗ', {}, { timeout: 3000 })).toBeInTheDocument();
    expect(screen.queryByText('Tiếp tục thanh toán')).not.toBeInTheDocument();
    expect(screen.getByText('Giữ chỗ')).toBeDisabled();
  });
});
