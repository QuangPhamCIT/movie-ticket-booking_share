import React from 'react';
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router-dom';
import { afterEach, expect, it, vi } from 'vitest';
import Payment from '../components/Payment';

vi.mock('../components/Header', () => ({ default: () => null }));

afterEach(() => vi.unstubAllGlobals());

const LocationState = () => {
  const location = useLocation();
  return <span data-testid="hold-state">{location.state?.holdId || 'removed'}</span>;
};

it('gửi hold và loại vé, sau đó xóa hold khỏi route state', async () => {
  localStorage.setItem('token', 'token');
  localStorage.setItem('userInfo', JSON.stringify({ fullName: 'Khách' }));
  const booking = {
    movieTitle: 'Phim', theaterName: 'Rạp', showDate: '2099-12-31', showTime: '12:00',
    seats: ['A1'], totalPrice: 51000, ticketCode: 'CODE'
  };
  const fetchMock = vi.fn(url => Promise.resolve(url.endsWith('/bookings')
    ? { ok: true, headers: { get: () => 'application/json' }, json: async () => ({ success: true, data: booking }) }
    : { ok: true, json: async () => ({ success: true, data: { accountBalance: 100000 } }) }));
  vi.stubGlobal('fetch', fetchMock);
  const state = {
    movieId: 1, movieTitle: 'Phim', movieGenre: 'Hành động', movieAgeRating: 'T16',
    theater: 'Rạp', showtimeId: 2, seats: ['A1'],
    showDate: '2099-12-31', showTime: '12:00', totalPrice: 51000, holdId: 'hold-1',
    expiresAt: new Date(Date.now() + 600000).toISOString(),
    items: [{ seatNumber: 'A1', ticketType: 'CHILD' }]
  };
  render(<MemoryRouter initialEntries={[{ pathname: '/payment', state }]}><LocationState /><Routes>
    <Route path="/payment" element={<Payment />} />
  </Routes></MemoryRouter>);
  await waitFor(() => expect(screen.getByText(/Số dư tài khoản/)).toHaveTextContent('100.000'));
  expect(screen.getByText(/Bạn có 0 điểm; tối đa 0 điểm/)).toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: 'Xác Nhận Thanh Toán' }));
  expect(screen.getByText('Thể loại:').parentElement).toHaveTextContent('Hành động');
  expect(screen.getByText('Phân loại độ tuổi:').parentElement).toHaveTextContent('T16');
  expect(screen.getByText(/không dành cho người dưới 16 tuổi/)).toBeInTheDocument();
  const confirmation = screen.getByRole('checkbox', { name: /Tôi đã đọc và xác nhận/ });
  expect(screen.getByRole('button', { name: 'Yes' })).toBeDisabled();
  expect(fetchMock.mock.calls.some(([url]) => url.endsWith('/bookings'))).toBe(false);
  fireEvent.click(confirmation);
  expect(screen.getByRole('button', { name: 'Yes' })).toBeEnabled();
  fireEvent.click(screen.getByRole('button', { name: 'No' }));
  fireEvent.click(screen.getByRole('button', { name: 'Xác Nhận Thanh Toán' }));
  expect(screen.getByRole('checkbox', { name: /Tôi đã đọc và xác nhận/ })).not.toBeChecked();
  expect(screen.getByRole('button', { name: 'Yes' })).toBeDisabled();
  fireEvent.click(screen.getByRole('checkbox', { name: /Tôi đã đọc và xác nhận/ }));
  fireEvent.click(screen.getByRole('button', { name: 'Yes' }));
  expect(await screen.findByText(/Thanh Toán Thành Công/)).toBeInTheDocument();
  await waitFor(() => expect(screen.getByTestId('hold-state')).toHaveTextContent('removed'));
  const request = fetchMock.mock.calls.find(([url]) => url.endsWith('/bookings'))[1];
  expect(JSON.parse(request.body)).toMatchObject({ holdId: 'hold-1', items: state.items, pointsRedeemed: 0 });
}, 30000);

