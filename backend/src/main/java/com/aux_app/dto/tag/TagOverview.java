package com.aux_app.dto.tag;

import com.aux_app.dto.artist.ArtistSummary;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "A tag with the artists played most in it lately")
public record TagOverview(
        @Schema(description = "Tag name, lowercase", example = "hip-hop") String tag,
        @Schema(description = "Up to 5 artists, most played in public pieces with this tag over the last 30 days first; "
                + "empty when the tag has no public pieces") List<ArtistSummary> topArtists
) {
}
