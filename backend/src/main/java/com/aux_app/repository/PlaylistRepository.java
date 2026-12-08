package com.aux_app.repository;

import com.aux_app.dto.artist.ArtistSummary;
import com.aux_app.dto.music_piece.MusicPieceOverview;
import com.aux_app.dto.playlist.PlaylistEditor;
import com.aux_app.dto.playlist.PlaylistMemberStatus;
import com.aux_app.dto.playlist.PlaylistPermission;
import com.aux_app.dto.users.PlaylistOwner;
import com.aux_app.entity.MusicPieceEntity;
import com.aux_app.entity.PlaylistEntity;
import com.aux_app.entity.PlaylistMemberEntity;
import com.aux_app.entity.PlaylistTrackEntity;
import com.aux_app.entity.UserEntity;
import org.jspecify.annotations.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

public interface PlaylistRepository extends JpaRepository<PlaylistEntity, String> {

    // Callers pass the public id from the URL; the API never sees playlist UUIDs
    PlaylistEntity findByPublicId(String publicId);

    // Null if playlist doesn't exist or user hasn't saved it.
    @Query("""
            SELECT p FROM PlaylistEntity p
            WHERE p.publicId = :publicId
              AND EXISTS (SELECT 1 FROM UserSavedPlaylistEntity s
                          WHERE s.playlistId = p.playlistId AND s.userId = :userId)
            """)
    PlaylistEntity findSavedPlaylist(@Param("publicId") String publicId, @Param("userId") String userId);

    // Null if playlist doesn't exist. Guard before use. Ids in the result are public ids.
    // Returns up to `limit` tracks with playlist_position > `afterPosition` (pass -1 for the first page).
    default PlaylistPage findPlaylistWithTracks(String publicId, String userId, int afterPosition, int limit) {
        // One extra row tells us whether another page exists
        List<PlaylistWithTracksRow> rows = findPlaylistPage(publicId, userId, afterPosition, limit + 1);
        if (rows.isEmpty()) {
            return null;
        }
        PlaylistWithTracksRow first = rows.get(0);
        Integer nextAfterPosition = null;
        if (rows.size() > limit) {
            rows = rows.subList(0, limit);
            nextAfterPosition = rows.getLast().getPlaylistPosition();
        }
        List<MusicPieceOverview> pieces = createPieces(rows);
        return new PlaylistPage(
                first.getPlaylistId(),
                first.getPlaylistCoverUrl(),
                first.getPlaylistName(),
                Integer.valueOf(1).equals(first.getIsPublic()),
                TagRepository.split(first.getPlaylistTags()),
                new PlaylistOwner(first.getOwnerId(), first.getOwnerPfpUrl(), first.getOwnerUsername()),
                Integer.valueOf(1).equals(first.getIsSaved()),
                first.getPieceCount(),
                pieces,
                nextAfterPosition,
                findEditors(publicId),
                first.getCallerStatus() == null ? null : PlaylistMemberStatus.valueOf(first.getCallerStatus()),
                first.getCallerPermission() == null ? null : PlaylistPermission.valueOf(first.getCallerPermission()));
    }

    // Accepted EDITOR members only, oldest invite first.
    @Query("""
            SELECT new com.aux_app.dto.playlist.PlaylistEditor(u.publicId, u.username, u.profilePictureUrl)
            FROM PlaylistMemberEntity m
            JOIN PlaylistEntity p ON p.playlistId = m.playlistId
            JOIN UserEntity u ON u.userId = m.userId
            WHERE p.publicId = :publicId AND m.status = com.aux_app.dto.playlist.PlaylistMemberStatus.ACCEPTED
              AND m.permission = com.aux_app.dto.playlist.PlaylistPermission.EDITOR
            ORDER BY m.invitedAt
            """)
    List<PlaylistEditor> findEditors(@Param("publicId") String publicId);

    private static @NonNull List<MusicPieceOverview> createPieces(List<PlaylistWithTracksRow> rows) {
        List<MusicPieceOverview> pieces = new ArrayList<>(rows.size());
        for (PlaylistWithTracksRow row : rows) {
            if (row.getMusicPieceId() == null) {
                continue;
            }
            pieces.add(new MusicPieceOverview(
                    row.getMusicPieceId(),
                    row.getPieceName(),
                    row.getPieceCoverUrl(),
                    new ArtistSummary(row.getArtistId(), row.getArtistName(), row.getArtistPfpUrl()),
                    MusicPieceRepository.albumSummary(row.getAlbumId(), row.getAlbumName()),
                    Integer.valueOf(1).equals(row.getUsesAlbumCover()),
                    new PlaylistOwner(row.getUploaderId(), row.getUploaderPfpUrl(), row.getUploaderUsername()),
                    TagRepository.split(row.getPieceTags()),
                    Integer.valueOf(1).equals(row.getPieceIsPublic()),
                    Integer.valueOf(1).equals(row.getIsFavorite()),
                    Integer.valueOf(1).equals(row.getIsAvailable()),
                    Integer.valueOf(1).equals(row.getIsAvailable()) ? row.getPlayCount() : null,
                    row.getDiscNumber(),
                    row.getTrackNumber()));
        }
        return pieces;
    }

