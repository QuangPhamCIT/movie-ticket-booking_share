package com.movieticket.movieticket.service.impl;

import com.movieticket.movieticket.dto.*;
import com.movieticket.movieticket.entity.*;
import com.movieticket.movieticket.repository.*;
import com.movieticket.movieticket.service.HoldService;
import com.movieticket.movieticket.service.PricingService;
import com.movieticket.movieticket.service.SystemSettingService;
import com.movieticket.movieticket.service.ShowtimeAvailability;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;

@Service
@RequiredArgsConstructor
public class HoldServiceImpl implements HoldService {
    private final HoldRepository holds;
    private final SeatRepository seats;
    private final ShowtimeRepository showtimes;
    private final UserRepository users;
    private final SystemSettingService settings;
    private final PricingService pricing;

    private User user(String username) {
        return users.findByUsername(username)
                .orElseThrow(() -> new BookingFlowException(HttpStatus.UNAUTHORIZED, "Không tìm thấy người dùng"));
    }

    private int positiveSetting(String key) {
        SystemSetting setting = settings.getSettingByKey(key);
        try {
            int value = Integer.parseInt(setting.getSettingValue());
            if (value > 0) return value;
        } catch (NumberFormatException | NullPointerException e) {
            throw new IllegalStateException("Cấu hình không hợp lệ: " + key, e);
        }
        throw new IllegalStateException("Cấu hình phải lớn hơn 0: " + key);
    }

    private void validateNumbers(List<String> numbers) {
        if (numbers == null || numbers.isEmpty() || numbers.stream().anyMatch(n -> n == null || n.isBlank())
                || new HashSet<>(numbers).size() != numbers.size()) {
            throw new BookingFlowException(HttpStatus.BAD_REQUEST, "Danh sách ghế không hợp lệ hoặc bị trùng");
        }
    }

    @Override
    @Transactional
    public HoldResponse create(Long showtimeId, HoldRequest request, String username) {
        validateNumbers(request.getSeatNumbers());
        User user = users.lockByUsername(username)
                .orElseThrow(() -> new BookingFlowException(HttpStatus.UNAUTHORIZED, "Không tìm thấy người dùng"));
        if (user.getRole() != User.Role.ADMIN) {
            int max = positiveSetting("MAX_TICKETS_PER_BOOKING");
            if (request.getSeatNumbers().size() > max) {
                throw new BookingFlowException(HttpStatus.BAD_REQUEST, "Chỉ được giữ tối đa " + max + " ghế");
            }
        }
        Showtime showtime = showtimes.lockById(showtimeId)
                .orElseThrow(() -> new BookingFlowException(HttpStatus.NOT_FOUND, "Không tìm thấy suất chiếu"));
        ShowtimeAvailability.requireOpen(showtime, LocalDateTime.now());
        List<Seat> selected = seats.lockSeats(showtimeId, request.getSeatNumbers());
        if (selected.size() != request.getSeatNumbers().size()) {
            throw new BookingFlowException(HttpStatus.BAD_REQUEST, "Có ghế không thuộc suất chiếu");
        }
        if (request.getTicketTypes() != null && (!request.getSeatNumbers().containsAll(request.getTicketTypes().keySet())
                || request.getTicketTypes().containsValue(null))) {
            throw new BookingFlowException(HttpStatus.BAD_REQUEST, "Loại vé không hợp lệ");
        }
        LocalDateTime now = LocalDateTime.now();
        ShowtimeAvailability.requireOpen(showtime, now);
        List<String> conflicts = selected.stream().filter(s -> s.getStatus() == Seat.SeatStatus.OCCUPIED
                || s.getStatus() == Seat.SeatStatus.BLOCKED
                || (s.getStatus() == Seat.SeatStatus.HELD
                    && (s.getHoldExpiresAt() == null || !s.getHoldExpiresAt().isBefore(now))))
                .map(Seat::getSeatNumber).toList();
        if (!conflicts.isEmpty()) {
            throw new BookingFlowException(HttpStatus.CONFLICT, "Ghế đã được giữ hoặc đặt", conflicts);
        }
        Hold hold = new Hold();
        hold.setId(UUID.randomUUID().toString());
        hold.setShowtime(showtime);
        hold.setUser(user);
        if (user.getRole() == User.Role.ADMIN) {
            hold.setMembershipDiscountPercent(java.math.BigDecimal.ZERO);
            hold.setPointMultiplierX10(0);
        } else {
            if (user.getTier() == null) throw new IllegalStateException("Người dùng chưa có hạng hội viên");
            hold.setMembershipDiscountPercent(java.math.BigDecimal.valueOf(user.getTier().getDiscountPercent()));
            hold.setPointMultiplierX10(user.getTier().getPointMultiplierX10());
        }
        hold.setPriceSnapshot(pricing.snapshot(showtime, selected, hold.getMembershipDiscountPercent()));
        hold.setCreatedAt(now);
        LocalDateTime expiry = hold.getCreatedAt().plusMinutes(positiveSetting("HOLD_TTL_MINUTES"));
        LocalDateTime salesClose = ShowtimeAvailability.startAt(showtime).minusMinutes(15);
        hold.setExpiresAt(expiry.isBefore(salesClose) ? expiry : salesClose);
        hold.setSeatNumbers(new ArrayList<>(request.getSeatNumbers()));
        holds.save(hold);
        for (Seat seat : selected) {
            seat.setStatus(Seat.SeatStatus.HELD);
            seat.setHeldByUserId(user.getId());
            seat.setHoldId(hold.getId());
            seat.setHoldExpiresAt(hold.getExpiresAt());
        }
        seats.saveAll(selected);
        List<QuoteItem> items = request.getSeatNumbers().stream().map(number -> {
            QuoteItem item = new QuoteItem();
            item.setSeatNumber(number);
            item.setTicketType(request.getTicketTypes() == null
                    ? TicketType.ADULT : request.getTicketTypes().getOrDefault(number, TicketType.ADULT));
            return item;
        }).toList();
        return new HoldResponse(hold.getId(), hold.getExpiresAt().atZone(ZoneId.systemDefault()).toOffsetDateTime(), List.copyOf(hold.getSeatNumbers()),
                pricing.quoteSnapshot(hold.getPriceSnapshot(), items));
    }

