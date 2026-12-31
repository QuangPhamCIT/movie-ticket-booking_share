import React from 'react';
import { fireEvent, render, screen, within } from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import axios from 'axios';
import { MemoryRouter, Route, Routes } from 'react-router-dom';
import MyTheaters from '../components/MyTheaters';
import TheaterShowtimes from '../components/TheaterShowtimes';

vi.mock('axios', () => ({ default: Object.assign(vi.fn(), { get: vi.fn() }) }));
vi.mock('../components/Header', () => ({ default: () => null }));

afterEach(() => {
  localStorage.clear();
  vi.resetAllMocks();
  vi.restoreAllMocks();
});

it('thêm và bỏ rạp yêu thích với tài khoản hiện tại', async () => {
  localStorage.setItem('token', 'token');
  axios.get.mockImplementation(async url => ({
    data: { success: true, data: url.endsWith('/api/theaters')
      ? [{ id: 1, name: 'Rạp A', city: 'Hội An' }, { id: 2, name: 'Rạp B' }]
      : [1] }
  }));
  axios.mockResolvedValue({ data: { success: true } });
  render(<MemoryRouter><MyTheaters /></MemoryRouter>);
  const favorites = (await screen.findByText('Rạp yêu thích')).closest('section');
  expect(within(favorites).getByRole('heading', { name: 'Rạp A' })).toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: 'Thêm yêu thích Rạp B' }));
  expect(await within(favorites).findByRole('heading', { name: 'Rạp B' })).toBeInTheDocument();
  expect(axios).toHaveBeenCalledWith(expect.objectContaining({
    method: 'put', url: expect.stringContaining('/favorite-theaters/2'),
    headers: { Authorization: 'Bearer token' }
  }));
  fireEvent.click(screen.getByRole('button', { name: 'Bỏ yêu thích Rạp A' }));
  expect(await screen.findByRole('button', { name: 'Thêm yêu thích Rạp A' })).toBeInTheDocument();
  expect(axios).toHaveBeenCalledWith(expect.objectContaining({ method: 'delete', url: expect.stringContaining('/favorite-theaters/1') }));
});

it('hiển thị lỗi thay vì danh sách rỗng khi tải thất bại', async () => {
  localStorage.setItem('token', 'token');
  vi.spyOn(console, 'error').mockImplementation(() => {});
  axios.get.mockRejectedValue(new Error('network'));
  render(<MemoryRouter><MyTheaters /></MemoryRouter>);
  expect(await screen.findByRole('alert')).toHaveTextContent('Không thể tải danh sách rạp');
  expect(screen.queryByText('Bạn chưa có rạp yêu thích.')).not.toBeInTheDocument();
});

it('không thay đổi danh sách khi lưu thất bại', async () => {
  localStorage.setItem('token', 'token');
  vi.spyOn(console, 'error').mockImplementation(() => {});
  axios.get.mockImplementation(async url => ({
    data: { success: true, data: url.endsWith('/api/theaters') ? [{ id: 1, name: 'Rạp A' }] : [] }
  }));
  axios.mockRejectedValue(new Error('network'));
  render(<MemoryRouter><MyTheaters /></MemoryRouter>);
  fireEvent.click(await screen.findByRole('button', { name: 'Thêm yêu thích Rạp A' }));
  expect(await screen.findByRole('alert')).toHaveTextContent('Không thể cập nhật rạp yêu thích');
  expect(screen.getByRole('button', { name: 'Thêm yêu thích Rạp A' })).toBeInTheDocument();
});

