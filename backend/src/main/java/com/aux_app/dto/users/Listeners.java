package com.aux_app.dto.users;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Who's listening along with the caller. The `listeners` event of `GET /api/users/me/events`")
public record Listeners(
        @Schema(description = "Users listening along with the caller, earliest first; empty when nobody is") List<PlaylistOwner> listeners
) {}
