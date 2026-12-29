package com.voiceassistant.config;

import com.voiceassistant.security.TextCipher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.DependsOn;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

/**
 * Makes room for encrypted text and encrypts rows saved before encryption was introduced.
 * Runs while the application starts, after Hibernate has updated the schema and before the web
 * server opens, so no request can save text with a wrong key. Everything happens in one
 * transaction: an interrupted migration leaves the database as it was.
 */
@Slf4j
@Component
@DependsOn("entityManagerFactory")
@RequiredArgsConstructor
public class EncryptedTextMigration implements InitializingBean {

    static final List<TextColumn> COLUMNS = List.of(
            new TextColumn("todo_item", "description"),
            new TextColumn("meeting", "title"),
            new TextColumn("meeting", "description"),
            new TextColumn("meeting", "location"),
            new TextColumn("participants", "email"),
            new TextColumn("participants", "name"),
            new TextColumn("form_scan", "detected_form_type"),
            new TextColumn("form_scan", "child_name"),
            new TextColumn("form_scan", "summary"),
            new TextColumn("form_scan", "extracted_text"),
            new TextColumn("form_scan", "draft_json"));

    private static final String KEY_SAMPLE = "voice-assistant";

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transaction;
    private final TextCipher textCipher;

    @Override
    public void afterPropertiesSet() {
        transaction.executeWithoutResult(status -> migrate());
    }

    private void migrate() {
        // Also locks the tables, so two instances starting together take turns.
        COLUMNS.forEach(this::widen);
        jdbcTemplate.execute("create table if not exists encryption_state (id int primary key, key_sample text not null)");

        List<String> keySample = jdbcTemplate.queryForList("select key_sample from encryption_state", String.class);
        if (keySample.isEmpty()) {
            // First start with encryption: every row is readable text, whatever it looks like.
            COLUMNS.forEach(column -> encryptRows(column, ""));
            jdbcTemplate.update("insert into encryption_state values (1, ?)", textCipher.encrypt(KEY_SAMPLE));
        } else {
            // Fails, and stops the start, when the key is not the one the stored text was encrypted with.
            textCipher.decrypt(keySample.get(0));
            // An older version may have saved readable text while it was being replaced.
            COLUMNS.forEach(column -> encryptRows(column, " and %s not like 'enc:v1:%%'".formatted(column.name())));
        }
    }

    private void widen(TextColumn column) {
        jdbcTemplate.execute("alter table %s alter column %s type text".formatted(column.table(), column.name()));
    }

    private void encryptRows(TextColumn column, String condition) {
        List<StoredText> readable = jdbcTemplate.query(
                "select id, %2$s from %1$s where %2$s is not null".formatted(column.table(), column.name()) + condition,
                (row, index) -> new StoredText(row.getLong(1), row.getString(2)));
        String update = "update %s set %s = ? where id = ?".formatted(column.table(), column.name());
        for (StoredText text : readable) {
            jdbcTemplate.update(update, textCipher.encrypt(text.value()), text.id());
        }
        if (!readable.isEmpty()) {
            log.info("Encrypted existing text table={} column={} rows={}", column.table(), column.name(), readable.size());
        }
    }

    record TextColumn(String table, String name) {
    }

    private record StoredText(long id, String value) {
    }
}
