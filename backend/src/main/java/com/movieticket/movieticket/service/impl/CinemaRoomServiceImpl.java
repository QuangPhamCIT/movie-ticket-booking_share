package com.movieticket.movieticket.service.impl;

import com.movieticket.movieticket.dto.CinemaRoomDto;
import com.movieticket.movieticket.entity.CinemaRoom;
import com.movieticket.movieticket.entity.Theater;
import com.movieticket.movieticket.entity.Booking;
import com.movieticket.movieticket.repository.CinemaRoomRepository;
import com.movieticket.movieticket.repository.ShowtimeRepository;
import com.movieticket.movieticket.repository.TheaterRepository;
import com.movieticket.movieticket.repository.BookingRepository;
import com.movieticket.movieticket.repository.SeatRepository;
import com.movieticket.movieticket.entity.Showtime;
import com.movieticket.movieticket.entity.Seat;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.movieticket.movieticket.service.CinemaRoomService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.HashSet;
import java.util.ArrayList;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CinemaRoomServiceImpl implements CinemaRoomService {

    private final CinemaRoomRepository roomRepository;
    private final TheaterRepository theaterRepository;
    private final ShowtimeRepository showtimeRepository;
    private final BookingRepository bookingRepository;
    private final SeatRepository seatRepository;
    private final ObjectMapper objectMapper;

    @Override
    public List<CinemaRoomDto> getAllRooms() {
        return roomRepository.findAll().stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }

    @Override
    public List<CinemaRoomDto> getRoomsByTheaterId(Long theaterId) {
        return roomRepository.findByTheaterId(theaterId).stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }

    @Override
    public CinemaRoomDto getRoomById(Long id) {
        CinemaRoom room = roomRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Cinema room not found with id: " + id));
        return convertToDto(room);
    }

    @Override
    @Transactional
    public CinemaRoomDto createRoom(CinemaRoomDto roomDto) {
        Theater theater = theaterRepository.findById(roomDto.getTheaterId())
                .orElseThrow(() -> new RuntimeException("Theater not found with id: " + roomDto.getTheaterId()));
        validateDimensions(roomDto.getTotalRows(), roomDto.getTotalCols());
        String name = normalizeRoomName(roomDto.getName());
        validateUniqueName(roomDto.getTheaterId(), name, null);
        String layout = normalizeLayout(roomDto.getLayout(), roomDto.getTotalRows(), roomDto.getTotalCols());

        CinemaRoom room = new CinemaRoom();
        room.setTheater(theater);
        room.setName(name);
        room.setTotalRows(roomDto.getTotalRows());
        room.setTotalCols(roomDto.getTotalCols());
        room.setLayout(layout);

        CinemaRoom savedRoom = roomRepository.save(room);
        return convertToDto(savedRoom);
    }

    @Override
    @Transactional
    public CinemaRoomDto updateRoom(Long id, CinemaRoomDto roomDto) {
        CinemaRoom room = roomRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Cinema room not found with id: " + id));
        Integer rows = roomDto.getTotalRows() != null ? roomDto.getTotalRows() : room.getTotalRows();
        Integer cols = roomDto.getTotalCols() != null ? roomDto.getTotalCols() : room.getTotalCols();
        validateDimensions(rows, cols);
        String name = normalizeRoomName(roomDto.getName() != null ? roomDto.getName() : room.getName());
        validateUniqueName(room.getTheater().getId(), name, id);

        List<Showtime> showtimes = showtimeRepository.findByRoomId(id);
        boolean frameChanged = !rows.equals(room.getTotalRows()) || !cols.equals(room.getTotalCols());
        String oldLayout = room.getLayout();
        String newLayout = frameChanged
                ? normalizeLayout(null, rows, cols)
                : normalizeLayout(roomDto.getLayout(), rows, cols);
        boolean layoutChanged = oldLayout == null
                ? newLayout != null && !newLayout.isBlank()
                : !oldLayout.equals(newLayout);
        if (frameChanged) {
            if (!showtimes.isEmpty()) {
                throw new RuntimeException("409:Không thể đổi số hàng hoặc số cột vì phòng đã có "
                        + showtimes.size() + " suất chiếu");
            }
        }
        if (layoutChanged) {
            for (Showtime showtime : showtimes) {
                if (bookingRepository.existsByShowtimeIdAndStatusIn(showtime.getId(),
                        List.of(Booking.BookingStatus.PURCHASED, Booking.BookingStatus.USED))) {
                    throw new RuntimeException("409:Không thể sửa sơ đồ phòng khi suất chiếu đã có vé");
                }
            }
        }

        room.setName(name);
        room.setTotalRows(rows);
        room.setTotalCols(cols);
        room.setLayout(newLayout);
        CinemaRoom updatedRoom = roomRepository.save(room);

        if (frameChanged || layoutChanged) {
            for (Showtime showtime : showtimes) {
                if (!bookingRepository.existsPurchasedByShowtimeId(showtime.getId())) {
                    seatRepository.deleteAll(seatRepository.findByShowtimeId(showtime.getId()));
                    initializeSeats(showtime, updatedRoom);
                } else if (layoutChanged) {
                    updateSeatTypesOnly(showtime, updatedRoom);
                }
            }
        }
        return convertToDto(updatedRoom);
    }

    @Override
    @Transactional
    public void deleteRoom(Long id) {
        if (!roomRepository.existsById(id)) {
            throw new RuntimeException("Cinema room not found with id: " + id);
        }
        List<Showtime> showtimes = showtimeRepository.findByRoomId(id);
        if (!showtimes.isEmpty()) {
            throw new RuntimeException("409:Không thể xóa phòng vì còn " + showtimes.size() + " suất chiếu liên kết");
        }
        roomRepository.deleteById(id);
    }

    @Override
    @Transactional
    public CinemaRoomDto setSeatBlocked(Long roomId, String seatNumber, boolean blocked) {
        CinemaRoom room = roomRepository.findById(roomId)
                .orElseThrow(() -> new RuntimeException("404:Không tìm thấy phòng chiếu"));
        if (seatNumber == null || seatNumber.isBlank()) {
            throw new RuntimeException("400:Mã ghế không được để trống");
        }

        if (blocked) {
            for (Showtime showtime : showtimeRepository.findByRoomId(roomId)) {
                for (Seat seat : seatRepository.findByShowtimeId(showtime.getId())) {
                    if (seat.getSeatNumber().equals(seatNumber)
                            && (seat.getStatus() == Seat.SeatStatus.HELD
                                || seat.getStatus() == Seat.SeatStatus.OCCUPIED)) {
                        throw new RuntimeException("409:Ghế đang được giữ hoặc đã có vé");
                    }
                }
            }
        }

        try {
            JsonNode root = room.getLayout() == null || room.getLayout().isBlank()
                    ? null : objectMapper.readTree(room.getLayout());
            if (root == null) throw new RuntimeException("400:Phòng chưa có sơ đồ");
            JsonNode cellNode = root.get("cells");
            if (cellNode != null && cellNode.isArray() && cellNode.size() == 0) {
                ObjectNode rootObject = (ObjectNode) root;
                com.fasterxml.jackson.databind.node.ArrayNode cellsArray = objectMapper.createArrayNode();
                rootObject.set("cells", cellsArray);
                String[] parts = seatNumber.split("-");
                for (String part : parts) {
                    java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("^([A-Z])(\\d+)$").matcher(part);
                    if (matcher.find()) {
                        int row = matcher.group(1).charAt(0) - 'A' + 1;
                        int col = Integer.parseInt(matcher.group(2));
                        ObjectNode cell = objectMapper.createObjectNode();
                        cell.put("row", row);
                        cell.put("col", col);
                        cell.put("aisle", false);
                        cell.put("seatType", parts.length == 2 ? "COUPLE" : "NORMAL");
                        cell.put("blocked", blocked);
                        if (parts.length == 2) cell.put("coupleId", "C" + row + "-" + parts[0].substring(1) + "-" + parts[1].substring(1));
                        cellsArray.add(cell);
                    }
                }
            }
            int hyphen = seatNumber.indexOf('-');
            boolean updated = false;
            for (JsonNode cell : root.path("cells")) {
                ObjectNode mutable = (ObjectNode) cell;
                String code = String.valueOf((char) ('A' + cell.path("row").asInt(-1) - 1))
                        + cell.path("col").asInt(-1);
                if (hyphen > 0) {
                    String left = seatNumber.substring(0, hyphen);
                    String right = seatNumber.substring(hyphen + 1);
                    if (code.equals(left) || code.equals(right)) {
                        mutable.put("blocked", blocked);
                        updated = true;
                    }
                } else if (code.equals(seatNumber)) {
                    mutable.put("blocked", blocked);
                    updated = true;
                }
            }
            if (!updated) throw new RuntimeException("400:Không tìm thấy ghế trong sơ đồ");
            room.setLayout(objectMapper.writeValueAsString(root));
            roomRepository.save(room);

            for (Showtime showtime : showtimeRepository.findByRoomId(roomId)) {
                for (Seat seat : seatRepository.findByShowtimeId(showtime.getId())) {
                    if (seatMatchesSeatNumber(seat.getSeatNumber(), seatNumber)) {
                        if (blocked) seat.setStatus(Seat.SeatStatus.BLOCKED);
                        else if (seat.getStatus() == Seat.SeatStatus.BLOCKED) seat.setStatus(Seat.SeatStatus.AVAILABLE);
                    }
                }
            }
            seatRepository.flush();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("400:Không thể cập nhật khóa ghế");
        }
        return convertToDto(room);
    }

    private boolean seatMatchesSeatNumber(String existing, String requested) {
        if (existing.equals(requested)) return true;
        int hyphen = requested.indexOf('-');
        if (hyphen > 0) {
            return requested.startsWith(existing + "-") || requested.endsWith("-" + existing);
        }
        return false;
    }

    private CinemaRoomDto convertToDto(CinemaRoom room) {
        int totalSeats = countSeats(room.getLayout(), room.getTotalRows(), room.getTotalCols());
        List<Showtime> showtimes = showtimeRepository.findByRoomId(room.getId());
        int affectedSoldTicketShowtimeCount = (int) showtimes.stream()
                .filter(showtime -> bookingRepository.existsByShowtimeIdAndStatusIn(showtime.getId(),
                        List.of(Booking.BookingStatus.PURCHASED, Booking.BookingStatus.USED)))
                .count();
        return CinemaRoomDto.builder()
                .id(room.getId())
                .theaterId(room.getTheater().getId())
                .theaterName(room.getTheater().getName())
                .name(room.getName())
                .totalRows(room.getTotalRows())
                .totalCols(room.getTotalCols())
                .totalSeats(totalSeats)
                .layout(room.getLayout())
                .affectedShowtimeCount(showtimes.size())
                .affectedSoldTicketShowtimeCount(affectedSoldTicketShowtimeCount)
                .build();
    }

    private void validateDimensions(Integer rows, Integer cols) {
        if (rows == null || cols == null || rows < 1 || rows > 26 || cols < 1 || cols > 30) {
            throw new RuntimeException("Số hàng phải từ 1-26 và số cột phải từ 1-30");
        }
    }

    private String normalizeRoomName(String name) {
        if (name == null) throw new RuntimeException("Tên phòng không được để trống");
        String normalized = name.trim().replaceAll("\\s+", " ");
        if (normalized.isEmpty()) throw new RuntimeException("Tên phòng không được để trống");
        return normalized;
    }

    private void validateUniqueName(Long theaterId, String name, Long excludedId) {
        String normalized = name.toLowerCase();
        for (CinemaRoom room : roomRepository.findByTheaterId(theaterId)) {
            if (excludedId != null && excludedId.equals(room.getId())) continue;
            if (normalizeRoomName(room.getName()).toLowerCase().equals(normalized)) {
                throw new RuntimeException("409:Tên phòng trùng trong cùng rạp");
            }
        }
    }

    private String normalizeLayout(String layout, Integer rows, Integer cols) {
        try {
            JsonNode root;
            if (layout == null || layout.isBlank()) {
                ObjectNode emptyRoot = objectMapper.createObjectNode();
                emptyRoot.set("cells", objectMapper.createArrayNode());
                root = emptyRoot;
            } else {
                root = objectMapper.readTree(layout);
            }
            JsonNode cells = root.get("cells");
            if (cells == null || !cells.isArray()) throw new IllegalArgumentException();

            Set<String> occupied = new HashSet<>();
            Set<String> coupleIds = new HashSet<>();
            for (JsonNode cell : cells) {
                int row = cell.path("row").asInt(-1);
                int col = cell.path("col").asInt(-1);
                if (row < 1 || row > rows || col < 1 || col > cols) {
                    throw new RuntimeException("400:Tọa độ ô ngoài khung phòng");
                }
                String key = row + ":" + col;
                if (!occupied.add(key)) throw new RuntimeException("409:Mã ô lặp trong sơ đồ: " + key);

                String seatType = cell.path("seatType").asText("NORMAL").toUpperCase();
                if (!Set.of("NORMAL", "VIP", "COUPLE").contains(seatType)
                        && !cell.path("aisle").asBoolean(false)) {
                    throw new RuntimeException("400:Loại ghế không hợp lệ");
                }
                boolean aisle = cell.path("aisle").asBoolean(false);
                boolean hidden = cell.path("hidden").asBoolean(false);
                boolean blocked = cell.path("blocked").asBoolean(false);
                if (hidden && (aisle || blocked)) {
                    throw new RuntimeException("400:Ô ẩn ghế không thể đồng thời là lối đi hoặc ghế khóa");
                }
                if ("COUPLE".equals(seatType)) {
                    String coupleId = cell.path("coupleId").asText("");
                    if (coupleId.isBlank()) throw new RuntimeException("400:Ghế đôi thiếu mã cặp");
                    if (aisle || hidden || blocked) throw new RuntimeException("400:Ghế đôi không thể là lối đi, ô ẩn hoặc ghế khóa");
                    coupleIds.add(coupleId);
                }
            }
            validateCouples(cells);
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(root);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException("400:JSON sơ đồ phòng không hợp lệ");
        }
    }

    private void validateCouples(JsonNode cells) {
        Set<String> seatsByCouple = new HashSet<>();
        for (JsonNode cell : cells) {
            if (!"COUPLE".equals(cell.path("seatType").asText("").toUpperCase())) continue;
            String coupleId = cell.path("coupleId").asText("");
            String key = coupleId + ":" + cell.path("row").asInt() + ":" + cell.path("col").asInt();
            if (!seatsByCouple.add(key)) throw new RuntimeException("400:Ghế đôi bị trùng");
        }
        for (String coupleId : seatsByCouple.stream().map(k -> k.substring(0, k.indexOf(':'))).collect(java.util.stream.Collectors.toSet())) {
            List<JsonNode> pair = new ArrayList<>();
            for (JsonNode cell : cells) if (coupleId.equals(cell.path("coupleId").asText(""))) pair.add(cell);
            if (pair.size() != 2) throw new RuntimeException("400:Ghế đôi phải gồm đúng hai ô");
            int r1 = pair.get(0).path("row").asInt();
            int c1 = pair.get(0).path("col").asInt();
            int r2 = pair.get(1).path("row").asInt();
            int c2 = pair.get(1).path("col").asInt();
            if (r1 != r2 || Math.abs(c1 - c2) != 1) {
                throw new RuntimeException("400:Ghế đôi phải nằm liền kề trên cùng một hàng");
            }
        }
    }

    private int countSeats(String layout, Integer rows, Integer cols) {
        try {
            normalizeLayout(layout, rows, cols);
            if (layout == null || layout.isBlank()) return rows * cols;
            JsonNode root = objectMapper.readTree(layout);
            JsonNode cells = root.path("cells");
            if (cells.isArray() && cells.size() == 0) return rows * cols;
            int count = 0;
            Set<String> couples = new HashSet<>();
            for (int r = 1; r <= rows; r++) {
                for (int c = 1; c <= cols; c++) {
                    JsonNode cell = findLayoutCell(cells, r, c);
                    if (cell == null) {
                        count++;
                    } else if (!cell.path("aisle").asBoolean(false)
                            && !cell.path("hidden").asBoolean(false)
                            && !cell.path("blocked").asBoolean(false)) {
                        if ("COUPLE".equals(cell.path("seatType").asText("NORMAL").toUpperCase())) {
                            String id = cell.path("coupleId").asText();
                            if (couples.add(id)) count++;
                        } else {
                            count++;
                        }
                    }
                }
            }
            return count;
        } catch (Exception e) {
            throw new RuntimeException("JSON sơ đồ phòng không hợp lệ");
        }
    }

    private JsonNode findLayoutCell(JsonNode cells, int row, int col) {
        if (cells == null || !cells.isArray()) return null;
        for (JsonNode cell : cells) {
            if (cell.path("row").asInt(-1) == row && cell.path("col").asInt(-1) == col) return cell;
        }
        return null;
    }

    private void initializeSeats(Showtime showtime, CinemaRoom room) {
        try {
            List<Seat> seats = new ArrayList<>();
            if (room.getLayout() == null || room.getLayout().isBlank()) {
                for (int r = 1; r <= room.getTotalRows(); r++) {
                    for (int c = 1; c <= room.getTotalCols(); c++) {
                        Seat seat = baseSeat(showtime, String.valueOf((char) ('A' + r - 1)) + c, r, c);
                        seats.add(seat);
                    }
                }
            } else {
                JsonNode root = objectMapper.readTree(room.getLayout());
                JsonNode cells = root.path("cells");
                Set<String> addedCouples = new HashSet<>();
                for (int r = 1; r <= room.getTotalRows(); r++) {
                    int seatNumber = 1;
                    for (int c = 1; c <= room.getTotalCols(); c++) {
                        JsonNode cell = findLayoutCell(cells, r, c);
                        if (cell != null && (cell.path("aisle").asBoolean(false)
                                || cell.path("hidden").asBoolean(false)
                                || cell.path("blocked").asBoolean(false))) continue;
                        String type = cell == null ? "NORMAL" : cell.path("seatType").asText("NORMAL").toUpperCase();
                        if ("COUPLE".equals(type)) {
                            String id = cell.path("coupleId").asText();
                            if (!addedCouples.add(id)) continue;
                            JsonNode[] pair = findCouple(cells, id);
                            int c1 = pair[0].path("col").asInt();
                            int c2 = pair[1].path("col").asInt();
                            if (c1 > c2) continue;
                            String rowLabel = String.valueOf((char) ('A' + r - 1));
                            Seat seat = baseSeat(showtime, rowLabel + seatNumber + "-" + rowLabel + (seatNumber + 1), r, seatNumber);
                            seat.setSeatType(com.movieticket.movieticket.entity.SeatType.COUPLE);
                            seats.add(seat);
                            seatNumber += 2;
                        } else {
                            String rowLabel = String.valueOf((char) ('A' + r - 1));
                            Seat seat = baseSeat(showtime, rowLabel + seatNumber, r, seatNumber);
                            seat.setSeatType(com.movieticket.movieticket.entity.SeatType.valueOf(type));
                            seats.add(seat);
                            seatNumber++;
                        }
                    }
                }
            }
            seatRepository.saveAll(seats);
        } catch (Exception e) {
            throw new RuntimeException("Không thể sinh ghế theo sơ đồ phòng", e);
        }
    }

    private Seat baseSeat(Showtime showtime, String code, int row, int col) {
        Seat seat = new Seat();
        seat.setShowtime(showtime);
        seat.setSeatNumber(code);
        seat.setRowLabel(String.valueOf((char) ('A' + row - 1)));
        seat.setColumnNumber(col);
        seat.setStatus(Seat.SeatStatus.AVAILABLE);
        seat.setSeatType(com.movieticket.movieticket.entity.SeatType.NORMAL);
        return seat;
    }

    private JsonNode[] findCouple(JsonNode cells, String id) {
        JsonNode first = null;
        JsonNode second = null;
        for (JsonNode cell : cells) {
            if (id.equals(cell.path("coupleId").asText())) {
                if (first == null) first = cell;
                else second = cell;
            }
        }
        return new JsonNode[]{first, second};
    }

    private boolean hasStructuralLayoutChange(String oldLayout, String newLayout) {
        try {
            if (oldLayout == null || oldLayout.isBlank()) return newLayout != null && !newLayout.isBlank();
            if (newLayout == null || newLayout.isBlank()) return true;
            JsonNode oldRoot = objectMapper.readTree(oldLayout);
            JsonNode newRoot = objectMapper.readTree(newLayout);
            java.util.Map<String, JsonNode> oldCells = new java.util.TreeMap<>();
            java.util.Map<String, JsonNode> newCells = new java.util.TreeMap<>();
            for (JsonNode cell : oldRoot.path("cells")) {
                oldCells.put(cell.path("row").asInt() + ":" + cell.path("col").asInt(), cell);
            }
            for (JsonNode cell : newRoot.path("cells")) {
                newCells.put(cell.path("row").asInt() + ":" + cell.path("col").asInt(), cell);
            }
            java.util.Set<String> allKeys = new java.util.HashSet<>(oldCells.keySet());
            allKeys.addAll(newCells.keySet());
            for (String key : allKeys) {
                JsonNode oldCell = oldCells.get(key);
                JsonNode newCell = newCells.get(key);
                if (oldCell == null || newCell == null) return true;
                if (oldCell.path("aisle").asBoolean(false) != newCell.path("aisle").asBoolean(false)
                        || oldCell.path("blocked").asBoolean(false) != newCell.path("blocked").asBoolean(false)
                        || oldCell.path("hidden").asBoolean(false) != newCell.path("hidden").asBoolean(false)
                        || !oldCell.path("coupleId").asText("").equals(newCell.path("coupleId").asText(""))) {
                    return true;
                }
            }
            for (String key : oldCells.keySet()) {
                JsonNode a = oldCells.get(key);
                JsonNode b = newCells.get(key);
                if (a.path("aisle").asBoolean(false) != b.path("aisle").asBoolean(false)
                        || a.path("blocked").asBoolean(false) != b.path("blocked").asBoolean(false)
                        || !a.path("coupleId").asText("").equals(b.path("coupleId").asText(""))) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            return true;
        }
    }

    private void updateSeatTypesOnly(Showtime showtime, CinemaRoom room) {
        try {
            JsonNode root = room.getLayout() == null || room.getLayout().isBlank()
                    ? null : objectMapper.readTree(room.getLayout());
            if (root == null) return;
            for (Seat seat : seatRepository.findByShowtimeId(showtime.getId())) {
                if (seat.getStatus() != Seat.SeatStatus.AVAILABLE) continue;
                int row = seat.getRowLabel().charAt(0) - 'A' + 1;
                int col = seat.getColumnNumber();
                JsonNode cell = findLayoutCell(root.path("cells"), row, col);
                if (cell == null) continue;
                String type = cell.path("seatType").asText("NORMAL").toUpperCase();
                if ("VIP".equals(type)) seat.setSeatType(com.movieticket.movieticket.entity.SeatType.VIP);
                else if ("COUPLE".equals(type)) seat.setSeatType(com.movieticket.movieticket.entity.SeatType.COUPLE);
                else seat.setSeatType(com.movieticket.movieticket.entity.SeatType.NORMAL);
            }
            seatRepository.flush();
        } catch (Exception e) {
            throw new RuntimeException("Không thể cập nhật loại ghế cho suất đã có vé", e);
        }
    }
}
