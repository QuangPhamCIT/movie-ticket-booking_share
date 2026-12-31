package com.movieticket.movieticket.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.movieticket.movieticket.dto.BookingDto;
import com.movieticket.movieticket.dto.BookingRequest;
import com.movieticket.movieticket.dto.BookingFlowException;
import com.movieticket.movieticket.dto.QuoteItem;
import com.movieticket.movieticket.dto.QuoteResponse;
import com.movieticket.movieticket.entity.*;
import com.movieticket.movieticket.repository.*;
import com.movieticket.movieticket.service.BookingService;
import com.movieticket.movieticket.service.SystemSettingService;
import com.movieticket.movieticket.service.WalletService;
import com.movieticket.movieticket.service.PricingService;
import com.movieticket.movieticket.service.ShowtimeAvailability;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.HashSet;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class BookingServiceImpl implements BookingService {

    private final BookingRepository bookingRepository;
    private final UserRepository userRepository;
    private final ShowtimeRepository showtimeRepository;
    private final SeatRepository seatRepository;
    private final PaymentHistoryRepository paymentHistoryRepository;
    private final WalletService walletService;
    private final SystemSettingService systemSettingsService;
    private final ObjectMapper objectMapper;
    private final HoldRepository holdRepository;
    private final PricingService pricingService;
    private final MembershipTierRepository tierRepository;
    private final PointTransactionRepository pointTransactionRepository;

    @Override
    @Transactional
    public BookingDto createBooking(BookingRequest request, String username) {
        // Lấy thông tin user
        User user = userRepository.lockByUsername(username)
                .orElseThrow(() -> new RuntimeException("User not found"));
        int redeemed;
        try {
            redeemed = request.getPointsRedeemed() == null ? 0 : request.getPointsRedeemed().intValueExact();
        } catch (ArithmeticException e) {
            throw new BookingFlowException(HttpStatus.BAD_REQUEST, "Số điểm phải là số nguyên không âm");
        }
        if (redeemed < 0) {
            throw new BookingFlowException(HttpStatus.BAD_REQUEST, "Số điểm phải là số nguyên không âm");
        }
        if (user.getRole() == User.Role.ADMIN && redeemed > 0) {
            throw new BookingFlowException(HttpStatus.BAD_REQUEST, "Admin không được sử dụng điểm hội viên");
        }
        if (user.getRewardPoints() < redeemed) {
            throw new BookingFlowException(HttpStatus.CONFLICT, "Không đủ điểm thưởng");
        }

        // Lấy thông tin showtime
        Showtime showtime = showtimeRepository.lockById(request.getShowtimeId())
                .orElseThrow(() -> new RuntimeException("Showtime not found"));

        boolean newFlow = request.getHoldId() != null && !request.getHoldId().isBlank();
        if (newFlow && (request.getSeats() == null || request.getSeats().isEmpty()) && request.getItems() != null) {
            request.setSeats(request.getItems().stream()
                    .map(item -> item == null ? null : item.getSeatNumber()).toList());
        }
        if (request.getSeats() == null || request.getSeats().isEmpty()
                || request.getSeats().stream().anyMatch(s -> s == null || s.isBlank())
                || new HashSet<>(request.getSeats()).size() != request.getSeats().size()) {
            throw new BookingFlowException(HttpStatus.BAD_REQUEST, "Danh sách ghế không hợp lệ hoặc bị trùng");
        }
        if (user.getRole() != User.Role.ADMIN) {
            Integer maxTicketsPerBooking = systemSettingsService.getIntegerSetting("MAX_TICKETS_PER_BOOKING", 10);
            if (request.getSeats().size() > maxTicketsPerBooking) {
                throw new RuntimeException(
                        "Bạn chỉ có thể đặt tối đa " + maxTicketsPerBooking + " vé cho một lần đặt!");
            }
        }

        Hold hold = null;
        if (newFlow) {
            hold = holdRepository.lockById(request.getHoldId())
                    .orElseThrow(() -> new BookingFlowException(HttpStatus.NOT_FOUND, "Không tìm thấy lượt giữ chỗ"));
            if (!hold.getUser().getId().equals(user.getId())) {
                throw new BookingFlowException(HttpStatus.FORBIDDEN, "Bạn không có quyền sử dụng lượt giữ chỗ này");
            }
            if (!hold.getShowtime().getId().equals(showtime.getId())) {
                throw new BookingFlowException(HttpStatus.BAD_REQUEST, "Suất chiếu không khớp lượt giữ chỗ");
            }
            if (hold.getStatus() != Hold.HoldStatus.ACTIVE || hold.getExpiresAt().isBefore(LocalDateTime.now())) {
                throw new BookingFlowException(HttpStatus.CONFLICT, "Hết thời gian giữ chỗ, vui lòng chọn lại");
            }
            if (user.getRole() == User.Role.ADMIN && (hold.getMembershipDiscountPercent() == null
                    || hold.getMembershipDiscountPercent().signum() != 0)) {
                throw new BookingFlowException(HttpStatus.CONFLICT,
                        "Lượt giữ chỗ có ưu đãi hội viên không còn hợp lệ cho admin, vui lòng giữ lại");
            }
            if (!new HashSet<>(hold.getSeatNumbers()).equals(new HashSet<>(request.getSeats()))
                    || request.getItems() == null || request.getItems().size() != request.getSeats().size()) {
                throw new BookingFlowException(HttpStatus.BAD_REQUEST, "Danh sách ghế không khớp lượt giữ chỗ");
            }
            List<String> itemSeats = request.getItems().stream()
                    .map(item -> item == null ? null : item.getSeatNumber()).toList();
            if (itemSeats.contains(null) || new HashSet<>(itemSeats).size() != itemSeats.size()
                    || !new HashSet<>(itemSeats).equals(new HashSet<>(request.getSeats()))
                    || request.getItems().stream().anyMatch(item -> item.getTicketType() == null)) {
                throw new BookingFlowException(HttpStatus.BAD_REQUEST, "Danh sách loại vé không hợp lệ");
            }
        } else if (request.getItems() != null) {
            throw new BookingFlowException(HttpStatus.BAD_REQUEST, "Cần mã giữ chỗ để chọn loại vé");
        }

        ShowtimeAvailability.requireOpen(showtime, LocalDateTime.now());
        List<Seat> seatsToBook = seatRepository.lockSeats(showtime.getId(), request.getSeats());
        if (seatsToBook.size() != request.getSeats().size()) {
            throw new BookingFlowException(HttpStatus.BAD_REQUEST, "Có ghế không thuộc suất chiếu");
        }
        LocalDateTime now = LocalDateTime.now();
        ShowtimeAvailability.requireOpen(showtime, now);
        if (newFlow && hold.getExpiresAt().isBefore(now)) {
            throw new BookingFlowException(HttpStatus.CONFLICT, "Hết thời gian giữ chỗ, vui lòng chọn lại");
        }
        for (Seat seat : seatsToBook) {
            boolean liveHold = seat.getStatus() == Seat.SeatStatus.HELD
                    && (seat.getHoldExpiresAt() == null || !seat.getHoldExpiresAt().isBefore(now));
            boolean availableForLegacyBooking = seat.getStatus() == Seat.SeatStatus.AVAILABLE
                    || (seat.getStatus() == Seat.SeatStatus.HELD && !liveHold);
            boolean canBook = newFlow
                    ? liveHold && request.getHoldId().equals(seat.getHoldId())
                    : availableForLegacyBooking;
            if (!canBook) {
                throw new BookingFlowException(HttpStatus.CONFLICT, "Ghế không còn khả dụng",
                        List.of(seat.getSeatNumber()));
            }
            seat.setStatus(Seat.SeatStatus.OCCUPIED);
            seat.setBookedByUser(user);
            seat.setHoldId(null);
            seat.setHeldByUserId(null);
            seat.setHoldExpiresAt(null);
        }

        // Cập nhật số ghế còn trống
        int bookedSeats = request.getSeats().size();
        showtime.setAvailableSeats(showtime.getAvailableSeats() - bookedSeats);

        // Tính tổng tiền gốc
        BigDecimal originalPrice;
        BigDecimal membershipDiscount;
        BigDecimal totalPrice;
        if (newFlow) {
            if (hold.getMembershipDiscountPercent() == null || hold.getPointMultiplierX10() == null) {
                throw new BookingFlowException(HttpStatus.CONFLICT, "Lượt giữ chỗ cũ không còn hiệu lực, vui lòng giữ lại");
            }
            QuoteResponse quote = pricingService.quoteSnapshot(hold.getPriceSnapshot(), request.getItems());
            originalPrice = quote.items().stream().map(QuoteResponse.Line::basePrice)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            membershipDiscount = quote.items().stream().map(QuoteResponse.Line::membershipDiscount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            totalPrice = quote.total();
            hold.setStatus(Hold.HoldStatus.CONFIRMED);
            holdRepository.save(hold);
        } else {
            List<QuoteItem> adultItems = request.getSeats().stream().map(number -> {
                QuoteItem item = new QuoteItem();
                item.setSeatNumber(number);
                item.setTicketType(TicketType.ADULT);
                return item;
            }).toList();
            QuoteResponse quote = pricingService.quote(showtime, seatsToBook, adultItems, user);
            originalPrice = quote.items().stream().map(QuoteResponse.Line::basePrice)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            membershipDiscount = quote.items().stream().map(QuoteResponse.Line::membershipDiscount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            totalPrice = quote.total();
        }
        BigDecimal pointsDiscount = BigDecimal.valueOf(redeemed).multiply(BigDecimal.valueOf(500));
        if (pointsDiscount.multiply(BigDecimal.valueOf(2)).compareTo(totalPrice) > 0) {
            throw new BookingFlowException(HttpStatus.BAD_REQUEST, "Điểm đổi không được vượt quá 50% giá vé");
        }
        totalPrice = totalPrice.subtract(pointsDiscount);

        // Kiểm tra số dư nếu thanh toán bằng tài khoản Movie
        if ("movie".equalsIgnoreCase(request.getPaymentMethod())
                || "wallet".equalsIgnoreCase(request.getPaymentMethod())) {
            if (user.getAccountBalance().compareTo(totalPrice) < 0) {
                throw new RuntimeException("Insufficient balance. Please top up or choose another payment method.");
            }

            // Trừ tiền từ tài khoản
            user.setAccountBalance(user.getAccountBalance().subtract(totalPrice));
            userRepository.save(user);
        }

        // Tạo mã vé
        String ticketCode = generateTicketCode();
        while (bookingRepository.existsByTicketCode(ticketCode)) {
            ticketCode = generateTicketCode();
        }

        // Tạo booking
        Booking booking = new Booking();
        booking.setUser(user);
        booking.setMovie(showtime.getMovie());
        booking.setTheater(showtime.getTheater());
        booking.setShowtime(showtime);
        booking.setShowDate(showtime.getShowDate());
        booking.setShowTime(showtime.getShowTime());
        booking.setTicketCode(ticketCode);

        // Chuyển danh sách ghế thành JSON string
        try {
            booking.setSeats(objectMapper.writeValueAsString(request.getSeats()));
            if (newFlow) {
                Map<String, TicketType> types = request.getItems().stream()
                        .collect(Collectors.toMap(QuoteItem::getSeatNumber, QuoteItem::getTicketType));
                booking.setTicketTypes(objectMapper.writeValueAsString(types));
            }
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to serialize seats", e);
        }

        // Lưu thông tin giá và giảm giá
        booking.setOriginalPrice(originalPrice);
        booking.setMembershipDiscountAmount(membershipDiscount);

        // Tính discount percent nếu có discount
        if (membershipDiscount.compareTo(BigDecimal.ZERO) > 0) {
            BigDecimal discountPercent = membershipDiscount.multiply(BigDecimal.valueOf(100))
                    .divide(originalPrice, 2, RoundingMode.HALF_UP);
            booking.setMembershipDiscountPercent(discountPercent);
        }

        booking.setTotalAmount(totalPrice);

        int earnedPoints = 0;
        if (user.getRole() != User.Role.ADMIN) {
            int multiplier = newFlow ? hold.getPointMultiplierX10() : user.getTier().getPointMultiplierX10();
            earnedPoints = totalPrice.multiply(BigDecimal.valueOf(multiplier))
                    .divide(BigDecimal.valueOf(100000), 0, RoundingMode.DOWN).intValueExact();
        }
        booking.setPointsEarned(earnedPoints);

        booking.setStatus(Booking.BookingStatus.PURCHASED);
        booking.setCanCancel(true); // Có thể hủy trong 60 phút

        Booking savedBooking = bookingRepository.save(booking);

        // Lưu ghế
        seatRepository.saveAll(seatsToBook);
        showtimeRepository.save(showtime);

        // Lưu lịch sử thanh toán
        PaymentHistory payment = new PaymentHistory();
        payment.setUser(user);
        payment.setBooking(savedBooking);
        payment.setAmount(totalPrice);
        payment.setPaymentMethod(getPaymentMethodName(request.getPaymentMethod()));
        payment.setType(PaymentHistory.PaymentType.PURCHASE);
        payment.setStatus(PaymentHistory.PaymentStatus.COMPLETED);
        payment.setPaymentDate(LocalDateTime.now());
        paymentHistoryRepository.save(payment);

        // Tạo transaction nếu thanh toán bằng Movie account hoặc Wallet
        if ("movie".equalsIgnoreCase(request.getPaymentMethod())
                || "wallet".equalsIgnoreCase(request.getPaymentMethod())) {
            String description = String.format("Thanh toán vé %s - %s - %d ghế",
                    showtime.getMovie().getTitle(),
                    ticketCode,
                    bookedSeats);
            walletService.createBookingPaymentTransaction(user.getId(), savedBooking.getId(), totalPrice, description);
        } else {
            // Thanh toán bằng phương thức ngoài (Visa, MoMo, ZaloPay, Bank...)
            // Tạo transaction để lưu lịch sử nhưng không trừ tiền từ ví
            String paymentMethodName = getPaymentMethodName(request.getPaymentMethod());
            walletService.createExternalPaymentTransaction(user.getId(), savedBooking.getId(), totalPrice,
                    paymentMethodName);
        }

        if (user.getRole() != User.Role.ADMIN) {
            user.setRewardPoints(Math.addExact(user.getRewardPoints() - redeemed, earnedPoints));
            user.setPoints(user.getRewardPoints());
            if (redeemed > 0) recordPoints(user, savedBooking, PointTransaction.Type.REDEEM, -redeemed, "Đổi điểm đặt vé");
            if (earnedPoints > 0) recordPoints(user, savedBooking, PointTransaction.Type.EARN, earnedPoints, "Điểm thưởng đặt vé");
            user.setTotalSpending(user.getTotalSpending().add(totalPrice));
            MembershipTier earnedTier = tierRepository
                    .findFirstByMinSpendingLessThanEqualOrderByMinSpendingDesc(user.getTotalSpending())
                    .orElseThrow(() -> new IllegalStateException("Thiếu cấu hình hạng hội viên"));
            if (earnedTier.getMinSpending().compareTo(user.getTier().getMinSpending()) > 0) {
                user.setTier(earnedTier);
                user.setMembershipLevel(MembershipMigrationService.toLegacyLevel(earnedTier));
            }
        }
        userRepository.save(user);

        return convertToDto(savedBooking);
    }

    @Override
    public List<BookingDto> getUserBookings(String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("User not found"));

        return bookingRepository.findByUserIdOrderByCreatedAtDesc(user.getId()).stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }

    @Override
    public List<BookingDto> getUserBookingsWithFilters(String username, Booking.BookingStatus status, String sortBy,
            String sortOrder) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("User not found"));

        List<Booking> bookings = bookingRepository.findByUserIdOrderByCreatedAtDesc(user.getId());

        // Filter by status
        if (status != null) {
            bookings = bookings.stream()
                    .filter(b -> b.getStatus() == status)
                    .collect(Collectors.toList());
        }

        // Sort
        if (sortBy != null && !sortBy.isEmpty()) {
            if ("showDate".equalsIgnoreCase(sortBy)) {
                bookings.sort((b1, b2) -> {
                    int comparison = b1.getShowtime().getShowDate().compareTo(b2.getShowtime().getShowDate());
                    if (comparison == 0) {
                        comparison = b1.getShowtime().getShowTime().compareTo(b2.getShowtime().getShowTime());
                    }
                    return "desc".equalsIgnoreCase(sortOrder) ? -comparison : comparison;
                });
            } else if ("bookingDate".equalsIgnoreCase(sortBy)) {
                bookings.sort((b1, b2) -> {
                    int comparison = b1.getCreatedAt().compareTo(b2.getCreatedAt());
                    return "desc".equalsIgnoreCase(sortOrder) ? -comparison : comparison;
                });
            }
        }

        return bookings.stream()
                .map(this::convertToDto)
                .collect(Collectors.toList());
    }

    @Override
    public BookingDto getBookingById(Long id, String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("User not found"));

        Booking booking = bookingRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Booking not found"));

        if (!booking.getUser().getId().equals(user.getId())) {
            throw new RuntimeException("Unauthorized access to booking");
        }

        return convertToDto(booking);
    }

    @Override
    public BookingDto getBookingByTicketCode(String ticketCode, String username) {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new RuntimeException("User not found"));

        Booking booking = bookingRepository.findByTicketCode(ticketCode)
                .orElseThrow(() -> new RuntimeException("Booking not found with ticket code: " + ticketCode));

        if (!booking.getUser().getId().equals(user.getId())) {
            throw new RuntimeException("Unauthorized access to booking");
        }

        return convertToDto(booking);
    }

    @Override
    @Transactional
    public void cancelBooking(Long id, String username) {
        User user = userRepository.lockByUsername(username)
                .orElseThrow(() -> new BookingFlowException(HttpStatus.FORBIDDEN, "Không tìm thấy người dùng"));

        Booking booking = bookingRepository.lockById(id)
                .orElseThrow(() -> new BookingFlowException(HttpStatus.NOT_FOUND, "Không tìm thấy vé"));

        if (!booking.getUser().getId().equals(user.getId())) {
            throw new BookingFlowException(HttpStatus.FORBIDDEN, "Bạn không có quyền hủy vé này");
        }

        if (booking.getStatus() != Booking.BookingStatus.PURCHASED) {
            throw new BookingFlowException(HttpStatus.CONFLICT, "Vé không còn ở trạng thái có thể hủy");
        }

        // Lấy thời gian tối thiểu trước suất chiếu từ system settings (mặc định 48 giờ)
        int minHoursBeforeShowtime;
        try {
            minHoursBeforeShowtime = cancellationSetting("MIN_HOURS_BEFORE_CANCEL").intValueExact();
        } catch (ArithmeticException e) {
            throw new IllegalStateException("Cấu hình thời gian hủy không hợp lệ", e);
        }
        if (minHoursBeforeShowtime < 0) throw new IllegalStateException("Cấu hình thời gian hủy không hợp lệ");

        // Kiểm tra thời gian hủy dựa vào suất chiếu
        LocalDateTime showtimeDateTime = LocalDateTime.of(booking.getShowDate(), booking.getShowTime());
        LocalDateTime cancellationDeadline = showtimeDateTime.minusHours(minHoursBeforeShowtime);

        if (LocalDateTime.now().isAfter(cancellationDeadline)) {
            throw new BookingFlowException(HttpStatus.CONFLICT, String.format(
                    "Không thể hủy vé trong vòng %d giờ trước suất chiếu", minHoursBeforeShowtime));
        }

        int redeemed = pointTransactionRepository.findByBookingIdAndType(id, PointTransaction.Type.REDEEM)
                .map(transaction -> -transaction.getPoints()).orElse(0);
        int earned = pointTransactionRepository.findByBookingIdAndType(id, PointTransaction.Type.EARN)
                .map(PointTransaction::getPoints).orElse(booking.getPointsEarned() == null ? 0 : booking.getPointsEarned());
        if (user.getRole() != User.Role.ADMIN || redeemed != 0 || earned != 0) {
            long balance = (long) user.getRewardPoints() + redeemed - earned;
            if (balance < 0) {
                throw new BookingFlowException(HttpStatus.CONFLICT, "Không thể hủy vé: điểm nhận từ đơn này đã được sử dụng");
            }
            if (balance > Integer.MAX_VALUE) throw new IllegalStateException("Số dư điểm vượt giới hạn");
            user.setRewardPoints((int) balance);
            user.setPoints((int) balance);
            if (redeemed > 0) recordPoints(user, booking, PointTransaction.Type.REFUND, redeemed, "Hoàn điểm đã đổi");
            if (earned > 0) recordPoints(user, booking, PointTransaction.Type.REFUND, -earned, "Thu hồi điểm thưởng");
        }

        // Hủy booking
        booking.setStatus(Booking.BookingStatus.CANCELLED);
        booking.setCanCancel(false);

        // Giải phóng ghế
        List<String> seatNumbers;
        try {
            seatNumbers = objectMapper.readValue(booking.getSeats(), List.class);
        } catch (JsonProcessingException e) {
            throw new RuntimeException("Failed to deserialize seats", e);
        }

        Showtime showtime = showtimeRepository.lockById(booking.getShowtime().getId())
                .orElseThrow(() -> new IllegalStateException("Không tìm thấy suất chiếu"));
        List<Seat> cancelledSeats = seatRepository.lockSeats(showtime.getId(), seatNumbers);
        if (cancelledSeats.size() != seatNumbers.size()) {
            throw new IllegalStateException("Không tìm thấy đầy đủ ghế của vé");
        }
        for (Seat seat : cancelledSeats) {
            seat.setStatus(Seat.SeatStatus.AVAILABLE);
            seat.setBookedByUser(null);
            seatRepository.save(seat);
        }

        // Cập nhật số ghế còn trống
        showtime.setAvailableSeats(showtime.getAvailableSeats() + seatNumbers.size());
        showtimeRepository.save(showtime);

        // Lấy tỷ lệ hoàn tiền từ system settings (mặc định 80%)
        BigDecimal refundPercentage = cancellationSetting("REFUND_PERCENTAGE");
        if (refundPercentage.signum() < 0 || refundPercentage.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new IllegalStateException("Cấu hình tỷ lệ hoàn tiền không hợp lệ");
        }

        // Tính số tiền hoàn lại
        BigDecimal refundAmount = booking.getTotalAmount()
                .multiply(refundPercentage)
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP);

        // Hoàn tiền vào ví
        {
            // Hoàn tiền vào ví theo tỷ lệ
            user.setAccountBalance(user.getAccountBalance().add(refundAmount));
            userRepository.save(user);

            // Lưu lịch sử hoàn tiền
            PaymentHistory refund = new PaymentHistory();
            refund.setUser(user);
            refund.setBooking(booking);
            refund.setAmount(refundAmount);
            refund.setPaymentMethod("Wallet Refund (" + refundPercentage.intValue() + "%)");
            refund.setType(PaymentHistory.PaymentType.REFUND);
            refund.setStatus(PaymentHistory.PaymentStatus.COMPLETED);
            refund.setPaymentDate(LocalDateTime.now());
            paymentHistoryRepository.save(refund);

            // Tạo transaction hoàn tiền
            String description = String.format("Hoàn tiền hủy vé %s - %s (%d%%)",
                    booking.getMovie().getTitle(),
                    booking.getTicketCode(),
                    refundPercentage.intValue());
            walletService.createRefundTransaction(user.getId(), booking.getId(), refundAmount, description);
        }

        bookingRepository.save(booking);
    }

    private void recordPoints(User user, Booking booking, PointTransaction.Type type, int points, String description) {
        PointTransaction transaction = new PointTransaction();
        transaction.setUser(user);
        transaction.setBooking(booking);
        transaction.setType(type);
        transaction.setPoints(points);
        transaction.setDescription(description);
        if (type != PointTransaction.Type.REFUND) transaction.setOperationKey(booking.getId() + ":" + type.name());
        pointTransactionRepository.save(transaction);
    }

    private BigDecimal cancellationSetting(String key) {
        SystemSetting setting = systemSettingsService.getSettingByKey(key);
        if (setting == null || setting.getSettingValue() == null) {
            throw new IllegalStateException("Thiếu cấu hình: " + key);
        }
        try {
            return new BigDecimal(setting.getSettingValue());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("Cấu hình không hợp lệ: " + key, e);
        }
    }

    private String generateTicketCode() {
        String characters = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
        Random random = new Random();
        StringBuilder ticketCode = new StringBuilder(10);

        for (int i = 0; i < 10; i++) {
            ticketCode.append(characters.charAt(random.nextInt(characters.length())));
        }

        return ticketCode.toString();
    }

    private String getPaymentMethodName(String method) {
        return switch (method.toLowerCase()) {
            case "visa" -> "Thẻ Visa/Mastercard";
            case "wallet", "movie" -> "Ví Movie";
            case "momo" -> "Ví MoMo";
            case "zalopay" -> "Ví ZaloPay";
            case "bank" -> "Chuyển khoản ngân hàng";
            case "qr" -> "Chuyển khoản QR (giả lập)";
            default -> method;
        };
    }

    private BookingDto convertToDto(Booking booking) {
        List<String> seatsList;
        try {
            seatsList = objectMapper.readValue(booking.getSeats(), List.class);
        } catch (JsonProcessingException e) {
            seatsList = new ArrayList<>();
        }

        // Kiểm tra canCancel dựa trên thời gian trước suất chiếu
        boolean canCancel = booking.getCanCancel() && booking.getStatus() == Booking.BookingStatus.PURCHASED;
        if (canCancel) {
            try {
                Integer minHoursBeforeShowtime = systemSettingsService.getIntegerSetting("MIN_HOURS_BEFORE_CANCEL", 48);
                LocalDateTime showtimeDateTime = LocalDateTime.of(
                        booking.getShowtime().getShowDate(),
                        booking.getShowtime().getShowTime());
                LocalDateTime cancellationDeadline = showtimeDateTime.minusHours(minHoursBeforeShowtime);
                canCancel = !LocalDateTime.now().isAfter(cancellationDeadline);
            } catch (Exception e) {
                // Fallback to old logic if settings not available
                LocalDateTime cancellationDeadline = booking.getCreatedAt().plusMinutes(60);
                canCancel = LocalDateTime.now().isBefore(cancellationDeadline);
            }
        }

        return BookingDto.builder()
                .id(booking.getId())
                .ticketCode(booking.getTicketCode())
                .userId(booking.getUser().getId())
                .userName(booking.getUser().getName())
                .userEmail(booking.getUser().getEmail())
                .userPhone(booking.getUser().getPhone())
                .userBirthDate(booking.getUser().getBirthDate())
                .userCmnd(booking.getUser().getCmnd())
                .movieId(booking.getMovie().getId())
                .movieTitle(booking.getMovie().getTitle())
                .theaterId(booking.getTheater().getId())
                .theaterName(booking.getTheater().getName())
                .showtimeId(booking.getShowtime().getId())
                .showDate(booking.getShowtime().getShowDate())
                .showTime(booking.getShowtime().getShowTime())
                .seats(seatsList)
                .numberOfSeats(seatsList.size())
                .originalPrice(booking.getOriginalPrice())
                .membershipDiscountPercent(booking.getMembershipDiscountPercent())
                .membershipDiscountAmount(booking.getMembershipDiscountAmount())
                .totalPrice(booking.getTotalAmount())
                .pointsEarned(booking.getPointsEarned())
                .status(booking.getStatus().name())
                .canCancel(canCancel)
                .bookingDate(booking.getCreatedAt())
                .build();
    }
}