it('đổi điểm hợp lệ, kiểm tra ví theo số tiền sau đổi và gửi số điểm', async () => {
  localStorage.setItem('token', 'token');
  localStorage.setItem('userInfo', JSON.stringify({ fullName: 'Khách' }));
  const booking = { movieTitle: 'Phim', theaterName: 'Rạp', showDate: '2099-12-31',
    showTime: '12:00', seats: ['A1'], totalPrice: 25501, ticketCode: 'CODE' };
  const fetchMock = vi.fn(url => Promise.resolve(url.endsWith('/bookings')
    ? { ok: true, headers: { get: () => 'application/json' }, json: async () => ({ success: true, data: booking }) }
    : { ok: true, json: async () => ({ success: true, data: { accountBalance: 25501, rewardPoints: 100 } }) }));
  vi.stubGlobal('fetch', fetchMock);
  const state = { movieId: 1, movieTitle: 'Phim', theater: 'Rạp', showtimeId: 2, seats: ['A1'],
    showDate: '2099-12-31', showTime: '12:00', totalPrice: 51001, holdId: 'hold-1',
    expiresAt: new Date(Date.now() + 600000).toISOString(),
    items: [{ seatNumber: 'A1', ticketType: 'ADULT' }] };
  render(<MemoryRouter initialEntries={[{ pathname: '/payment', state }]}><Routes>
    <Route path="/payment" element={<Payment />} />
  </Routes></MemoryRouter>);
  expect(await screen.findByText(/Bạn có 100 điểm; tối đa 51 điểm/)).toBeInTheDocument();
  const input = screen.getByLabelText(/Điểm đổi/);
  const submit = screen.getByRole('button', { name: 'Xác Nhận Thanh Toán' });
  for (const invalid of ['-1', '1.5', '', '52', '1e1']) {
    fireEvent.change(input, { target: { value: invalid } });
    expect(submit).toBeDisabled();
    expect(screen.getByRole('alert')).toHaveTextContent('Nhập số điểm nguyên không âm');
  }
  fireEvent.change(input, { target: { value: '50' } });
  fireEvent.click(submit);
  expect(screen.queryByRole('button', { name: 'Yes' })).not.toBeInTheDocument();
  expect(screen.getByText(/Số dư không đủ/)).toBeInTheDocument();
  fireEvent.change(input, { target: { value: '51' } });
  expect(screen.getByText('Phải trả:').parentElement).toHaveTextContent('25.501');
  fireEvent.click(submit);
  expect(screen.getByText('Số dư sau thanh toán:').parentElement).toHaveTextContent('0đ');
  expect(screen.getByText('Thể loại:').parentElement).toHaveTextContent('Chưa có thông tin');
  expect(screen.getByText('Phân loại độ tuổi:').parentElement).toHaveTextContent('Chưa có thông tin');
  fireEvent.click(screen.getByRole('checkbox', { name: /Tôi đã đọc và xác nhận/ }));
  fireEvent.click(screen.getByRole('button', { name: 'Yes' }));
  await screen.findByText(/Thanh Toán Thành Công/);
  const request = fetchMock.mock.calls.find(([url]) => url.endsWith('/bookings'))[1];
  expect(JSON.parse(request.body).pointsRedeemed).toBe(51);
}, 30000);

it('giới hạn điểm theo số dư điểm từ API', async () => {
  localStorage.setItem('token', 'token');
  localStorage.setItem('userInfo', JSON.stringify({ fullName: 'Khách', rewardPoints: 999 }));
  vi.stubGlobal('fetch', vi.fn(async () => ({ ok: true, json: async () =>
    ({ success: true, data: { accountBalance: 100000, rewardPoints: 3 } }) })));
  const state = { movieId: 1, showtimeId: 2, seats: ['A1'], totalPrice: 51001, holdId: 'hold-1',
    expiresAt: new Date(Date.now() + 600000).toISOString(),
    items: [{ seatNumber: 'A1', ticketType: 'ADULT' }] };
  render(<MemoryRouter initialEntries={[{ pathname: '/payment', state }]}><Routes>
    <Route path="/payment" element={<Payment />} />
  </Routes></MemoryRouter>);
  expect(await screen.findByText(/Bạn có 3 điểm; tối đa 3 điểm/)).toBeInTheDocument();
  fireEvent.change(screen.getByLabelText(/Điểm đổi/), { target: { value: '4' } });
  expect(screen.getByRole('button', { name: 'Xác Nhận Thanh Toán' })).toBeDisabled();
}, 30000);

