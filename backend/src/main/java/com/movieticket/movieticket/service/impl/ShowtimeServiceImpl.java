package com.movieticket.movieticket.service.impl;

import com.movieticket.movieticket.dto.SeatDto;
import com.movieticket.movieticket.dto.ShowtimeDto;
import com.movieticket.movieticket.dto.BookingFlowException;
import com.movieticket.movieticket.entity.Booking;
import com.movieticket.movieticket.entity.CinemaRoom;
import com.movieticket.movieticket.entity.Movie;
import com.movieticket.movieticket.entity.Seat;
import com.movieticket.movieticket.entity.Showtime;
import com.movieticket.movieticket.entity.Theater;
import com.movieticket.movieticket.entity.SeatType;
import com.movieticket.movieticket.entity.Hold;
import com.movieticket.movieticket.repository.BookingRepository;
import com.movieticket.movieticket.repository.CinemaRoomRepository;
import com.movieticket.movieticket.repository.MovieRepository;
import com.movieticket.movieticket.repository.SeatRepository;
import com.movieticket.movieticket.repository.ShowtimeRepository;
import com.movieticket.movieticket.repository.SystemSettingsRepository;
import com.movieticket.movieticket.repository.TheaterRepository;
import com.movieticket.movieticket.repository.UserRepository;
import com.movieticket.movieticket.repository.HoldRepository;
import com.movieticket.movieticket.service.ShowtimeService;
import com.movieticket.movieticket.service.MovieService;
import com.movieticket.movieticket.service.HoldService;
import com.movieticket.movieticket.service.ShowtimeAvailability;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.stream.Collectors;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

@Service
@RequiredArgsConstructor
public class ShowtimeServiceImpl implements ShowtimeService {

    private final ShowtimeRepository showtimeRepository;
    private final MovieRepository movieRepository;
    private final TheaterRepository theaterRepository;
    private final CinemaRoomRepository roomRepository;
    private final SeatRepository seatRepository;
    private final BookingRepository bookingRepository;
    private final SystemSettingsRepository systemSettingsRepository;
    private final MovieService movieService;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;
    private final HoldRepository holdRepository;
    private final HoldService holdService;

    @Override
    public List<ShowtimeDto> getAllShowtimes() {
        return showtimeRepository.findAll().stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }

    @Override
    public ShowtimeDto getShowtimeById(Long id) {
        Showtime showtime = showtimeRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Showtime not found with id: " + id));
        return convertToDto(showtime);
    }

    @Override
    public List<ShowtimeDto> getShowtimesByMovieId(Long movieId) {
        return showtimeRepository.findByMovieId(movieId).stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }

    @Override
    public List<ShowtimeDto> getShowtimesByRoomId(Long roomId) {
        return showtimeRepository.findByRoomId(roomId).stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }

    @Override
    public List<ShowtimeDto> getShowtimesByMovieAndTheater(Long movieId, Long theaterId) {
        return showtimeRepository.findByMovieIdAndTheaterId(movieId, theaterId).stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }

