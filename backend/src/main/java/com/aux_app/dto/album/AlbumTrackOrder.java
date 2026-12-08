package com.aux_app.dto.album;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;

@Schema(description = "New tracklist places for some or all of an album's pieces; pieces left out keep theirs")
public record AlbumTrackOrder(
        @Schema(description = "One entry per piece") @NotNull List<@Valid @NotNull Track> tracks
) {
    @Schema(description = "A piece's place on the album")
    public record Track(
            @Schema(description = "Public id of a piece on the album", example = "m_92kd0Z") @NotBlank String musicPieceId,
            @Schema(description = "Disc, 1-20", example = "1") @NotNull @Min(1) @Max(20) Integer discNumber,
            @Schema(description = "Track on that disc, 1-99", example = "1") @NotNull @Min(1) @Max(99) Integer trackNumber
    ) {
    }
}
