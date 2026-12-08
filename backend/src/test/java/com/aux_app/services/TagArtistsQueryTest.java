package com.aux_app.services;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.aux_app.repository.TagRepository;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.data.jpa.repository.Query;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

// Runs TagRepository.findTopArtists on a real SQLite DB built by the Flyway migrations
class TagArtistsQueryTest {

    @Test
    void eachTagsArtistsByRecentPlays(@TempDir Path dir) throws Exception {
        String url = "jdbc:sqlite:" + dir.resolve("test.db");
        Flyway.configure().dataSource(url, null, null).load().migrate();

        try (Connection db = DriverManager.getConnection(url)) {
            exec(db, "INSERT INTO users (user_id, username, email, password_hash, onboarding_step, public_id) "
                    + "VALUES ('up', 'up', 'u@x', 'x', 'DONE', 'u_up'), ('fan', 'fan', 'f@x', 'x', 'DONE', 'u_fan')");
            exec(db, "INSERT INTO artists (artist_id, artist_name, public_id) VALUES ('A', 'A', 'a_A'), ('B', 'B', 'a_B'), "
                    + "('C', 'C', 'a_C'), ('D', 'D', 'a_D'), ('E', 'E', 'a_E')");
            exec(db, "INSERT INTO tags (tag_id, tag) VALUES ('t1', 'one test'), ('t2', 'two test'), ('t3', 'empty test')");
            // since = 1000. In 'one test': B has 2 recent plays (one as seeded text) across two pieces; A has 1 plus
            // 3 before the window; C has none but the newest piece; D has 2 by its uploader (they count) and a newer
            // piece than B's, so it wins the tie; E's only piece is private. 'two test' has A alone.
            exec(db, "INSERT INTO music_pieces (music_piece_id, uploader_user_id, artist_id, mp3_file_url, is_public, public_id, name, created_at) VALUES "
                    + "('a1', 'up', 'A', 'x', 1, 'm_a1', 'a1', 1), ('b1', 'up', 'B', 'x', 1, 'm_b1', 'b1', 2), "
                    + "('b2', 'up', 'B', 'x', 1, 'm_b2', 'b2', 3), ('c1', 'up', 'C', 'x', 1, 'm_c1', 'c1', 9), "
                    + "('d1', 'up', 'D', 'x', 1, 'm_d1', 'd1', 4), ('e1', 'up', 'E', 'x', 0, 'm_e1', 'e1', 5)");
            exec(db, "INSERT INTO music_piece_tags (music_piece_id, tag_id) VALUES ('a1', 't1'), ('b1', 't1'), ('b2', 't1'), "
                    + "('c1', 't1'), ('d1', 't1'), ('e1', 't1'), ('a1', 't2')");
            exec(db, "INSERT INTO play_events (play_event_id, user_id, music_piece_id, played_at, listen_duration_seconds) VALUES "
                    + "('p1', 'fan', 'b1', 2000, 60), ('p2', 'fan', 'b2', '2026-01-01 00:00:00', 60), ('p3', 'fan', 'a1', 2000, 60), "
                    + "('p4', 'fan', 'a1', 1, 60), ('p5', 'fan', 'a1', 2, 60), ('p6', 'fan', 'a1', 3, 60), "
                    + "('p7', 'up', 'd1', 2000, 60), ('p8', 'up', 'd1', 2000, 60), ('p9', 'fan', 'e1', 2000, 60)");

            assertEquals(List.of("one test:a_D", "one test:a_B", "one test:a_A", "one test:a_C", "two test:a_A"),
                    rows(db, "'one test', 'two test', 'empty test'", 10));
            assertEquals(List.of("one test:a_D", "one test:a_B", "two test:a_A"), rows(db, "'one test', 'two test'", 2));
        }
    }

    private static List<String> rows(Connection db, String tags, int perTag) throws Exception {
        String sql = TagRepository.class
                .getMethod("findTopArtists", List.class, long.class, int.class)
                .getAnnotation(Query.class).value()
                .replace(":tags", tags)
                .replace(":since", "1000")
                .replace(":perTag", Integer.toString(perTag));
        List<String> rows = new ArrayList<>();
        try (PreparedStatement statement = db.prepareStatement(sql); ResultSet result = statement.executeQuery()) {
            while (result.next()) rows.add(result.getString("tag") + ":" + result.getString("artistId"));
        }
        return rows;
    }

    private static void exec(Connection db, String sql) throws SQLException {
        try (Statement statement = db.createStatement()) {
            statement.execute(sql);
        }
    }
}
