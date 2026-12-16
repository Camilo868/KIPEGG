package com.kipegg.production;

import com.kipegg.api.error.ApiException;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class DailyRecordRepository {
  private final JdbcTemplate db;

  public DailyRecordRepository(JdbcTemplate db) {
    this.db = db;
  }

  DailyRecordResponse insert(UUID lotId, UUID actor, DailyRecordInput input) {
    var rows = db.query("""
        INSERT INTO daily_record
          (lot_id, record_date, feed_kg, eggs_total, cracked_eggs, mortality, notes, created_by)
        VALUES (?, ?, ?, ?, ?, ?, ?, ?)
        ON CONFLICT (lot_id, record_date) DO NOTHING
        RETURNING id, created_at
        """, (rs, row) -> new DailyRecordResponse(
            rs.getObject("id", UUID.class), lotId, input.recordDate(), input.feedKg(),
            input.eggsTotal(), input.crackedEggs(), input.goodEggs(), input.mortality(),
            input.grades(), input.notes(), actor, rs.getTimestamp("created_at").toInstant()),
        lotId, input.recordDate(), new BigDecimal(input.feedKg()), input.eggsTotal(),
        input.crackedEggs(), input.mortality(), input.notes(), actor);

    if (rows.isEmpty()) {
      throw ApiException.conflict("DAILY_RECORD_EXISTS", "Ya existe una jornada del lote en esa fecha.");
    }
    DailyRecordResponse record = rows.getFirst();
    if (!input.grades().isEmpty()) {
      db.batchUpdate("INSERT INTO egg_grade (daily_record_id, grade, quantity) VALUES (?, ?, ?)",
          input.grades(), input.grades().size(), (statement, line) -> {
            statement.setObject(1, record.id());
            statement.setString(2, line.grade().name());
            statement.setInt(3, line.quantity());
          });
    }
    return record;
  }
}
