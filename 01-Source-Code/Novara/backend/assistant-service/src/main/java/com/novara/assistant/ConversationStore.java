package com.novara.assistant;

import com.novara.api.ApiException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ConversationStore {

  public record Conversation(String id, String title, Instant createdAt, Instant updatedAt) {}

  public record Message(
    long id,
    String role,
    String content,
    String status,
    String error,
    int days,
    Instant createdAt
  ) {}

  public record Detail(Conversation conversation, List<Message> messages) {}

  public record Submission(String requestId, Message message, boolean completed, String attemptId) {}

  private static final RowMapper<Conversation> CONVERSATION = (r, n) ->
    new Conversation(
      r.getString("id"),
      r.getString("title"),
      r.getTimestamp("created_at").toInstant(),
      r.getTimestamp("updated_at").toInstant()
    );
  private static final RowMapper<Message> MESSAGE = (r, n) ->
    new Message(
      r.getLong("id"),
      r.getString("role"),
      r.getString("content"),
      r.getString("status"),
      r.getString("error_message"),
      r.getInt("days"),
      r.getTimestamp("created_at").toInstant()
    );
  private final JdbcTemplate db;
  private final TransactionTemplate tx;

  public ConversationStore(
    JdbcTemplate db,
    org.springframework.transaction.PlatformTransactionManager manager
  ) {
    this.db = db;
    this.tx = new TransactionTemplate(manager);
  }

  public List<Conversation> list(long owner, int page) {
    return db.query(
      "SELECT * FROM assistant_conversations WHERE owner_id=? ORDER BY updated_at DESC,id LIMIT 50 OFFSET ?",
      CONVERSATION,
      owner,
      page * 50L
    );
  }

  public Conversation owned(long owner, String id) {
    return db
      .query("SELECT * FROM assistant_conversations WHERE id=? AND owner_id=?", CONVERSATION, id, owner)
      .stream()
      .findFirst()
      .orElseThrow(() -> ApiException.missing("Conversation"));
  }

  public Conversation create(long owner) {
    String id = UUID.randomUUID().toString();
    db.update(
      "INSERT INTO assistant_conversations VALUES (?,?,?,UTC_TIMESTAMP(6),UTC_TIMESTAMP(6))",
      id,
      owner,
      "New conversation"
    );
    return owned(owner, id);
  }

  public Detail detail(long owner, String id, Long before) {
    var c = owned(owner, id);
    var messages = new ArrayList<>(
      db.query(
        "SELECT * FROM assistant_messages WHERE conversation_id=? AND id<? ORDER BY id DESC LIMIT 50",
        MESSAGE,
        id,
        before == null ? Long.MAX_VALUE : before
      )
    );
    Collections.reverse(messages);
    return new Detail(c, messages);
  }

  public void rename(long owner, String id, String title) {
    if (
      db.update(
        "UPDATE assistant_conversations SET title=?,updated_at=UTC_TIMESTAMP(6) WHERE id=? AND owner_id=?",
        title.strip(),
        id,
        owner
      ) == 0
    ) throw ApiException.missing("Conversation");
  }

  public void delete(long owner, String id) {
    if (
      db.update("DELETE FROM assistant_conversations WHERE id=? AND owner_id=?", id, owner) == 0
    ) throw ApiException.missing("Conversation");
  }

  public void clear(long owner, String id) {
    tx.executeWithoutResult(s -> {
      lock(owner, id);
      db.update("DELETE FROM assistant_messages WHERE conversation_id=?", id);
      db.update("UPDATE assistant_conversations SET updated_at=UTC_TIMESTAMP(6) WHERE id=?", id);
    });
  }

  private void lock(long owner, String id) {
    if (
      db
        .queryForList(
          "SELECT id FROM assistant_conversations WHERE id=? AND owner_id=? FOR UPDATE",
          id,
          owner
        )
        .isEmpty()
    ) throw ApiException.missing("Conversation");
  }

  public Submission begin(long owner, String id, String requestId, String content, int days, Long retryId) {
    return tx.execute(s -> {
      lock(owner, id);
      Message existing = null;
      String key = requestId;
      if (retryId != null) {
        var rows = db.query(
          "SELECT * FROM assistant_messages WHERE conversation_id=? AND id=? AND role='user'",
          MESSAGE,
          id,
          retryId
        );
        if (rows.isEmpty()) throw ApiException.missing("Message");
        existing = rows.getFirst();
        key = db.queryForObject(
          "SELECT request_id FROM assistant_messages WHERE id=?",
          String.class,
          retryId
        );
      } else {
        var rows = db.query(
          "SELECT * FROM assistant_messages WHERE conversation_id=? AND request_id=? AND role='user'",
          MESSAGE,
          id,
          key
        );
        if (!rows.isEmpty()) existing = rows.getFirst();
        if (
          existing != null && (!existing.content().equals(content) || existing.days() != days)
        ) throw ApiException.conflict("Request ID already used for a different message");
      }
      if (existing != null && existing.status().equals("completed")) return new Submission(
        key,
        existing,
        true,
        null
      );
      if (
        existing != null &&
        !Objects.equals(
          existing.id(),
          db.queryForObject(
            "SELECT MAX(id) FROM assistant_messages WHERE conversation_id=? AND role='user'",
            Long.class,
            id
          )
        )
      ) throw ApiException.conflict(
        "Only the most recent unanswered message can be retried. Please ask it again in a new message."
      );
      db.update(
        "INSERT IGNORE INTO assistant_limits(owner_id,window_start,requests) VALUES (?,UTC_TIMESTAMP(6),0)",
        owner
      );
      record Limit(int requests, Instant start, Instant active) {}
      var limits = db
        .query(
          "SELECT requests,window_start,active_until FROM assistant_limits WHERE owner_id=? FOR UPDATE",
          (r, n) ->
            new Limit(
              r.getInt("requests"),
              r.getTimestamp("window_start").toInstant(),
              r.getTimestamp("active_until") == null ? null : r.getTimestamp("active_until").toInstant()
            ),
          owner
        )
        .getFirst();
      Instant now = Instant.now();
      if (limits.active() != null && limits.active().isAfter(now)) throw ApiException.conflict(
        "An answer is already being prepared. Please wait, then retry."
      );
      int count = limits.requests();
      Instant start = limits.start();
      if (start.plusSeconds(60).isBefore(now)) {
        count = 0;
        start = now;
      }
      if (count >= 6) throw new ApiException(
        HttpStatus.TOO_MANY_REQUESTS,
        "Please wait a minute before asking another question."
      );
      String attemptId = UUID.randomUUID().toString();
      db.update(
        "UPDATE assistant_limits SET requests=?,window_start=?,active_until=?,active_attempt=? WHERE owner_id=?",
        count + 1,
        Timestamp.from(start),
        Timestamp.from(now.plusSeconds(90)),
        attemptId,
        owner
      );
      if (existing == null) {
        db.update(
          "INSERT INTO assistant_messages(conversation_id,request_id,role,content,status,days,created_at) VALUES (?,?,'user',?,'pending',?,UTC_TIMESTAMP(6))",
          id,
          key,
          content,
          days
        );
        db.update(
          "UPDATE assistant_conversations SET title=CASE WHEN title='New conversation' THEN ? ELSE title END,updated_at=UTC_TIMESTAMP(6) WHERE id=?",
          content.substring(0, Math.min(80, content.length())),
          id
        );
      } else db.update(
        "UPDATE assistant_messages SET status='pending',error_message=NULL WHERE id=?",
        existing.id()
      );
      var message = db
        .query(
          "SELECT * FROM assistant_messages WHERE conversation_id=? AND request_id=? AND role='user'",
          MESSAGE,
          id,
          key
        )
        .getFirst();
      db.update("UPDATE assistant_messages SET attempt_id=? WHERE id=?", attemptId, message.id());
      return new Submission(key, message, false, attemptId);
    });
  }

  public List<Message> context(String id, long currentId) {
    var rows = new ArrayList<>(
      db.query(
        "SELECT * FROM assistant_messages WHERE conversation_id=? AND id<? AND status='completed' ORDER BY id DESC LIMIT 10",
        MESSAGE,
        id,
        currentId
      )
    );
    Collections.reverse(rows);
    int length = rows
      .stream()
      .mapToInt(m -> m.content().length())
      .sum();
    while (!rows.isEmpty() && length > 12000) length -= rows.removeFirst().content().length();
    return rows;
  }

  public void finish(long owner, String id, Submission submission, String answer, String error) {
    tx.executeWithoutResult(s -> {
      // A deleted or cleared conversation must never be resurrected by a late response.
      var found = db.queryForList(
        "SELECT id FROM assistant_conversations WHERE id=? AND owner_id=? FOR UPDATE",
        id,
        owner
      );
      if (
        !found.isEmpty() &&
        db.update(
          "UPDATE assistant_messages SET status=?,error_message=? WHERE id=? AND status='pending' AND attempt_id=?",
          error == null ? "completed" : "failed",
          error,
          submission.message().id(),
          submission.attemptId()
        ) > 0
      ) {
        if (error == null) db.update(
          "INSERT INTO assistant_messages(conversation_id,request_id,role,content,status,days,created_at) VALUES (?,?,'assistant',?,'completed',?,UTC_TIMESTAMP(6))",
          id,
          submission.requestId(),
          answer,
          submission.message().days()
        );
        db.update("UPDATE assistant_conversations SET updated_at=UTC_TIMESTAMP(6) WHERE id=?", id);
      }
      db.update(
        "UPDATE assistant_limits SET active_until=NULL,active_attempt=NULL WHERE owner_id=? AND active_attempt=?",
        owner,
        submission.attemptId()
      );
    });
  }
}
