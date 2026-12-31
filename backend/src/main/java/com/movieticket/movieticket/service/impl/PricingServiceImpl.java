package com.movieticket.movieticket.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.movieticket.movieticket.dto.QuoteItem;
import com.movieticket.movieticket.dto.QuoteResponse;
import com.movieticket.movieticket.dto.BookingFlowException;
import com.movieticket.movieticket.entity.*;
import com.movieticket.movieticket.service.PricingService;
import com.movieticket.movieticket.service.SystemSettingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class PricingServiceImpl implements PricingService {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private final SystemSettingService settings;
    private final ObjectMapper objectMapper;

    private BigDecimal setting(String key) {
        SystemSetting setting = settings.getSettingByKey(key);
        if (setting == null) {
            throw new IllegalStateException("Thiếu cấu hình: " + key);
        }
        try {
            return new BigDecimal(setting.getSettingValue());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("Cấu hình không hợp lệ: " + key, e);
        }
    }

    private BigDecimal discount(String key) {
        BigDecimal value = setting(key);
        if (value.signum() < 0 || value.compareTo(HUNDRED) > 0) {
            throw new IllegalStateException("Tỷ lệ giảm giá không hợp lệ: " + key);
        }
        return value.divide(HUNDRED);
    }

    private QuoteResponse.Line line(Showtime showtime, SeatType seatType, TicketType ticketType, BigDecimal memberPercent,
                                    String seatNumber) {
        BigDecimal multiplier = setting("SEAT_MULTIPLIER_" + seatType);
        if (multiplier.signum() <= 0 || showtime.getPrice().signum() <= 0) {
            throw new IllegalStateException("Hệ số ghế không hợp lệ: " + seatType);
        }
        if (seatType == SeatType.COUPLE && ticketType != TicketType.ADULT) {
            throw new BookingFlowException(HttpStatus.BAD_REQUEST, "Ghế đôi chỉ áp dụng vé người lớn");
        }
        BigDecimal base = showtime.getPrice().multiply(multiplier);
        BigDecimal maxDiscount = base.multiply(discount("MAX_TOTAL_DISCOUNT_PERCENT"));
        BigDecimal ticketDiscount = base.multiply(discount("TICKET_DISCOUNT_" + ticketType)).min(maxDiscount);
        BigDecimal afterTicket = base.subtract(ticketDiscount);
        if (memberPercent == null || memberPercent.signum() < 0 || memberPercent.compareTo(HUNDRED) > 0) {
            throw new IllegalStateException("Tỷ lệ giảm giá hội viên không hợp lệ");
        }
        BigDecimal membershipRate = memberPercent.divide(HUNDRED);
        BigDecimal membershipDiscount = afterTicket.multiply(membershipRate).min(maxDiscount.subtract(ticketDiscount));
        BigDecimal beforeRounding = afterTicket.subtract(membershipDiscount);
        BigDecimal price = beforeRounding.setScale(0, RoundingMode.HALF_UP);
        if (price.signum() <= 0) {
            throw new IllegalStateException("Giá vé ngoài giới hạn cho phép");
        }
        BigDecimal quantity = seatType == SeatType.COUPLE ? BigDecimal.valueOf(2) : BigDecimal.ONE;
        return new QuoteResponse.Line(seatNumber, seatType, ticketType, base.multiply(quantity),
                ticketDiscount.multiply(quantity), membershipDiscount.multiply(quantity),
                beforeRounding.subtract(price).multiply(quantity), price.multiply(quantity));
    }

    @Override
    public BigDecimal calculate(Showtime showtime, SeatType seatType, TicketType ticketType, User user) {
        return line(showtime, seatType, ticketType, tierDiscount(user), null).price();
    }

    @Override
    public QuoteResponse quote(Showtime showtime, List<Seat> seats, List<QuoteItem> items, User user) {
        return quote(showtime, seats, items, tierDiscount(user));
    }

    private BigDecimal tierDiscount(User user) {
        if (user.getRole() == User.Role.ADMIN) return BigDecimal.ZERO;
        if (user.getTier() == null) throw new IllegalStateException("Người dùng chưa có hạng hội viên");
        return BigDecimal.valueOf(user.getTier().getDiscountPercent());
    }

    @Override
    public QuoteResponse quote(Showtime showtime, List<Seat> seats, List<QuoteItem> items, BigDecimal membershipPercent) {
        Map<String, Seat> byNumber = seats.stream().collect(Collectors.toMap(Seat::getSeatNumber, Function.identity()));
        List<QuoteResponse.Line> lines = new ArrayList<>();
        for (QuoteItem item : items) {
            Seat seat = byNumber.get(item.getSeatNumber());
            if (seat == null || item.getTicketType() == null) {
                throw new IllegalArgumentException("Ghế hoặc loại vé không hợp lệ: " + item.getSeatNumber());
            }
            lines.add(line(showtime, seat.getSeatType(), item.getTicketType(), membershipPercent, item.getSeatNumber()));
        }
        return summarize(lines);
    }

    @Override
    public String snapshot(Showtime showtime, List<Seat> seats, BigDecimal membershipPercent) {
        Map<String, Map<TicketType, QuoteResponse.Line>> snapshot = new LinkedHashMap<>();
        for (Seat seat : seats) {
            Map<TicketType, QuoteResponse.Line> choices = new LinkedHashMap<>();
            for (TicketType type : TicketType.values()) {
                if (seat.getSeatType() == SeatType.COUPLE && type != TicketType.ADULT) continue;
                choices.put(type, line(showtime, seat.getSeatType(), type, membershipPercent, seat.getSeatNumber()));
            }
            snapshot.put(seat.getSeatNumber(), choices);
        }
        try {
            return objectMapper.writeValueAsString(snapshot);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Không thể lưu giá giữ chỗ", e);
        }
    }

    @Override
    public QuoteResponse quoteSnapshot(String snapshot, List<QuoteItem> items) {
        if (snapshot == null || snapshot.isBlank()) {
            throw new BookingFlowException(HttpStatus.CONFLICT, "Lượt giữ chỗ cũ không còn hiệu lực, vui lòng giữ lại");
        }
        Map<String, Map<TicketType, QuoteResponse.Line>> prices;
        try {
            prices = objectMapper.readValue(snapshot, new TypeReference<>() {});
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Không thể đọc giá giữ chỗ", e);
        }
        List<QuoteResponse.Line> lines = new ArrayList<>();
        for (QuoteItem item : items) {
            Map<TicketType, QuoteResponse.Line> choices = prices.get(item.getSeatNumber());
            QuoteResponse.Line price = choices == null ? null : choices.get(item.getTicketType());
            if (price == null) {
                throw new BookingFlowException(HttpStatus.BAD_REQUEST, "Ghế hoặc loại vé không hợp lệ");
            }
            lines.add(price);
        }
        return summarize(lines);
    }

    private QuoteResponse summarize(List<QuoteResponse.Line> lines) {
        BigDecimal total = lines.stream().map(QuoteResponse.Line::price).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalDiscount = lines.stream().map(l -> l.basePrice().subtract(l.price()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        return new QuoteResponse(lines, total, totalDiscount);
    }
}
