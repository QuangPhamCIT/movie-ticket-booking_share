import React from 'react';
import { act, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router-dom';
import { afterEach, expect, it, vi } from 'vitest';
import Admin from '../components/Admin';

vi.mock('../components/Header', () => ({ default: () => null }));
vi.mock('../utils/auth', () => ({
  getUserInfo: () => ({ role: 'ADMIN', username: 'admin' }),
  getAuthHeaders: () => ({}),
  getToken: () => 'token'
}));

afterEach(() => { vi.unstubAllGlobals(); vi.restoreAllMocks(); });

it('cảnh báo và giữ trạng thái hoạt động khi server từ chối tạm dừng', async () => {
  const theater = { id: 1, name: 'Rạp A', city: 'Hội An', addressDetail: 'Đường A',
    phone: '0123456789', status: 'ACTIVE', totalRooms: 1, defaultRows: 10, defaultCols: 8 };
  const fetchMock = vi.fn(async (url, options) => {
    if (options?.method === 'PUT') {
      return { status: 409, json: async () => ({ success: false, message: 'Rạp còn suất chiếu chưa hoàn thành.' }) };
    }
    return { status: 200, json: async () => ({ success: true, data: url.endsWith('/theaters') ? [theater] : [] }) };
  });

  vi.stubGlobal('fetch', fetchMock);
  vi.stubGlobal('alert', vi.fn());
  render(<MemoryRouter><Admin /></MemoryRouter>);
  fireEvent.click(await screen.findByRole('button', { name: /Quản lý Rạp/ }));
  await screen.findByText('Rạp A');
  fireEvent.click(screen.getByRole('button', { name: 'Sửa' }));
  const status = screen.getByLabelText('Trạng thái *');
  fireEvent.change(status, { target: { value: 'PAUSED' } });
  fireEvent.click(screen.getByRole('button', { name: /Cập nhật/ }));
  expect(await screen.findByRole('alert')).toHaveTextContent('Rạp còn suất chiếu chưa hoàn thành.');
  expect(status).toHaveValue('ACTIVE');
  await waitFor(() => expect(fetchMock).toHaveBeenCalledWith(
    expect.stringContaining('/api/theaters/1'), expect.objectContaining({ method: 'PUT' })));
});

it('admin xác nhận mở lại phim đã rời rạp', async () => {
  let status = 'ENDED';
  let holdPolling = false;
  let resolvePoll;
  const timer = vi.spyOn(globalThis, 'setInterval');
  const fetchMock = vi.fn(async (url, options) => {
    if (url.endsWith('/api/admin/movies/1/reopen') && options?.method === 'POST') {
      status = 'COMING_SOON';
      return { ok: true, json: async () => ({ success: true }) };
    }
    if (url.endsWith('/movies') && holdPolling) {
      holdPolling = false;
      return new Promise(resolve => {
        resolvePoll = () => resolve({ ok: true, json: async () => ({
          success: true, data: [{ id: 1, title: 'Phim A', status: 'ENDED', duration: 90, ageRating: 'P' }]
        }) });
      });
    }
    return { ok: true, json: async () => ({ success: true, data: url.endsWith('/movies')
      ? [{ id: 1, title: 'Phim A', status, duration: 90, ageRating: 'P' }] : [] }) };
  });
  vi.stubGlobal('fetch', fetchMock);
  vi.stubGlobal('confirm', vi.fn(() => true));
  vi.stubGlobal('alert', vi.fn());
  render(<MemoryRouter><Admin /></MemoryRouter>);
  const row = (await screen.findByText('Phim A')).closest('tr');
  holdPolling = true;
  const refresh = timer.mock.calls.find(([, delay]) => delay === 30000)[0];
  act(() => { refresh(); });
  fireEvent.click(within(row).getByRole('button', { name: 'Mở lại' }));
  await waitFor(() => expect(fetchMock).toHaveBeenCalledWith(
    expect.stringContaining('/api/admin/movies/1/reopen'), expect.objectContaining({ method: 'POST' })));
  await waitFor(() => expect(within(row).queryByRole('button', { name: 'Mở lại' })).not.toBeInTheDocument());
  await act(async () => { resolvePoll(); });
  expect(within(row).getByText('Sắp chiếu')).toBeInTheDocument();
}, 30000);

  it('khóa phòng của rạp tạm dừng và chỉ cho chọn rạp hoạt động khi thêm suất', async () => {
    const theaters = [
      { id: 1, name: 'Rạp hoạt động', status: 'ACTIVE', city: 'Hội An', totalRooms: 1 },
      { id: 2, name: 'Rạp tạm dừng', status: 'PAUSED', city: 'Hội An', totalRooms: 1 }
    ];
    const rooms = [
      { id: 11, name: 'Phòng A', theaterId: 1, theaterName: 'Rạp hoạt động', totalRows: 2, totalCols: 2, totalSeats: 4 },
      { id: 22, name: 'Phòng B', theaterId: 2, theaterName: 'Rạp tạm dừng', totalRows: 2, totalCols: 2, totalSeats: 4 }
    ];
    const showtimes = [{ id: 3, movieId: 9, movieTitle: 'Phim cũ', theaterId: 2, theaterName: 'Rạp tạm dừng',
      roomId: 22, roomName: 'Phòng B', showDate: '2099-12-31', showTime: '12:00', price: 80000, status: 'OPEN' }];
    vi.stubGlobal('fetch', vi.fn(async url => ({
      ok: true,
      json: async () => ({ success: true, data: url.endsWith('/theaters') ? theaters : url.endsWith('/rooms') ? rooms
        : url.endsWith('/showtimes') ? showtimes : [] })
    })));
    render(<MemoryRouter><Admin /></MemoryRouter>);
    fireEvent.click(await screen.findByRole('button', { name: /Quản lý Phòng Chiếu/ }));
    const pausedRow = (await screen.findByText('Phòng B')).closest('tr');
    const activeRow = screen.getByText('Phòng A').closest('tr');
    await waitFor(() => expect(within(pausedRow).getByText('Tạm dừng')).toBeInTheDocument());
    expect(pausedRow).toHaveClass('paused-room');
    within(pausedRow).getAllByTitle('Rạp đang tạm dừng').forEach(button => expect(button).toBeDisabled());
    expect(within(activeRow).getByTitle('Chỉnh sửa')).toBeEnabled();
    expect(within(activeRow).getByTitle('Xóa')).toBeEnabled();

    const addRoom = screen.getByRole('button', { name: '+ Thêm' });
    await waitFor(() => expect(addRoom).toBeEnabled());
    fireEvent.click(addRoom);
    const roomTheater = screen.getByLabelText('Rạp chiếu *');
    expect(within(roomTheater).getByRole('option', { name: /Rạp hoạt động/ })).toBeInTheDocument();
    expect(within(roomTheater).queryByRole('option', { name: /Rạp tạm dừng/ })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Hủy' }));

    fireEvent.click(screen.getByRole('button', { name: /Quản lý Suất Chiếu/ }));
    const addShowtime = screen.getByRole('button', { name: '+ Thêm' });
    await waitFor(() => expect(addShowtime).toBeEnabled());
    fireEvent.click(addShowtime);
    const select = screen.getByLabelText('Rạp chiếu *');
    expect(await within(select).findByRole('option', { name: /Rạp hoạt động/ })).toBeInTheDocument();
    expect(within(select).queryByRole('option', { name: /Rạp tạm dừng/ })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Hủy' }));
    const showtimeRow = (await screen.findByText('Phim cũ')).closest('tr');
    fireEvent.click(within(showtimeRow).getByRole('button', { name: 'Sửa' }));
    expect(await within(screen.getByLabelText('Rạp chiếu *')).findByRole('option', { name: /Rạp tạm dừng/ }))
      .toBeInTheDocument();
  });

  it('khóa thao tác phòng và thông báo khi không tải được trạng thái rạp', async () => {
    vi.stubGlobal('fetch', vi.fn(async url => {
      if (url.endsWith('/theaters')) throw new Error('Không kết nối được');
      return { ok: true, json: async () => ({ success: true, data: url.endsWith('/rooms')
        ? [{ id: 1, name: 'Phòng A', theaterId: 1, theaterName: 'Rạp A', totalRows: 1, totalCols: 1, totalSeats: 1 }]
        : [] }) };
    }));
    render(<MemoryRouter><Admin /></MemoryRouter>);
    fireEvent.click(await screen.findByRole('button', { name: /Quản lý Phòng Chiếu/ }));
    expect(await screen.findByRole('alert')).toHaveTextContent('Không thể tải trạng thái rạp');
    const row = (await screen.findByText('Phòng A')).closest('tr');
    const actions = within(row).getAllByTitle('Chưa xác định được trạng thái rạp');
    expect(actions).toHaveLength(2);
    actions.forEach(button => expect(button).toBeDisabled());
  });

it('cảnh báo ngay và khóa thêm suất khi phim kết thúc sau 23:30', async () => {
  const movies = [{ id: 1, title: 'Phim A', duration: 90, status: 'NOW_SHOWING', ageRating: 'P' }];
  const theaters = [{ id: 1, name: 'Rạp A', status: 'ACTIVE', city: 'Hội An', totalRooms: 1 }];
  vi.stubGlobal('fetch', vi.fn(async url => ({
    ok: true,
    json: async () => ({ success: true, data: url.endsWith('/movies') ? movies
      : url.endsWith('/theaters') ? theaters : [] })
  })));
  const { container } = render(<MemoryRouter><Admin /></MemoryRouter>);
  fireEvent.click(await screen.findByRole('button', { name: /Quản lý Suất Chiếu/ }));
  const add = screen.getByRole('button', { name: '+ Thêm' });
  await waitFor(() => expect(add).toBeEnabled());
  fireEvent.click(add);
  const movie = container.querySelector('select[name="movieId"]');
  await waitFor(() => expect(within(movie).getByRole('option', { name: /Phim A/ })).toBeInTheDocument());
  fireEvent.change(movie, { target: { value: '1' } });
  const time = container.querySelector('input[name="showTime"]');
  const save = screen.getByRole('button', { name: /Thêm mới/ });
  fireEvent.change(time, { target: { value: '22:00' } });
  expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  expect(save).toBeEnabled();
  fireEvent.change(time, { target: { value: '22:01' } });
  expect(screen.getByRole('alert')).toHaveTextContent('23:30');
  expect(save).toBeDisabled();
  fireEvent.change(time, { target: { value: '23:00' } });
  expect(save).toBeDisabled();
  fireEvent.change(time, { target: { value: '21:59' } });
  expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  expect(save).toBeEnabled();
});

it('lọc suất chiếu theo trạng thái, ngày, rạp và tên phim, và trở về trang đầu', async () => {
  const theaters = [
    { id: 1, name: 'Rạp A', status: 'ACTIVE' },
    { id: 2, name: 'Rạp B', status: 'ACTIVE' }
  ];
  const base = { theaterId: 1, theaterName: 'Rạp A', roomName: 'Phòng A',
    showTime: '12:00', price: 80000, availableSeats: 10, totalSeats: 10 };
  const showtimes = [
    ...Array.from({ length: 10 }, (_, index) => ({
      ...base, id: index + 1, movieTitle: `Phim khác ${index}`, status: 'COMPLETED', showDate: '2099-12-30'
    })),
    { ...base, id: 11, movieTitle: 'Phim mở bán', status: 'OPEN', showDate: '2099-12-31' },
    { ...base, id: 12, movieTitle: 'Phim đã hủy', status: 'CANCELLED', showDate: '2099-12-31' },
    { ...base, id: 13, movieTitle: 'Phim đang chiếu', status: 'CLOSED_BOOKING', showDate: '2099-12-31' },
    { ...base, id: 14, movieTitle: 'Phim rạp B', theaterId: 2, theaterName: 'Rạp B',
      status: 'OPEN', showDate: '2099-12-31' }
  ];
  vi.stubGlobal('fetch', vi.fn(async url => ({
    ok: true,
    json: async () => ({ success: true, data: url.endsWith('/theaters') ? theaters
      : url.endsWith('/showtimes') ? showtimes : [] })
  })));
  vi.stubGlobal('scrollTo', vi.fn());
  render(<MemoryRouter><Admin /></MemoryRouter>);
  fireEvent.click(await screen.findByRole('button', { name: /Quản lý Suất Chiếu/ }));
  await screen.findByText('Phim khác 0');
  fireEvent.click(screen.getByTitle('Trang sau'));
  expect(screen.getByText('Phim mở bán')).toBeInTheDocument();

  const status = screen.getByLabelText('Lọc theo trạng thái suất chiếu');
  const date = screen.getByLabelText('Lọc theo ngày chiếu');
  fireEvent.change(status, { target: { value: 'COMPLETED' } });
  expect(screen.getByText('Phim khác 0')).toBeInTheDocument();
  expect(screen.queryByText('Phim mở bán')).not.toBeInTheDocument();
  fireEvent.change(status, { target: { value: 'OPEN' } });
  fireEvent.change(date, { target: { value: '2099-12-31' } });
  fireEvent.change(screen.getByRole('combobox', { name: '' }), { target: { value: '1' } });
  fireEvent.change(screen.getByPlaceholderText(/Tìm theo tên phim/), { target: { value: 'mở bán' } });
  expect(screen.getByText('Phim mở bán')).toBeInTheDocument();
  expect(screen.queryByText('Phim rạp B')).not.toBeInTheDocument();
  fireEvent.change(date, { target: { value: '2099-12-30' } });
  expect(screen.getByText(/Không tìm thấy suất chiếu phù hợp/)).toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: 'Xóa ngày' }));
  expect(screen.getByText('Phim mở bán')).toBeInTheDocument();
  fireEvent.change(screen.getByPlaceholderText(/Tìm theo tên phim/), { target: { value: '' } });
  fireEvent.change(status, { target: { value: 'CANCELLED' } });
  expect(screen.getByText('Phim đã hủy')).toBeInTheDocument();
  fireEvent.change(status, { target: { value: 'CLOSED_BOOKING' } });
  expect(screen.getByText('Phim đang chiếu')).toBeInTheDocument();
  fireEvent.change(status, { target: { value: '' } });
  expect(screen.getByText('Phim khác 0')).toBeInTheDocument();
});
