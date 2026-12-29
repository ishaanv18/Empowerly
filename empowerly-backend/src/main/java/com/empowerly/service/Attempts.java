package com.empowerly.service;

import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Component;

import java.time.Duration;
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

    public static final int WRONG_PASSWORDS = 3;

    private static Query login(String who) {
        return Query.query(Criteria.where("_id").is("login:" + who));
    }

    /**
     * Counts a password before it is checked, so sending many at once doesn't help. After three wrong ones
     * the next is refused for 15 minutes from the last wrong one, even if it is right.
     */
    public void password(String who) {
        Instant now = Instant.now();
        // The database can take a minute to clear old counts by itself
        mongo.remove(login(who).addCriteria(Criteria.where("expiresAt").lte(now)), COLLECTION);
        Document tries;
        try {
            tries = addPassword(who, now);
        } catch (DuplicateKeyException e) {
            tries = addPassword(who, now); // two first tries at the same moment
        }
        if (tries.getInteger("count") > WRONG_PASSWORDS) {
            long minutes = Math.max(1, (Duration.between(now, tries.getDate("expiresAt").toInstant()).toSeconds() + 59) / 60);
            throw new RuntimeException("Too many wrong passwords. Try again in " + minutes
                    + (minutes == 1 ? " minute" : " minutes") + ", or reset your password.");
        }
        mongo.updateFirst(login(who), new Update().set("expiresAt", now.plusSeconds(WINDOW)), COLLECTION);
    }

    private Document addPassword(String who, Instant now) {
        return mongo.findAndModify(login(who),
                new Update().inc("count", 1).setOnInsert("expiresAt", now.plusSeconds(WINDOW)),
                FindAndModifyOptions.options().upsert(true).returnNew(true), Document.class, COLLECTION);
    }

    /** The password was right, or was reset by email, so earlier wrong ones no longer matter. */
    public void clearPasswords(String who) {
        mongo.remove(login(who), COLLECTION);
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
