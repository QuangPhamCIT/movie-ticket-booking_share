package com.movieticket.movieticket.service.impl;

import com.movieticket.movieticket.entity.Booking;
import com.movieticket.movieticket.entity.MembershipTier;
import com.movieticket.movieticket.entity.PointTransaction;
import com.movieticket.movieticket.entity.SystemSetting;
import com.movieticket.movieticket.entity.User;
import com.movieticket.movieticket.repository.BookingRepository;
import com.movieticket.movieticket.repository.MembershipTierRepository;
import com.movieticket.movieticket.repository.PointTransactionRepository;
import com.movieticket.movieticket.repository.SystemSettingRepository;
import com.movieticket.movieticket.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MembershipMigrationService {
    private final MembershipTierRepository tiers;
    private final PointTransactionRepository transactions;
    private final UserRepository users;
    private final BookingRepository bookings;
    private final SystemSettingRepository settings;

    @Transactional
    public void migrate() {
        seed("MEMBER", "0", 0, 10);
        seed("SILVER", "1500000", 3, 12);
        seed("GOLD", "4000000", oldDiscount("GOLD_DISCOUNT_PERCENT", 5), 15);
        seed("PLATINUM", "8000000", oldDiscount("PLATINUM_DISCOUNT_PERCENT", 10), 20);

        for (User user : users.findAll()) {
            if (user.getRole() == User.Role.ADMIN || user.getTier() != null) {
                continue;
            }
            int points = user.getPoints() == null ? 0 : user.getPoints();
            if (points < 0) {
                throw new IllegalStateException("Không thể chuyển số điểm âm của người dùng " + user.getId());
            }
            BigDecimal spending = bookings.findByUserIdAndStatus(user.getId(), Booking.BookingStatus.PURCHASED)
                    .stream().map(Booking::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            MembershipTier spendingTier = tiers.findFirstByMinSpendingLessThanEqualOrderByMinSpendingDesc(spending)
                    .orElseThrow(() -> new IllegalStateException("Thiếu cấu hình hạng hội viên"));
            String oldName = user.getMembershipLevel() == null || user.getMembershipLevel() == User.MembershipLevel.NORMAL
                    ? "MEMBER" : user.getMembershipLevel().name();
            MembershipTier oldTier = tiers.findByName(oldName)
                    .orElseThrow(() -> new IllegalStateException("Không tìm thấy hạng cũ: " + oldName));
            user.setTier(oldTier.getMinSpending().compareTo(spendingTier.getMinSpending()) >= 0 ? oldTier : spendingTier);
            user.setTotalSpending(spending);
            user.setRewardPoints(points);
            user.setMembershipLevel(toLegacyLevel(user.getTier()));
            PointTransaction opening = new PointTransaction();
            opening.setUser(user);
            opening.setType(PointTransaction.Type.EARN);
            opening.setPoints(points);
            opening.setDescription("Số dư điểm chuyển từ hệ thống cũ");
            transactions.save(opening);
            users.save(user);
        }
        for (String key : List.of("GOLD_POINTS_THRESHOLD", "PLATINUM_POINTS_THRESHOLD",
                "GOLD_DISCOUNT_PERCENT", "PLATINUM_DISCOUNT_PERCENT")) {
            settings.findBySettingKey(key).ifPresent(settings::delete);
        }
    }

    public static User.MembershipLevel toLegacyLevel(MembershipTier tier) {
        return "MEMBER".equals(tier.getName())
                ? User.MembershipLevel.NORMAL : User.MembershipLevel.valueOf(tier.getName());
    }

    private int oldDiscount(String key, int fallback) {
        return settings.findBySettingKey(key).map(SystemSetting::getSettingValue)
                .map(value -> {
                    try {
                        int percent = new BigDecimal(value).intValueExact();
                        if (percent < 0 || percent > 100) throw new ArithmeticException();
                        return percent;
                    } catch (NumberFormatException | ArithmeticException e) {
                        throw new IllegalStateException("Cấu hình không hợp lệ: " + key, e);
                    }
                }).orElse(fallback);
    }

    private void seed(String name, String spending, int discount, int multiplier) {
        if (tiers.findByName(name).isPresent()) return;
        MembershipTier tier = new MembershipTier();
        tier.setName(name);
        tier.setMinSpending(new BigDecimal(spending));
        tier.setDiscountPercent(discount);
        tier.setPointMultiplierX10(multiplier);
        tiers.save(tier);
    }
}
