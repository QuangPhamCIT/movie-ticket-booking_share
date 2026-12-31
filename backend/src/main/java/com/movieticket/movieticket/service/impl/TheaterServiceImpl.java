package com.movieticket.movieticket.service.impl;

import com.movieticket.movieticket.dto.TheaterDto;
import com.movieticket.movieticket.dto.BookingFlowException;
import com.movieticket.movieticket.entity.Theater;
import com.movieticket.movieticket.entity.CinemaRoom;
import com.movieticket.movieticket.repository.TheaterRepository;
import com.movieticket.movieticket.repository.ShowtimeRepository;
import com.movieticket.movieticket.repository.CinemaRoomRepository;
import com.movieticket.movieticket.service.TheaterService;
import com.movieticket.movieticket.service.ShowtimeAvailability;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.time.LocalDateTime;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class TheaterServiceImpl implements TheaterService {

    private final TheaterRepository theaterRepository;
    private final ShowtimeRepository showtimeRepository;
    private final CinemaRoomRepository cinemaRoomRepository;

    @Override
    public List<TheaterDto> getAllTheaters() {
        return theaterRepository.findAll().stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }

    @Override
    public TheaterDto getTheaterById(Long id) {
        Theater theater = theaterRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Theater not found with id: " + id));
        return convertToDto(theater);
    }

    @Override
    @Transactional
    public TheaterDto createTheater(TheaterDto theaterDto) {
        if (theaterRepository.existsByName(theaterDto.getName())) {
            throw new RuntimeException("Theater with name already exists: " + theaterDto.getName());
        }
        String city = normalizeCity(theaterDto);

        Theater theater = new Theater();
        theater.setName(theaterDto.getName());
        theater.setCity(city);
        String addressDetail = normalizeAddressDetail(theaterDto);
        theater.setAddress(addressDetail);
        theater.setAddressDetail(addressDetail);
        theater.setPhone(normalizePhone(theaterDto));
        theater.setStatus(normalizeStatus(theaterDto));
        theater.setTotalRooms(theaterDto.getTotalRooms());
        theater.setDefaultRows(theaterDto.getDefaultRows());
        theater.setDefaultCols(theaterDto.getDefaultCols());

        Theater savedTheater = theaterRepository.save(theater);

        // Automatically create cinema rooms based on totalRooms
        createCinemaRooms(savedTheater, theaterDto.getTotalRooms());

        return convertToDto(savedTheater);
    }

    @Override
    @Transactional
    public TheaterDto updateTheater(Long id, TheaterDto theaterDto) {
        Theater theater = theaterRepository.lockById(id)
                .orElseThrow(() -> new RuntimeException("Theater not found with id: " + id));
        Theater.TheaterStatus newStatus = normalizeStatus(theaterDto);
        if (theater.getStatus() == Theater.TheaterStatus.ACTIVE && newStatus == Theater.TheaterStatus.PAUSED) {
            LocalDateTime now = LocalDateTime.now();
            boolean hasUpcomingOrRunningShowtime = showtimeRepository.findByTheaterId(id).stream()
                    .map(showtime -> ShowtimeAvailability.statusAt(showtime, now))
                    .anyMatch(status -> status == ShowtimeAvailability.Status.OPEN
                            || status == ShowtimeAvailability.Status.CLOSED_BOOKING);
            if (hasUpcomingOrRunningShowtime) {
                throw new BookingFlowException(HttpStatus.CONFLICT,
                        "Không thể tạm dừng rạp vì vẫn còn suất chiếu đang mở bán hoặc chưa hoàn thành.");
            }
        }
        String city = normalizeCity(theaterDto);

        if (!theater.getName().equals(theaterDto.getName()) &&
                theaterRepository.existsByName(theaterDto.getName())) {
            throw new RuntimeException("Theater with name already exists: " + theaterDto.getName());
        }

        theater.setName(theaterDto.getName());
        theater.setCity(city);
        String addressDetail = normalizeAddressDetail(theaterDto);
        theater.setAddress(addressDetail);
        theater.setAddressDetail(addressDetail);
        theater.setPhone(normalizePhone(theaterDto));
        theater.setStatus(newStatus);
        theater.setDefaultRows(theaterDto.getDefaultRows());
        theater.setDefaultCols(theaterDto.getDefaultCols());

        // Get current number of rooms before update
        int oldTotalRooms = theater.getTotalRooms();
        int newTotalRooms = theaterDto.getTotalRooms();
        theater.setTotalRooms(newTotalRooms);

        Theater updatedTheater = theaterRepository.save(theater);

        // Adjust cinema rooms if totalRooms changed
        if (oldTotalRooms != newTotalRooms) {
            adjustCinemaRooms(updatedTheater, oldTotalRooms, newTotalRooms);
        }

        return convertToDto(updatedTheater);
    }

    @Override
    @Transactional
    public void deleteTheater(Long id) {
        if (!theaterRepository.existsById(id)) {
            throw new RuntimeException("Không tìm thấy rạp với id: " + id);
        }
        // Check if theater has any cinema rooms
        if (!cinemaRoomRepository.findByTheaterId(id).isEmpty()) {
            throw new RuntimeException(
                    "Không thể xóa vì rạp đã có phòng chiếu. Vui lòng xóa tất cả phòng chiếu liên quan trước");
        }
        // Check if theater has any showtimes
        if (!showtimeRepository.findByTheaterId(id).isEmpty()) {
            throw new RuntimeException(
                    "Không thể xóa vì rạp đã có suất chiếu. Vui lòng xóa tất cả suất chiếu liên quan trước");
        }
        theaterRepository.deleteById(id);
    }

    /**
     * Create cinema rooms automatically when creating a new theater
     * Uses theater's default rows and cols settings
     */
    private void createCinemaRooms(Theater theater, int totalRooms) {
        int defaultRows = theater.getDefaultRows() != null ? theater.getDefaultRows() : 10;
        int defaultCols = theater.getDefaultCols() != null ? theater.getDefaultCols() : 8;

        for (int i = 1; i <= totalRooms; i++) {
            CinemaRoom room = new CinemaRoom();
            room.setTheater(theater);
            room.setName(String.format("Phòng %02d", i));
            room.setTotalRows(defaultRows);
            room.setTotalCols(defaultCols);
            cinemaRoomRepository.save(room);
        }
    }

    /**
     * Adjust cinema rooms when updating theater's totalRooms
     */
    private void adjustCinemaRooms(Theater theater, int oldTotal, int newTotal) {
        if (newTotal > oldTotal) {
            // Add more rooms using theater's default settings
            int defaultRows = theater.getDefaultRows() != null ? theater.getDefaultRows() : 10;
            int defaultCols = theater.getDefaultCols() != null ? theater.getDefaultCols() : 8;

            for (int i = oldTotal + 1; i <= newTotal; i++) {
                CinemaRoom room = new CinemaRoom();
                room.setTheater(theater);
                room.setName(String.format("Phòng %02d", i));
                room.setTotalRows(defaultRows);
                room.setTotalCols(defaultCols);
                cinemaRoomRepository.save(room);
            }
        } else if (newTotal < oldTotal) {
            // Remove extra rooms (only if they have no showtimes)
            List<CinemaRoom> rooms = cinemaRoomRepository.findByTheaterId(theater.getId());

            // Sort by room name to delete from highest number
            rooms.sort((a, b) -> b.getName().compareTo(a.getName()));

            int roomsToDelete = oldTotal - newTotal;
            int deleted = 0;

            for (CinemaRoom room : rooms) {
                if (deleted >= roomsToDelete)
                    break;

                // Check if room has any showtimes
                if (showtimeRepository.findByRoomId(room.getId()).isEmpty()) {
                    cinemaRoomRepository.delete(room);
                    deleted++;
                } else {
                    throw new RuntimeException(
                            "Không thể giảm số phòng vì " + room.getName() +
                                    " đã có suất chiếu. Vui lòng xóa suất chiếu trước!");
                }
            }
        }
    }

    private TheaterDto convertToDto(Theater theater) {
        return TheaterDto.builder()
                .id(theater.getId())
                .name(theater.getName())
                .city(theater.getCity())
                .address(theater.getAddress())
                .addressDetail(theater.getAddressDetail() != null ? theater.getAddressDetail() : theater.getAddress())
                .phone(theater.getPhone())
                .status(theater.getStatus() != null ? theater.getStatus().name() : "ACTIVE")
                .totalRooms(theater.getTotalRooms())
                .defaultRows(theater.getDefaultRows())
                .defaultCols(theater.getDefaultCols())
                .build();
    }

    private String normalizeAddressDetail(TheaterDto theaterDto) {
        String detail = theaterDto.getAddressDetail();
        if (detail == null || detail.trim().isEmpty()) {
            detail = theaterDto.getAddress();
        }
        if (detail == null || detail.trim().isEmpty()) {
            throw new RuntimeException("Vui lòng nhập địa chỉ chi tiết");
        }
        detail = detail.trim();
        if (detail.length() > 500) {
            throw new RuntimeException("Địa chỉ chi tiết không được vượt quá 500 ký tự");
        }
        return detail;
    }

    private String normalizeCity(TheaterDto theaterDto) {
        if (theaterDto == null || theaterDto.getCity() == null || theaterDto.getCity().trim().isEmpty()) {
            throw new RuntimeException("Vui lòng chọn tỉnh, thành phố");
        }
        String city = theaterDto.getCity().trim();
        if (city.length() > 100) {
            throw new RuntimeException("Tên tỉnh, thành phố không hợp lệ");
        }
        return city;
    }

    private Theater.TheaterStatus normalizeStatus(TheaterDto theaterDto) {
        if (theaterDto == null || theaterDto.getStatus() == null || theaterDto.getStatus().trim().isEmpty()) {
            return Theater.TheaterStatus.ACTIVE;
        }
        try {
            return Theater.TheaterStatus.valueOf(theaterDto.getStatus().trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new RuntimeException("Trạng thái rạp phải là ACTIVE hoặc PAUSED");
        }
    }

    private String normalizePhone(TheaterDto theaterDto) {
        if (theaterDto == null || theaterDto.getPhone() == null || theaterDto.getPhone().trim().isEmpty()) {
            throw new RuntimeException("Vui lòng nhập số điện thoại liên hệ");
        }
        String phone = theaterDto.getPhone().trim().replaceAll("[\\s-]", "");
        if (!phone.matches("\\d{9,11}")) {
            throw new RuntimeException("Số điện thoại liên hệ không hợp lệ");
        }
        return phone;
    }
}
