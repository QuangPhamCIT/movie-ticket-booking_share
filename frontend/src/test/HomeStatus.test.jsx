import React from 'react';
import { act, fireEvent, render, screen } from '@testing-library/react';
import { Link, MemoryRouter } from 'react-router-dom';
import { afterEach, expect, it, vi } from 'vitest';
import axios from 'axios';
import Home from '../components/Home';

vi.mock('axios', () => ({ default: { get: vi.fn() } }));
vi.mock('../components/Header', () => ({ default: () => null }));
vi.mock('../components/MovieCarousel', () => ({ default: ({ movies }) => (
  <div>{movies.map(movie => <span key={movie.id}>{movie.title}</span>)}</div>
) }));

afterEach(() => {
  vi.resetAllMocks();
  vi.restoreAllMocks();
});

it('ẩn phim rời rạp khỏi trang chủ và không chấp nhận bộ lọc ENDED cũ', async () => {
  const active = { id: 1, title: 'Phim đang chiếu', status: 'NOW_SHOWING', genre: 'Hành động' };
  const ended = { id: 2, title: 'Phim rời rạp', status: 'ENDED', genre: 'Riêng phim cũ' };
  axios.get.mockImplementation(async url => ({
    data: { data: url.endsWith('/filtered')
      ? { movies: [active, ended], totalPages: 1, totalElements: 1 }
      : [active, ended] }
  }));
  render(<MemoryRouter initialEntries={['/?status=ENDED']}><Home /></MemoryRouter>);
  expect(await screen.findByRole('heading', { name: 'Phim đang chiếu', level: 3 })).toBeInTheDocument();
  expect(screen.queryByText('Phim rời rạp')).not.toBeInTheDocument();
  expect(screen.queryByRole('option', { name: 'Đã rời rạp' })).not.toBeInTheDocument();
  expect(screen.queryByRole('option', { name: 'Riêng phim cũ' })).not.toBeInTheDocument();
  expect(screen.getByLabelText('Trạng thái')).toHaveValue('ALL');
  const call = axios.get.mock.calls.find(([url]) => url.endsWith('/filtered'));
  expect(call[1].params).toEqual(expect.objectContaining({ excludeEnded: true }));
  expect(call[1].params).not.toHaveProperty('status');
});

it('lọc phim theo URL và cập nhật khi chuyển giữa hai mục phim', async () => {
  axios.get.mockImplementation(async (url, options) => {
    if (url.endsWith('/filtered')) {
      const title = options.params.status === 'NOW_SHOWING' ? 'Phim A' : 'Phim B';
      return { data: { data: { movies: [{ id: 1, title, status: options.params.status }], totalPages: 1, totalElements: 1 } } };
    }
    return { data: { data: [] } };
  });

  render(<MemoryRouter initialEntries={['/?status=NOW_SHOWING']}>
    <Link to="/?status=COMING_SOON">Chuyển sắp chiếu</Link><Home />
  </MemoryRouter>);
  expect(await screen.findByRole('heading', { name: 'Phim A', level: 3 })).toBeInTheDocument();
  expect(screen.getByLabelText('Trạng thái')).toHaveValue('NOW_SHOWING');
  fireEvent.click(screen.getByRole('link', { name: 'Chuyển sắp chiếu' }));
  expect(await screen.findByRole('heading', { name: 'Phim B', level: 3 })).toBeInTheDocument();
  expect(screen.getByLabelText('Trạng thái')).toHaveValue('COMING_SOON');
  expect(axios.get).toHaveBeenCalledWith(expect.stringContaining('/movies/filtered'),
    expect.objectContaining({ params: expect.objectContaining({ status: 'COMING_SOON', page: 0 }) }));
});

it('hiển thị phim sắp chiếu chưa có lịch và khóa nút đặt vé', async () => {
  const movie = { id: 1, title: 'Phim chưa có lịch', status: 'COMING_SOON', hasShowtimes: false };
  axios.get.mockImplementation(async url => ({
    data: { data: url.endsWith('/filtered')
      ? { movies: [movie], totalPages: 1, totalElements: 1 }
      : [] }
  }));
  render(<MemoryRouter initialEntries={['/?status=COMING_SOON']}><Home /></MemoryRouter>);
  expect(await screen.findByRole('heading', { name: 'Phim chưa có lịch', level: 3 })).toBeInTheDocument();
  expect(screen.getByText('Chưa có lịch chiếu')).toBeInTheDocument();
  expect(screen.getByRole('button', { name: 'Đặt vé' })).toBeDisabled();
});

it('tự cập nhật trạng thái và không gửi yêu cầu làm mới chồng lấp', async () => {
  const timer = vi.spyOn(globalThis, 'setInterval');
  const movie = { id: 1, title: 'Phim A', status: 'COMING_SOON', hasShowtimes: true };
  axios.get.mockImplementation(async url => ({
    data: { data: url.endsWith('/filtered')
      ? { movies: [movie], totalPages: 1, totalElements: 1 }
      : [] }
  }));
  render(<MemoryRouter><Home /></MemoryRouter>);
  expect(await screen.findByText('Sắp chiếu', { selector: 'span.movie-status' })).toBeInTheDocument();

  const refresh = timer.mock.calls.filter(([, delay]) => delay === 30000).at(-1)[0];
  let resolveRefresh;
  axios.get.mockImplementationOnce(() => new Promise(resolve => { resolveRefresh = resolve; }));
  const previousCalls = axios.get.mock.calls.length;
  act(() => { refresh(); refresh(); });
  expect(axios.get).toHaveBeenCalledTimes(previousCalls + 1);
  await act(async () => {
    resolveRefresh({ data: { data: { movies: [{ ...movie, status: 'NOW_SHOWING' }], totalPages: 1, totalElements: 1 } } });
  });
  expect(screen.getByText('Đang chiếu', { selector: 'span.movie-status' })).toBeInTheDocument();
});
