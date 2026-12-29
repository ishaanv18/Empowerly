package com.empowerly.service;

import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * Limits guessing. Six-digit codes are only safe if nobody can try many of them, so every try is counted in
 * the database in one step: sending many at once doesn't get past it, and neither does a server restart.
 */
@Component
@RequiredArgsConstructor
public class Attempts {

    public static final String COLLECTION = "attempts";
    private static final long WINDOW = 15 * 60;

    private final MongoTemplate mongo;

    /** Takes one try back, for when it turned out to be right. */
    public void forgive(String what, String who) {
        long window = Instant.now().getEpochSecond() / WINDOW;
        mongo.updateFirst(Query.query(Criteria.where("_id").is(what + ":" + who + ":" + window).and("count").gt(0)),
                new Update().inc("count", -1), COLLECTION);
    }

    /** Counts this try and fails once there have been more than {@code limit} in 15 minutes. */
    public void count(String what, String who, int limit) {
        long window = Instant.now().getEpochSecond() / WINDOW;
        Document tries = mongo.findAndModify(
                Query.query(Criteria.where("_id").is(what + ":" + who + ":" + window)),
                new Update().inc("count", 1).setOnInsert("expiresAt", Instant.ofEpochSecond((window + 1) * WINDOW)),
                FindAndModifyOptions.options().upsert(true).returnNew(true),
                Document.class, COLLECTION);
        if (tries == null || tries.getInteger("count") > limit) {
            throw new RuntimeException("Too many tries. Wait 15 minutes and try again.");
        }
    }
}