    private Hold lockHoldAndShowtime(String holdId) {
        Hold snapshot = holds.findById(holdId)
                .orElseThrow(() -> new BookingFlowException(HttpStatus.NOT_FOUND, "Không tìm thấy lượt giữ chỗ"));
        showtimes.lockById(snapshot.getShowtime().getId())
                .orElseThrow(() -> new BookingFlowException(HttpStatus.NOT_FOUND, "Không tìm thấy suất chiếu"));
        return holds.lockById(holdId)
                .orElseThrow(() -> new BookingFlowException(HttpStatus.NOT_FOUND, "Không tìm thấy lượt giữ chỗ"));
    }

    private void clearHold(Hold hold, Hold.HoldStatus status) {
        List<Seat> selected = seats.lockSeats(hold.getShowtime().getId(), hold.getSeatNumbers());
        for (Seat seat : selected) {
            if (seat.getStatus() == Seat.SeatStatus.HELD && hold.getId().equals(seat.getHoldId())) {
                seat.setStatus(Seat.SeatStatus.AVAILABLE);
                seat.setHoldId(null);
                seat.setHeldByUserId(null);
                seat.setHoldExpiresAt(null);
            }
        }
        seats.saveAll(selected);
        hold.setStatus(status);
        holds.save(hold);
    }

    @Override
    @Transactional
    public void release(String holdId, String username) {
        Hold hold = lockHoldAndShowtime(holdId);
        if (!hold.getUser().getId().equals(user(username).getId())) {
            throw new BookingFlowException(HttpStatus.FORBIDDEN, "Bạn không có quyền hủy lượt giữ chỗ này");
        }
        if (hold.getStatus() == Hold.HoldStatus.RELEASED || hold.getStatus() == Hold.HoldStatus.EXPIRED) {
            return;
        }
        if (hold.getStatus() != Hold.HoldStatus.ACTIVE) {
            throw new BookingFlowException(HttpStatus.CONFLICT, "Lượt giữ chỗ không còn hiệu lực");
        }
        if (hold.getExpiresAt().isBefore(LocalDateTime.now())) {
            clearHold(hold, Hold.HoldStatus.EXPIRED);
            return;
        }
        clearHold(hold, Hold.HoldStatus.RELEASED);
    }

