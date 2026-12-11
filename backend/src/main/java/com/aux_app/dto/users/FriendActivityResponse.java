package com.aux_app.dto.users;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "What the caller's friends have been playing")
public record FriendActivityResponse(
        @Schema(description = "Newest first") List<FriendActivity> activity
) {}
