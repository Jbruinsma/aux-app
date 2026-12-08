package com.aux_app.dto.artist;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "One page of artists")
public record ArtistPage(
        @Schema(description = "This page's artists, by name") List<ArtistSummary> artists,
        @Schema(description = "Send back as `cursor` to get the next page; null on the last page", nullable = true) String nextCursor
) {
}