    @Override
    @Transactional
    public void expire(String holdId) {
        Hold snapshot = holds.findById(holdId).orElse(null);
        if (snapshot == null || showtimes.lockById(snapshot.getShowtime().getId()).isEmpty()) {
            return;
        }
        Hold hold = holds.lockById(holdId).orElse(null);
        if (hold == null) {
            return;
        }
        if (hold.getStatus() == Hold.HoldStatus.ACTIVE && !hold.getExpiresAt().isAfter(LocalDateTime.now())) {
            clearHold(hold, Hold.HoldStatus.EXPIRED);
        }
    }

    @Override
    @Transactional
    public void releaseAllForShowtime(Long showtimeId) {
        showtimes.lockById(showtimeId)
                .orElseThrow(() -> new BookingFlowException(HttpStatus.NOT_FOUND, "Không tìm thấy suất chiếu"));
        for (Hold snapshot : holds.findByShowtimeId(showtimeId)) {
            Hold hold = holds.lockById(snapshot.getId())
                    .orElseThrow(() -> new IllegalStateException("Không tìm thấy lượt giữ chỗ"));
            if (hold.getStatus() == Hold.HoldStatus.ACTIVE) clearHold(hold, Hold.HoldStatus.RELEASED);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public QuoteResponse quote(Long showtimeId, QuoteRequest request, String username) {
        List<String> numbers = request.getItems().stream().map(QuoteItem::getSeatNumber).toList();
        validateNumbers(numbers);
        Showtime showtime = showtimes.findById(showtimeId)
                .orElseThrow(() -> new BookingFlowException(HttpStatus.NOT_FOUND, "Không tìm thấy suất chiếu"));
        ShowtimeAvailability.requireOpen(showtime, LocalDateTime.now());
        List<Seat> selected = seats.findByShowtimeId(showtimeId).stream()
                .filter(s -> numbers.contains(s.getSeatNumber())).toList();
        if (selected.size() != numbers.size()) {
            throw new BookingFlowException(HttpStatus.BAD_REQUEST, "Có ghế không thuộc suất chiếu");
        }
        User user = user(username);
        if (request.getHoldId() == null || request.getHoldId().isBlank()) {
            return pricing.quote(showtime, selected, request.getItems(), user);
        }
        Hold hold = holds.findById(request.getHoldId())
                .orElseThrow(() -> new BookingFlowException(HttpStatus.NOT_FOUND, "Không tìm thấy lượt giữ chỗ"));
        if (!hold.getUser().getId().equals(user.getId())) {
            throw new BookingFlowException(HttpStatus.FORBIDDEN, "Bạn không có quyền sử dụng lượt giữ chỗ này");
        }
        if (!hold.getShowtime().getId().equals(showtimeId)
                || !new HashSet<>(hold.getSeatNumbers()).equals(new HashSet<>(numbers))) {
            throw new BookingFlowException(HttpStatus.BAD_REQUEST, "Danh sách ghế không khớp lượt giữ chỗ");
        }
        if (hold.getStatus() != Hold.HoldStatus.ACTIVE || !hold.getExpiresAt().isAfter(LocalDateTime.now())) {
            throw new BookingFlowException(HttpStatus.CONFLICT, "Hết thời gian giữ chỗ");
        }
        if (user.getRole() == User.Role.ADMIN && (hold.getMembershipDiscountPercent() == null
                || hold.getMembershipDiscountPercent().signum() != 0)) {
            throw new BookingFlowException(HttpStatus.CONFLICT,
                    "Lượt giữ chỗ có ưu đãi hội viên không còn hợp lệ cho admin, vui lòng giữ lại");
        }
        return pricing.quoteSnapshot(hold.getPriceSnapshot(), request.getItems());
    }
}