it('mở lịch chiếu đúng rạp khi chọn tên rạp yêu thích', async () => {
  localStorage.setItem('token', 'token');
  axios.get.mockImplementation(async url => {
    if (url.endsWith('/api/theaters')) return { data: { success: true, data: [
      { id: 1, name: 'Rạp A' }, { id: 2, name: 'Rạp B' }
    ] } };
    if (url.endsWith('/favorite-theaters')) return { data: { success: true, data: [1, 2] } };
    if (url.endsWith('/api/movies')) return { data: { success: true, data: [{ id: 9, imageUrl: '/poster-b.jpg' }] } };
    if (url.endsWith('/api/theaters/2')) return { data: { success: true, data: { id: 2, name: 'Rạp B' } } };
    if (url.endsWith('/api/showtimes')) return { data: { success: true, data: [
      { id: 1, theaterId: 1, movieTitle: 'Phim rạp A', movieStatus: 'NOW_SHOWING', showDate: '2027-01-01', showTime: '10:00:00', status: 'OPEN' },
      { id: 2, movieId: 9, theaterId: 2, movieTitle: 'Phim rạp B', movieStatus: 'COMING_SOON', showDate: '2099-01-02', showTime: '12:30:00', roomName: 'Phòng 1', status: 'OPEN' },
      { id: 3, theaterId: 2, movieTitle: 'Phim đã hủy', movieStatus: 'COMING_SOON', status: 'CANCELLED' },
      { id: 4, theaterId: 2, movieTitle: 'Phim rời rạp', movieStatus: 'ENDED', showDate: '2099-01-02', showTime: '15:30:00', status: 'OPEN' }
    ] } };
    throw new Error(`Unexpected URL: ${url}`);
  });
  render(<MemoryRouter initialEntries={['/account']}><Routes>
    <Route path="/account" element={<MyTheaters />} />
    <Route path="/theaters/:theaterId/showtimes" element={<TheaterShowtimes />} />
  </Routes></MemoryRouter>);
  fireEvent.click(await screen.findByRole('link', { name: 'Rạp B' }));
  expect(await screen.findByRole('heading', { name: 'Rạp B' })).toBeInTheDocument();
  expect(screen.getByText('Phim rạp B')).toBeInTheDocument();
  expect(screen.getByText('Ngày chiếu: 02/01/2099')).toBeInTheDocument();
  expect(await screen.findByRole('img', { name: 'Poster phim Phim rạp B' })).toHaveAttribute('src', '/poster-b.jpg');
  expect(screen.getByRole('link', { name: /Đặt vé Phim rạp B/ })).toHaveAttribute('href', '/booking/9?showtimeId=2');
  expect(screen.queryByText('Phim rạp A')).not.toBeInTheDocument();
  expect(screen.queryByText('Phim đã hủy')).not.toBeInTheDocument();
  expect(screen.queryByText('Phim rời rạp')).not.toBeInTheDocument();
});

it('không cho chuyển sang đặt vé suất đã ngừng bán', async () => {
  axios.get.mockImplementation(async url => ({ data: { success: true, data: url.endsWith('/api/showtimes')
    ? [{ id: 2, movieId: 9, theaterId: 2, movieTitle: 'Phim B', movieStatus: 'COMING_SOON', showDate: '2099-01-02', showTime: '12:30:00', roomName: 'Phòng 1', status: 'CLOSED_BOOKING' }]
    : url.endsWith('/api/movies') ? [] : { id: 2, name: 'Rạp B' } } }));
  render(<MemoryRouter initialEntries={['/theaters/2/showtimes']}><Routes>
    <Route path="/theaters/:theaterId/showtimes" element={<TheaterShowtimes />} />
  </Routes></MemoryRouter>);
  expect(await screen.findByText('Ngừng bán / Đang chiếu')).toBeInTheDocument();
  expect(screen.queryByRole('link', { name: /Đặt vé Phim B/ })).not.toBeInTheDocument();
});

it('hiển thị rạp tạm ngưng và lịch chiếu rỗng', async () => {
  axios.get.mockImplementation(async url => ({ data: { success: true, data: url.endsWith('/api/showtimes') || url.endsWith('/api/movies')
    ? [] : { id: 2, name: 'Rạp B', status: 'PAUSED' } } }));
  render(<MemoryRouter initialEntries={['/theaters/2/showtimes']}><Routes>
    <Route path="/theaters/:theaterId/showtimes" element={<TheaterShowtimes />} />
  </Routes></MemoryRouter>);
  expect(await screen.findByText('Rạp đang tạm ngưng.')).toBeInTheDocument();
  expect(screen.getByText('Hiện chưa có lịch chiếu.')).toBeInTheDocument();
});

it('thông báo lỗi lịch chiếu và cho phép tải lại', async () => {
  vi.spyOn(console, 'error').mockImplementation(() => {});
  let theaterAttempts = 0;
  axios.get.mockImplementation(async url => {
    if (url.endsWith('/api/theaters/1') && theaterAttempts++ === 0) throw new Error('network');
    return { data: { success: true, data: url.endsWith('/api/showtimes') || url.endsWith('/api/movies')
      ? [] : { id: 1, name: 'Rạp A' } } };
  });

  render(<MemoryRouter initialEntries={['/theaters/1/showtimes']}><Routes>
    <Route path="/theaters/:theaterId/showtimes" element={<TheaterShowtimes />} />
  </Routes></MemoryRouter>);
  expect(await screen.findByRole('alert')).toHaveTextContent('Không thể tải lịch chiếu');
  fireEvent.click(screen.getByRole('button', { name: 'Thử lại' }));
  expect(await screen.findByRole('heading', { name: 'Rạp A' })).toBeInTheDocument();
});