    @Query(value = """
            SELECT p.public_id AS playlistId,
                   u.public_id AS ownerId,
                   CAST(p.is_public AS INTEGER) AS isPublic,
                   p.playlist_cover_url AS playlistCoverUrl,
                   p.playlist_name AS playlistName,
                   u.username AS ownerUsername,
                   u.profile_picture_url AS ownerPfpUrl,
                   (usp.user_id IS NOT NULL) AS isSaved,
                   mp.public_id AS musicPieceId,
                   pt.playlist_position AS playlistPosition,
                   """ + MusicPieceRepository.PLAY_COUNT + ", " + """
                   mp.name AS pieceName,
                   mp.cover_url AS pieceCoverUrl,
                   a.public_id AS artistId,
                   a.artist_name AS artistName,
                   a.artist_pfp_url AS artistPfpUrl,
                   up.public_id AS uploaderId,
                   up.username AS uploaderUsername,
                   up.profile_picture_url AS uploaderPfpUrl,
                   CAST(mp.is_public AS INTEGER) AS pieceIsPublic,
                   al.public_id AS albumId,
                   al.album_name AS albumName,
                   CAST(mp.uses_album_cover AS INTEGER) AS usesAlbumCover,
                   mp.disc_number AS discNumber, mp.track_number AS trackNumber,
                   (uft.user_id IS NOT NULL) AS isFavorite,
                   -- PlaybackEventService.isPlayable in SQL
                   CASE WHEN mp.is_public = 1 OR mp.uploader_user_id = :userId
                             OR (COALESCE(p.is_public, 0) = 0 AND (mp.uploader_user_id = p.owner_id OR EXISTS (
                                 SELECT 1 FROM playlist_members um WHERE um.playlist_id = p.playlist_id
                                   AND um.user_id = mp.uploader_user_id AND um.status = 'ACCEPTED')))
                        THEN 1 ELSE 0 END AS isAvailable,
                   pm.status AS callerStatus,
                   pm.permission AS callerPermission,
                   (SELECT COUNT(*) FROM playlist_tracks c WHERE c.playlist_id = p.playlist_id) AS pieceCount,
            """ + TagRepository.PLAYLIST_TAGS + " AS playlistTags, " + TagRepository.PIECE_TAGS + """
             AS pieceTags
            FROM playlists p
            JOIN users u ON u.user_id = p.owner_id
            LEFT JOIN user_saved_playlists usp ON usp.playlist_id = p.playlist_id AND usp.user_id = :userId
            LEFT JOIN playlist_tracks pt ON pt.playlist_id = p.playlist_id AND pt.playlist_position > :afterPosition
            LEFT JOIN music_pieces mp ON mp.music_piece_id = pt.music_piece_id
            LEFT JOIN artists a ON a.artist_id = mp.artist_id
            LEFT JOIN albums al ON al.album_id = mp.album_id
            LEFT JOIN users up ON up.user_id = mp.uploader_user_id
            LEFT JOIN playlist_members pm ON pm.playlist_id = p.playlist_id AND pm.user_id = :userId
            LEFT JOIN user_favorite_tracks uft ON uft.music_piece_id = mp.music_piece_id AND uft.user_id = :userId
            WHERE p.public_id = :publicId
            ORDER BY pt.playlist_position
            LIMIT :limit
            """, nativeQuery = true)
    List<PlaylistWithTracksRow> findPlaylistPage(
            @Param("publicId") String publicId, @Param("userId") String userId,
            @Param("afterPosition") int afterPosition, @Param("limit") int limit);

    interface PlaylistSearchRow {
        String getPlaylistId();
        String getPlaylistName();
        String getPlaylistCoverUrl();
        String getOwnerUsername();
        Integer getPieceCount();
        String getTags(); // TagRepository.PLAYLIST_TAGS; read with TagRepository.split
    }