it('không cho admin đổi điểm và gửi 0 điểm khi thanh toán', async () => {
  localStorage.setItem('token', 'token');
  localStorage.setItem('userInfo', JSON.stringify({ fullName: 'Admin', role: 'ADMIN' }));
  const booking = { movieTitle: 'Phim', theaterName: 'Rạp', showDate: '2099-12-31',
    showTime: '12:00', seats: ['A1'], totalPrice: 51000, ticketCode: 'CODE' };
  const fetchMock = vi.fn(url => Promise.resolve(url.endsWith('/bookings')
    ? { ok: true, headers: { get: () => 'application/json' }, json: async () => ({ success: true, data: booking }) }
    : { ok: true, json: async () => ({ success: true, data: { role: 'ADMIN', accountBalance: 100000, rewardPoints: 100 } }) }));
  vi.stubGlobal('fetch', fetchMock);
  const state = { movieId: 1, movieTitle: 'Phim', theater: 'Rạp', showtimeId: 2, seats: ['A1'],
    showDate: '2099-12-31', showTime: '12:00', totalPrice: 51000, holdId: 'hold-1',
    expiresAt: new Date(Date.now() + 600000).toISOString(),
    items: [{ seatNumber: 'A1', ticketType: 'ADULT' }] };
  render(<MemoryRouter initialEntries={[{ pathname: '/payment', state }]}><Routes>
    <Route path="/payment" element={<Payment />} />
  </Routes></MemoryRouter>);
  await waitFor(() => expect(screen.getByText(/Số dư tài khoản/)).toHaveTextContent('100.000'));
  expect(screen.queryByLabelText(/Điểm đổi/)).not.toBeInTheDocument();
  fireEvent.click(screen.getByRole('button', { name: 'Xác Nhận Thanh Toán' }));
  expect(screen.queryByText('Điểm đổi:')).not.toBeInTheDocument();
  fireEvent.click(screen.getByRole('checkbox', { name: /Tôi đã đọc và xác nhận/ }));
  fireEvent.click(screen.getByRole('button', { name: 'Yes' }));
  await screen.findByText(/Thanh Toán Thành Công/);
  const request = fetchMock.mock.calls.find(([url]) => url.endsWith('/bookings'))[1];
  expect(JSON.parse(request.body).pointsRedeemed).toBe(0);
}, 30000);

it.each(['USER', 'ADMIN'])('thanh toán QR giả lập cho %s chỉ sau xác nhận và không gửi trùng', async role => {
  localStorage.setItem('token', 'token');
  localStorage.setItem('userInfo', JSON.stringify({ fullName: 'Khách', role }));
  let resolveBooking;
  const booking = { movieTitle: 'Phim', theaterName: 'Rạp', showDate: '2099-12-31',
    showTime: '12:00', seats: ['A1'], totalPrice: role === 'USER' ? 49000 : 51000, ticketCode: 'CODE' };
  const fetchMock = vi.fn(url => url.endsWith('/bookings')
    ? new Promise(resolve => { resolveBooking = resolve; })
    : Promise.resolve({ ok: true, json: async () => ({ success: true,
      data: { role, accountBalance: 0, rewardPoints: 10 } }) }));
  vi.stubGlobal('fetch', fetchMock);
  const state = { movieId: 1, movieTitle: 'Phim', movieGenre: 'Hành động', movieAgeRating: 'T16',
    theater: 'Rạp', showtimeId: 2, seats: ['A1'], showDate: '2099-12-31', showTime: '12:00',
    totalPrice: 51000, holdId: 'hold-1', expiresAt: new Date(Date.now() + 600000).toISOString(),
    items: [{ seatNumber: 'A1', ticketType: 'ADULT' }] };
  render(<MemoryRouter initialEntries={[{ pathname: '/payment', state }]}><Routes>
    <Route path="/payment" element={<Payment />} />
  </Routes></MemoryRouter>);
  await waitFor(() => expect(fetchMock).toHaveBeenCalled());
  if (role === 'USER') {
    await screen.findByText(/Bạn có 10 điểm/);
    fireEvent.change(screen.getByLabelText(/Điểm đổi/), { target: { value: '4' } });
  }
  fireEvent.click(screen.getByLabelText('Chuyển khoản QR (giả lập)'));
  expect(screen.getByText(/Không liên kết ngân hàng/)).toBeInTheDocument();
  expect(screen.getByText('Thể loại:').parentElement).toHaveTextContent('Hành động');
  expect(screen.getByText('Phân loại độ tuổi:').parentElement).toHaveTextContent('T16');
  expect(screen.getByText(/Thời gian giữ ghế còn lại/)).toBeInTheDocument();
  const qr = screen.getByRole('button', { name: /Nhấn mã QR/ });
  expect(qr.querySelector('svg')).toBeInTheDocument();
  expect(qr).toBeDisabled();
  expect(fetchMock.mock.calls.some(([url]) => url.endsWith('/bookings'))).toBe(false);
  fireEvent.click(screen.getByRole('checkbox', { name: /Tôi đã đọc và xác nhận/ }));
  expect(qr).toBeEnabled();
  expect(screen.getAllByText('Phải trả:').at(-1).parentElement)
    .toHaveTextContent(role === 'USER' ? '49.000' : '51.000');
  fireEvent.click(qr);
  fireEvent.click(screen.getByRole('button', { name: 'Xác nhận thanh toán giả lập' }));
  expect(fetchMock.mock.calls.filter(([url]) => url.endsWith('/bookings'))).toHaveLength(1);
  expect(screen.queryByText(/Thanh Toán Thành Công/)).not.toBeInTheDocument();
  const request = fetchMock.mock.calls.find(([url]) => url.endsWith('/bookings'))[1];
  expect(JSON.parse(request.body)).toMatchObject({ holdId: 'hold-1', paymentMethod: 'qr',
    pointsRedeemed: role === 'USER' ? 4 : 0 });
  resolveBooking({ ok: true, headers: { get: () => 'application/json' },
    json: async () => ({ success: true, data: booking }) });
  await screen.findByText(/Thanh Toán Thành Công/);
  expect(screen.getByText('Phương thức thanh toán:').parentElement).toHaveTextContent('Chuyển khoản QR (giả lập)');
}, 30000);

