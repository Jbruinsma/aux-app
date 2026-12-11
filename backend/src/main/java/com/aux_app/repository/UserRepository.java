package com.aux_app.repository;

import com.aux_app.dto.artist.ArtistSummary;
import com.aux_app.dto.base.Country;
import com.aux_app.dto.playlist.CorePlaylist;
import com.aux_app.dto.playlist.LibraryPlaylist;
import com.aux_app.dto.playlist.PlaylistAccess;
import com.aux_app.dto.playlist.ProfilePlaylist;
import com.aux_app.dto.users.FollowsVisibility;
import com.aux_app.dto.users.ProfileDetails;
import com.aux_app.dto.users.UserProfile;
import org.jspecify.annotations.NonNull;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.aux_app.entity.UserEntity;

import java.util.ArrayList;
import java.util.List;

public interface UserRepository extends JpaRepository<UserEntity, String> {

    // Usernames are case-insensitive: "mo" and "MO" are the same user (see uq_users_username_nocase)
    boolean existsByUsernameIgnoreCase(String username);

    UserEntity findByUsernameIgnoreCase(String username);

    UserEntity findByEmail(String email);

    boolean existsByEmail(String email);

    // Null if username doesn't exist. Guard before use.
    default UserProfile findProfile(String username, String currentUserId) {
        List<ProfileRow> rows = findProfileRows(username, currentUserId);

        if (rows.isEmpty()) {
            return null;
        }

        ProfileRow first = rows.getFirst();
        boolean isMe = first.getUserId().equals(currentUserId);
        boolean isFollowing = Integer.valueOf(1).equals(first.getIsFollowing());
        boolean followingMe = Integer.valueOf(1).equals(first.getFollowingMe());

        return new UserProfile(
                first.getUsername(),
                first.getPfpUrl(),
                first.getBannerUrl(),
                new ProfileDetails(
                        first.getDisplayName(),
                        first.getCountry(),
                        first.getWebsite(),
                        first.getAbout()),
                formatPlaylists(rows),
                List.of(), List.of(), List.of(), List.of(), // listening: added by the controller (ProfileListeningService)
                isMe,
                isFollowing,
                followingMe,
                FollowsVisibility.valueOf(first.getFollowsVisibility()).allows(isMe, isFollowing, followingMe),
                UserProfile.compactCount(first.getFollowersCount()),
                UserProfile.compactCount(first.getFollowingCount()),
                UserProfile.compactCount(first.getUploadsCount()),
                null, null, null, // compatibility: likewise
                null, null, false, null, null); // now playing: added by the controller (ListenAlongService)
    }

    private static @NonNull List<ProfilePlaylist> formatPlaylists(List<ProfileRow> rows) {
        List<ProfilePlaylist> playlists = new ArrayList<>(rows.size());

        for (ProfileRow row : rows) {
            if (row.getPlaylistId() == null) {
                continue; // user has no visible playlists
            }

            playlists.add(
                    new ProfilePlaylist(
                            new CorePlaylist(
                                    row.getPlaylistId(),
                                    row.getPlaylistName(),
                                    row.getPlaylistCoverUrl()
                            ),
                            row.getTotalPieces()
                    )
            );
        }
        return playlists;
    }

    @Query(value = """
            SELECT u.user_id AS userId,
                   u.username AS username,
                   u.profile_picture_url AS pfpUrl,
                   u.banner_url AS bannerUrl,
                   pd.display_name AS displayName,
                   pd.country AS country,
                   pd.website AS website,
                   pd.about AS about,
                   u.follows_visibility AS followsVisibility,
                            EXISTS (SELECT 1 FROM follows f1
                                    WHERE f1.follower_user_id = CAST(:currentUserId AS varchar) AND f1.following_user_id = u.user_id) AS isFollowing,
                   EXISTS (SELECT 1 FROM follows f2
                           WHERE f2.follower_user_id = u.user_id AND f2.following_user_id = CAST(:currentUserId AS varchar)) AS followingMe,
                   (SELECT COUNT(*) FROM follows f3 WHERE f3.following_user_id = u.user_id) AS followersCount,
                   (SELECT COUNT(*) FROM follows f4 WHERE f4.follower_user_id = u.user_id) AS followingCount,
                   (SELECT COUNT(*) FROM music_pieces mp WHERE mp.uploader_user_id = u.user_id
                       AND (mp.is_public = 1 OR u.user_id = CAST(:currentUserId AS varchar))) AS uploadsCount,
                   p.public_id AS playlistId,
                   p.playlist_name AS playlistName,
                   p.playlist_cover_url AS playlistCoverUrl,
                   (SELECT COUNT(*) FROM playlist_tracks pt WHERE pt.playlist_id = p.playlist_id) AS totalPieces
            FROM users u
            LEFT JOIN profile_details pd ON pd.user_id = u.user_id
            LEFT JOIN playlists p ON p.owner_id = u.user_id
                                 AND (p.is_public = true OR u.user_id = CAST(:currentUserId AS varchar))
            WHERE u.username = :username COLLATE NOCASE
            """, nativeQuery = true)
    List<ProfileRow> findProfileRows(@Param("username") String username, @Param("currentUserId") String currentUserId);

