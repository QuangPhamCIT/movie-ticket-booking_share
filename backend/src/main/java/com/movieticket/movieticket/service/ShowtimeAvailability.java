package com.movieticket.movieticket.service;

import com.movieticket.movieticket.dto.BookingFlowException;
import com.movieticket.movieticket.entity.Showtime;
import org.springframework.http.HttpStatus;

import java.time.LocalDateTime;
import java.time.LocalTime;

public final class ShowtimeAvailability {
    public enum Status { OPEN, CLOSED_BOOKING, COMPLETED, CANCELLED }

    private ShowtimeAvailability() {}

    public static boolean endsAfterClosingTime(LocalDateTime start, int durationMinutes) {
        return start.plusMinutes(durationMinutes).isAfter(start.toLocalDate().atTime(LocalTime.of(23, 30)));
    }

    public static LocalDateTime startAt(Showtime showtime) {
        if (showtime.getShowDate() == null || showtime.getShowTime() == null) {
            throw new IllegalStateException("Suất chiếu thiếu ngày hoặc giờ bắt đầu");
        }
        return LocalDateTime.of(showtime.getShowDate(), showtime.getShowTime());
    }

    public static LocalDateTime endAt(Showtime showtime) {
        LocalDateTime start = startAt(showtime);
        if (showtime.getEndTime() != null) {
            LocalDateTime end = LocalDateTime.of(showtime.getShowDate(), showtime.getEndTime());
            return end.isAfter(start) ? end : end.plusDays(1);
        }
        if (showtime.getMovie() == null || showtime.getMovie().getDuration() == null
                || showtime.getMovie().getDuration() <= 0) {
            throw new IllegalStateException("Không thể xác định thời gian kết thúc suất chiếu");
        }
        return start.plusMinutes(showtime.getMovie().getDuration());
    }

    public static Status statusAt(Showtime showtime, LocalDateTime now) {
        if (showtime.getStatus() == Showtime.ShowtimeStatus.CANCELLED) return Status.CANCELLED;
        if (now.isBefore(startAt(showtime).minusMinutes(15))) return Status.OPEN;
        return now.isBefore(endAt(showtime)) ? Status.CLOSED_BOOKING : Status.COMPLETED;
    }

    public static void requireOpen(Showtime showtime, LocalDateTime now) {
        if (statusAt(showtime, now) != Status.OPEN) {
            throw new BookingFlowException(HttpStatus.CONFLICT, "Suất chiếu đã ngừng bán hoặc bị hủy");
        }
    }
}
