package com.aux_app.dto.users;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "One piece a friend played")
public record FriendActivity(
        @Schema(description = "Public id of the friend", example = "u_41x9Rb") String userId,
        @Schema(description = "Their username", example = "justin") String username,
        @Schema(description = "Their profile picture URL", example = "https://aux.justinabruinsma.com/pfp/3f2b8c1e-8d4a-4c6e-9a51-2f0d7b9e6c11.webp") String pfpUrl,
        @Schema(description = "What they played, and when the counted play was recorded") FriendListen listen
) {}
