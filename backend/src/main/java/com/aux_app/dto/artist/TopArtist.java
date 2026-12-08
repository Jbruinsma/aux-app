package com.aux_app.dto.artist;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "An artist in the top artists chart")
public record TopArtist(
        @Schema(description = "The artist") ArtistSummary artistSummary,
        @Schema(description = "Plays of the artist's public pieces in the requested period, uploaders' own included", example = "1280") int playCount
) {
}