it('không hiển thị lịch chiếu nếu dữ liệu thiếu trạng thái phim', async () => {
  vi.spyOn(console, 'error').mockImplementation(() => {});
  axios.get.mockImplementation(async url => {
    if (url.endsWith('/api/movies')) return { data: { success: true, data: [] } };
    if (url.endsWith('/api/showtimes')) return { data: { success: true, data: [
      { id: 2, theaterId: 2, movieTitle: 'Phim không rõ trạng thái', status: 'OPEN' }
    ] } };
    return { data: { success: true, data: { id: 2, name: 'Rạp B' } } };
  });
  render(<MemoryRouter initialEntries={['/theaters/2/showtimes']}><Routes>
    <Route path="/theaters/:theaterId/showtimes" element={<TheaterShowtimes />} />
  </Routes></MemoryRouter>);
  expect(await screen.findByRole('alert')).toHaveTextContent('Không thể tải lịch chiếu');
  expect(screen.queryByText('Phim không rõ trạng thái')).not.toBeInTheDocument();
});

it('hiển thị thông báo thay thế khi poster bị lỗi hoặc chưa có', async () => {
  axios.get.mockImplementation(async url => {
    if (url.endsWith('/api/movies')) return { data: { success: true, data: [
      { id: 9, imageUrl: '/broken.jpg' }, { id: 10, imageUrl: null }
    ] } };
    if (url.endsWith('/api/showtimes')) return { data: { success: true, data: [
      { id: 2, movieId: 9, theaterId: 2, movieTitle: 'Phim B', movieStatus: 'COMING_SOON', showDate: '2099-01-02', showTime: '12:30:00', roomName: 'Phòng 1', status: 'OPEN' },
      { id: 3, movieId: 10, theaterId: 2, movieTitle: 'Phim C', movieStatus: 'COMING_SOON', showDate: '2099-01-02', showTime: '14:30:00', roomName: 'Phòng 2', status: 'OPEN' }
    ] } };
    return { data: { success: true, data: { id: 2, name: 'Rạp B' } } };
  });
  render(<MemoryRouter initialEntries={['/theaters/2/showtimes']}><Routes>
    <Route path="/theaters/:theaterId/showtimes" element={<TheaterShowtimes />} />
  </Routes></MemoryRouter>);
  fireEvent.error(await screen.findByRole('img', { name: 'Poster phim Phim B' }));
  expect(screen.getByText('Không thể tải poster')).toBeInTheDocument();
  expect(screen.getByText('Chưa có poster')).toBeInTheDocument();
  expect(screen.getByRole('link', { name: /Đặt vé Phim B/ })).toBeInTheDocument();
});

it('vẫn hiển thị lịch chiếu khi tải danh sách poster thất bại và có thể thử lại', async () => {
  vi.spyOn(console, 'error').mockImplementation(() => {});
  let posterAttempts = 0;
  axios.get.mockImplementation(async url => {
    if (url.endsWith('/api/movies')) {
      if (posterAttempts++ === 0) throw new Error('network');
      return { data: { success: true, data: [{ id: 9, imageUrl: '/poster.jpg' }] } };
    }
    if (url.endsWith('/api/showtimes')) return { data: { success: true, data: [
      { id: 2, movieId: 9, theaterId: 2, movieTitle: 'Phim B', movieStatus: 'COMING_SOON', showDate: '2099-01-02', showTime: '12:30:00', roomName: 'Phòng 1', status: 'OPEN' }
    ] } };
    return { data: { success: true, data: { id: 2, name: 'Rạp B' } } };
  });
  render(<MemoryRouter initialEntries={['/theaters/2/showtimes']}><Routes>
    <Route path="/theaters/:theaterId/showtimes" element={<TheaterShowtimes />} />
  </Routes></MemoryRouter>);
  expect(await screen.findByRole('alert')).toHaveTextContent('Không thể tải poster phim');
  expect(screen.getByRole('link', { name: /Đặt vé Phim B/ })).toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: 'Thử lại' }));
  expect(await screen.findByRole('img', { name: 'Poster phim Phim B' })).toHaveAttribute('src', '/poster.jpg');
});