    @Override
    public List<ShowtimeDto> getShowtimesByMovieAndDate(Long movieId, LocalDate date) {
        return showtimeRepository.findByMovieIdAndShowDate(movieId, date).stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public ShowtimeDto createShowtime(ShowtimeDto showtimeDto) {
        Movie movie = movieRepository.lockById(showtimeDto.getMovieId())
                .orElseThrow(() -> new RuntimeException("Movie not found with id: " + showtimeDto.getMovieId()));
        CinemaRoom room = roomRepository.findById(showtimeDto.getRoomId())
                .orElseThrow(() -> new RuntimeException("Cinema room not found with id: " + showtimeDto.getRoomId()));

        Theater theater = theaterRepository.lockById(room.getTheater().getId())
                .orElseThrow(() -> new RuntimeException("Theater not found"));
        movieService.updateMovieStatus(movie.getId());
        if (movie.getStatus() == Movie.MovieStatus.ENDED) {
            throw new BookingFlowException(HttpStatus.CONFLICT, "Hãy mở lại phim đã rời rạp trước khi thêm suất chiếu");
        }

        // Validate that showtime is not in the past
        LocalDateTime showtimeDateTime = LocalDateTime.of(showtimeDto.getShowDate(), showtimeDto.getShowTime());
        if (showtimeDateTime.isBefore(LocalDateTime.now()) || showtimeDateTime.isEqual(LocalDateTime.now())) {
            throw new RuntimeException("Ngày và giờ chiếu phải sau thời điểm hiện tại!");
        }

        validateClosingTime(showtimeDateTime, movie.getDuration());

        // Validate showtime overlap (including cleanup time)
        validateShowtimeOverlap(
                room.getId(),
                showtimeDto.getShowDate(),
                showtimeDto.getShowTime(),
                movie.getDuration(),
                null // No exclusion for new showtime
        );

        // Get seat configuration from room
        int totalSeats = room.getTotalSeats();

        Showtime showtime = new Showtime();
        showtime.setMovie(movie);
        showtime.setTheater(theater);
        showtime.setRoom(room);
        showtime.setShowDate(showtimeDto.getShowDate());
        showtime.setShowTime(showtimeDto.getShowTime());
        showtime.setEndTime(showtimeDateTime.plusMinutes(movie.getDuration()).toLocalTime());
        showtime.setPrice(showtimeDto.getPrice());
        showtime.setAvailableSeats(totalSeats);
        showtime.setTotalSeats(totalSeats);

        Showtime savedShowtime = showtimeRepository.save(showtime);

        // Tự động tạo ghế cho suất chiếu
        initializeSeatsForShowtime(savedShowtime.getId());

        // Update movie status and release date after creating showtime
        movieService.updateMovieStatus(movie.getId());
        movieService.updateMovieReleaseDate(movie.getId());

        return convertToDto(savedShowtime);
    }

    @Override
    @Transactional
    public ShowtimeDto updateShowtime(Long id, ShowtimeDto showtimeDto) {
        Showtime showtime = showtimeRepository.lockById(id)
                .orElseThrow(() -> new RuntimeException("Showtime not found with id: " + id));
        boolean hasMovieChange = showtimeDto.getMovieId() != null
                && !showtimeDto.getMovieId().equals(showtime.getMovie().getId());
        Long oldMovieId = showtime.getMovie().getId();
        Long targetMovieId = hasMovieChange ? showtimeDto.getMovieId() : oldMovieId;
        if (hasMovieChange && oldMovieId.compareTo(targetMovieId) < 0) {
            movieRepository.lockById(oldMovieId)
                    .orElseThrow(() -> new RuntimeException("Movie not found with id: " + oldMovieId));
        }
        Movie targetMovie = movieRepository.lockById(targetMovieId)
                .orElseThrow(() -> new RuntimeException("Movie not found with id: " + targetMovieId));
        if (hasMovieChange && oldMovieId.compareTo(targetMovieId) > 0) {
            movieRepository.lockById(oldMovieId)
                    .orElseThrow(() -> new RuntimeException("Movie not found with id: " + oldMovieId));
        }
        Long theaterId = showtimeDto.getTheaterId() != null ? showtimeDto.getTheaterId() : showtime.getTheater().getId();
        Theater theater = theaterRepository.lockById(theaterId)
                .orElseThrow(() -> new RuntimeException("Theater not found with id: " + theaterId));
        if (showtime.getStatus() == Showtime.ShowtimeStatus.CANCELLED
                || ShowtimeAvailability.statusAt(showtime, LocalDateTime.now()) == ShowtimeAvailability.Status.COMPLETED) {
            throw new BookingFlowException(HttpStatus.CONFLICT, "Không thể sửa suất chiếu đã hủy hoặc hoàn thành");
        }

        boolean hasTheaterChange = showtimeDto.getTheaterId() != null
                && !showtimeDto.getTheaterId().equals(showtime.getTheater().getId());
        boolean hasRoomChange = showtimeDto.getRoomId() != null
                && !showtimeDto.getRoomId().equals(showtime.getRoom().getId());
        LocalDate oldDate = showtime.getShowDate();
        LocalTime oldTime = showtime.getShowTime();
        LocalDate newDate = showtimeDto.getShowDate() != null ? showtimeDto.getShowDate() : oldDate;
        LocalTime newTime = showtimeDto.getShowTime() != null ? showtimeDto.getShowTime() : oldTime;
        boolean hasScheduleChange = !newDate.equals(oldDate) || !newTime.equals(oldTime);

        if (hasSoldTickets(id) && (hasMovieChange || hasTheaterChange || hasRoomChange || hasScheduleChange)) {
            throw new BookingFlowException(HttpStatus.CONFLICT,
                    "Không thể đổi phim, rạp, phòng hoặc lịch chiếu của suất đã có vé bán thành công");
        }

        // Validate that new showtime is not in the past (if date/time is being updated)
        LocalDateTime showtimeDateTime = LocalDateTime.of(newDate, newTime);
        if (showtimeDateTime.isBefore(LocalDateTime.now()) || showtimeDateTime.isEqual(LocalDateTime.now())) {
            throw new RuntimeException("Ngày và giờ chiếu phải sau thời điểm hiện tại!");
        }

        if (hasMovieChange || hasScheduleChange) {
            movieService.updateMovieStatus(targetMovieId);
            if (targetMovie.getStatus() == Movie.MovieStatus.ENDED) {
                throw new BookingFlowException(HttpStatus.CONFLICT, "Hãy mở lại phim đã rời rạp trước khi thêm suất chiếu");
            }
            validateClosingTime(showtimeDateTime, targetMovie.getDuration());
            if (hasMovieChange) {
                showtime.setMovie(targetMovie);
            }
        }

        if (hasTheaterChange) {
            showtime.setTheater(theater);
        }
        if (hasTheaterChange && !hasRoomChange
                && !showtime.getRoom().getTheater().getId().equals(theater.getId())) {
            throw new RuntimeException("Phòng hiện tại không thuộc rạp mới");
        }
        if (hasRoomChange) {
            CinemaRoom room = roomRepository.findById(showtimeDto.getRoomId())
                    .orElseThrow(() -> new RuntimeException("Cinema room not found with id: " + showtimeDto.getRoomId()));
            if (!room.getTheater().getId().equals(showtime.getTheater().getId())) {
                throw new RuntimeException("Phòng chiếu không thuộc rạp đã chọn");
            }
            showtime.setRoom(room);
        }

        if (showtimeDto.getShowDate() != null) {
            showtime.setShowDate(showtimeDto.getShowDate());
        }
        if (showtimeDto.getShowTime() != null) {
            showtime.setShowTime(showtimeDto.getShowTime());
        }
        showtime.setEndTime(LocalDateTime.of(showtime.getShowDate(), showtime.getShowTime())
                .plusMinutes(showtime.getMovie().getDuration()).toLocalTime());
        if (showtimeDto.getPrice() != null) {
            showtime.setPrice(showtimeDto.getPrice());
        }

        // Validate showtime overlap after updates (including cleanup time)
        validateShowtimeOverlap(
                showtime.getRoom().getId(),
                showtime.getShowDate(),
                showtime.getShowTime(),
                showtime.getMovie().getDuration(),
                id // Exclude current showtime from overlap check
        );

        Showtime updatedShowtime = showtimeRepository.save(showtime);
        if (hasRoomChange) {
            seatRepository.deleteAll(seatRepository.findByShowtimeId(id));
            initializeSeatsForShowtime(id);
        }

        // Update movie status and release date after updating showtime
        movieService.updateMovieStatus(showtime.getMovie().getId());
        movieService.updateMovieReleaseDate(showtime.getMovie().getId());
        if (hasMovieChange) {
            movieService.updateMovieStatus(oldMovieId);
            movieService.updateMovieReleaseDate(oldMovieId);
        }

        return convertToDto(updatedShowtime);
    }

    private void validateClosingTime(LocalDateTime start, Integer duration) {
        if (duration == null || duration <= 0) {
            throw new RuntimeException("Thời lượng phim phải lớn hơn 0");
        }
        if (ShowtimeAvailability.endsAfterClosingTime(start, duration)) {
            throw new RuntimeException("Phim phải kết thúc không muộn hơn 23:30 cùng ngày");
        }
    }

    @Override
    @Transactional
    public void deleteShowtime(Long id) {
        Showtime showtime = showtimeRepository.lockById(id)
                .orElseThrow(() -> new RuntimeException("Showtime not found with id: " + id));

        if (ShowtimeAvailability.statusAt(showtime, LocalDateTime.now()) == ShowtimeAvailability.Status.COMPLETED) {
            throw new BookingFlowException(HttpStatus.CONFLICT, "Không thể xóa suất chiếu đã hoàn thành");
        }
        Long movieId = showtime.getMovie().getId();

        // Check if showtime has any bookings
        if (!bookingRepository.findByShowtimeId(id).isEmpty()) {
            throw new RuntimeException("Cannot delete showtime that has bookings. Bookings must be cancelled first.");
        }
        List<Hold> holds = holdRepository.findByShowtimeId(id);
        if (holds.stream().anyMatch(hold -> hold.getStatus() == Hold.HoldStatus.ACTIVE
                && hold.getExpiresAt().isAfter(LocalDateTime.now()))) {
            throw new RuntimeException("Không thể xóa suất chiếu đang có ghế được giữ");
        }
        holdRepository.deleteAll(holds);
        // Xóa tất cả ghế của suất chiếu trước
        seatRepository.deleteAll(seatRepository.findByShowtimeId(id));
        showtimeRepository.deleteById(id);

        // Update movie status and release date after deleting showtime
        movieService.updateMovieStatus(movieId);
        movieService.updateMovieReleaseDate(movieId);
    }

    @Override
    @Transactional
    public void cancelShowtime(Long id) {
        Showtime showtime = showtimeRepository.lockById(id)
                .orElseThrow(() -> new BookingFlowException(HttpStatus.NOT_FOUND, "Không tìm thấy suất chiếu"));
        if (showtime.getStatus() == Showtime.ShowtimeStatus.CANCELLED) return;
        if (ShowtimeAvailability.statusAt(showtime, LocalDateTime.now()) == ShowtimeAvailability.Status.COMPLETED) {
            throw new BookingFlowException(HttpStatus.CONFLICT, "Không thể hủy suất chiếu đã hoàn thành");
        }
        if (bookingRepository.existsByShowtimeIdAndStatusIn(id,
                List.of(Booking.BookingStatus.PURCHASED, Booking.BookingStatus.USED))) {
            throw new BookingFlowException(HttpStatus.CONFLICT, "Không thể hủy suất chiếu đã có vé đặt thành công");
        }
        holdService.releaseAllForShowtime(id);
        showtime.setStatus(Showtime.ShowtimeStatus.CANCELLED);
        showtimeRepository.save(showtime);
        movieService.updateMovieStatus(showtime.getMovie().getId());
        movieService.updateMovieReleaseDate(showtime.getMovie().getId());
    }

    @Override
    public List<SeatDto> getSeatsForShowtime(Long showtimeId) {
        return getSeatsForShowtime(showtimeId, null);
    }

    @Override
    @Transactional
    public List<SeatDto> getSeatsForShowtime(Long showtimeId, String username) {
        Showtime showtime = showtimeRepository.findById(showtimeId)
                .orElseThrow(() -> new RuntimeException("Showtime not found with id: " + showtimeId));

        List<Seat> seats = seatRepository.findByShowtimeId(showtimeId);

        ShowtimeAvailability.Status status = ShowtimeAvailability.statusAt(showtime, LocalDateTime.now());
        if (seats.isEmpty() && status != ShowtimeAvailability.Status.CANCELLED
                && status != ShowtimeAvailability.Status.COMPLETED) {
            initializeSeatsForShowtime(showtimeId);
            seats = seatRepository.findByShowtimeId(showtimeId);
        }

        Long userId = username == null ? null : userRepository.findByUsername(username)
                .map(user -> user.getId()).orElse(null);
        LocalDateTime now = LocalDateTime.now();
        return seats.stream()
                .map(seat -> convertSeatToDto(seat, userId, now))
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void initializeSeatsForShowtime(Long showtimeId) {
        Showtime showtime = showtimeRepository.lockById(showtimeId)
                .orElseThrow(() -> new RuntimeException("Showtime not found with id: " + showtimeId));

        ShowtimeAvailability.Status status = ShowtimeAvailability.statusAt(showtime, LocalDateTime.now());
        if (status == ShowtimeAvailability.Status.CANCELLED || status == ShowtimeAvailability.Status.COMPLETED) {
            throw new BookingFlowException(HttpStatus.CONFLICT, "Không thể tạo ghế cho suất chiếu đã hủy hoặc hoàn thành");
        }

        // Check if seats already exist
        long existingSeatsCount = seatRepository.countByShowtimeId(showtimeId);
        if (existingSeatsCount > 0) {
            return; // Seats already initialized
        }

        CinemaRoom room = showtime.getRoom();
        int totalRows = room.getTotalRows();
        int seatsPerRow = room.getTotalCols();

        List<Seat> seats = new ArrayList<>();
        try {
            JsonNode root = room.getLayout() == null || room.getLayout().isBlank()
                    ? null : objectMapper.readTree(room.getLayout());
            JsonNode explicitCells = root == null ? null : root.get("cells");

            Set<String> addedCouples = new HashSet<>();
            for (int i = 0; i < totalRows; i++) {
                String rowLabel = String.valueOf((char) ('A' + i));
                int seatNumber = 1;
                for (int col = 1; col <= seatsPerRow; col++) {
                    JsonNode cell = findCell(explicitCells, i + 1, col);
                    if (cell != null && cell.path("aisle").asBoolean(false)) continue;
                    if (cell != null && cell.path("hidden").asBoolean(false)) continue;
                    if (cell != null && cell.path("blocked").asBoolean(false)) continue;

                    String seatType = cell == null ? "NORMAL" : cell.path("seatType").asText("NORMAL").toUpperCase();
                    if ("COUPLE".equals(seatType)) {
                        String coupleId = cell.path("coupleId").asText("");
                        if (!addedCouples.add(coupleId)) continue;
                        JsonNode pairSecond = findPairSecond(explicitCells, coupleId, i + 1, col);
                        if (pairSecond == null) continue;
                        int secondCol = pairSecond.path("col").asInt(col);
                        if (secondCol <= col) continue;
                        String code = rowLabel + seatNumber + "-" + rowLabel + (seatNumber + 1);
                        Seat seat = new Seat();
                        seat.setShowtime(showtime);
                        seat.setSeatNumber(code);
                        seat.setRowLabel(rowLabel);
                        seat.setColumnNumber(seatNumber);
                        seat.setStatus(Seat.SeatStatus.AVAILABLE);
                        seat.setSeatType(SeatType.COUPLE);
                        seats.add(seat);
                        seatNumber += 2;
                    } else {
                        String code = rowLabel + seatNumber;
                        Seat seat = new Seat();
                        seat.setShowtime(showtime);
                        seat.setSeatNumber(code);
                        seat.setRowLabel(rowLabel);
                        seat.setColumnNumber(seatNumber);
                        seat.setStatus(Seat.SeatStatus.AVAILABLE);
                        seat.setSeatType("VIP".equals(seatType) ? SeatType.VIP : SeatType.NORMAL);
                        seats.add(seat);
                        seatNumber++;
                    }
                }
            }
        } catch (Exception e) {
            throw new RuntimeException("Không thể sinh ghế theo sơ đồ phòng", e);
        }

        seatRepository.saveAll(seats);

        // Update showtime total seats
        showtime.setTotalSeats(seats.size());
        showtime.setAvailableSeats(seats.size());
        showtimeRepository.save(showtime);
    }

    private JsonNode findCell(JsonNode cells, int row, int col) {
        if (cells == null || !cells.isArray()) return null;
        for (JsonNode cell : cells) {
            if (cell.path("row").asInt() == row && cell.path("col").asInt() == col) return cell;
        }
        return null;
    }

    private JsonNode findPairSecond(JsonNode cells, String coupleId, int row, int col) {
        if (cells == null || !cells.isArray()) return null;
        for (JsonNode cell : cells) {
            if (coupleId.equals(cell.path("coupleId").asText("")) &&
                    cell.path("row").asInt() == row &&
                    cell.path("col").asInt() != col) {
                return cell;
            }
        }
        return null;
    }

    /**
     * Check if the new showtime overlaps with existing showtimes in the same room
     * Considers movie duration + cleanup time (MIN_GAP_BETWEEN_SHOWS)
     */
    private void validateShowtimeOverlap(Long roomId, LocalDate showDate, LocalTime showTime,
            Integer movieDuration, Long excludeShowtimeId) {
        // Get MIN_GAP_BETWEEN_SHOWS from system settings
        int minGapMinutes = systemSettingsRepository.findBySettingKey("MIN_GAP_BETWEEN_SHOWS")
                .map(setting -> Integer.parseInt(setting.getSettingValue()))
                .orElse(30); // Default 30 minutes

        // Calculate end time: showTime + movie duration + cleanup time
        LocalTime newShowtimeEnd = showTime.plusMinutes(movieDuration + minGapMinutes);

        // Get all showtimes in the same room on the same date
        List<Showtime> existingShowtimes = showtimeRepository.findByRoomIdAndShowDate(roomId, showDate);

        // Check overlap with each existing showtime
        for (Showtime existing : existingShowtimes) {
            if (existing.getStatus() == Showtime.ShowtimeStatus.CANCELLED) {
                continue;
            }
            // Skip if checking the same showtime (for update case)
            if (excludeShowtimeId != null && existing.getId().equals(excludeShowtimeId)) {
                continue;
            }

            LocalTime existingStart = existing.getShowTime();
            LocalTime existingEnd = existingStart.plusMinutes(
                    existing.getMovie().getDuration() + minGapMinutes);

            // Check overlap: new showtime starts before existing ends AND new showtime ends
            // after existing starts
            boolean overlaps = showTime.isBefore(existingEnd) && newShowtimeEnd.isAfter(existingStart);

            if (overlaps) {
                String existingTimeRange = existingStart + " - " + existingEnd;
                String newTimeRange = showTime + " - " + newShowtimeEnd;
                String roomName = existing.getRoom().getName();
                String theaterName = existing.getTheater().getName();

                throw new RuntimeException(
                        String.format(
                                "Suất chiếu bị trùng lịch!\n\n" +
                                        "🏢 Rạp: %s\n" +
                                        "🎪 Phòng: %s\n" +
                                        "📅 Ngày: %s\n\n" +
                                        "❌ Suất chiếu đã có: %s\n" +
                                        "⚠️ Suất chiếu mới: %s\n\n" +
                                        "💡 Lưu ý: Đã tính thêm %d phút dọn phòng giữa các suất",
                                theaterName, roomName, showDate,
                                existingTimeRange, newTimeRange, minGapMinutes));
            }
        }
    }

    private ShowtimeDto convertToDto(Showtime showtime) {
        return ShowtimeDto.builder()
                .id(showtime.getId())
                .movieId(showtime.getMovie().getId())
                .movieTitle(showtime.getMovie().getTitle())
                .movieStatus(showtime.getMovie().getStatus().name())
                .theaterId(showtime.getTheater().getId())
                .theaterName(showtime.getTheater().getName())
                .roomId(showtime.getRoom().getId())
                .roomName(showtime.getRoom().getName())
                .roomRows(showtime.getRoom().getTotalRows())
                .roomCols(showtime.getRoom().getTotalCols())
                .roomLayout(showtime.getRoom().getLayout())
                .showDate(showtime.getShowDate())
                .showTime(showtime.getShowTime())
                .endDateTime(ShowtimeAvailability.endAt(showtime))
                .status(ShowtimeAvailability.statusAt(showtime, LocalDateTime.now()).name())
                .price(showtime.getPrice())
                .availableSeats(showtime.getAvailableSeats())
                .totalSeats(showtime.getTotalSeats())
                .hasSoldTickets(hasSoldTickets(showtime.getId()))
                .build();
    }

    private boolean hasSoldTickets(Long showtimeId) {
        return bookingRepository.existsByShowtimeIdAndStatusIn(showtimeId,
                List.of(Booking.BookingStatus.PURCHASED, Booking.BookingStatus.USED));
    }

    private SeatDto convertSeatToDto(Seat seat, Long userId, LocalDateTime now) {
        boolean activeHold = seat.getStatus() == Seat.SeatStatus.HELD
                && seat.getHoldExpiresAt() != null && !seat.getHoldExpiresAt().isBefore(now);
        String status = seat.getStatus() == Seat.SeatStatus.HELD && !activeHold
                ? Seat.SeatStatus.AVAILABLE.name() : seat.getStatus().name();
        return SeatDto.builder()
                .id(seat.getId())
                .seatNumber(seat.getSeatNumber())
                .status(status)
                .seatType(seat.getSeatType().name())
                .heldByMe(activeHold && userId != null && userId.equals(seat.getHeldByUserId()))
                .holdExpiresAt(activeHold ? seat.getHoldExpiresAt().atZone(ZoneId.systemDefault()).toOffsetDateTime() : null)
                .holdId(activeHold && userId != null && userId.equals(seat.getHeldByUserId()) ? seat.getHoldId() : null)
                .showtimeId(seat.getShowtime().getId())
                .rowLabel(seat.getRowLabel())
                .columnNumber(seat.getColumnNumber())
                .build();
    }
}
