package com.aux_app.repository;

import com.aux_app.entity.ArtistEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface ArtistRepository extends JpaRepository<ArtistEntity, String> {

    // Callers pass the public id from the request; the API never sees artist UUIDs
    ArtistEntity findByPublicId(String publicId);

    // Matches the uq_artists_name_nocase index, so pass a stripped name
    ArtistEntity findByArtistNameIgnoreCase(String artistName);

    List<ArtistEntity> findTop20ByArtistNameContainingIgnoreCaseOrderByArtistName(String query);

    // Every artist named after :after (case-insensitive; '' for the first page), by name. Names are unique
    // case-insensitively (uq_artists_name_nocase), so the last name on a page is a stable cursor.
    @Query(value = """
            SELECT * FROM artists WHERE artist_name > :after COLLATE NOCASE
            ORDER BY artist_name COLLATE NOCASE LIMIT :limit
            """, nativeQuery = true)
    List<ArtistEntity> findPageAfter(@Param("after") String after, @Param("limit") int limit);

    // Newest favorite first
    @Query("""
            select a from ArtistEntity a, UserFavoriteArtistEntity f
            where f.artistId = a.artistId and f.userId = :userId
            order by f.createdAt desc
            """)
    List<ArtistEntity> findFavoritesOf(@Param("userId") String userId);

}
