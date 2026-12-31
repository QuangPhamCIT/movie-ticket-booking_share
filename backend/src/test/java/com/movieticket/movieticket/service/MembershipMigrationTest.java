package com.movieticket.movieticket.service;

import com.movieticket.movieticket.entity.PointTransaction;
import com.movieticket.movieticket.entity.SystemSetting;
import com.movieticket.movieticket.entity.User;
import com.movieticket.movieticket.repository.PointTransactionRepository;
import com.movieticket.movieticket.repository.SystemSettingRepository;
import com.movieticket.movieticket.repository.UserRepository;
import com.movieticket.movieticket.service.impl.MembershipMigrationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest(showSql = false)
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@TestPropertySource(properties = {
        "spring.datasource.url=jdbc:h2:mem:membershipmigration;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@Import(MembershipMigrationService.class)
class MembershipMigrationTest {
    @Autowired MembershipMigrationService migration;
    @Autowired UserRepository users;
    @Autowired PointTransactionRepository transactions;
    @Autowired SystemSettingRepository settings;

    @Test
    void preservesExistingPointsAndTierAndDoesNotRepeatOpeningBalance() {
        User user = new User();
        user.setUsername("legacy");
        user.setPassword("test");
        user.setName("Legacy");
        user.setBirthDate(LocalDate.of(1990, 1, 1));
        user.setCmnd("123456789012");
        user.setPhone("0123456789");
        user.setPoints(125);
        user.setMembershipLevel(User.MembershipLevel.GOLD);
        user = users.saveAndFlush(user);

        User admin = new User();
        admin.setUsername("legacy-admin");
        admin.setPassword("test");
        admin.setName("Admin");
        admin.setBirthDate(LocalDate.of(1990, 1, 1));
        admin.setCmnd("999999999999");
        admin.setPhone("0999999999");
        admin.setRole(User.Role.ADMIN);
        admin.setPoints(42);
        admin.setRewardPoints(17);
        admin = users.saveAndFlush(admin);

        SystemSetting oldDiscount = new SystemSetting();
        oldDiscount.setSettingKey("GOLD_DISCOUNT_PERCENT");
        oldDiscount.setSettingValue("7");
        oldDiscount.setDataType("INTEGER");
        settings.saveAndFlush(oldDiscount);

        migration.migrate();
        users.flush();
        assertEquals(125, user.getRewardPoints());
        assertEquals("GOLD", user.getTier().getName());
        assertEquals(7, user.getTier().getDiscountPercent());
        assertEquals(1, transactions.count());
        assertEquals(125, transactions.findAll().stream().mapToInt(PointTransaction::getPoints).sum());
        assertNull(admin.getTier());
        assertEquals(42, admin.getPoints());
        assertEquals(17, admin.getRewardPoints());
        assertTrue(settings.findBySettingKey("GOLD_DISCOUNT_PERCENT").isEmpty());

        migration.migrate();
        assertEquals(125, user.getRewardPoints());
        assertEquals(1, transactions.count());
    }
}