    interface PlaylistWithTracksRow {
        String getPlaylistId();
        String getOwnerId();
        Integer getIsPublic(); // SQLite has no boolean type: 1 or 0
        String getPlaylistCoverUrl();
        String getPlaylistName();
        String getOwnerUsername();
        String getOwnerPfpUrl();
        Integer getIsSaved(); // SQLite has no boolean type: 1 or 0
        String getMusicPieceId();
        long getPlayCount();
        Integer getPlaylistPosition();
        String getPieceName();
        String getPieceCoverUrl();
        String getArtistId();
        String getArtistName();
        String getArtistPfpUrl();
        String getUploaderId();
        String getUploaderUsername();
        String getUploaderPfpUrl();
        Integer getPieceIsPublic(); // SQLite has no boolean type: 1 or 0
        String getAlbumId(); // null for a single
        String getAlbumName();
        Integer getUsesAlbumCover(); // 1 or 0
        Integer getDiscNumber(); // null when unknown
        Integer getTrackNumber();
        Integer getIsFavorite(); // 1 or 0
        Integer getIsAvailable(); // 1 or 0
        String getCallerStatus(); // caller's playlist_members row; null if they have none
        String getCallerPermission();
        Integer getPieceCount(); // every track in the playlist, not just this page
        String getPlaylistTags(); // TagRepository.PLAYLIST_TAGS; read with TagRepository.split
        String getPieceTags(); // TagRepository.PIECE_TAGS, null on the row of a playlist with no tracks
    }

    record PlaylistPage(
            String playlistId,
            String playlistCoverUrl,
            String playlistName,
            boolean isPublic,
            List<String> tags,
            PlaylistOwner owner,
            boolean isSaved,
            int totalPieces,
            List<MusicPieceOverview> pieces,
            Integer nextAfterPosition, // pass as afterPosition for the next page; null when this is the last one
            List<PlaylistEditor> editors,
            PlaylistMemberStatus callerStatus, // null if the caller has no member row
            PlaylistPermission callerPermission
    ) {}

    // Null if playlist doesn't exist. `member` is the caller's own row, null if they have none.
    @Query("""
            SELECT new com.aux_app.repository.PlaylistRepository$PlaylistWithCaller(p, m)
            FROM PlaylistEntity p
            LEFT JOIN PlaylistMemberEntity m ON m.playlistId = p.playlistId AND m.userId = :userId
            WHERE p.publicId = :publicId
            """)
    PlaylistWithCaller findPlaylistWithCaller(@Param("publicId") String publicId, @Param("userId") String userId);

    record PlaylistWithCaller(PlaylistEntity playlist, PlaylistMemberEntity member) {

        public boolean isOwner(String userId) { return playlist.getOwnerId().equals(userId); }

        public boolean isEditor() {
            return member != null && member.getStatus() == PlaylistMemberStatus.ACCEPTED
                    && member.getPermission() == PlaylistPermission.EDITOR;
        }

        public boolean isAcceptedMember() {
            return member != null && member.getStatus() == PlaylistMemberStatus.ACCEPTED;
        }
    }

    // Null if playlist doesn't exist. `invitee` is null if no user has that public id;
    // `member` is null if the invitee has no row (not invited yet).
    @Query("""
            SELECT new com.aux_app.repository.PlaylistRepository$PlaylistWithMember(p, u, m)
            FROM PlaylistEntity p
            LEFT JOIN UserEntity u ON u.publicId = :inviteePublicId
            LEFT JOIN PlaylistMemberEntity m ON m.playlistId = p.playlistId AND m.userId = u.userId
            WHERE p.publicId = :playlistPublicId
            """)
    PlaylistWithMember findPlaylistWithMember(
            @Param("playlistPublicId") String playlistPublicId, @Param("inviteePublicId") String inviteePublicId);

    record PlaylistWithMember(PlaylistEntity playlist, UserEntity invitee, PlaylistMemberEntity member) {}

    // Null if playlist doesn't exist. `caller.member()` is null if the user has no membership row.
    // `pieces` holds only the ids that exist; no visibility filter, caller checks isPublic / uploader.
    default PlaylistWithPieces findPlaylistWithPieces(String playlistPublicId, String userId, List<String> piecePublicIds) {
        List<PlaylistPieceRow> rows = findPlaylistPieceRows(playlistPublicId, userId, piecePublicIds);
        if (rows.isEmpty()) {
            return null;
        }
        PlaylistPieceRow first = rows.getFirst();
        List<MusicPieceEntity> pieces = rows.stream().map(PlaylistPieceRow::piece).filter(Objects::nonNull).toList();
        return new PlaylistWithPieces(new PlaylistWithCaller(first.playlist(), first.member()), pieces);
    }

    // One row per matching piece (playlist and member repeated); a single row with a null piece if none match.
    @Query("""
            SELECT new com.aux_app.repository.PlaylistRepository$PlaylistPieceRow(p, m, mp)
            FROM PlaylistEntity p
            LEFT JOIN PlaylistMemberEntity m ON m.playlistId = p.playlistId AND m.userId = :userId
            LEFT JOIN MusicPieceEntity mp ON mp.publicId IN :piecePublicIds
            WHERE p.publicId = :playlistPublicId
            """)
    List<PlaylistPieceRow> findPlaylistPieceRows(
            @Param("playlistPublicId") String playlistPublicId, @Param("userId") String userId,
            @Param("piecePublicIds") List<String> piecePublicIds);

