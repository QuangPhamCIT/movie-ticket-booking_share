package com.movieticket.movieticket.config;

import com.movieticket.movieticket.entity.User;
import com.movieticket.movieticket.repository.UserRepository;
import com.movieticket.movieticket.service.SystemSettingService;
import com.movieticket.movieticket.service.impl.MembershipMigrationService;
import com.movieticket.movieticket.repository.MembershipTierRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;

@Component
@RequiredArgsConstructor
@Slf4j
public class DataInitializer implements CommandLineRunner {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final SystemSettingService systemSettingService;
    private final MembershipMigrationService membershipMigrationService;
    private final MembershipLevelColumnMigration membershipLevelColumnMigration;
    private final MembershipTierRepository membershipTierRepository;
    private final JdbcTemplate jdbcTemplate;

    @Override
    public void run(String... args) {
        membershipLevelColumnMigration.migrate();
        membershipMigrationService.migrate();
        Integer constraintCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.table_constraints "
                        + "WHERE LOWER(table_name) = 'users' AND LOWER(constraint_name) = 'chk_users_reward_points' "
                        + "AND table_schema = DATABASE()", Integer.class);
        if (constraintCount == null || constraintCount == 0) {
            jdbcTemplate.execute("ALTER TABLE users ADD CONSTRAINT chk_users_reward_points "
                    + "CHECK (reward_points IS NOT NULL AND reward_points >= 0)");
        }
        Integer membershipConstraintCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.table_constraints "
                        + "WHERE LOWER(table_name) = 'users' AND LOWER(constraint_name) = 'chk_users_membership_required' "
                        + "AND table_schema = DATABASE()", Integer.class);
        if (membershipConstraintCount == null || membershipConstraintCount == 0) {
            Long memberId = membershipTierRepository.findByName("MEMBER").orElseThrow().getId();
            jdbcTemplate.execute("ALTER TABLE users ALTER COLUMN tier_id SET DEFAULT " + memberId);
            jdbcTemplate.execute("ALTER TABLE users ALTER COLUMN total_spending SET DEFAULT 0");
            jdbcTemplate.execute("ALTER TABLE users ALTER COLUMN reward_points SET DEFAULT 0");
            jdbcTemplate.execute("ALTER TABLE users ADD CONSTRAINT chk_users_membership_required "
                    + "CHECK (tier_id IS NOT NULL AND total_spending IS NOT NULL)");
        }
        Integer pointConstraintCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM information_schema.table_constraints "
                        + "WHERE LOWER(table_name) = 'point_transactions' "
                        + "AND LOWER(constraint_name) = 'chk_point_operation_key' AND table_schema = DATABASE()",
                Integer.class);
        if (pointConstraintCount == null || pointConstraintCount == 0) {
            jdbcTemplate.execute("ALTER TABLE point_transactions ADD CONSTRAINT chk_point_operation_key CHECK "
                    + "(((booking_id IS NULL OR type = 'REFUND') AND operation_key IS NULL) OR "
                    + "(booking_id IS NOT NULL AND type IN ('EARN', 'REDEEM') "
                    + "AND operation_key IS NOT NULL AND operation_key = CONCAT(booking_id, ':', type)))");
        }
        // Kiểm tra xem đã có admin chưa
        boolean adminExists = userRepository.findAll().stream()
                .anyMatch(user -> user.getRole() == User.Role.ADMIN);

        if (!adminExists) {
            log.info("Khong tim thay tai khoan admin. Dang tao tai khoan admin mac dinh...");

            User admin = new User();
            admin.setUsername("admin");
            admin.setPassword(passwordEncoder.encode("admin"));
            admin.setName("Administrator");
            admin.setEmail("admin@movieticket.com");
            admin.setCmnd("000000000000");
            admin.setPhone("0000000000");
            admin.setBirthDate(LocalDate.of(1990, 1, 1));
            admin.setAddress("System");
            admin.setRole(User.Role.ADMIN);
            admin.setMembershipLevel(null); // Admin không có hạng thành viên
            admin.setPoints(0);
            admin.setTier(membershipTierRepository.findByName("MEMBER").orElseThrow());
            admin.setAccountBalance(BigDecimal.ZERO);

            userRepository.save(admin);

            log.info("==============================================");
            log.info("  Da tao tai khoan admin mac dinh:");
            log.info("     Username: admin");
            log.info("     Password: admin");
            log.info("  Vui long doi mat khau sau khi dang nhap!");
            log.info("==============================================");
        } else {
            log.info("Tai khoan admin da ton tai.");
        }

        // Khởi tạo system settings mặc định
        log.info("Dang kiem tra va khoi tao system settings...");
        systemSettingService.initializeDefaultSettings();
        log.info("System settings da duoc khoi tao thanh cong.");
    }
}