    // 6 random users with a custom pfp (new users get /default_profile_picture.svg, never NULL)
    @Query(value = """
            SELECT u.profile_picture_url
            FROM users u
            WHERE u.profile_picture_url IS NOT NULL
              AND u.profile_picture_url <> '/default_profile_picture.svg'
            ORDER BY RANDOM()
            LIMIT 6
            """, nativeQuery = true)
    List<String> findRandomProfilePictureUrls();

    default List<LibraryPlaylist> findLibrary(String userId) {
        return findLibraryRows(userId).stream()
                .map(r -> new LibraryPlaylist(
                        new CorePlaylist(r.getPlaylistId(), r.getPlaylistName(), r.getPlaylistCoverUrl()),
                        r.getOwnerUsername(),
                        r.getTotalPieces(),
                        Integer.valueOf(1).equals(r.getIsSaved()),
                        r.getAccess() == null || r.getAccess().isEmpty() ? null : PlaylistAccess.valueOf(r.getAccess())))
                .toList();
    }

    // Library = playlists the user owns + playlists they're an accepted listener/editor of
    // + playlists they saved. Saved ones from others only while still public (or they're a member).
    // Saved first, most recently saved first; the rest newest created first.
    @Query(value = """
            SELECT p.public_id AS playlistId,
                   p.playlist_name AS playlistName,
                   p.playlist_cover_url AS playlistCoverUrl,
                   o.username AS ownerUsername,
                   (usp.user_id IS NOT NULL) AS isSaved,
                   (SELECT COUNT(*) FROM playlist_tracks pt WHERE pt.playlist_id = p.playlist_id) AS totalPieces,
                   COALESCE(CASE WHEN p.owner_id = :userId THEN 'OWNER'
                                 WHEN pm.status = 'ACCEPTED' THEN pm.permission END, '') AS access -- '' not NULL: see TagRepository.PIECE_TAGS
            FROM playlists p
            JOIN users o ON o.user_id = p.owner_id
            LEFT JOIN user_saved_playlists usp ON usp.playlist_id = p.playlist_id AND usp.user_id = :userId
            LEFT JOIN playlist_members pm ON pm.playlist_id = p.playlist_id AND pm.user_id = :userId
            WHERE p.owner_id = :userId
               OR pm.status = 'ACCEPTED'
               OR (usp.user_id IS NOT NULL AND p.is_public = 1)
            ORDER BY (usp.user_id IS NOT NULL) DESC, usp.saved_at DESC, p.created_at DESC
            """, nativeQuery = true)
    List<LibraryRow> findLibraryRows(@Param("userId") String userId);

    interface LibraryRow {
        String getPlaylistId();
        String getPlaylistName();
        String getPlaylistCoverUrl();
        String getOwnerUsername();
        Integer getIsSaved(); // SQLite has no boolean type: 1 or 0
        int getTotalPieces();
        String getAccess(); // OWNER, EDITOR, LISTENER, or '' for a playlist only saved
    }

    interface UserSearchRow {
        String getUserId();
        String getUsername();
        String getProfilePictureUrl();
        Integer getIsFollowing(); // 1 or 0
        Integer getFollowsMe();
    }

