package com.aux_app.dto.users;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "What a user is playing, as the caller may see it")
public record UserNowPlaying(
        @Schema(description = "The public piece their player says is playing now; null when they're offline, paused, playing a private piece, or their `listeningVisibility` leaves the caller out", nullable = true) FriendListen nowPlaying,
        @Schema(description = "Whether the caller may listen along with them (`PUT /api/users/me/listen-along`)", example = "true") boolean canListenAlong,
        @Schema(description = "Username of whoever they're listening along with; null when they aren't, or their `listeningVisibility` leaves the caller out. Someone listening along can't be listened along with (code HOST_LISTENING_ALONG)", nullable = true, example = "getty") String listeningAlongWith,
        @Schema(description = "The server's clock when this was sent. The position is `serverTime` minus `nowPlaying.at`", example = "2026-11-29T18:04:31.412Z") Instant serverTime
) {}
