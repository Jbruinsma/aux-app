package com.aux_app.dto.users;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

@Schema(description = "Whom to listen along with")
public record ListenAlongStart(
        @Schema(description = "Username of the user to follow", example = "getty") @NotBlank String username
) {}
