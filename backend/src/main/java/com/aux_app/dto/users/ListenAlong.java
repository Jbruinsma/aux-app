package com.aux_app.dto.users;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

@Schema(description = "Who the caller is listening along with, and what they're playing. The `listen-along` event of `GET /api/users/me/events`, and the answer to `PUT /api/users/me/listen-along`")
public record ListenAlong(
        @Schema(description = "Username of the user being followed; null when the caller isn't listening along with anyone", nullable = true, example = "getty") String username,
        @Schema(description = "The server's clock when this was sent. The position is `serverTime` minus `nowPlaying.at`", example = "2026-11-29T18:04:31.412Z") Instant serverTime,
        @Schema(description = "What they're playing; null when they paused, went offline or are playing a private piece. Pause and wait", nullable = true) FriendListen nowPlaying,
        @Schema(description = "Why it just ended: STOPPED (the caller stopped or played something else), FRIEND_TURNED_OFF, NOT_FRIENDS (they can no longer listen along) or OFFLINE. Only on the one event that ends it; null otherwise", nullable = true, example = "STOPPED") String endedReason
) {}