    interface ProfileRow {
        String getUserId();
        String getUsername();
        String getPfpUrl();
        String getBannerUrl();
        String getDisplayName();
        Country getCountry();
        String getWebsite();
        String getAbout();
        Integer getIsFollowing(); // SQLite has no boolean type: 1 or 0
        Integer getFollowingMe(); // SQLite has no boolean type: 1 or 0
        String getFollowsVisibility();
        int getFollowersCount();
        int getFollowingCount();
        int getUploadsCount();
        String getPlaylistId();
        String getPlaylistName();
        String getPlaylistCoverUrl();
        int getTotalPieces();
    }

    default List<ArtistSummary> findTopArtists(String userId) {
        return findTopArtistRows(userId).stream()
                .map(r -> new ArtistSummary(r.getArtistId(), r.getArtistName(), r.getArtistPfpUrl()))
                .toList();
    }

    // The user's 20 most played artists, all time. Ties go to the artist played most recently.
    @Query(value = """
            SELECT a.public_id AS artistId, a.artist_name AS artistName, a.artist_pfp_url AS artistPfpUrl
            FROM play_events pe
            JOIN music_pieces mp ON mp.music_piece_id = pe.music_piece_id
            JOIN artists a ON a.artist_id = mp.artist_id
            WHERE pe.user_id = :userId
            GROUP BY a.artist_id
            ORDER BY COUNT(*) DESC, MAX(pe.played_at) DESC
            LIMIT 20
            """, nativeQuery = true)
    List<TopArtistRow> findTopArtistRows(@Param("userId") String userId);

    default List<ArtistSummary> findProfileTopArtists(String ownerId, String viewerId) {
        return findProfileTopArtistRows(ownerId, viewerId).stream()
                .map(r -> new ArtistSummary(r.getArtistId(), r.getArtistName(), r.getArtistPfpUrl()))
                .toList();
    }

    // For a profile: the owner's 10 most played artists, all time, ties going to the one played most recently. Only
    // plays of pieces the viewer can play on their own count (as in AlbumRepository.findTopAlbums), so the list never
    // reveals private pieces. :viewerId null (signed out) counts public pieces only.
    @Query(value = """
            SELECT a.public_id AS artistId, a.artist_name AS artistName, a.artist_pfp_url AS artistPfpUrl
            FROM play_events pe
            JOIN music_pieces mp ON mp.music_piece_id = pe.music_piece_id
            JOIN artists a ON a.artist_id = mp.artist_id
            WHERE pe.user_id = :ownerId
              AND (mp.is_public = 1 OR mp.uploader_user_id = CAST(:viewerId AS varchar))
            GROUP BY a.artist_id
            ORDER BY COUNT(*) DESC, MAX(pe.played_at) DESC, a.artist_id
            LIMIT 10
            """, nativeQuery = true)
    List<TopArtistRow> findProfileTopArtistRows(@Param("ownerId") String ownerId, @Param("viewerId") String viewerId);

    interface TopArtistRow {
        String getArtistId();
        String getArtistName();
        String getArtistPfpUrl();
    }

    // Search: `pattern` is a LIKE pattern (caller escapes %, _ and \\). Users who haven't finished onboarding are hidden.
    // `viewerId` is the caller's internal id for isFollowing and followsMe, '' when signed out (matches nobody)
    @Query(value = """
            SELECT u.public_id AS userId, u.username AS username, u.profile_picture_url AS profilePictureUrl,
                   EXISTS (SELECT 1 FROM follows f WHERE f.follower_user_id = :viewerId AND f.following_user_id = u.user_id) AS isFollowing,
                   EXISTS (SELECT 1 FROM follows f WHERE f.follower_user_id = u.user_id AND f.following_user_id = :viewerId) AS followsMe
            FROM users u
            WHERE u.onboarding_step = 'DONE' AND u.username LIKE :pattern ESCAPE '\\'
            ORDER BY u.username COLLATE NOCASE
            LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<UserSearchRow> searchUsers(@Param("pattern") String pattern, @Param("viewerId") String viewerId,
                                    @Param("limit") int limit, @Param("offset") int offset);

    @Query(value = """
            SELECT COUNT(*) FROM users u
            WHERE u.onboarding_step = 'DONE' AND u.username LIKE :pattern ESCAPE '\\'
            """, nativeQuery = true)
    int countSearchUsers(@Param("pattern") String pattern);

}