    record PlaylistPieceRow(PlaylistEntity playlist, PlaylistMemberEntity member, MusicPieceEntity piece) {}

    record PlaylistWithPieces(PlaylistWithCaller caller, List<MusicPieceEntity> pieces) {}

    // Null if playlist doesn't exist. `member` is the caller's own row, null if they have none.
    // `track` is null if no piece has that public id or the piece isn't in this playlist.
    @Query("""
            SELECT new com.aux_app.repository.PlaylistRepository$PlaylistWithTrack(p, m, t)
            FROM PlaylistEntity p
            LEFT JOIN PlaylistMemberEntity m ON m.playlistId = p.playlistId AND m.userId = :userId
            LEFT JOIN MusicPieceEntity mp ON mp.publicId = :piecePublicId
            LEFT JOIN PlaylistTrackEntity t ON t.playlistId = p.playlistId AND t.musicPieceId = mp.musicPieceId
            WHERE p.publicId = :playlistPublicId
            """)
    PlaylistWithTrack findPlaylistWithTrack(
            @Param("playlistPublicId") String playlistPublicId, @Param("userId") String userId,
            @Param("piecePublicId") String piecePublicId);

    record PlaylistWithTrack(PlaylistEntity playlist, PlaylistMemberEntity member, PlaylistTrackEntity track) {
        public PlaylistWithCaller caller() { return new PlaylistWithCaller(playlist, member); }
    }

    // Search by name. `pattern` is a LIKE pattern (caller escapes %, _ and \\).
    // Private playlists only show up for their owner (`userId` may be null).
    @Query(value = """
            SELECT p.public_id AS playlistId, p.playlist_name AS playlistName, p.playlist_cover_url AS playlistCoverUrl,
                   o.username AS ownerUsername,
                   (SELECT COUNT(*) FROM playlist_tracks pt WHERE pt.playlist_id = p.playlist_id) AS pieceCount,
            """ + TagRepository.PLAYLIST_TAGS + """
             AS tags
            FROM playlists p
            JOIN users o ON o.user_id = p.owner_id
            WHERE (p.is_public = 1 OR p.owner_id = :userId) AND p.playlist_name LIKE :pattern ESCAPE '\\'
            ORDER BY p.playlist_name COLLATE NOCASE
            LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<PlaylistSearchRow> searchPlaylists(
            @Param("pattern") String pattern, @Param("userId") String userId,
            @Param("limit") int limit, @Param("offset") int offset);

    @Query(value = """
            SELECT COUNT(*) FROM playlists p
            WHERE (p.is_public = 1 OR p.owner_id = :userId) AND p.playlist_name LIKE :pattern ESCAPE '\\'
            """, nativeQuery = true)
    int countSearchPlaylists(@Param("pattern") String pattern, @Param("userId") String userId);

    // Internal ids of everyone who sees this playlist on their dashboard: the owner, members (pending invitees
    // too, their invite shows the name and cover) and savers. Who gets a live update when it changes.
    @Query(value = """
            SELECT owner_id FROM playlists WHERE playlist_id = :playlistId
            UNION SELECT user_id FROM playlist_members WHERE playlist_id = :playlistId
            UNION SELECT user_id FROM user_saved_playlists WHERE playlist_id = :playlistId
            """, nativeQuery = true)
    Set<String> findAudience(@Param("playlistId") String playlistId);

    // Internal ids of the owner and accepted members (listeners and editors). Who hears about new tracks.
    @Query(value = """
            SELECT owner_id FROM playlists WHERE playlist_id = :playlistId
            UNION SELECT user_id FROM playlist_members WHERE playlist_id = :playlistId AND status = 'ACCEPTED'
            """, nativeQuery = true)
    Set<String> findCollaborators(@Param("playlistId") String playlistId);

    // Clear the rows that block deleting a playlist (foreign_keys is on). playlist_members and notifications cascade on their own.
    // Play events keep the play and lose the playlist, so listening history and stats don't change.
    @Modifying
    @Query(value = "DELETE FROM playlist_tracks WHERE playlist_id = :playlistId", nativeQuery = true)
    void deleteTracks(@Param("playlistId") String playlistId);

    @Modifying
    @Query(value = "DELETE FROM user_saved_playlists WHERE playlist_id = :playlistId", nativeQuery = true)
    void deleteSaves(@Param("playlistId") String playlistId);

    @Modifying
    @Query(value = "DELETE FROM playlist_tags WHERE playlist_id = :playlistId", nativeQuery = true)
    void deleteTags(@Param("playlistId") String playlistId);

    @Modifying
    @Query(value = "UPDATE play_events SET context_playlist_id = NULL WHERE context_playlist_id = :playlistId",
            nativeQuery = true)
    void detachPlayEvents(@Param("playlistId") String playlistId);

}
