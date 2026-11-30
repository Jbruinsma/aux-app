package com.aux_app.dto.search;

import com.aux_app.dto.artist.ArtistSummary;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "A music piece found by search")
public record MusicPieceSearchResult(
        @Schema(description = "Public id of the music piece", example = "m_92kd0Z") String musicPieceId,
        @Schema(description = "Title", example = "Let It Happen") String name,
        @Schema(description = "Square WebP cover URL", example = "https://aux.justinabruinsma.com/music-cover/3f2b8c1e-8d4a-4c6e-9a51-2f0d7b9e6c11.webp") String coverUrl,
        @Schema(description = "The artist") ArtistSummary artistSummary,
        @Schema(description = "Up to 5 lowercase tags, in name order; empty if none", example = "[\"chill\", \"lo-fi\"]") List<String> tags,
        @Schema(description = "Every recorded listen, all time, from everyone", example = "1280") long playCount
) {}
