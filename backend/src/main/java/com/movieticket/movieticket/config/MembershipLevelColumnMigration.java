package com.movieticket.movieticket.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

@Component
@RequiredArgsConstructor
@Slf4j
public class MembershipLevelColumnMigration {
    private static final Pattern ENUM_TYPE = Pattern.compile(
            "^enum\\('[A-Za-z0-9_]+'(?:,'[A-Za-z0-9_]+')*\\)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern IDENTIFIER = Pattern.compile("^[A-Za-z0-9_]+$");
    private static final String COLUMN_QUERY = """
            SELECT DATA_TYPE, COLUMN_TYPE, IS_NULLABLE, COLUMN_DEFAULT, CHARACTER_SET_NAME,
                   COLLATION_NAME, COLUMN_COMMENT, EXTRA, CHARACTER_MAXIMUM_LENGTH
            FROM information_schema.columns
            WHERE table_schema = DATABASE() AND table_name = 'users' AND column_name = 'membership_level'
            """;

    private final JdbcTemplate jdbcTemplate;

    public void migrate() {
        String database = jdbcTemplate.execute((ConnectionCallback<String>) connection ->
                connection.getMetaData().getDatabaseProductName());
        if (!"MySQL".equalsIgnoreCase(database)) {
            return;
        }
        Column column = jdbcTemplate.queryForObject(COLUMN_QUERY, (rs, row) -> new Column(
                rs.getString("DATA_TYPE"), rs.getString("COLUMN_TYPE"), rs.getString("IS_NULLABLE"),
                rs.getString("COLUMN_DEFAULT"), rs.getString("CHARACTER_SET_NAME"),
                rs.getString("COLLATION_NAME"), rs.getString("COLUMN_COMMENT"), rs.getString("EXTRA"),
                rs.getObject("CHARACTER_MAXIMUM_LENGTH", Long.class)));
        if (column == null) {
            throw new IllegalStateException("Không tìm thấy cột users.membership_level");
        }
        statementFor(column).ifPresent(statement -> {
            log.info("Cập nhật cột users.membership_level để hỗ trợ hạng SILVER");
            jdbcTemplate.execute(statement);
        });
    }

    static Optional<String> statementFor(Column column) {
        String dataType = column.dataType() == null ? "" : column.dataType().toLowerCase(Locale.ROOT);
        if ("varchar".equals(dataType) || "char".equals(dataType)) {
            if (column.maxLength() != null && column.maxLength() >= 8) return Optional.empty();
            throw new IllegalStateException("Cột membership_level quá ngắn cho các hạng hội viên");
        }
        if (!"enum".equals(dataType) || column.columnType() == null
                || !ENUM_TYPE.matcher(column.columnType()).matches()) {
            throw new IllegalStateException("Kiểu cột membership_level không được hỗ trợ");
        }
        String type = column.columnType();
        String[] values = type.substring(type.indexOf('(') + 1, type.length() - 1).split(",");
        if (Arrays.asList(values).contains("'SILVER'")) return Optional.empty();
        if (Arrays.stream(values).anyMatch(value -> value.equalsIgnoreCase("'SILVER'"))) {
            throw new IllegalStateException("Giá trị SILVER trong cột membership_level không đúng kiểu chữ");
        }
        if (column.characterSet() == null || !IDENTIFIER.matcher(column.characterSet()).matches()
                || column.collation() == null || !IDENTIFIER.matcher(column.collation()).matches()
                || (column.comment() != null && !column.comment().isEmpty())
                || (column.extra() != null && !column.extra().isEmpty())) {
            throw new IllegalStateException("Không thể cập nhật an toàn thuộc tính cột membership_level");
        }
        if (!"YES".equals(column.nullable()) && !"NO".equals(column.nullable())) {
            throw new IllegalStateException("Thuộc tính NULL của membership_level không hợp lệ");
        }
        if (column.defaultValue() != null
                && !Arrays.asList(values).contains("'" + column.defaultValue() + "'")) {
            throw new IllegalStateException("Giá trị mặc định của membership_level không hợp lệ");
        }
        String expandedType = type.substring(0, type.length() - 1) + ",'SILVER')";
        String nullability = "YES".equals(column.nullable()) ? " NULL" : " NOT NULL";
        String defaultClause = column.defaultValue() != null ? " DEFAULT '" + column.defaultValue() + "'"
                : ("YES".equals(column.nullable()) ? " DEFAULT NULL" : "");
        return Optional.of("ALTER TABLE users MODIFY COLUMN membership_level " + expandedType
                + " CHARACTER SET " + column.characterSet() + " COLLATE " + column.collation()
                + nullability + defaultClause);
    }

    record Column(String dataType, String columnType, String nullable, String defaultValue,
                  String characterSet, String collation, String comment, String extra, Long maxLength) {}
}
