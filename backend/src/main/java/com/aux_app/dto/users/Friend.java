package com.aux_app.dto.users;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "A friend of the caller (they follow each other) and what they're listening to")
public record Friend(
        @Schema(description = "Public id of the user", example = "u_41x9Rb") String userId,
        @Schema(description = "Username", example = "justin") String username,
        @Schema(description = "Profile picture URL", example = "https://aux.justinabruinsma.com/pfp/3f2b8c1e-8d4a-4c6e-9a51-2f0d7b9e6c11.webp") String pfpUrl,
        @Schema(description = "Whether they have Aux open right now", example = "true") boolean isOnline,
        @Schema(description = "The public piece their player says is playing now; null when they're offline, paused, playing a private piece, or their `listeningVisibility` leaves the caller out", nullable = true) FriendListen nowPlaying,
        @Schema(description = "Their latest counted play of a public piece; null if they have none, or their `listeningVisibility` leaves the caller out", nullable = true) FriendListen lastPlayed,
        @Schema(description = "Whether the caller may listen along with them, as their `listenAlongAudience` decides", example = "true") boolean canListenAlong,
        @Schema(description = "Username of whoever they're listening along with; null when they aren't, or their `listeningVisibility` leaves the caller out. Someone listening along can't be listened along with (code HOST_LISTENING_ALONG)", nullable = true, example = "getty") String listeningAlongWith,
        @Schema(description = "When they last listened: when their last piece ended or their player last reported anything, or their latest counted play, whichever is latest. Null if none is known, or their `listeningVisibility` leaves the caller out", nullable = true, example = "2026-11-29T17:59:02.118Z") Instant lastActiveAt
) {}