it('không báo thành công nếu đặt vé QR thất bại', async () => {
  localStorage.setItem('token', 'token');
  localStorage.setItem('userInfo', JSON.stringify({ fullName: 'Khách', role: 'USER' }));
  const fetchMock = vi.fn(url => Promise.resolve(url.endsWith('/bookings')
    ? { ok: false, headers: { get: () => 'application/json' },
      json: async () => ({ success: false, message: 'Ghế không còn khả dụng' }) }
    : { ok: true, json: async () => ({ success: true, data: { role: 'USER', rewardPoints: 0 } }) } ));
  vi.stubGlobal('fetch', fetchMock);
  const state = { movieId: 1, movieTitle: 'Phim', showtimeId: 2, seats: ['A1'], totalPrice: 51000,
    holdId: 'hold-1', expiresAt: new Date(Date.now() + 600000).toISOString(),
    items: [{ seatNumber: 'A1', ticketType: 'ADULT' }] };
  render(<MemoryRouter initialEntries={[{ pathname: '/payment', state }]}><Routes>
    <Route path="/payment" element={<Payment />} />
  </Routes></MemoryRouter>);
  fireEvent.click(screen.getByLabelText('Chuyển khoản QR (giả lập)'));
  fireEvent.click(screen.getByRole('checkbox', { name: /Tôi đã đọc và xác nhận/ }));
  fireEvent.click(screen.getByRole('button', { name: /Nhấn mã QR/ }));
  expect(await screen.findByText('Ghế không còn khả dụng')).toBeInTheDocument();
  expect(screen.queryByText(/Thanh Toán Thành Công/)).not.toBeInTheDocument();
}, 30000);

it('khóa thanh toán QR khi hết thời gian giữ ghế', async () => {
  localStorage.setItem('token', 'token');
  localStorage.setItem('userInfo', JSON.stringify({ fullName: 'Khách', role: 'USER' }));
  const fetchMock = vi.fn(async () => ({ ok: true, json: async () =>
    ({ success: true, data: { role: 'USER', rewardPoints: 0 } }) }));
  vi.stubGlobal('fetch', fetchMock);
  const state = { movieId: 1, showtimeId: 2, seats: ['A1'], totalPrice: 51000, holdId: 'hold-1',
    expiresAt: new Date(Date.now() - 1000).toISOString(),
    items: [{ seatNumber: 'A1', ticketType: 'ADULT' }] };
  render(<MemoryRouter initialEntries={[{ pathname: '/payment', state }]}><Routes>
    <Route path="/payment" element={<Payment />} />
  </Routes></MemoryRouter>);
  fireEvent.click(screen.getByLabelText('Chuyển khoản QR (giả lập)'));
  fireEvent.click(screen.getByRole('checkbox', { name: /Tôi đã đọc và xác nhận/ }));
  expect(screen.getByRole('button', { name: /Nhấn mã QR/ })).toBeDisabled();
  expect(screen.getByRole('button', { name: 'Xác nhận thanh toán giả lập' })).toBeDisabled();
  expect(screen.getByRole('alert')).toHaveTextContent('Đã hết thời gian giữ chỗ');
  expect(fetchMock.mock.calls.some(([url]) => url.endsWith('/bookings'))).toBe(false);
}, 30000);
