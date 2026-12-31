package com.movieticket.movieticket;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
		"spring.datasource.url=jdbc:h2:mem:contexttest;MODE=MySQL;DB_CLOSE_DELAY=-1",
		"spring.datasource.driver-class-name=org.h2.Driver",
		"spring.datasource.username=sa",
		"spring.datasource.password=",
		"spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
		"spring.jpa.hibernate.ddl-auto=create-drop"
})
class MovieTicketBookingApplicationTests {
	@Autowired JdbcTemplate jdbc;

	@Test
	void contextLoads() {
	}

	@Test
	void membershipDefaultsAndNonnegativePointsAreEnforcedByDatabase() {
		jdbc.update("INSERT INTO users (username, password, name, cmnd, phone, birth_date, role) "
						+ "VALUES (?, ?, ?, ?, ?, ?, ?)",
				"defaultmember", "test", "Member", "123456789012", "0123456789",
				java.sql.Date.valueOf("1990-01-01"), "USER");
		var row = jdbc.queryForMap("SELECT u.reward_points, u.total_spending, t.name AS tier_name "
				+ "FROM users u JOIN membership_tiers t ON t.id = u.tier_id WHERE u.username = 'defaultmember'");
		assertEquals(0, ((Number) row.get("reward_points")).intValue());
		assertEquals(0, ((java.math.BigDecimal) row.get("total_spending")).signum());
		assertEquals("MEMBER", row.get("tier_name"));
		assertThrows(DataIntegrityViolationException.class,
				() -> jdbc.update("UPDATE users SET reward_points = -1 WHERE username = 'defaultmember'"));
	}
}
