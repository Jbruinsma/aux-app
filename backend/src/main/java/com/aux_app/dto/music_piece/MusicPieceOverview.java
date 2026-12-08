package com.aux_app.dto.music_piece;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

import com.aux_app.dto.album.AlbumSummary;
import com.aux_app.dto.artist.ArtistSummary;
import com.aux_app.dto.users.PlaylistOwner;

@Schema(description = "A music piece as shown in a track list")
public record MusicPieceOverview(
        @Schema(description = "Public id of the music piece", example = "m_92kd0Z") String musicPieceId,
        @Schema(description = "Title", example = "Let It Happen") String name,
        @Schema(description = "Square WebP cover URL", example = "https://aux.justinabruinsma.com/music-cover/3f2b8c1e-8d4a-4c6e-9a51-2f0d7b9e6c11.webp") String coverUrl,
        @Schema(description = "The artist") ArtistSummary artistSummary,
        @Schema(description = "The album the piece is in; null for a single", nullable = true) AlbumSummary album,
        @Schema(description = "Whether the piece shows its album's cover (and follows it when the album's cover changes) instead of its own", example = "false") boolean usesAlbumCover,
        @Schema(description = "The user who uploaded the piece") PlaylistOwner uploader,
        @Schema(description = "Up to 5 lowercase tags, in name order; empty if none", example = "[\"chill\", \"lo-fi\"]") List<String> tags,
        @Schema(description = "Whether the music piece is public") boolean isPublic,
        @Schema(description = "Whether the caller has favorited the piece", example = "true") boolean isFavorite,
        @Schema(description = "Whether the caller can play the piece. Only false in a playlist's track list: the piece is private and the playlist is public, or its uploader is no longer the owner or an accepted member. Show it grayed out; it never appears in the play queue", example = "true") boolean isAvailable,
        @Schema(description = "Every recorded listen, all time, from everyone; null for unavailable pieces", nullable = true, example = "1280") Long playCount,
        @Schema(description = "Disc on the album's tracklist, 1-based; null when unknown, and always null on a single", nullable = true, example = "1") Integer discNumber,
        @Schema(description = "Track on that disc, 1-based; null when unknown, and always null on a single", nullable = true, example = "3") Integer trackNumber
) {
}
