package com.movieticket.movieticket.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MembershipLevelColumnMigrationTest {
    private MembershipLevelColumnMigration.Column column(String type, String nullable, String defaultValue) {
        return new MembershipLevelColumnMigration.Column("enum", type, nullable, defaultValue,
                "utf8mb4", "utf8mb4_unicode_ci", "", "", 8L);
    }

    @Test
    void addsSilverWithoutChangingExistingValuesOrColumnAttributes() {
        var old = column("enum('GOLD','NORMAL','PLATINUM')", "YES", null);
        assertEquals("ALTER TABLE users MODIFY COLUMN membership_level "
                        + "enum('GOLD','NORMAL','PLATINUM','SILVER') "
                        + "CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NULL DEFAULT NULL",
                MembershipLevelColumnMigration.statementFor(old).orElseThrow());
    }

    @Test
    void preservesNonNullAndExistingDefault() {
        var old = column("enum('NORMAL','GOLD','CUSTOM','PLATINUM')", "NO", "GOLD");
        assertEquals("ALTER TABLE users MODIFY COLUMN membership_level "
                        + "enum('NORMAL','GOLD','CUSTOM','PLATINUM','SILVER') "
                        + "CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci NOT NULL DEFAULT 'GOLD'",
                MembershipLevelColumnMigration.statementFor(old).orElseThrow());
    }

    @Test
    void doesNotAlterColumnThatAlreadySupportsSilver() {
        assertTrue(MembershipLevelColumnMigration.statementFor(
                column("enum('NORMAL','SILVER','GOLD','PLATINUM')", "YES", null)).isEmpty());
    }

    @Test
    void rejectsUnsupportedAttributesInsteadOfDiscardingThem() {
        var old = new MembershipLevelColumnMigration.Column("enum", "enum('NORMAL','GOLD')", "YES", null,
                "utf8mb4", "utf8mb4_unicode_ci", "important", "", 8L);
        assertThrows(IllegalStateException.class, () -> MembershipLevelColumnMigration.statementFor(old));
    }

    @Test
    void acceptsOnlyTextColumnsLongEnoughForAllLevels() {
        var longColumn = new MembershipLevelColumnMigration.Column("varchar", "varchar(8)", "YES", null,
                "utf8mb4", "utf8mb4_unicode_ci", "", "", 8L);
        var shortColumn = new MembershipLevelColumnMigration.Column("varchar", "varchar(5)", "YES", null,
                "utf8mb4", "utf8mb4_unicode_ci", "", "", 5L);
        assertTrue(MembershipLevelColumnMigration.statementFor(longColumn).isEmpty());
        assertThrows(IllegalStateException.class, () -> MembershipLevelColumnMigration.statementFor(shortColumn));
    }
}
