package com.aux_app.repository;

import com.aux_app.entity.TagEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TagRepository extends JpaRepository<TagEntity, String> {

    // Column snippets for native queries: a piece's (alias `mp`) or playlist's (alias `p`) tags, joined with
    // commas in name order, null when it has none. Read with split(). Tag names can't contain a comma.
    // COALESCE: sqlite-jdbc types an expression column from the first row, so a NULL there makes Hibernate read
    // every later row as BigDecimal and fail. '' keeps it TEXT; split treats it as no tags
    String PIECE_TAGS = """
            COALESCE((SELECT group_concat(t.tag, ',' ORDER BY t.tag) FROM music_piece_tags mpt
             JOIN tags t ON t.tag_id = mpt.tag_id WHERE mpt.music_piece_id = mp.music_piece_id), '')""";
    String PLAYLIST_TAGS = """
            COALESCE((SELECT group_concat(t.tag, ',' ORDER BY t.tag) FROM playlist_tags ptg
             JOIN tags t ON t.tag_id = ptg.tag_id WHERE ptg.playlist_id = p.playlist_id), '')""";

    static List<String> split(String tags) {
        return tags == null || tags.isEmpty() ? List.of() : List.of(tags.split(","));
    }

    @Modifying
    @Query(value = "INSERT INTO tags (tag_id, tag) VALUES (:tagId, :tag) ON CONFLICT (tag) DO NOTHING", nativeQuery = true)
    void insertIfMissing(@Param("tagId") String tagId, @Param("tag") String tag);

    @Modifying
    @Query(value = "DELETE FROM music_piece_tags WHERE music_piece_id = :musicPieceId", nativeQuery = true)
    void clearPieceTags(@Param("musicPieceId") String musicPieceId);

    @Modifying
    @Query(value = """
            INSERT INTO music_piece_tags (music_piece_id, tag_id)
            SELECT :musicPieceId, tag_id FROM tags WHERE tag IN (:tags)
            """, nativeQuery = true)
    void addPieceTags(@Param("musicPieceId") String musicPieceId, @Param("tags") List<String> tags);

    @Modifying
    @Query(value = "DELETE FROM playlist_tags WHERE playlist_id = :playlistId", nativeQuery = true)
    void clearPlaylistTags(@Param("playlistId") String playlistId);

    @Modifying
    @Query(value = """
            INSERT INTO playlist_tags (playlist_id, tag_id)
            SELECT :playlistId, tag_id FROM tags WHERE tag IN (:tags)
            """, nativeQuery = true)
    void addPlaylistTags(@Param("playlistId") String playlistId, @Param("tags") List<String> tags);

    // Tag picker: curated tags first, then by how many public pieces and playlists use them. Tags only used on
    // private items stay hidden. `prefix` is a LIKE pattern (caller escapes %, _ and \\).
    @Query(value = """
            SELECT tag FROM (
                SELECT t.tag, t.is_curated,
                       (SELECT COUNT(*) FROM music_piece_tags mpt
                        JOIN music_pieces mp ON mp.music_piece_id = mpt.music_piece_id AND mp.is_public = 1
                        WHERE mpt.tag_id = t.tag_id)
                     + (SELECT COUNT(*) FROM playlist_tags ptg
                        JOIN playlists p ON p.playlist_id = ptg.playlist_id AND p.is_public = 1
                        WHERE ptg.tag_id = t.tag_id) AS uses
                FROM tags t
                WHERE t.tag LIKE :prefix ESCAPE '\\'
            )
            WHERE is_curated = 1 OR uses > 0
            ORDER BY is_curated DESC, uses DESC, tag
            LIMIT :limit
            """, nativeQuery = true)
    List<String> suggest(@Param("prefix") String prefix, @Param("limit") int limit);

    // Each of `tags` (already normalized) with its top :perTag artists, most played in public pieces carrying the tag
    // since :since (epoch millis) first, then the artist with the newest such piece. An uploader's plays of their own
    // piece don't count, as in MusicPieceRepository.findTagPieceRows. A tag with no public pieces has no rows.
    // played_at is millis when the app writes it, text in seeded rows, so both are read.
    @Query(value = """
            WITH tag_artists AS (
                SELECT t.tag, mp.artist_id, COUNT(pe.play_event_id) AS plays, MAX(mp.created_at) AS newest
                FROM tags t
                JOIN music_piece_tags mpt ON mpt.tag_id = t.tag_id
                JOIN music_pieces mp ON mp.music_piece_id = mpt.music_piece_id AND mp.is_public = 1
                LEFT JOIN play_events pe ON pe.music_piece_id = mp.music_piece_id
                     AND pe.user_id <> mp.uploader_user_id
                     AND (CASE typeof(pe.played_at) WHEN 'integer' THEN pe.played_at
                          ELSE unixepoch(pe.played_at) * 1000 END) >= :since
                WHERE t.tag IN (:tags)
                GROUP BY t.tag, mp.artist_id
            ),
            ranked AS (
                SELECT tag, artist_id,
                       ROW_NUMBER() OVER (PARTITION BY tag ORDER BY plays DESC, newest DESC, artist_id) AS place
                FROM tag_artists
            )
            SELECT r.tag AS tag, a.public_id AS artistId, a.artist_name AS artistName, a.artist_pfp_url AS artistPfpUrl
            FROM ranked r
            JOIN artists a ON a.artist_id = r.artist_id
            WHERE r.place <= :perTag
            ORDER BY r.tag, r.place
            """, nativeQuery = true)
    List<TagArtistRow> findTopArtists(@Param("tags") List<String> tags, @Param("since") long since,
                                      @Param("perTag") int perTag);

    interface TagArtistRow {
        String getTag();
        String getArtistId();
        String getArtistName();
        String getArtistPfpUrl();
    }
}
